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
import org.joml.Matrix3x2f;
import org.joml.Vector2f;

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
		return Math.max(1, Math.round(height / 540F * 4) / 4F);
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

	public GuiGraphicsExtractor graphics() {
		return graphics;
	}

	public void fade(float alpha) {
		this.fade = Math.max(0, Math.min(1, alpha));
	}

	public float fade() {
		return fade;
	}

	public void clip(float x, float y, float w, float h) {
		int x0 = (int) Math.floor(x * scale), y0 = (int) Math.floor(y * scale);
		int x1 = (int) Math.ceil((x + w) * scale), y1 = (int) Math.ceil((y + h) * scale);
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
			.withVertexFormat(BOX, VertexFormat.Mode.QUADS)
			.withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
			.withDepthStencilState(Pipe.ALWAYS);
		if (glass) b.withShaderDefine("GLASS").withSampler("Sampler0");
		return RenderPipelines.register(b.build());
	}

	private static final float SILK = 1000, PANEL = 1100, FLOW = 1200;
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
	private Mesh box(float x, float y, float w, float h, float r, float mode, Paint paint) {
		float pad = mode == PANEL ? 15 : 2 * soft + Math.max(0, -mode), hw = w / 2, hh = h / 2;
		Mesh m = new Mesh(4);
		if (mode == PANEL || mode == SILK || mode >= 500 && mode <= 600) m.lit = lit(x + hw, y + hh);
		m.box = new int[] {Math.round(hw * 16), Math.round(hh * 16), Math.round(Math.min(r, Math.min(hw, hh)) * 16), Math.round(mode * 16)};
		m.vertex(x - pad, y - pad, -hw - pad, -hh - pad, paint.at(0, 0));
		m.vertex(x - pad, y + h + pad, -hw - pad, hh + pad, paint.at(0, 1));
		m.vertex(x + w + pad, y + h + pad, hw + pad, hh + pad, paint.at(1, 1));
		m.vertex(x + w + pad, y - pad, hw + pad, -hh - pad, paint.at(1, 0));
		return m;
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
		TextureSetup behind = dark >= 0 ? Post.frosted() : null;
		float unit = 1 / pixels;
		int rows = Math.round((bottom - top) * pixels);
		if (rows < 1) return;
		int solid = color;
		Mesh m = new Mesh(rows * 12);
		m.box = new int[] {32000, 32000, 0, behind == null ? 0 : Math.round((500 + dark * 100) * 16)};
		for (int i = 0; i < rows; i++) {
			float y0 = top + i * unit, y1 = y0 + unit, l0 = Float.MAX_VALUE, l1 = -Float.MAX_VALUE, r0 = Float.MAX_VALUE, r1 = -Float.MAX_VALUE;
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
			if (l1 >= r0) continue;
			strip(m, l0, l1, y0, y1, solid & 0xFFFFFF, solid);
			strip(m, l1, r0, y0, y1, solid, solid);
			strip(m, r0, r1, y0, y1, solid, solid & 0xFFFFFF);
		}
		submit(m, behind == null ? SHAPE : GLASS, behind == null ? TextureSetup.noTexture() : behind);
	}

	private static void strip(Mesh m, float x0, float x1, float y0, float y1, int a, int b) {
		m.vertex(x0, y0, x0, y0, a);
		m.vertex(x0, y1, x0, y1, a);
		m.vertex(x1, y1, x1, y1, b);
		m.vertex(x1, y0, x1, y0, b);
	}

	/** Builds the pipelines early, while the game loads its shaders. */
	public static void init() {
	}

	// ---- shapes ----

	public void rect(float x, float y, float w, float h, float r, int color) {
		rect(x, y, w, h, r, (u, v) -> color);
	}

	public void rect(float x, float y, float w, float h, float r, Paint paint) {
		if (w > 0 && h > 0) submit(box(x, y, w, h, r, 0, paint), SHAPE, TextureSetup.noTexture());
	}

	public void border(float x, float y, float w, float h, float r, float width, int color) {
		border(x, y, w, h, r, width, (u, v) -> color);
	}

	/** Black satin in the given colours, folding slowly; the background of every screen. */
	public void silk(float x, float y, float w, float h, Paint paint) {
		submit(box(x, y, w, h, 0, SILK, paint), SHAPE, TextureSetup.noTexture());
	}

	/** A matte black panel with its hairline and its shadow in a single quad; the paint is the light that falls on it. */
	public void panel(float x, float y, float w, float h, float r, Paint paint) {
		if (w > 0 && h > 0) submit(box(x, y, w, h, r, PANEL, paint), SHAPE, TextureSetup.noTexture());
	}

	/** A fill with a slow band of light running through it. */
	public void flow(float x, float y, float w, float h, float r, Paint paint) {
		if (w > 0 && h > 0) submit(box(x, y, w, h, r, FLOW, paint), SHAPE, TextureSetup.noTexture());
	}

	/** A pane of frosted glass, or false when there is no blurred picture of the world to show through it. */
	public boolean glass(float x, float y, float w, float h, float r, float dark, Paint paint) {
		TextureSetup behind = Post.frosted();
		if (behind == null) return false;
		submit(box(x, y, w, h, r, 500 + dark * 100, paint), GLASS, behind);
		return true;
	}

	/** Stroke that sits just inside the shape. */
	public void border(float x, float y, float w, float h, float r, float width, Paint paint) {
		submit(box(x, y, w, h, r, width, paint), SHAPE, TextureSetup.noTexture());
	}

	/** Soft shadow or glow around a rounded box. */
	public void glow(float x, float y, float w, float h, float r, float size, int color) {
		submit(box(x, y, w, h, r, -size, (u, v) -> color), SHAPE, TextureSetup.noTexture());
	}

	public void circle(float cx, float cy, float r, int color) {
		rect(cx - r, cy - r, r * 2, r * 2, r, color);
	}

	/** Part of a ring; angles in turns, 0 at the top, clockwise. */
	public void arc(float cx, float cy, float r, float width, float from, float to, Paint paint) {
		int n = Math.max(2, (int) Math.ceil(Math.abs(to - from) * 48));
		Mesh m = new Mesh(n * 12);
		float[] radii = {r + soft, r - soft, r - width + soft, r - width - soft};
		float[] alpha = {0, 1, 1, 0};
		for (int i = 0; i < n; i++) {
			float ta = (float) i / n, tb = (float) (i + 1) / n;
			double aa = (from + (to - from) * ta) * Math.PI * 2, ab = (from + (to - from) * tb) * Math.PI * 2;
			float sa = (float) Math.sin(aa), ka = (float) -Math.cos(aa), sb = (float) Math.sin(ab), kb = (float) -Math.cos(ab);
			int ca = paint.at(ta, 0), cb = paint.at(tb, 0);
			for (int k = 0; k < 3; k++) {
				float o = radii[k], in = radii[k + 1];
				m.quad(cx + sb * o, cy + kb * o, dim(cb, alpha[k]), cx + sa * o, cy + ka * o, dim(ca, alpha[k]),
					cx + sa * in, cy + ka * in, dim(ca, alpha[k + 1]), cx + sb * in, cy + kb * in, dim(cb, alpha[k + 1]));
			}
		}
		submit(m);
	}

	/** Connected strokes with soft edges; used for icons and check marks. */
	public void path(float width, int color, float... points) {
		Mesh m = new Mesh(points.length * 6);
		float half = width / 2;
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
				m.quad(x0 + nx * off[k + 1], y0 + ny * off[k + 1], dim(color, alpha[k + 1]), x0 + nx * off[k], y0 + ny * off[k], dim(color, alpha[k]),
					x1 + nx * off[k], y1 + ny * off[k], dim(color, alpha[k]), x1 + nx * off[k + 1], y1 + ny * off[k + 1], dim(color, alpha[k + 1]));
			}
		}
		submit(m);
	}

	private static int dim(int color, float k) {
		return color & 0xFFFFFF | Math.round((color >>> 24) * k) << 24;
	}

	// ---- text ----

	public float text(Type type, String s, float x, float y, int color) {
		return type.draw(this, s, x, y, (u, v) -> color);
	}

	public float text(Type type, String s, float x, float y, Paint paint) {
		return type.draw(this, s, x, y, paint);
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

	private void submit(Mesh mesh) {
		submit(mesh, RenderPipelines.GUI, TextureSetup.noTexture());
	}

	void submit(Mesh mesh, RenderPipeline pipeline, TextureSetup texture) {
		if (mesh.size == 0 || fade <= 0.003F) return;
		Matrix3x2f pose = new Matrix3x2f(graphics.pose()).scale(scale);
		int x0 = (int) Math.floor(mesh.minX * scale), y0 = (int) Math.floor(mesh.minY * scale);
		int x1 = (int) Math.ceil(mesh.maxX * scale), y1 = (int) Math.ceil(mesh.maxY * scale);
		ScreenRectangle bounds = new ScreenRectangle(x0, y0, Math.max(1, x1 - x0), Math.max(1, y1 - y0)).transformMaxBounds(graphics.pose());
		ScreenRectangle clip = clips.isEmpty() ? null : clips.getLast();
		if (clip != null) {
			bounds = bounds.intersection(clip);
			if (bounds == null) return;
		}
		mesh.multiplyAlpha(fade);
		graphics.guiRenderState.addGuiElement(new Element(mesh, pose, pipeline, texture, clip, bounds));
	}

	static final class Mesh {
		private float[] pos;
		private float[] uv;
		private int[] box;
		private int[] color;
		private int size;
		/** Goes out as the depth, which flat shapes have no use for. */
		private float lit;
		private float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;

		Mesh(int vertices) {
			pos = new float[Math.max(4, vertices) * 2];
			color = new int[Math.max(4, vertices)];
		}

		void vertex(float x, float y, int c) {
			if (size == color.length) {
				pos = Arrays.copyOf(pos, pos.length * 2);
				color = Arrays.copyOf(color, color.length * 2);
				if (uv != null) uv = Arrays.copyOf(uv, uv.length * 2);
			}
			pos[size * 2] = x;
			pos[size * 2 + 1] = y;
			color[size++] = c;
			minX = Math.min(minX, x);
			minY = Math.min(minY, y);
			maxX = Math.max(maxX, x);
			maxY = Math.max(maxY, y);
		}

		void vertex(float x, float y, float u, float v, int c) {
			if (uv == null) uv = new float[pos.length];
			vertex(x, y, c);
			uv[size * 2 - 2] = u;
			uv[size * 2 - 1] = v;
		}

		void quad(float ax, float ay, int ca, float bx, float by, int cb, float cx, float cy, int cc, float dx, float dy, int cd) {
			vertex(ax, ay, ca);
			vertex(bx, by, cb);
			vertex(cx, cy, cc);
			vertex(dx, dy, cd);
		}

		void multiplyAlpha(float k) {
			if (k >= 1) return;
			for (int i = 0; i < size; i++) color[i] = dim(color[i], k);
		}
	}

	private record Element(Mesh mesh, Matrix3x2f pose, RenderPipeline pipeline, TextureSetup textureSetup, ScreenRectangle scissorArea, ScreenRectangle bounds)
		implements GuiElementRenderState {
		@Override
		public void buildVertices(VertexConsumer out) {
			for (int i = 0; i < mesh.size; i++) {
				VertexConsumer v;
				if (mesh.lit > 0) {
					Vector2f at = pose.transformPosition(mesh.pos[i * 2], mesh.pos[i * 2 + 1], new Vector2f());
					v = out.addVertex(at.x, at.y, mesh.lit);
				} else v = out.addVertexWith2DPose(pose, mesh.pos[i * 2], mesh.pos[i * 2 + 1]);
				if (mesh.uv != null) v.setUv(mesh.uv[i * 2], mesh.uv[i * 2 + 1]);
				if (mesh.box != null) v.setUv1(mesh.box[0], mesh.box[1]).setUv2(mesh.box[2], mesh.box[3]);
				v.setColor(mesh.color[i]);
			}
		}
	}
}
