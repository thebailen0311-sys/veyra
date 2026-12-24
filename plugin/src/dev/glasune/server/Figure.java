package dev.glasune.server;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.zip.GZIPInputStream;
import javax.imageio.ImageIO;
import javax.imageio.stream.ImageInputStream;

/**
 * Reads the model a Glasune player shares and finds blocks in its colours. Only colours are taken from it: whoever has no
 * Glasune sees a figure of blocks, never the face. "VMD1", length, packed model, picture.
 */
final class Figure {
	private static final int BONES = 11, MOST = 16 << 20, SHADES = 216;
	/** Which part of the block figure a bone belongs to: 0 body, 1 right arm, 2 left arm, 3 right leg, 4 left leg, -1 head. */
	private static final int[] PART = {0, 0, -1, 1, 1, 2, 2, 3, 3, 4, 4};

	private Figure() {
	}

	static Rig.Look read(byte[] all) throws IOException {
		ByteBuffer in = ByteBuffer.wrap(all);
		if (all.length < 64 || in.getInt() != 0x564D4431) throw new IOException("not a model");
		int packed = in.getInt();
		if (packed < 16 || packed > in.remaining() - 32) throw new IOException("damaged");
		byte[] raw;
		try (var zip = new GZIPInputStream(new ByteArrayInputStream(all, 8, packed))) {
			raw = zip.readNBytes(MOST);
		}
		BufferedImage picture = picture(all, 8 + packed);
		ByteBuffer b = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
		if (raw.length < 12 || b.getInt() != 0x314D5056) throw new IOException("not a model");
		int n = b.getInt(), quads = b.getInt();
		if (n < 1 || n > 60000 || quads < 1 || quads > 60000 || raw.length != 12 + 144 + n * 49 + quads * 48) throw new IOException("damaged");
		int joints = 12, at = joints + 144, color = at + n * 24, bone = color + n * 4, weight = bone + n * 4, part = weight + n * 16, corner = part + n, uv = corner + quads * 16;
		double[][][][] sum = new double[5][4][SHADES][4];
		double[][] skin = new double[SHADES][4], hair = new double[SHADES][4];
		float neck = b.getFloat(joints + 2 * 12 + 4), low = 999;
		for (int q = 0; q < quads; q++) {
			int v = b.getInt(corner + q * 16);
			if (v < 0 || v >= n) throw new IOException("damaged");
			int main = 0;
			for (int k = 1; k < 4; k++) if (b.getFloat(weight + v * 16 + k * 4) > b.getFloat(weight + v * 16 + main * 4)) main = k;
			int own = b.get(bone + v * 4 + main);
			if (own < 0 || own >= BONES) throw new IOException("damaged");
			float u = 0, w = 0, y = b.getFloat(at + v * 12 + 4), z = b.getFloat(at + v * 12 + 8);
			for (int k = 0; k < 4; k++) {
				u += b.getFloat(uv + q * 32 + k * 8) / 4;
				w += b.getFloat(uv + q * 32 + k * 8 + 4) / 4;
			}
			if (!Float.isFinite(u + w + y + z)) throw new IOException("damaged");
			int x = Math.floorMod((int) (u * picture.getWidth()), picture.getWidth()), t = Math.floorMod((int) (w * picture.getHeight()), picture.getHeight());
			int p = picture.getRGB(x, t), c = b.getInt(color + v * 4);
			if (p >>> 24 < 100) continue;
			double[][] to;
			if (PART[own] < 0) {
				// The middle of the front is face; the top and the back are hair, or skin where there is none.
				boolean front = z > 3 && y > neck + 5 && y < neck + 17 && Math.abs(b.getFloat(at + v * 12)) < 6, back = y > neck + 23 || z < -6;
				if (!front && !back) continue;
				to = front ? skin : hair;
				if (z < -6) low = Math.min(low, y);
			} else {
				float top = switch (PART[own]) {
					case 0 -> 148;
					case 1, 2 -> 140;
					default -> 86;
				}, tall = switch (PART[own]) {
					case 0 -> 70;
					case 1, 2 -> 58;
					default -> 86;
				};
				to = sum[PART[own]][Math.max(0, Math.min(3, (int) ((top - y) / tall * 4)))];
			}
			double[] rgb = new double[3];
			int shade = 0;
			for (int k = 0; k < 3; k++) {
				int s = 16 - 8 * k;
				rgb[k] = (p >> s & 255) * (c >> s & 255) / 255.0;
				shade = shade * 6 + Math.min(5, (int) (rgb[k] / 43));
			}
			double big = area(b, at, corner + q * 16, n);
			if (!(big < 1000)) continue;
			for (int k = 0; k < 3; k++) to[shade][k] += rgb[k] * big;
			to[shade][3] += big;
		}
		String[][] bands = new String[5][4];
		String face = block(skin, "white_terracotta");
		for (int i = 0; i < 5; i++) for (int k = 0; k < 4; k++) bands[i][k] = block(sum[i][k], k > 0 ? bands[i][k - 1] : face);
		return new Rig.Look(bands, new String[] {face, block(hair, face), Float.toString(low > neck + 40 ? 0.06F : Math.max(-0.4F, Math.min(0.1F, (low - neck) * 0.016F)))});
	}

	/** Its size is looked at before anything is unpacked. */
	private static BufferedImage picture(byte[] all, int from) throws IOException {
		try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(all, from, all.length - from))) {
			var readers = ImageIO.getImageReadersByFormatName("png");
			if (!readers.hasNext()) throw new IOException("no reader");
			var r = readers.next();
			try {
				r.setInput(in);
				if (r.getWidth(0) > 2048 || r.getHeight(0) > 2048) throw new IOException("too large");
				return r.read(0);
			} catch (RuntimeException e) {
				throw new IOException("damaged", e);
			} finally {
				r.dispose();
			}
		}
	}

	/** Of one side of the model; fine parts have many small ones. */
	private static double area(ByteBuffer b, int at, int corner, int n) throws IOException {
		double[] d = new double[6];
		for (int k = 0; k < 4; k++) {
			int v = b.getInt(corner + k * 4);
			if (v < 0 || v >= n) throw new IOException("damaged");
			for (int i = 0; i < 3; i++) d[k % 2 * 3 + i] += (k < 2 ? -1 : 1) * b.getFloat(at + v * 12 + i * 4);
		}
		double x = d[1] * d[5] - d[2] * d[4], y = d[2] * d[3] - d[0] * d[5], z = d[0] * d[4] - d[1] * d[3];
		return Math.sqrt(x * x + y * y + z * z) / 2;
	}

	/** The colour there is most of; a mean of stripes would be grey. */
	private static String block(double[][] all, String or) {
		double[] c = all[0];
		for (double[] one : all) if (one[3] > c[3]) c = one;
		return c[3] < 0.01 ? or : Rig.Look.nearest(c[0] / c[3], c[1] / c[3], c[2] / c[3]);
	}
}
