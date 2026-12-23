package dev.halcyon.render;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.DepthStencilState;
import com.mojang.blaze3d.platform.CompareOp;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

/**
 * Anti-aliased 2D shapes built from plain coloured quads. Coordinates are "design units",
 * sized from the window height rather than the GUI scale option, so the look never changes.
 */
public final class Draw {
	/** Colour for a point of the shape, given 0..1 across and 0..1 down. */
	public interface Paint {
		int at(float u, float v);
	}

	private final GuiGraphicsExtractor graphics;
	/** Design units to GUI units. */
	public final float scale;
	/** Real pixels per design unit. */
	private final float pixels;
	/** Half a pixel in design units: the width of every soft edge. */
	private final float soft;
	private float fade = 1;
	private final List<ScreenRectangle> clips = new ArrayList<>();

	private Draw(GuiGraphicsExtractor graphics, float pixels, float guiScale) {
		this.graphics = graphics;
		this.pixels = pixels;
		this.scale = pixels / guiScale;
		this.soft = 0.5F / pixels;
	}

	public static Draw on(GuiGraphicsExtractor graphics) {
		return new Draw(graphics, unitPixels(), Minecraft.getInstance().getWindow().getGuiScale());
	}

	/** Quarter steps keep hairlines even; 1080p gives two pixels per unit. */
	public static float unitPixels() {
		int height = Minecraft.getInstance().getWindow().getHeight();
		return Math.max(1, Math.round(height / 540F * 4) / 4F) * factor;
	}

	private static float factor = 1;

	/** A menu that is drawn larger or smaller sets this around its frame, so letters stay as sharp as ever. */
	public static void size(float by) {
		factor = by;
	}

	private float zoom = 1, zoomX, zoomY, blur;

	/** Grows or shrinks everything drawn after this around a point; 1 puts it back. */
	public void zoom(float x, float y, float by) {
		zoom = by;
		zoomX = x * (1 - by);
		zoomY = y * (1 - by);
	}

	/** Letters and icons drawn after this are out of focus by so many pixels, up to 2. */
	public void blur(float pixels) {
		blur = Math.max(0, Math.min(2, pixels));
	}

	/** The screen in design units. */
	public record Size(float w, float h) {
	}

	public static Size size() {
		var window = Minecraft.getInstance().getWindow();
		return new Size(window.getWidth() / unitPixels(), window.getHeight() / unitPixels());
	}

	public float width() {
		return graphics.guiWidth() / scale;
	}

	public float height() {
		return graphics.guiHeight() / scale;
	}

	/** For what only the game can draw. Everything of ours up to here goes out first, so the order stays. */
	public GuiGraphicsExtractor graphics() {
		flush();
		return graphics;
	}

	public void fade(float alpha) {
		this.fade = Math.max(0, Math.min(1, alpha));
	}

	public float fade() {
		return fade;
	}

	public void clip(float x, float y, float w, float h) {
		float ax = (x * zoom + zoomX) * scale, ay = (y * zoom + zoomY) * scale;
		int x0 = (int) Math.floor(ax), y0 = (int) Math.floor(ay), x1 = (int) Math.ceil(ax + w * zoom * scale), y1 = (int) Math.ceil(ay + h * zoom * scale);
		ScreenRectangle rect = new ScreenRectangle(x0, y0, x1 - x0, y1 - y0).transformAxisAligned(graphics.pose());
		if (!clips.isEmpty()) {
			ScreenRectangle both = rect.intersection(clips.getLast());
			rect = both == null ? ScreenRectangle.empty() : both;
		}
		clips.add(rect);
	}

	public void unclip() {
		clips.removeLast();
	}

	/** Position, colour, place inside the box, half its size, then corner radius and border width or shadow size. */
	private static final VertexFormat BOX = VertexFormat.builder().add("Position", VertexFormatElement.POSITION).add("Color", VertexFormatElement.COLOR)
		.add("UV0", VertexFormatElement.UV0).add("UV1", VertexFormatElement.UV1).add("UV2", VertexFormatElement.UV2).build();
	private static final RenderPipeline SHAPE = shapePipeline(false), GLASS = shapePipeline(true);

	private static RenderPipeline shapePipeline(boolean glass) {
		RenderPipeline.Builder b = RenderPipeline.builder(RenderPipelines.MATRICES_PROJECTION_SNIPPET, RenderPipelines.GLOBALS_SNIPPET)
			.withLocation(Identifier.fromNamespaceAndPath("halcyon", glass ? "pipeline/glass" : "pipeline/shape"))
			.withVertexShader(Identifier.fromNamespaceAndPath("halcyon", "core/shape"))
			.withFragmentShader(Identifier.fromNamespaceAndPath("halcyon", "core/shape"))
			.withSampler("Sampler0")
			.withVertexFormat(BOX, VertexFormat.Mode.QUADS)
			.withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
			.withDepthStencilState(Pipe.ALWAYS)
			.withSampler("Sampler0");
		if (glass) b.withShaderDefine("GLASS").withSampler("Sampler1");
		return RenderPipelines.register(b.build());
	}

	private static final float SILK = 1000, PANEL = 1100, FLOW = 1200;
	/** Modes past the shapes: a piece of the sheet, and plain triangles whose colours carry the soft edges. */
	private static final int INK = 1400 * 16 << 16, FLAT = 1500 * 16 << 16;
	private float lightX = Float.NaN, lightY;

	/** The pointer shines on every panel drawn after this, in the colour of the panel. */
	public void light(float x, float y) {
		lightX = x;
		lightY = y;
	}

	/** Where the light is, seen from the middle of a box, as one number the shader takes apart; 0 is nowhere near. */
	private float lit(float cx, float cy) {
		if (Float.isNaN(lightX)) return 0;
		int x = Math.round(lightX - cx) + 2048, y = Math.round(lightY - cy) + 2048;
		return x <= 0 || y <= 0 || x > 4095 || y > 4095 ? 0 : y * 4096F + x;
	}

	/** One quad; the shader finds the edge. Mode is 0 for a filled box, a border width, or minus a shadow size. */
	private void box(float x, float y, float w, float h, float r, float mode, int c00, int c01, int c11, int c10) {
		float pad = 2 * soft + Math.max(0, -mode), hw = w / 2, hh = h / 2, x0 = x - pad, y0 = y - pad, x1 = x + w + pad, y1 = y + h + pad;
		boolean glass = mode >= 500 && mode <= 750;
		if (!open(x0, y0, x1, y1, null, glass, 4)) return;
		float lit = mode == PANEL || mode == SILK || glass ? lit(x + hw, y + hh) : 0;
		int half = pack(Math.round(hw * 16), Math.round(hh * 16)), kind = pack(Math.round(Math.min(r, Math.min(hw, hh)) * 16), Math.round(mode * 16));
		float u = hw + pad, v = hh + pad;
		vertex(x0, y0, lit, c00, -u, -v, half, kind);
		vertex(x0, y1, lit, c01, -u, v, half, kind);
		vertex(x1, y1, lit, c11, u, v, half, kind);
		vertex(x1, y0, lit, c10, u, -v, half, kind);
	}

	private void box(float x, float y, float w, float h, float r, float mode, Paint paint) {
		box(x, y, w, h, r, mode, paint.at(0, 0), paint.at(0, 1), paint.at(1, 1), paint.at(1, 0));
	}

	private void box(float x, float y, float w, float h, float r, float mode, int color) {
		box(x, y, w, h, r, mode, color, color, color, color);
	}

	private static int pack(int a, int b) {
		return a & 0xFFFF | b << 16;
	}

	/** A place on the outline for a height. */
	public interface Side {
		float at(float y);
	}

	/**
	 * One shape between two free outlines. Each pixel row is measured four times, so curves and flat
	 * steps alike come out smooth, and the whole thing is a single piece without seams.
	 */
	public void silhouette(float top, float bottom, Side left, Side right, int color) {
		silhouette(top, bottom, left, right, color, -1);
	}

	/** With a darkness of 0 or more the shape is frosted glass. */
	public void silhouette(float top, float bottom, Side left, Side right, int color, float dark) {
		boolean glass = dark >= 0 && Post.frosted() != null;
		float unit = 1 / pixels;
		int rows = Math.round((bottom - top) * pixels), kind = glass ? pack(0, Math.round((500 + dark * 100) * 16)) : 0;
		// Rows alike become one piece; only the curves need theirs one by one.
		float a0 = 0, a1 = 0, b0 = 0, b1 = 0, from = 0;
		boolean any = false;
		for (int i = 0; i <= rows; i++) {
			float y0 = top + i * unit, l0 = Float.MAX_VALUE, l1 = -Float.MAX_VALUE, r0 = Float.MAX_VALUE, r1 = -Float.MAX_VALUE;
			boolean solid = false;
			if (i < rows) {
				for (int k = 0; k < 4; k++) {
					float y = y0 + unit * (k + 0.5F) / 4, l = left.at(y), r = right.at(y);
					l0 = Math.min(l0, l);
					l1 = Math.max(l1, l);
					r0 = Math.min(r0, r);
					r1 = Math.max(r1, r);
				}
				l0 -= soft;
				l1 += soft;
				r0 -= soft;
				r1 += soft;
				solid = l1 < r0;
			}
			if (any && solid && l0 == a0 && l1 == a1 && r0 == b0 && r1 == b1) continue;
			if (any && open(a0, from, b1, y0, null, glass, 12)) {
				strip(a0, a1, from, y0, color & 0xFFFFFF, color, kind);
				strip(a1, b0, from, y0, color, color, kind);
				strip(b0, b1, from, y0, color, color & 0xFFFFFF, kind);
			}
			any = solid;
			a0 = l0;
			a1 = l1;
			b0 = r0;
			b1 = r1;
			from = y0;
		}
	}

	private void strip(float x0, float x1, float y0, float y1, int a, int b, int kind) {
		int half = pack(32000, 32000);
		vertex(x0, y0, 0, a, x0, y0, half, kind);
		vertex(x0, y1, 0, a, x0, y1, half, kind);
		vertex(x1, y1, 0, b, x1, y1, half, kind);
		vertex(x1, y0, 0, b, x1, y0, half, kind);
	}

	/** Builds the pipelines early, while the game loads its shaders. */
	public static void init() {
	}

	// ---- shapes ----

	public void rect(float x, float y, float w, float h, float r, int color) {
		if (w > 0 && h > 0) box(x, y, w, h, r, 0, color);
	}

	public void rect(float x, float y, float w, float h, float r, Paint paint) {
		if (w > 0 && h > 0) box(x, y, w, h, r, 0, paint);
	}

	public void border(float x, float y, float w, float h, float r, float width, int color) {
		box(x, y, w, h, r, width, color);
	}

	/** Black satin in the given colours, folding slowly; the background of every screen. */
	public void silk(float x, float y, float w, float h, Paint paint) {
		box(x, y, w, h, 0, SILK, paint);
	}

	/** A matte black panel with its hairline and its shadow in a single quad; the paint is the light that falls on it. */
	public void panel(float x, float y, float w, float h, float r, Paint paint) {
		if (w > 0 && h > 0) box(x, y, w, h, r, PANEL, paint);
	}

	/** A fill with a slow band of light running through it. */
	public void flow(float x, float y, float w, float h, float r, Paint paint) {
		if (w > 0 && h > 0) box(x, y, w, h, r, FLOW, paint);
	}

	/** A pane of frosted glass, or false when there is no blurred picture of the world to show through it. */
	public boolean glass(float x, float y, float w, float h, float r, float dark, Paint paint) {
		if (Post.frosted() == null) return false;
		box(x, y, w, h, r, 500 + dark * 100, paint);
		return true;
	}

	/** Smoked glass without any rim: the blurred world, darkened. A plain dark panel when there is no blurred picture. */
	public void smoke(float x, float y, float w, float h, float r, float dark) {
		if (w <= 0 || h <= 0) return;
		if (Post.frosted() == null) box(x, y, w, h, r, 0, dark > 0.8F ? 0xFF100F12 : 0xFF161418);
		else box(x, y, w, h, r, 650 + dark * 100, -1);
	}

	/** Stroke that sits just inside the shape. */
	public void border(float x, float y, float w, float h, float r, float width, Paint paint) {
		box(x, y, w, h, r, width, paint);
	}

	/** Soft shadow or glow around a rounded box. */
	public void glow(float x, float y, float w, float h, float r, float size, int color) {
		box(x, y, w, h, r, -size, color);
	}

	public void circle(float cx, float cy, float r, int color) {
		rect(cx - r, cy - r, r * 2, r * 2, r, color);
	}

	/** Part of a ring; angles in turns, 0 at the top, clockwise. */
	public void arc(float cx, float cy, float r, float width, float from, float to, Paint paint) {
		int n = Math.max(2, (int) Math.ceil(Math.abs(to - from) * 48));
		if (!open(cx - r - soft, cy - r - soft, cx + r + soft, cy + r + soft, null, false, n * 12)) return;
		float[] radii = {r + soft, r - soft, r - width + soft, r - width - soft};
		float[] alpha = {0, 1, 1, 0};
		for (int i = 0; i < n; i++) {
			float ta = (float) i / n, tb = (float) (i + 1) / n;
			double aa = (from + (to - from) * ta) * Math.PI * 2, ab = (from + (to - from) * tb) * Math.PI * 2;
			float sa = (float) Math.sin(aa), ka = (float) -Math.cos(aa), sb = (float) Math.sin(ab), kb = (float) -Math.cos(ab);
			int ca = paint.at(ta, 0), cb = paint.at(tb, 0);
			for (int k = 0; k < 3; k++) {
				float o = radii[k], in = radii[k + 1];
				quad(cx + sb * o, cy + kb * o, dim(cb, alpha[k]), cx + sa * o, cy + ka * o, dim(ca, alpha[k]),
					cx + sa * in, cy + ka * in, dim(ca, alpha[k + 1]), cx + sb * in, cy + kb * in, dim(cb, alpha[k + 1]));
			}
		}
	}

	/** Connected strokes with soft edges; used for icons and check marks. */
	public void path(float width, int color, float... points) {
		float half = width / 2, minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
		for (int i = 0; i + 1 < points.length; i += 2) {
			minX = Math.min(minX, points[i]);
			maxX = Math.max(maxX, points[i]);
			minY = Math.min(minY, points[i + 1]);
			maxY = Math.max(maxY, points[i + 1]);
		}
		float grow = width + soft;
		if (!open(minX - grow, minY - grow, maxX + grow, maxY + grow, null, false, points.length * 6)) return;
		float[] off = {half + soft, half - soft, -half + soft, -half - soft};
		float[] alpha = {0, 1, 1, 0};
		for (int i = 0; i + 3 < points.length; i += 2) {
			float x0 = points[i], y0 = points[i + 1], x1 = points[i + 2], y1 = points[i + 3];
			float dx = x1 - x0, dy = y1 - y0, len = (float) Math.hypot(dx, dy);
			if (len < 1.0E-4F) continue;
			float nx = -dy / len, ny = dx / len, ex = dx / len * half * 0.6F, ey = dy / len * half * 0.6F;
			x0 -= ex;
			y0 -= ey;
			x1 += ex;
			y1 += ey;
			for (int k = 0; k < 3; k++) {
				quad(x0 + nx * off[k + 1], y0 + ny * off[k + 1], dim(color, alpha[k + 1]), x0 + nx * off[k], y0 + ny * off[k], dim(color, alpha[k]),
					x1 + nx * off[k], y1 + ny * off[k], dim(color, alpha[k]), x1 + nx * off[k + 1], y1 + ny * off[k + 1], dim(color, alpha[k + 1]));
			}
		}
	}

	private static int dim(int color, float k) {
		return color & 0xFFFFFF | Math.round((color >>> 24) * k) << 24;
	}

	// ---- text ----

	public float text(Type type, String s, float x, float y, int color) {
		return type.draw(this, s, x, y, null, color);
	}

	public float text(Type type, String s, float x, float y, Paint paint) {
		return type.draw(this, s, x, y, paint, 0);
	}

	public void textRight(Type type, String s, float right, float y, int color) {
		text(type, s, right - type.width(s), y, color);
	}

	public void textCenter(Type type, String s, float cx, float y, int color) {
		text(type, s, cx - type.width(s) / 2, y, color);
	}

	public float pixels() {
		return pixels;
	}

	// ---- submission ----

	/** Eight numbers a vertex: place, light, colour, place inside, half size, kind. */
	private int[] data;
	private int size;
	/** Lent to whoever is drawing; what goes out is a copy of the right size. */
	private static int[] spare;
	private Sheet sheet;
	private boolean glass;
	private ScreenRectangle cut;
	private float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
	private float m00, m01, m10, m11, m20, m21;

	/**
	 * Gets ready for vertices inside the given box; false when nothing of it would show. Everything lands in one piece
	 * for as long as it can: only another sheet, or an edge that has to be cut off, starts a new one.
	 */
	boolean open(float x0, float y0, float x1, float y1, Sheet from, boolean frosted, int vertices) {
		if (fade <= 0.003F) return false;
		var pose = graphics.pose();
		float by = scale * zoom;
		m00 = pose.m00 * by;
		m01 = pose.m01 * by;
		m10 = pose.m10 * by;
		m11 = pose.m11 * by;
		m20 = pose.m20 + (pose.m00 * zoomX + pose.m10 * zoomY) * scale;
		m21 = pose.m21 + (pose.m01 * zoomX + pose.m11 * zoomY) * scale;
		float ax = m00 * x0 + m20 + Math.min(m10 * y0, m10 * y1), bx = m00 * x1 + m20 + Math.max(m10 * y0, m10 * y1);
		float ay = m11 * y0 + m21 + Math.min(m01 * x0, m01 * x1), end = m11 * y1 + m21 + Math.max(m01 * x0, m01 * x1);
		if (!clips.isEmpty()) {
			ScreenRectangle c = clips.getLast();
			if (bx <= c.left() || ax >= c.right() || end <= c.top() || ay >= c.bottom()) return false;
			if ((ax < c.left() || bx > c.right() || ay < c.top() || end > c.bottom()) && !c.equals(cut)) {
				flush();
				cut = c;
			}
		}
		if (cut != null && (ax < cut.left() || bx > cut.right() || ay < cut.top() || end > cut.bottom()) && (clips.isEmpty() || !cut.equals(clips.getLast()))) flush();
		if (from != null && sheet != null && from != sheet) {
			ScreenRectangle keep = cut;
			flush();
			cut = keep;
		}
		if (from != null) sheet = from;
		glass |= frosted;
		if (data == null) {
			data = spare == null ? new int[4096 * 8] : spare;
			spare = null;
		}
		if ((size + vertices) * 8 > data.length) data = Arrays.copyOf(data, Math.max(data.length * 2, (size + vertices) * 8));
		minX = Math.min(minX, ax);
		minY = Math.min(minY, ay);
		maxX = Math.max(maxX, bx);
		maxY = Math.max(maxY, end);
		return true;
	}

	private void vertex(float x, float y, float lit, int color, float u, float v, int half, int kind) {
		int at = size++ * 8;
		int[] to = data;
		to[at] = Float.floatToRawIntBits(m00 * x + m10 * y + m20);
		to[at + 1] = Float.floatToRawIntBits(m01 * x + m11 * y + m21);
		to[at + 2] = Float.floatToRawIntBits(lit);
		to[at + 3] = fade >= 1 ? color : dim(color, fade);
		to[at + 4] = Float.floatToRawIntBits(u);
		to[at + 5] = Float.floatToRawIntBits(v);
		to[at + 6] = half;
		to[at + 7] = kind;
	}

	/** A piece of the sheet; colours for its left and right edge. */
	void ink(float x0, float y0, float x1, float y1, float u0, float v0, float u1, float v1, int c00, int c01, int c11, int c10) {
		int soft = Math.round(Math.max(blur, zoom == 1 ? 0 : 0.7F) * 16);
		vertex(x0, y0, 0, c00, u0, v0, soft, INK);
		vertex(x0, y1, 0, c01, u0, v1, soft, INK);
		vertex(x1, y1, 0, c11, u1, v1, soft, INK);
		vertex(x1, y0, 0, c10, u1, v0, soft, INK);
	}

	private void quad(float ax, float ay, int ca, float bx, float by, int cb, float cx, float cy, int cc, float dx, float dy, int cd) {
		vertex(ax, ay, 0, ca, 0, 0, 0, FLAT);
		vertex(bx, by, 0, cb, 0, 0, 0, FLAT);
		vertex(cx, cy, 0, cc, 0, 0, 0, FLAT);
		vertex(dx, dy, 0, cd, 0, 0, 0, FLAT);
	}

	/** Hands over what has been collected. Has to be called once after the last shape of a frame. */
	public void flush() {
		if (size > 0) {
			int x0 = (int) Math.floor(minX), y0 = (int) Math.floor(minY);
			ScreenRectangle bounds = new ScreenRectangle(x0, y0, Math.max(1, (int) Math.ceil(maxX) - x0), Math.max(1, (int) Math.ceil(maxY) - y0));
			if (cut != null) bounds = bounds.intersection(cut);
			if (bounds != null) {
				Sheet on = sheet == null ? Sheet.current() : sheet;
				TextureSetup behind = glass ? Post.frosted() : null;
				graphics.guiRenderState.addGuiElement(new Element(Arrays.copyOf(data, size * 8), behind == null ? SHAPE : GLASS, behind == null ? on.setup : on.with(behind), cut, bounds));
			}
			size = 0;
		}
		if (data != null) spare = data;
		data = null;
		sheet = null;
		glass = false;
		cut = null;
		minX = minY = Float.MAX_VALUE;
		maxX = maxY = -Float.MAX_VALUE;
	}

	private record Element(int[] data, RenderPipeline pipeline, TextureSetup textureSetup, ScreenRectangle scissorArea, ScreenRectangle bounds)
		implements GuiElementRenderState {
		@Override
		public void buildVertices(VertexConsumer out) {
			for (int i = 0; i < data.length; i += 8) {
				int half = data[i + 6], kind = data[i + 7];
				out.addVertex(Float.intBitsToFloat(data[i]), Float.intBitsToFloat(data[i + 1]), Float.intBitsToFloat(data[i + 2]))
					.setUv(Float.intBitsToFloat(data[i + 4]), Float.intBitsToFloat(data[i + 5])).setUv1((short) half, half >> 16).setUv2((short) kind, kind >> 16)
					.setColor(data[i + 3]);
			}
		}
	}
}
