package dev.halcyon.render;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.font.FontRenderContext;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Map;

/** Text styles, all of them Schibsted Grotesk. Glyphs are rasterised at the exact pixel size they are shown at, so text stays crisp at any window size. */
public enum Type {
	LOGO(13, 1),
	LOGO_SMALL(9, 1),
	LOGO_LIST(11, 1),
	LIST(11, 1),
	LIST_PLAIN(11, 0),
	LIST_LARGE(13, 0),
	DISPLAY(19, 1),
	TITLE(13, 1),
	STRONG(9, 1),
	BODY(9, 0),
	SMALL(7.5F, 0),
	SMALL_STRONG(7.5F, 1),
	TINY(6.5F, 0),
	/** The glass menu's own, all of them Inter. */
	HEAD(6.6F, 4),
	NAME(5.8F, 4),
	TEXT(5.8F, 2),
	ITEM(5.2F, 4),
	NOTE(5, 2),
	LABEL(4.2F, 4);

	private static final String EXTRA = "°·•–—…×∞→←↑↓✓♥äöüÄÖÜßéèêáàâíóúñç";

	public final float size;
	private final int face;
	private final Map<Integer, Atlas> atlases = new HashMap<>();

	Type(float size, int face) {
		this.size = size;
		this.face = face;
	}

	/** Between medium and bold: the medium outlines, drawn a little thicker, on spacing halfway to bold. */
	private static final int SEMI = 4;
	private static final float THICKER = 0.0205F;
	private static final Font[] FACES = new Font[4];
	/** Has the few signs the other one lacks, a heart and a tick. */
	private static Font spare;
	private static final String[] FILES = {"schibsted-medium", "schibsted-bold", "inter-medium", "inter-bold"};

	private static Font family(int face) {
		if (FACES[face] == null) FACES[face] = load(FILES[face]);
		return FACES[face];
	}

	private static Font spare() {
		if (spare == null) spare = load("inter-bold");
		return spare;
	}

	private static Font load(String weight) {
		try (var in = Type.class.getResourceAsStream("/assets/halcyon/font/" + weight + ".ttf")) {
			return Font.createFont(Font.TRUETYPE_FONT, in);
		} catch (Exception e) {
			dev.halcyon.Halcyon.LOG.warn("Font {} did not load, using the system font", weight, e);
			return new Font(Font.SANS_SERIF, !weight.endsWith("medium") ? Font.BOLD : Font.PLAIN, 1);
		}
	}

	private Atlas last;
	private int lastPx;

	private Atlas atlas() {
		int px = Math.max(6, Math.round(size * Draw.unitPixels()));
		if (px == lastPx) return last;
		lastPx = px;
		return last = atlases.computeIfAbsent(px, p -> new Atlas(family(face == SEMI ? 2 : face).deriveFont((float) p), spare().deriveFont((float) p), face == SEMI));
	}

	public float width(String s) {
		Atlas atlas = atlas();
		float w = 0;
		for (int i = 0; i < s.length(); i++) w += atlas.glyph(s.charAt(i)).advance;
		return w / Draw.unitPixels();
	}

	private record Cut(String text, int max, int px) {
	}

	private final Map<Cut, String> fits = new HashMap<>();

	/** Cuts text to fit, ending in an ellipsis. Remembered, since the same rows ask every frame. */
	public String fit(String s, float max) {
		atlas();
		if (fits.size() > 600) fits.clear();
		return fits.computeIfAbsent(new Cut(s, (int) (max * 4), lastPx), k -> cut(s, k.max / 4F));
	}

	private String cut(String s, float max) {
		if (width(s) <= max) return s;
		int n = s.length();
		while (n > 0 && width(s.substring(0, n).stripTrailing() + "…") > max) n--;
		return s.substring(0, n).stripTrailing() + "…";
	}

	/** Height of capitals in design units, for vertical centring. */
	public float cap() {
		return atlas().capHeight / Draw.unitPixels();
	}

	/** Draws with {@code y} at the top of the capital letters. Returns the width. */
	float draw(Draw draw, String s, float x, float y, Draw.Paint paint, int color) {
		Atlas atlas = atlas();
		int n = s.length();
		float px = draw.pixels(), total = width(s), all = atlas.sheet.size;
		float pen = x * px, top = Math.round(y * px) + atlas.capHeight - atlas.ascent - Atlas.PAD;
		if (n == 0 || !draw.open((pen - Atlas.PAD - 1) / px, top / px, (pen + total * px + Atlas.PAD * 2 + 1) / px, (top + atlas.cell) / px, atlas.sheet, false, n * 4)) return total;
		int ca = color, cb = color;
		for (int i = 0; i < n; i++) {
			Glyph g = atlas.glyph(s.charAt(i));
			if (g.w > 0) {
				float gx = Math.round(pen) - Atlas.PAD, x0 = gx / px, x1 = (gx + g.w) / px;
				if (paint != null) {
					ca = paint.at((x0 - x) / total, 0);
					cb = paint.at((x1 - x) / total, 0);
				}
				float gu = atlas.x + g.x, gv = atlas.y + g.y;
				draw.ink(x0, top / px, x1, (top + atlas.cell) / px, gu / all, gv / all, (gu + g.w) / all, (gv + atlas.cell) / all, ca, ca, cb, cb);
			}
			pen += g.advance;
		}
		return total;
	}

	private record Glyph(int x, int y, int w, float advance) {
	}

	private static final class Atlas {
		private static final int PAD = 2;
		private final Map<Character, Glyph> glyphs = new HashMap<>();
		/** Plain letters without a map lookup each. */
		private final Glyph[] quick = new Glyph[256];
		private final int size, cell, ascent;
		private final float capHeight;
		/** Where its letters start on the sheet. */
		private final Sheet sheet;
		private final int x, y;

		private Atlas(Font font, Font spare, boolean semi) {
			FontRenderContext frc = new FontRenderContext(null, RenderingHints.VALUE_TEXT_ANTIALIAS_ON, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
			var metrics = font.getLineMetrics("Hg", frc);
			ascent = (int) Math.ceil(metrics.getAscent());
			cell = ascent + (int) Math.ceil(metrics.getDescent()) + PAD * 2;
			capHeight = Math.round(font.createGlyphVector(frc, "H").getVisualBounds().getHeight());

			StringBuilder chars = new StringBuilder();
			for (char c = 32; c < 127; c++) chars.append(c);
			chars.append(EXTRA);
			int side = 128;
			while (!layout(font, spare, frc, chars, side, semi)) side *= 2;
			size = side;
			glyphs.forEach((c, g) -> {
				if (c < quick.length) quick[c] = g;
			});

			BufferedImage image = new BufferedImage(size * 4, size * 4, BufferedImage.TYPE_INT_ARGB);
			Graphics2D g = image.createGraphics();
			// Drawn four times as large, then averaged down: smoother curves than the rasteriser gives at this size.
			g.scale(4, 4);
			g.setFont(font);
			g.setColor(Color.WHITE);
			g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
			g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
			glyphs.forEach((c, at) -> {
				g.setFont(font.canDisplay(c) ? font : spare);
				if (at.w <= 0) return;
				if (!semi || !font.canDisplay(c)) {
					g.drawString(String.valueOf(c), at.x + PAD, at.y + PAD + ascent);
					return;
				}
				var glyph = font.createGlyphVector(frc, String.valueOf(c));
				var shape = glyph.getOutline(at.x + PAD + (at.advance - glyph.getGlyphMetrics(0).getAdvance()) / 2, at.y + PAD + ascent);
				g.fill(shape);
				g.fill(new java.awt.BasicStroke(font.getSize2D() * THICKER, java.awt.BasicStroke.CAP_BUTT, java.awt.BasicStroke.JOIN_MITER).createStrokedShape(shape));
			});
			g.dispose();

			Sheet.Spot at = Svg.upload(image, size, size);
			sheet = at.sheet();
			x = at.x();
			y = at.y();
		}

		private boolean layout(Font main, Font spare, FontRenderContext frc, CharSequence chars, int side, boolean semi) {
			glyphs.clear();
			int x = 0, y = 0;
			for (int i = 0; i < chars.length(); i++) {
				char c = chars.charAt(i);
				Font font = main.canDisplay(c) ? main : spare;
				if (!font.canDisplay(c)) continue;
				float advance = (float) font.getStringBounds(String.valueOf(c), frc).getWidth();
				if (semi && font == main) advance = (advance + (float) spare.getStringBounds(String.valueOf(c), frc).getWidth()) / 2;
				int w = c == ' ' ? 0 : (int) Math.ceil(advance) + PAD * 2;
				if (x + w > side) {
					x = 0;
					y += cell;
				}
				if (y + cell > side) return false;
				glyphs.put(c, new Glyph(x, y, w, advance));
				x += w;
			}
			return true;
		}

		private Glyph glyph(char c) {
			Glyph g = c < quick.length ? quick[c] : glyphs.get(c);
			return g != null ? g : glyphs.get('?');
		}
	}
}
