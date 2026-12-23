package dev.halcyon.render;

import dev.halcyon.hud.Simple;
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

	private float snap(float v) {
		return Math.round(v * pixels) / pixels;
	}

	private boolean round;

	/** A circle that stays one in Simple Mode, for pictures such as flags. */
	public void disc(float cx, float cy, float r, int color) {
		round = true;
		circle(cx, cy, r, color);
		round = false;
	}

	/** One quad; the shader finds the edge. Mode is 0 for a filled box, a border width, or minus a shadow size. */
	private Mesh box(float x, float y, float w, float h, float r, float mode, Paint paint) {
		if (Simple.on() && !round) {
			// Whole pixels and square corners, so every edge is sharp.
			float x1 = snap(x + w), y1 = snap(y + h);
			x = snap(x);
			y = snap(y);
			w = Math.max(1 / pixels, x1 - x);
			h = Math.max(1 / pixels, y1 - y);
			r = 0;
			if (mode == PANEL) paint = (u, v) -> 0xFF000000;
			if (mode == PANEL || mode == FLOW) mode = 0;
		}
		float pad = mode == PANEL ? 15 : 2 * soft + Math.max(0, -mode), hw = w / 2, hh = h / 2;
		Mesh m = mesh();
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
		Mesh m = mesh();
		m.box = new int[] {32000, 32000, 0, behind == null ? 0 : Math.round((500 + dark * 100) * 16)};
		// Rows with the same outline become one piece.
		float from = top, p0 = 0, p1 = 0, p2 = 0, p3 = 0;
		boolean any = false;
		for (int i = 0; i <= rows; i++) {
			float y0 = top + i * unit, l0 = Float.MAX_VALUE, l1 = -Float.MAX_VALUE, r0 = Float.MAX_VALUE, r1 = -Float.MAX_VALUE;
			for (int k = 0; i < rows && k < 4; k++) {
				float y = y0 + unit * (k + 0.5F) / 4, l = left.at(y), r = right.at(y);
				l0 = Math.min(l0, l);
				l1 = Math.max(l1, l);
				r0 = Math.min(r0, r);
				r1 = Math.max(r1, r);
			}
			if (any && l0 == p0 && l1 == p1 && r0 == p2 && r1 == p3) continue;
			if (any && p1 + soft < p2 - soft) {
				strip(m, p0 - soft, p1 + soft, from, y0, solid & 0xFFFFFF, solid);
				strip(m, p1 + soft, p2 - soft, from, y0, solid, solid);
				strip(m, p2 - soft, p3 + soft, from, y0, solid, solid & 0xFFFFFF);
			}
			any = true;
			from = y0;
			p0 = l0;
			p1 = l1;
			p2 = r0;
			p3 = r1;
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
		TextureSetup behind = Simple.on() ? null : Post.frosted();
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
		if (!Simple.on()) submit(box(x, y, w, h, r, -size, (u, v) -> color), SHAPE, TextureSetup.noTexture());
	}

	public void circle(float cx, float cy, float r, int color) {
		rect(cx - r, cy - r, r * 2, r * 2, r, color);
	}

	/** Part of a ring; angles in turns, 0 at the top, clockwise. */
	public void arc(float cx, float cy, float r, float width, float from, float to, Paint paint) {
		int n = Math.max(2, (int) Math.ceil(Math.abs(to - from) * 48));
		Mesh m = mesh();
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
		Mesh m = mesh();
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

	private final Mesh scratch = new Mesh(256);

	/** An empty mesh; it only lives until it is submitted. */
	Mesh mesh() {
		scratch.clear();
		return scratch;
	}

	/** What is waiting, in the order it will be drawn: shapes, then lines, then letters and icons. */
	private final List<Batch> waiting = new ArrayList<>();

	private static int rank(RenderPipeline p) {
		return p == SHAPE || p == GLASS ? 0 : p == RenderPipelines.GUI ? 1 : 2;
	}

	/**
	 * Everything that can share a draw call is collected in one piece. A shape that has to lie on top of something
	 * drawn later in that order starts a new round, so the picture is the same as drawing one by one.
	 */
	void submit(Mesh mesh, RenderPipeline pipeline, TextureSetup texture) {
		if (mesh.size == 0 || fade <= 0.003F) return;
		var pose = graphics.pose();
		float a = pose.m00() * scale, b = pose.m01() * scale, c = pose.m10() * scale, d = pose.m11() * scale, e = pose.m20(), f = pose.m21();
		float x0 = Float.MAX_VALUE, y0 = Float.MAX_VALUE, x1 = -Float.MAX_VALUE, y1 = -Float.MAX_VALUE;
		for (int i = 0; i < mesh.size; i++) {
			float x = mesh.pos[i * 2], y = mesh.pos[i * 2 + 1], px = a * x + c * y + e, py = b * x + d * y + f;
			mesh.pos[i * 2] = px;
			mesh.pos[i * 2 + 1] = py;
			x0 = Math.min(x0, px);
			y0 = Math.min(y0, py);
			x1 = Math.max(x1, px);
			y1 = Math.max(y1, py);
		}
		ScreenRectangle clip = clips.isEmpty() ? null : clips.getLast();
		if (clip != null) {
			x0 = Math.max(x0, clip.left());
			y0 = Math.max(y0, clip.top());
			x1 = Math.min(x1, clip.right());
			y1 = Math.min(y1, clip.bottom());
		}
		if (x1 <= x0 || y1 <= y0) return;
		int rank = rank(pipeline), at = waiting.size();
		Batch into = null;
		for (int i = waiting.size() - 1; i >= 0; i--) {
			Batch w = waiting.get(i);
			if (w.pipeline == pipeline && w.texture.equals(texture) && java.util.Objects.equals(w.clip, clip)) {
				into = w;
				at = i;
				break;
			}
			if (w.rank > rank) at = i;
		}
		for (int i = into == null ? at : at + 1; i < waiting.size(); i++) if (waiting.get(i).touches(x0, y0, x1, y1)) {
			flush();
			into = null;
			at = 0;
			break;
		}
		if (into == null) waiting.add(at, into = new Batch(pipeline, texture, clip, rank));
		into.add(mesh, fade, x0, y0, x1, y1);
	}

	/** Hands over what has been drawn so far; needed at the end of a frame and before the game draws something itself. */
	public void flush() {
		if (waiting.isEmpty()) return;
		Sheet.send();
		for (Batch b : waiting) graphics.guiRenderState.addGuiElement(b);
		waiting.clear();
	}

	private static final class Batch implements GuiElementRenderState {
		/** How big they were last time, so the lists seldom have to grow. */
		private static final int[] USUAL = {256, 64, 1024};
		private static final Matrix3x2f STILL = new Matrix3x2f();
		private final RenderPipeline pipeline;
		private final TextureSetup texture;
		private final ScreenRectangle clip;
		private final int rank;
		private float[] data;
		private int[] ints;
		private float[] places = new float[64];
		private int size, count;
		private float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;

		private Batch(RenderPipeline pipeline, TextureSetup texture, ScreenRectangle clip, int rank) {
			this.pipeline = pipeline;
			this.texture = texture;
			this.clip = clip;
			this.rank = rank;
			data = new float[USUAL[rank] * 4];
			ints = new int[USUAL[rank] * 3];
		}

		private boolean touches(float x0, float y0, float x1, float y1) {
			if (x0 >= maxX || x1 <= minX || y0 >= maxY || y1 <= minY) return false;
			for (int i = 0; i < count * 4; i += 4) if (x0 < places[i + 2] && x1 > places[i] && y0 < places[i + 3] && y1 > places[i + 1]) return true;
			return false;
		}

		private void add(Mesh m, float fade, float x0, float y0, float x1, float y1) {
			int need = size + m.size;
			if (need * 4 > data.length) {
				data = Arrays.copyOf(data, Math.max(need * 4, data.length * 2));
				ints = Arrays.copyOf(ints, data.length / 4 * 3);
			}
			int a = m.box == null ? 0 : m.box[0] & 0xFFFF | m.box[1] << 16, b = m.box == null ? 0 : m.box[2] & 0xFFFF | m.box[3] << 16;
			for (int i = 0; i < m.size; i++, size++) {
				data[size * 4] = m.pos[i * 2];
				data[size * 4 + 1] = m.pos[i * 2 + 1];
				data[size * 4 + 2] = m.box != null || m.textured ? m.uv[i * 2] : 0;
				data[size * 4 + 3] = m.box != null || m.textured ? m.uv[i * 2 + 1] : 0;
				ints[size * 3] = fade < 1 ? dim(m.color[i], fade) : m.color[i];
				ints[size * 3 + 1] = a;
				ints[size * 3 + 2] = b;
			}
			if (m.lit > 0) {
				if (lit == null) lit = new float[8];
				if (lights + 2 > lit.length) lit = Arrays.copyOf(lit, lit.length * 2);
				lit[lights++] = size - m.size;
				lit[lights++] = m.lit;
			}
			if (count * 4 == places.length) places = Arrays.copyOf(places, places.length * 2);
			places[count * 4] = x0;
			places[count * 4 + 1] = y0;
			places[count * 4 + 2] = x1;
			places[count++ * 4 + 3] = y1;
			minX = Math.min(minX, x0);
			minY = Math.min(minY, y0);
			maxX = Math.max(maxX, x1);
			maxY = Math.max(maxY, y1);
		}

		/** Start of a panel and where the light is on it; goes out as the depth, which flat shapes have no use for. */
		private float[] lit;
		private int lights;

		@Override
		public void buildVertices(VertexConsumer out) {
			int next = 0;
			float light = 0;
			for (int i = 0; i < size; i++) {
				if (rank == 0 && (i & 3) == 0) {
					light = 0;
					if (next < lights && lit[next] == i) {
						light = lit[next + 1];
						next += 2;
					}
				}
				VertexConsumer v = light > 0 ? out.addVertex(data[i * 4], data[i * 4 + 1], light) : out.addVertexWith2DPose(STILL, data[i * 4], data[i * 4 + 1]);
				if (rank != 1) v.setUv(data[i * 4 + 2], data[i * 4 + 3]);
				if (rank == 0) {
					int a = ints[i * 3 + 1], b = ints[i * 3 + 2];
					v.setUv1((short) a, a >> 16).setUv2((short) b, b >> 16);
				}
				v.setColor(ints[i * 3]);
			}
			USUAL[rank] = Math.min(4096, Math.max(64, size));
		}

		@Override
		public RenderPipeline pipeline() {
			return pipeline;
		}

		@Override
		public TextureSetup textureSetup() {
			return texture;
		}

		@Override
		public ScreenRectangle scissorArea() {
			return clip;
		}

		@Override
		public ScreenRectangle bounds() {
			int x = (int) Math.floor(minX), y = (int) Math.floor(minY);
			return new ScreenRectangle(x, y, Math.max(1, (int) Math.ceil(maxX) - x), Math.max(1, (int) Math.ceil(maxY) - y));
		}
	}

	static final class Mesh {
		private float[] pos;
		private float[] uv;
		private int[] box;
		private int[] color;
		private int size;
		/** Goes out as the depth, which flat shapes have no use for. */
		private float lit;
		private boolean textured;

		Mesh(int vertices) {
			pos = new float[vertices * 2];
			uv = new float[vertices * 2];
			color = new int[vertices];
		}

		void clear() {
			size = 0;
			box = null;
			lit = 0;
			textured = false;
		}

		void vertex(float x, float y, int c) {
			if (size == color.length) {
				pos = Arrays.copyOf(pos, pos.length * 2);
				color = Arrays.copyOf(color, color.length * 2);
				uv = Arrays.copyOf(uv, uv.length * 2);
			}
			pos[size * 2] = x;
			pos[size * 2 + 1] = y;
			color[size++] = c;
		}

		void vertex(float x, float y, float u, float v, int c) {
			textured = true;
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
	}
}
