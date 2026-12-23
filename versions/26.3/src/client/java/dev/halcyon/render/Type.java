package dev.halcyon.render;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.font.FontRenderContext;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.renderer.RenderPipelines;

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
	TINY(6.5F, 0);

	private static final String EXTRA = "°·•–—…×∞→←↑↓✓♥äöüÄÖÜßéèêáàâíóúñç";

	public final float size;
	private final int face;
	private final Map<Integer, CompletableFuture<Atlas>> atlases = new HashMap<>();

	Type(float size, int face) {
		this.size = size;
		this.face = face;
	}

	private static final Font[] FACES = new Font[3];
	private static final String[] FILES = {"schibsted-medium", "schibsted-bold", "inter-bold"};

	private static synchronized Font family(int face) {
		if (FACES[face] == null) FACES[face] = load(FILES[face]);
		return FACES[face];
	}

	/** Has the few signs the other one lacks, a heart and a tick. */
	private static Font spare() {
		return family(2);
	}

	private static Font load(String weight) {
		try (var in = Type.class.getResourceAsStream("/assets/halcyon/font/" + weight + ".ttf")) {
			return Font.createFont(Font.TRUETYPE_FONT, in);
		} catch (Exception e) {
			dev.halcyon.Halcyon.LOG.warn("Font {} did not load, using the system font", weight, e);
			return new Font(Font.SANS_SERIF, !weight.endsWith("medium") ? Font.BOLD : Font.PLAIN, 1);
		}
	}

	private static int warmed;

	/** Letters are drawn in the background before anything needs them, so opening the menu does not stutter. */
	public static void warm() {
		boolean plain = dev.halcyon.hud.Simple.on();
		int now = Math.round(Draw.unitPixels() * 4) * (plain ? -1 : 1);
		if (now == warmed) return;
		warmed = now;
		for (Type t : values()) t.make(Math.max(6, Math.round(t.size * Draw.unitPixels())), plain);
	}

	private CompletableFuture<Atlas> make(int px, boolean plain) {
		return atlases.computeIfAbsent(plain ? -px : px, k -> CompletableFuture.supplyAsync(() -> new Atlas(family(plain ? 2 : face).deriveFont((float) px), spare().deriveFont((float) px))));
	}

	private Atlas last;
	private int lastPx;

	private Atlas atlas() {
		int px = Math.max(6, Math.round(size * Draw.unitPixels()));
		boolean plain = dev.halcyon.hud.Simple.on();
		int key = plain ? -px : px;
		if (key == lastPx) return last;
		fits.clear();
		lastPx = key;
		return last = make(px, plain).join();
	}

	public float width(String s) {
		Atlas atlas = atlas();
		float w = 0;
		for (int i = 0; i < s.length(); i++) w += atlas.glyph(s.charAt(i)).advance;
		return w / Draw.unitPixels();
	}

	private record Cut(String text, int max) {
	}

	private final Map<Cut, String> fits = new HashMap<>();

	/** Cuts text to fit, ending in an ellipsis. Remembered, since the same rows ask every frame. */
	public String fit(String s, float max) {
		atlas();
		if (fits.size() > 600) fits.clear();
		return fits.computeIfAbsent(new Cut(s, (int) (max * 4)), k -> cut(s, k.max / 4F));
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
	float draw(Draw draw, String s, float x, float y, Draw.Paint paint) {
		Atlas atlas = atlas();
		Sheet.Spot at = atlas.spot();
		float px = draw.pixels(), total = width(s);
		float pen = x * px, top = Math.round(y * px) + atlas.capHeight - atlas.ascent - Atlas.PAD;
		Draw.Mesh m = draw.mesh();
		for (int i = 0; i < s.length(); i++) {
			Glyph g = atlas.glyph(s.charAt(i));
			if (g.w > 0) {
				float gx = Math.round(pen) - Atlas.PAD;
				float x0 = gx / px, y0 = top / px, x1 = (gx + g.w) / px, y1 = (top + atlas.cell) / px;
				float u0 = at.u() + g.x * at.one(), v0 = at.v() + g.y * at.one();
				float u1 = u0 + g.w * at.one(), v1 = v0 + atlas.cell * at.one();
				int ca = paint.at((x0 - x) / total, 0), cb = paint.at((x1 - x) / total, 0);
				m.vertex(x0, y0, u0, v0, ca);
				m.vertex(x0, y1, u0, v1, ca);
				m.vertex(x1, y1, u1, v1, cb);
				m.vertex(x1, y0, u1, v0, cb);
			}
			pen += g.advance;
		}
		draw.submit(m, RenderPipelines.GUI_TEXTURED, at.setup());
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
		private int tall;
		private byte[] alpha;
		private Sheet.Spot spot;

		/** Its place on the shared picture; the render thread asks for it. */
		private Sheet.Spot spot() {
			if (spot == null) {
				spot = Sheet.put(alpha, size, tall);
				alpha = null;
			}
			return spot;
		}

		private Atlas(Font font, Font spare) {
			FontRenderContext frc = new FontRenderContext(null, RenderingHints.VALUE_TEXT_ANTIALIAS_ON, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
			var metrics = font.getLineMetrics("Hg", frc);
			ascent = (int) Math.ceil(metrics.getAscent());
			cell = ascent + (int) Math.ceil(metrics.getDescent()) + PAD * 2;
			capHeight = Math.round(font.createGlyphVector(frc, "H").getVisualBounds().getHeight());

			StringBuilder chars = new StringBuilder();
			for (char c = 32; c < 127; c++) chars.append(c);
			chars.append(EXTRA);
			int side = 128;
			while (!layout(font, spare, frc, chars, side)) side *= 2;
			size = side;
			glyphs.forEach((c, g) -> {
				if (c < quick.length) quick[c] = g;
			});

			BufferedImage image = new BufferedImage(size * 4, tall * 4, BufferedImage.TYPE_INT_ARGB);
			Graphics2D g = image.createGraphics();
			// Drawn four times as large, then averaged down: smoother curves than the rasteriser gives at this size.
			g.scale(4, 4);
			g.setFont(font);
			g.setColor(Color.WHITE);
			g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
			g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
			glyphs.forEach((c, at) -> {
				g.setFont(font.canDisplay(c) ? font : spare);
				if (at.w > 0) g.drawString(String.valueOf(c), at.x + PAD, at.y + PAD + ascent);
			});
			g.dispose();

			alpha = Svg.shrink(image, size, tall);
		}

		private boolean layout(Font main, Font spare, FontRenderContext frc, CharSequence chars, int side) {
			glyphs.clear();
			int x = 0, y = 0;
			for (int i = 0; i < chars.length(); i++) {
				char c = chars.charAt(i);
				Font font = main.canDisplay(c) ? main : spare;
				if (!font.canDisplay(c)) continue;
				float advance = (float) font.getStringBounds(String.valueOf(c), frc).getWidth();
				int w = c == ' ' ? 0 : (int) Math.ceil(advance) + PAD * 2;
				if (x + w > side) {
					x = 0;
					y += cell;
				}
				if (y + cell > side) return false;
				glyphs.put(c, new Glyph(x, y, w, advance));
				x += w;
			}
			tall = y + cell;
			return true;
		}

		private Glyph glyph(char c) {
			Glyph g = c < quick.length ? quick[c] : glyphs.get(c);
			return g != null ? g : glyphs.get('?');
		}
	}
}
