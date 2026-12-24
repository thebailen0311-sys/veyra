package dev.glasune.server;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.awt.image.BufferedImage;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * An emote as pieces every Minecraft can draw: blocks for the body in the colours of the skin, the real head, letters
 * and props. Nothing here knows a server; Stage puts the pieces into the world.
 */
public final class Rig {
	/** In the order of the client's list. */
	public static final String[] EMOTES = {"take_the_l", "griddy", "twerk", "scuba", "floss", "dab", "wave", "sit", "six_seven", "bad_dog", "toilet", "gg_ez"};
	public static final int TWERK = 2, SIX_SEVEN = 8, BAD_DOG = 9, TOILET = 10, GG_EZ = 11;
	/** Seconds of the toilet scene, as in the client. */
	public static final float FLUSH = 19.2F, AGAIN = 21, BURST = 23.4F, END = 28;
	private static final float SIZE = 0.9375F;
	private static final int EACH = 11;

	public enum Kind { BLOCK, HEAD, TEXT }

	/** One thing to show; what it is never changes, where it is does. */
	public static final class Piece {
		public final Kind kind;
		/** A block, or the text. */
		public String what;
		public final int color;
		public final Vector3f at = new Vector3f(), size = new Vector3f();
		public final Quaternionf turn = new Quaternionf();

		Piece(Kind kind, String what, int color) {
			this.kind = kind;
			this.what = what;
			this.color = color;
		}
	}

	/** Blocks for the bands of body, right arm, left arm, right leg and left leg, from the top. */
	public record Look(String[][] bands, String[] head) {
		/** Without blocks for a head, it wears the player's own. Otherwise: skin, hair, and how far down the hair goes. */
		public Look(String[][] bands) {
			this(bands, null);
		}

		private static final int[][] BASE = {{16, 16, 8}, {40, 16, 4}, {32, 48, 4}, {0, 16, 4}, {16, 48, 4}}, OVER = {{16, 32, 8}, {40, 32, 4}, {48, 48, 4}, {0, 32, 4}, {0, 48, 4}};

		public static Look plain() {
			String shirt = "cyan_concrete", arm = "terracotta", leg = "blue_concrete";
			return new Look(new String[][] {{shirt, shirt, shirt, shirt}, {"cyan_concrete", arm, arm, arm}, {"cyan_concrete", arm, arm, arm}, {leg, leg, leg, "gray_concrete"}, {leg, leg, leg, "gray_concrete"}});
		}

		public static Look of(BufferedImage skin) {
			if (skin == null || skin.getWidth() < 64 || skin.getHeight() < 32) return plain();
			boolean old = skin.getHeight() < 64;
			String[][] out = new String[5][4];
			for (int p = 0; p < 5; p++) for (int b = 0; b < 4; b++) {
				int[] base = BASE[old && p == 2 ? 1 : old && p == 4 ? 3 : p], over = OVER[p];
				double r = 0, g = 0, l = 0, n = 0;
				int wide = 8 + 2 * base[2];
				for (int y = 0; y < 3; y++) for (int x = 0; x < wide; x++) {
					int c = skin.getRGB(base[0] + x, base[1] + 4 + b * 3 + y);
					if (!old) {
						int o = skin.getRGB(over[0] + x, over[1] + 4 + b * 3 + y);
						if (o >>> 24 > 127) c = o;
					}
					// The front is what people see.
					double w = x >= 4 && x < 4 + base[2] ? 3 : 1;
					r += (c >> 16 & 255) * w;
					g += (c >> 8 & 255) * w;
					l += (c & 255) * w;
					n += w;
				}
				out[p][b] = nearest(r / n, g / n, l / n);
			}
			return new Look(out);
		}

		private static final Map<String, Integer> BLOCKS = blocks();

		private static Map<String, Integer> blocks() {
			Map<String, Integer> all = new HashMap<>();
			try (var in = new BufferedReader(new InputStreamReader(Rig.class.getResourceAsStream("/blocks.txt"), StandardCharsets.UTF_8))) {
				for (String s; (s = in.readLine()) != null; ) if (s.contains(" ")) all.put(s.substring(0, s.indexOf(' ')), Integer.parseInt(s.substring(s.indexOf(' ') + 1), 16));
			} catch (IOException e) {
				throw new java.io.UncheckedIOException(e);
			}
			return all;
		}

		static String nearest(double r, double g, double b) {
			String best = "white_concrete";
			double least = Double.MAX_VALUE;
			for (var e : BLOCKS.entrySet()) {
				int c = e.getValue();
				double dr = r - (c >> 16 & 255), dg = g - (c >> 8 & 255), db = b - (c & 255), mean = (r + (c >> 16 & 255)) / 512, d = (2 + mean) * dr * dr + 4 * dg * dg + (3 - mean) * db * db;
				if (d < least) {
					least = d;
					best = e.getKey();
				}
			}
			return best;
		}
	}

	private record Moves(float fps, short[][] frames) {
	}

	private static final Map<String, Moves> LOADED = new HashMap<>();

	private static synchronized Moves moves(String name) {
		return LOADED.computeIfAbsent(name, n -> {
			try (var in = new InputStreamReader(Rig.class.getResourceAsStream("/emotes/" + n + ".json"), StandardCharsets.UTF_8)) {
				JsonObject o = JsonParser.parseReader(in).getAsJsonObject();
				JsonArray rows = o.getAsJsonArray("frames");
				short[][] out = new short[rows.size()][66];
				for (int i = 0; i < out.length; i++) for (int k = 0; k < 66; k++) {
					int v = rows.get(i).getAsJsonArray().get(k).getAsInt();
					// Places are in thousandths of a pixel and may be large; a sixteenth of that is fine enough.
					out[i][k] = (short) (k % EACH < 3 ? Math.round(v / 16F) : v);
				}
				return new Moves(o.get("fps").getAsFloat(), out);
			} catch (IOException e) {
				throw new java.io.UncheckedIOException(e);
			}
		});
	}

	public final int emote;
	public final float length;
	public final List<Piece> pieces = new ArrayList<>();
	private final Moves moves;
	private final Look look;
	private int next;
	private boolean first = true;
	private final Quaternionf base = new Quaternionf();
	private final Vector3f[] places = new Vector3f[6];
	private final Quaternionf[] turns = new Quaternionf[6], bends = new Quaternionf[6];

	public Rig(int emote, Look look) {
		this.emote = emote;
		this.look = look;
		moves = moves(EMOTES[emote]);
		length = moves.frames.length / moves.fps;
		for (int i = 0; i < 6; i++) {
			places[i] = new Vector3f();
			turns[i] = new Quaternionf();
			bends[i] = new Quaternionf();
		}
		pose(0, 0);
	}

	/** Somebody who only stands and walks. */
	public Rig(Look look) {
		emote = -1;
		this.look = look;
		moves = null;
		length = 1;
		for (int i = 0; i < 6; i++) {
			places[i] = new Vector3f();
			turns[i] = new Quaternionf();
			bends[i] = new Quaternionf();
		}
		stand(0, 0, 0, 0, false, 0);
	}

	/** @param phase how far the legs have come, as the game counts it; @param stride 0 standing to 1 running; angles in degrees */
	public void stand(float phase, float stride, float look, float down, boolean sneak, float yaw) {
		next = 0;
		base.identity().rotateY((float) Math.toRadians(180 - yaw)).rotateZ((float) Math.PI);
		float swing = phase * 0.6662F, lean = sneak ? 0.5F : 0, right = (float) Math.cos(swing), low = sneak ? 3.2F : 0;
		look = Math.max(-75, Math.min(75, (look % 360 + 540) % 360 - 180));
		places[0].set(0, sneak ? 4.2F : 0, 0);
		turns[0].identity().rotateY((float) Math.toRadians(look)).rotateX((float) Math.toRadians(down));
		places[1].set(0, low, 0);
		turns[1].identity().rotateX(lean);
		for (int i = 0; i < 2; i++) {
			float side = i == 0 ? -1 : 1, way = i == 0 ? right : -right;
			places[2 + i].set(side * 5, 2 + low, 0);
			turns[2 + i].identity().rotateX(-way * stride + (sneak ? 0.4F : 0));
			places[4 + i].set(side * 1.9F, sneak ? 12.2F : 12, sneak ? 4 : 0);
			turns[4 + i].identity().rotateX(way * 1.1F * stride);
		}
		for (Quaternionf b : bends) b.identity();
		person();
		body();
		first = false;
	}

	/** A head of blocks in the colours of a model: hair, eyes and a mouth, but nobody's face. */
	private void person() {
		String skin = look.head[0], hair = look.head[1];
		head(skin, -0.225F, 0, -0.225F, 0.45F, 0.42F, 0.43F, 0);
		head(hair, -0.25F, 0.40F, -0.25F, 0.50F, 0.11F, 0.51F, 0);
		float end = Float.parseFloat(look.head[2]);
		head(hair, -0.245F, end, 0.13F, 0.49F, 0.42F - end, 0.13F, 0);
		for (int side = -1; side <= 1; side += 2) {
			float from = end + 0.08F;
			head(hair, side * 0.225F - 0.03F, from, -0.14F, 0.06F, 0.44F - from, 0.30F, 0);
			head(hair, side * 0.16F - 0.075F, 0.33F, -0.246F, 0.15F, 0.08F, 0.03F, 0);
			head("white_concrete", side * 0.105F - 0.045F, 0.20F, -0.232F, 0.09F, 0.055F, 0.02F, 0);
			head("black_concrete", side * 0.095F - 0.02F, 0.20F, -0.238F, 0.04F, 0.055F, 0.02F, 0);
			head(hair, side * 0.105F - 0.05F, 0.275F, -0.234F, 0.10F, 0.02F, 0.02F, 0);
		}
		head(skin, -0.03F, 0.12F, -0.262F, 0.06F, 0.09F, 0.05F, 0);
		head("pink_terracotta", -0.07F, 0.065F, -0.233F, 0.14F, 0.025F, 0.02F, 0);
	}

	private Piece piece(Kind kind, String what, int color) {
		if (first) pieces.add(new Piece(kind, what, color));
		return pieces.get(next++);
	}

	/** Where a point of the model lands, seen from the feet. Pixels, y down, as the game counts them. */
	private Vector3f world(Vector3f model) {
		return base.transform(model.mul(SIZE / 16)).add(0, 1.501F * SIZE, 0);
	}

	private void box(String block, Vector3f corner, Quaternionf turn, float sx, float sy, float sz) {
		Piece p = piece(Kind.BLOCK, block, 0);
		p.what = block;
		p.at.set(world(corner));
		p.turn.set(base).mul(turn);
		p.size.set(sx, sy, sz).mul(SIZE / 16);
	}

	/** A box of a part, half or all of it beyond the joint. */
	private void limb(int part, String block, float x, float y, float z, float sx, float sy, float sz, boolean beyond, float joint) {
		Vector3f c = new Vector3f(x, y, z);
		Quaternionf t = new Quaternionf(turns[part]);
		if (beyond) {
			bends[part].transform(c.sub(0, joint, 0)).add(0, joint, 0);
			t.mul(bends[part]);
		}
		turns[part].transform(c).add(places[part]);
		box(block, c, t, sx, sy, sz);
	}

	/** A box of the head, in blocks from the neck upwards, the face to -z. */
	private void head(String block, float x, float y, float z, float sx, float sy, float sz, float open) {
		// The jaw turns around its hinge under the cheeks.
		Quaternionf jaw = new Quaternionf().rotationX(open);
		Vector3f hinge = new Vector3f(0, -0.13F * 16, -0.10F * 16), c = new Vector3f(x * 16, -(y + sy) * 16, z * 16);
		jaw.transform(c.sub(hinge)).add(hinge);
		turns[0].transform(c).add(places[0]);
		box(block, c, new Quaternionf(turns[0]).mul(jaw), sx * 16, sy * 16, sz * 16);
	}

	/** A box that stands on the ground beside the dancer, in blocks. */
	private void prop(String block, float x, float y, float z, float sx, float sy, float sz) {
		box(block, new Vector3f(x * 16, 24 - (y + sy) * 16, z * 16), new Quaternionf(), sx * 16, sy * 16, sz * 16);
	}

	/** Letters that look the way the dancer does; the place in pixels of the model is their middle. */
	private void text(String s, int color, float x, float y, float z, float size, float roll) {
		Piece p = piece(Kind.TEXT, s, color);
		p.turn.set(base).rotateX((float) Math.PI).rotateZ(roll);
		float big = Math.max(0.001F, size);
		p.size.set(big, big, big);
		p.at.set(world(new Vector3f(x, y, z))).add(p.turn.transform(new Vector3f(0, -0.13F * big, 0)));
	}

	private static float ease(float a, float b, float x) {
		x = Math.max(0, Math.min(1, x));
		return a + (b - a) * x * x * (3 - 2 * x);
	}

	private static float pop(float t, float from, float to) {
		return t < from ? 0 : (1 - (float) (Math.exp(-8 * (t - from)) * Math.cos(16 * (t - from)))) * (1 - ease(0, 1, (t - to) / 0.3F));
	}

	private static float bump(float t, float at) {
		return 1 - ease(0, 1, Math.abs(t - at) / 0.35F);
	}

	/** @param yaw where the body looks, in degrees */
	public void pose(float seconds, float yaw) {
		next = 0;
		base.identity().rotateY((float) Math.toRadians(180 - yaw)).rotateZ((float) Math.PI);
		float at = seconds % length * moves.fps, k = at - (int) at;
		short[] a = moves.frames[(int) at % moves.frames.length], b = moves.frames[((int) at + 1) % moves.frames.length];
		for (int i = 0; i < 6; i++) {
			int o = i * EACH;
			places[i].set(a[o], a[o + 1], a[o + 2]).lerp(new Vector3f(b[o], b[o + 1], b[o + 2]), k).mul(16 / 1000F);
			turns[i].set(a[o + 3], a[o + 4], a[o + 5], a[o + 6]).normalize().slerp(new Quaternionf(b[o + 3], b[o + 4], b[o + 5], b[o + 6]).normalize(), k);
			bends[i].set(a[o + 7], a[o + 8], a[o + 9], a[o + 10]).normalize().slerp(new Quaternionf(b[o + 7], b[o + 8], b[o + 9], b[o + 10]).normalize(), k);
		}
		float t = seconds % length;
		if (emote == BAD_DOG) dog(t);
		else if (look.head != null) person();
		else {
			Piece p = piece(Kind.HEAD, "", 0);
			Vector3f middle = turns[0].transform(new Vector3f(0, -4, 0)).add(places[0]);
			p.turn.set(base).mul(turns[0]).rotateZ((float) Math.PI);
			p.size.set(SIZE, SIZE, SIZE);
			p.at.set(world(middle)).add(p.turn.transform(new Vector3f(0, 0.25F * SIZE, 0)));
		}
		body();
		if (emote == SIX_SEVEN) sixSeven(t);
		if (emote == TOILET) toilet(t);
		if (emote == GG_EZ) kawaii(t);
		first = false;
	}

	private void body() {
		int[] parts = {1, 2, 3, 4, 5};
		float[][] boxes = {{-4, 0, 8}, {-3, -2, 4}, {-1, -2, 4}, {-2, 0, 4}, {-2, 0, 4}};
		for (int i = 0; i < 5; i++) {
			float joint = i == 1 || i == 2 ? 4 : 6;
			String[] bands = look.bands[i];
			for (int half = 0; half < 2; half++) {
				String top = bands[half * 2], low = bands[half * 2 + 1];
				float x = boxes[i][0], y = boxes[i][1] + half * 6;
				// Two bands of one colour are one block; a hair of difference keeps faces that meet from flickering.
				// The halves reach a little into each other, so a bent waist or elbow shows no gap.
				float thin = 0.02F * i + half * 0.03F, up = half == 1 ? 0.7F : 0, down = half == 0 ? 0.7F : 0;
				if (top.equals(low)) limb(parts[i], top, x + thin, y - up, -2 + thin, boxes[i][2] - 2 * thin, 6 + up + down, 4 - 2 * thin, half == 1, joint);
				else {
					limb(parts[i], top, x + thin, y - up, -2 + thin, boxes[i][2] - 2 * thin, 3 + up, 4 - 2 * thin, half == 1, joint);
					limb(parts[i], low, x + thin, y + 3, -2 + thin, boxes[i][2] - 2 * thin, 3 + down, 4 - 2 * thin, half == 1, joint);
				}
			}
		}
	}

	private void sixSeven(float t) {
		float w = 0;
		float[] at = {8.75F, 9.12F, 9.52F}, to = {0, 1, -1};
		if (t >= 9.52F) {
			float k = (t - 9.52F) / 0.443F;
			int n = (int) k;
			w = n >= 8 ? ease(-1, 0, (t - 9.52F - 8 * 0.443F) / 0.5F) : ease(n % 2 == 0 ? -1 : 1, n % 2 == 0 ? 1 : -1, k - n);
		} else for (int i = 0; i < 2; i++) if (t >= at[i]) w = ease(to[i], to[i + 1], (t - at[i]) / (at[i + 1] - at[i]));
		for (int side = -1; side <= 1; side += 2) text(side < 0 ? "6" : "7", 0xFFC83D, side * 6.6F, -3.5F + side * w * 2.1F, -7.4F, 2.6F * pop(t, side < 0 ? 8.93F : 9.36F, 13.45F), 0);
	}

	private static final String SPEECH = "45654358777643200000043223222677775556652204453299963332000000000000000000000000000034322069966589975434333332669998543543532697423540029975566323324555477442456432000035455325665554333203300000003884344334332024554434454344454224432004544334320000";

	private void dog(float t) {
		// The loudness of the speech, twenty steps a second; the same as in BadDog.java.
		float at = t * 20, open;
		int now = (int) at, n = SPEECH.length();
		open = ((SPEECH.charAt(now % n) - '0') * (1 - at + now) + (SPEECH.charAt((now + 1) % n) - '0') * (at - now)) / 9;
		String coat = "black_wool", light = "gray_wool", ear = "black_concrete";
		head(coat, -0.25F, 0.03F, -0.22F, 0.5F, 0.45F, 0.45F, 0);
		head(light, -0.13F, 0.13F, -0.48F, 0.26F, 0.14F, 0.27F, 0);
		head("black_concrete", -0.06F, 0.22F, -0.52F, 0.12F, 0.07F, 0.06F, 0);
		head(light, -0.11F, 0.07F, -0.44F, 0.22F, 0.05F, 0.24F, open * 0.62F);
		head("pink_concrete", -0.06F, 0.121F, -0.42F, 0.12F, 0.012F, 0.22F, open * 0.62F);
		for (int side = -1; side <= 1; side += 2) {
			head(ear, side * 0.285F - 0.04F, 0.12F, -0.06F, 0.08F, 0.36F, 0.20F, 0);
			head("brown_terracotta", side * 0.12F - 0.05F, 0.29F, -0.232F, 0.10F, 0.10F, 0.02F, 0);
			head("black_concrete", side * 0.11F - 0.028F, 0.30F, -0.242F, 0.056F, 0.07F, 0.02F, 0);
		}
		head("gray_concrete", -0.27F, -0.02F, -0.24F, 0.54F, 0.07F, 0.49F, 0);
		head(coat, -0.20F, 0.42F, -0.18F, 0.40F, 0.08F, 0.36F, 0);
	}

	private void toilet(float t) {
		String china = "quartz_block", seat = "white_concrete";
		float in = ease(0, 1, t / 0.3F) * (1 - ease(0, 1, (t - END + 0.3F) / 0.3F)), g = Math.max(0.001F, in);
		float shake = Math.max(0, Math.min(1, (t - 22.2F) / 1.2F)) * Math.max(0, Math.min(1, (25.2F - t) / 0.4F)), sx = (float) Math.sin(t * 71) * 0.014F * shake;
		float pull = Math.max(bump(t, FLUSH), bump(t, AGAIN)) * 0.07F;
		float[][] all = {{-0.11F, 0, -0.10F, 0.22F, 0.18F, 0.32F}, {-0.20F, 0.18F, -0.27F, 0.40F, 0.17F, 0.50F}, {-0.22F, 0.36F, 0.27F, 0.44F, 0.38F, 0.17F}, {-0.235F, 0.74F, 0.255F, 0.47F, 0.045F, 0.20F}};
		for (float[] b : all) prop(china, b[0] * g + sx, b[1] * g, b[2] * g, b[3] * g, b[4] * g, b[5] * g);
		float[][] rim = {{-0.20F, 0.35F, -0.27F, 0.06F, 0.035F, 0.46F}, {0.14F, 0.35F, -0.27F, 0.06F, 0.035F, 0.46F}, {-0.14F, 0.35F, -0.27F, 0.28F, 0.034F, 0.07F}, {-0.14F, 0.35F, 0.12F, 0.28F, 0.034F, 0.07F}, {-0.18F, 0.385F, 0.215F, 0.36F, 0.36F, 0.03F}};
		for (float[] b : rim) prop(seat, b[0] * g + sx, b[1] * g, b[2] * g, b[3] * g, b[4] * g, b[5] * g);
		prop("iron_block", -0.30F * g + sx, (0.66F - pull) * g, 0.25F * g, 0.13F * g, 0.03F * g, 0.03F * g);
		boolean dirty = t > 1.5F;
		prop("light_blue_concrete", -0.14F * g + sx, 0.345F * g, -0.20F * g, 0.28F * g, dirty ? 0.001F : 0.012F * g, 0.32F * g);
		float level = dirty ? ease(0.352F, 0.372F, (t - FLUSH) / 3) : 0.2F;
		prop("brown_terracotta", -0.14F * g + sx, level * g, -0.20F * g, 0.28F * g, 0.012F * g, 0.32F * g);
		// The fountain.
		float jet = Math.max(0, Math.min(1, (t - BURST) / 0.12F)) * Math.max(0, Math.min(1, (25 - t) / 0.5F));
		for (int i = 0; i < 5; i++) {
			float w = jet < 0.02F ? 0.001F : 0.17F + 0.06F * (float) Math.sin(t * 40 - i * 2) + i * 0.025F, h = Math.max(0.001F, 0.30F * jet);
			prop(i % 2 == 0 ? "brown_terracotta" : "brown_concrete", -w / 2 + (float) Math.sin(t * 31 - i) * 0.03F * i * jet, 0.36F * g + i * h * 0.96F, -0.04F - w / 2 + (float) Math.cos(t * 27 - i) * 0.03F * i * jet, w, h, w);
		}
	}

	private void kawaii(float t) {
		for (int side = -1; side <= 1; side += 2) head("pink_concrete", side * 0.168F - 0.06F, 0.075F, -0.288F, 0.12F, 0.07F, 0.012F, 0);
		float[] notes = {6.18F, 6.45F, 6.66F, 7.13F}, places = {-0.52F, -0.18F, 0.20F, 0.52F};
		int[] pastel = {0xFF9CCB, 0xC7A2FF, 0x94DCFF, 0xFFDC7D};
		for (int i = 0; i < 4; i++) text("GGEZ".substring(i, i + 1), pastel[i], places[i] * 16, (-0.98F + places[i] * places[i] * 0.22F - 0.045F * Math.abs((float) Math.sin((t * 19 / 9 + i * 0.25F) * Math.PI))) * 16, -1.6F, 1.9F * pop(t, notes[i], 8.55F), -places[i] * 0.22F);
		text("\u2764", 0xFF5C9E, 0, 0.13F * 16, -10, 1.5F * pop(t, 7.18F, 8.55F), 0);
		for (int i = 0; i < 6; i++) {
			// Each rises and starts again unseen at the bottom.
			float k = (t / 2.25F + i * 0.381F) % 1;
			text("\u2764", 0xFF85B8, (i % 2 == 0 ? -1 : 1) * (0.52F + 0.10F * (i % 3)) * 16, (0.55F - k * 1.25F) * 16, (0.05F - 0.12F * (i % 3)) * 16, 0.75F * (float) Math.sin(k * Math.PI), 0);
		}
	}
}
