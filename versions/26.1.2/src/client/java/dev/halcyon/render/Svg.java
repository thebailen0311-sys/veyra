package dev.halcyon.render;

import com.mojang.blaze3d.platform.NativeImage;
import dev.halcyon.Halcyon;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The icons are real SVG files (assets/halcyon/icons), drawn at the exact pixel size they are shown at. */
public final class Svg {
	private static final Pattern PATH = Pattern.compile("<path([^>]*)/>"), TOKEN = Pattern.compile("[MLHVCZ]|-?\\d*\\.?\\d+");
	/** By name and pixel size, so that nothing has to be put together to look one up. */
	private static final Map<String, Map<Integer, Icon>> CACHE = new HashMap<>();

	private record Icon(Sheet sheet, float u0, float v0, float u1, float v1) {
	}


	private static final Map<String, String> NAMES = new HashMap<>();

	private Svg() {
	}

	/** Draws with the top left corner at x, y. Paint runs from 0 to 1 across the icon. */
	public static void draw(Draw d, String name, float x, float y, float size, Draw.Paint paint) {
		int px = Math.max(6, Math.round(size * d.pixels()));
		put(d, name, x, y, px, paint.at(0, 0), paint.at(0, 1), paint.at(1, 1), paint.at(1, 0));
	}

	public static void draw(Draw d, String name, float x, float y, float size, int color) {
		put(d, name, x, y, Math.max(6, Math.round(size * d.pixels())), color, color, color, color);
	}

	private static void put(Draw d, String name, float x, float y, int px, int c00, int c01, int c11, int c10) {
		if (d.fade() <= 0.003F) return;
		Map<Integer, Icon> sizes = CACHE.computeIfAbsent(name, k -> new HashMap<>());
		Icon icon = sizes.get(px);
		if (icon == null) sizes.put(px, icon = bake(name, px));
		float unit = 1 / d.pixels(), x0 = Math.round(x * d.pixels()) * unit, y0 = Math.round(y * d.pixels()) * unit, x1 = x0 + px * unit, y1 = y0 + px * unit;
		if (d.open(x0, y0, x1, y1, icon.sheet, false, 4)) d.ink(x0, y0, x1, y1, icon.u0, icon.v0, icon.u1, icon.v1, c00, c01, c11, c10);
	}

	/** The icon of a module, or the one given when it has none. */
	public static String of(String module, String other) {
		return NAMES.computeIfAbsent(module, k -> {
			String name = "m/" + k.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]", "");
			return Svg.class.getResource("/assets/halcyon/icons/" + name + ".svg") == null ? "" : name;
		}).isEmpty() ? other : NAMES.get(module);
	}

	private static Icon bake(String name, int px) {
		BufferedImage image = new BufferedImage(px * 4, px * 4, BufferedImage.TYPE_INT_ARGB);
		try (var in = Svg.class.getResourceAsStream("/assets/halcyon/icons/" + name + ".svg")) {
			String text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
			String root = text.substring(0, text.indexOf('>'));
			Graphics2D g = image.createGraphics();
			g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
			g.scale(px * 4 / 24.0, px * 4 / 24.0);
			g.setColor(Color.WHITE);
			g.setStroke(new BasicStroke(1.9F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			Matcher m = PATH.matcher(text);
			while (m.find()) {
				Path2D path = path(value(m.group(1), "d"));
				String faint = value(m.group(1), "opacity");
				g.setColor(faint == null ? Color.WHITE : new Color(1, 1, 1, Float.parseFloat(faint)));
				String fill = value(m.group(1), "fill");
				if (!(fill == null ? value(root, "fill") : fill).equals("none")) g.fill(path);
				String stroke = value(m.group(1), "stroke");
				if (stroke == null) stroke = value(root, "stroke");
				if (stroke != null && !stroke.equals("none")) g.draw(path);
			}
			g.dispose();
		} catch (Exception e) {
			Halcyon.LOG.warn("Icon {} did not load", name, e);
		}
		Sheet.Spot at = upload(image, px, px);
		float all = at.sheet().size;
		return new Icon(at.sheet(), at.x() / all, at.y() / all, (at.x() + px) / all, (at.y() + px) / all);
	}

	/** Averages four by four samples into each pixel, which gives finer edges than the rasteriser alone. */
	static Sheet.Spot upload(BufferedImage big, int w, int h) {
		NativeImage out = new NativeImage(w, h, true);
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				int sum = 0;
				for (int k = 0; k < 16; k++) sum += big.getRGB(x * 4 + k % 4, y * 4 + k / 4) >>> 24;
				out.setPixel(x, y, sum / 16 << 24 | 0xFFFFFF);
			}
		}
		Sheet.Spot at = Sheet.place(out, w, h);
		out.close();
		return at;
	}

	private static String value(String tag, String key) {
		int i = tag.indexOf(" " + key + "=\"");
		if (i < 0) return null;
		i += key.length() + 3;
		return tag.substring(i, tag.indexOf('"', i));
	}

	private static Path2D path(String data) {
		Path2D p = new Path2D.Double();
		Matcher m = TOKEN.matcher(data);
		java.util.List<String> t = new java.util.ArrayList<>();
		while (m.find()) t.add(m.group());
		char mode = 'M';
		double x = 0, y = 0;
		for (int i = 0; i < t.size();) {
			if (Character.isLetter(t.get(i).charAt(0))) {
				mode = t.get(i++).charAt(0);
				if (mode == 'Z') {
					p.closePath();
					continue;
				}
			}
			if (mode == 'C') {
				double[] c = new double[6];
				for (int k = 0; k < 6; k++) c[k] = Double.parseDouble(t.get(i++));
				p.curveTo(c[0], c[1], c[2], c[3], x = c[4], y = c[5]);
				continue;
			}
			if (mode != 'V') x = Double.parseDouble(t.get(i++));
			if (mode != 'H') y = Double.parseDouble(t.get(i++));
			if (mode == 'M') p.moveTo(x, y);
			else p.lineTo(x, y);
		}
		return p;
	}
}
