package dev.halcyon.render;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.Arrays;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.textures.GpuTextureView;
import java.util.Optional;
import java.util.OptionalDouble;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.StagedVertexBuffer;
import net.minecraft.client.renderer.rendertype.PreparedRenderType;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * Light effects in the world. Shapes are a handful of quads whose look comes from a shader, collected
 * into one reused array per layer and drawn with one call each. Layers with nothing in them cost nothing.
 */
public final class World3D {
	private static final double FAR = 72;

	private enum Layer {
		SOLID, SIGIL, SHOCK, VEIL, FACET, RIBBON, ORB, FLARE, BOX, HOLO, EDGE, BOX_THROUGH, HOLO_THROUGH, EDGE_THROUGH, RETICLE, FLAME, GUIDE;

		final RenderType type;
		private float[] data = new float[5 * 256];
		private int[] color = new int[256];
		private int size;

		Layer() {
			RenderPipeline pipeline = RenderPipelines.register(name().equals("SOLID") ? builder(name()).withDepthStencilState(Pipe.SOLID).build() : name().equals("RETICLE") ? builder(name()).withDepthStencilState(Pipe.ALWAYS).build() : ordinal() >= 15 ? pipeline(name()) : ordinal() >= 8 ? boxPipeline(name()) : pipeline(name()));
			type = RenderType.create("halcyon_" + name().toLowerCase(), RenderSetup.builder(pipeline).createRenderSetup());
		}

		/** Whether it gives off light; block and player boxes stay plain lines. */
		boolean glows() {
			return ordinal() < 8 && this != FACET && this != SOLID || ordinal() >= 15;
		}

		void vertex(double x, double y, double z, float u, float v, int c) {
			if (size == color.length) {
				data = Arrays.copyOf(data, data.length * 2);
				color = Arrays.copyOf(color, size * 2);
			}
			if (!faint) bright = true;
			int i = size * 5;
			data[i] = (float) (x - ex);
			data[i + 1] = (float) (y - ey);
			data[i + 2] = (float) (z - ez);
			data[i + 3] = u;
			data[i + 4] = v;
			color[size++] = c;
		}
	}

	private static final Layer[] LAYERS = Layer.values();
	private static final StagedVertexBuffer STAGED = new StagedVertexBuffer(() -> "Glasune effects", 1 << 18);

	private static double ex, ey, ez;
	private static double rx, ry, rz, ux, uy, uz, fx, fy, fz;

	private World3D() {
	}

	private static RenderPipeline boxPipeline(String name) {
		boolean through = name.endsWith("_THROUGH");
		String look = name.replace("_THROUGH", "");
		RenderPipeline.Builder b = builder("BOX").withLocation(Identifier.fromNamespaceAndPath("halcyon", "pipeline/esp_" + name.toLowerCase()));
		if (!look.equals("BOX")) b.withShaderDefine(look);
		if (through) b.withDepthStencilState(Pipe.ALWAYS);
		return b.build();
	}

	/** Box with lit edges. Faces is a bit per side (down, up, north, south, west, east); colours blend from bottom to top. */
	public static void box(double x0, double y0, double z0, double x1, double y1, double z1, int low, int high, int look, boolean through, int faces) {
		Layer l = LAYERS[8 + look + (through ? 3 : 0)];
		if ((faces & 1) != 0) face(l, x0, y0, z0, low, x1, y0, z0, low, x1, y0, z1, low, x0, y0, z1, low);
		if ((faces & 2) != 0) face(l, x0, y1, z0, high, x1, y1, z0, high, x1, y1, z1, high, x0, y1, z1, high);
		if ((faces & 4) != 0) face(l, x0, y0, z0, low, x1, y0, z0, low, x1, y1, z0, high, x0, y1, z0, high);
		if ((faces & 8) != 0) face(l, x0, y0, z1, low, x1, y0, z1, low, x1, y1, z1, high, x0, y1, z1, high);
		if ((faces & 16) != 0) face(l, x0, y0, z0, low, x0, y0, z1, low, x0, y1, z1, high, x0, y1, z0, high);
		if ((faces & 32) != 0) face(l, x1, y0, z0, low, x1, y0, z1, low, x1, y1, z1, high, x1, y1, z0, high);
	}

	/** Glowing outline of something that is about to be there: bright corners, a light running round, the colour rising. */
	public static void guide(double x0, double y0, double z0, double x1, double y1, double z1, int low, int high) {
		if ((low >>> 24) < 3 || !visible((x0 + x1) / 2, (y0 + y1) / 2, (z0 + z1) / 2, 2)) return;
		Layer l = Layer.GUIDE;
		face(l, x0, y1, z0, high, x1, y1, z0, high, x1, y1, z1, high, x0, y1, z1, high);
		face(l, x0, y0, z0, low, x1, y0, z0, low, x1, y1, z0, high, x0, y1, z0, high);
		face(l, x0, y0, z1, low, x1, y0, z1, low, x1, y1, z1, high, x0, y1, z1, high);
		face(l, x0, y0, z0, low, x0, y0, z1, low, x0, y1, z1, high, x0, y1, z0, high);
		face(l, x1, y0, z0, low, x1, y0, z1, low, x1, y1, z1, high, x1, y1, z0, high);
	}

	private static void face(Layer l, double ax, double ay, double az, int ca, double bx, double by, double bz, int cb, double cx, double cy, double cz, int cc, double dx, double dy, double dz, int cd) {
		l.vertex(ax, ay, az, 0, 0, ca);
		l.vertex(bx, by, bz, 1, 0, cb);
		l.vertex(cx, cy, cz, 1, 1, cc);
		l.vertex(dx, dy, dz, 0, 1, cd);
	}

	private static RenderPipeline pipeline(String shape) {
		return builder(shape).build();
	}

	private static RenderPipeline.Builder builder(String shape) {
		return Pipe.matrices()
			.withLocation(Identifier.fromNamespaceAndPath("halcyon", "pipeline/" + shape.toLowerCase()))
			.withVertexShader(Identifier.fromNamespaceAndPath("halcyon", "core/light"))
			.withFragmentShader(Identifier.fromNamespaceAndPath("halcyon", "core/light"))
			.withShaderDefine(shape)
			.withVertexBinding(0, DefaultVertexFormat.POSITION_TEX_COLOR)
			.withPrimitiveTopology(PrimitiveTopology.QUADS)
			.withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA))
			.withDepthStencilState(Pipe.TESTED)
			.withCull(false);
	}

	/** Builds the pipelines early, while the game loads its shaders. */
	public static void init() {
		Layer.values();
	}

	public static void begin(Camera camera) {
		Vec3 eye = camera.position();
		ex = eye.x;
		ey = eye.y;
		ez = eye.z;
		rx = -camera.leftVector().x();
		ry = -camera.leftVector().y();
		rz = -camera.leftVector().z();
		ux = camera.upVector().x();
		uy = camera.upVector().y();
		uz = camera.upVector().z();
		fx = camera.forwardVector().x();
		fy = camera.forwardVector().y();
		fz = camera.forwardVector().z();
	}

	/** Bloom strength 0 to 3, or -1 for none; how many scales it spreads over; and how bright things light the world. */
	public static int bloom = 1, spread = 5;
	public static float shine = 1;

	/** Set while drawing things too small to need bloom of their own. */
	public static boolean faint;
	private static boolean bright;

	private static final float[] LIGHTS = new float[Post.MAX_LIGHTS * 8];
	private static int lights;

	/** A point of light that falls on whatever is around it this frame. */
	public static void light(double x, double y, double z, double reach, int color, double power) {
		if (lights == Post.MAX_LIGHTS || shine <= 0 || power * (color >>> 24) < 2 || !visible(x, y, z, reach)) return;
		int k = lights++ * 8;
		LIGHTS[k] = (float) (x - ex);
		LIGHTS[k + 1] = (float) (y - ey);
		LIGHTS[k + 2] = (float) (z - ez);
		LIGHTS[k + 3] = (float) reach;
		LIGHTS[k + 4] = (color >> 16 & 255) / 255F;
		LIGHTS[k + 5] = (color >> 8 & 255) / 255F;
		LIGHTS[k + 6] = (color & 255) / 255F;
		LIGHTS[k + 7] = (float) power * shine * (color >>> 24) / 255F;
	}

	public static void end(Matrix4f view) {
		boolean any = false, glowing = false;
		for (Layer l : LAYERS) {
			any |= l.size > 0;
			glowing |= bright && l.size > 0 && l.glows();
		}
		if (lights > 0) {
			int[] area = Projection.area(LIGHTS, lights);
			if (area != null) Post.lights(LIGHTS, lights, area);
		}
		lights = 0;
		bright = false;
		if (!any) return;
		RenderSystem.getModelViewStack().pushMatrix();
		RenderSystem.getModelViewStack().mul(view);
		try {
			StagedVertexBuffer.Draw[] draws = new StagedVertexBuffer.Draw[LAYERS.length];
			for (Layer l : LAYERS) {
				if (l.size == 0) continue;
				draws[l.ordinal()] = STAGED.appendDraw(l.type.format(), l.type.primitiveTopology());
				VertexConsumer out = STAGED.getVertexBuilder(draws[l.ordinal()]);
				for (int i = 0, k = 0; i < l.size; i++, k += 5) out.addVertex(l.data[k], l.data[k + 1], l.data[k + 2]).setUv(l.data[k + 3], l.data[k + 4]).setColor(l.color[i]);
			}
			STAGED.upload();
			var main = Minecraft.getInstance().gameRenderer.mainRenderTarget();
			draw(draws, main.getColorTextureView(), main.getDepthTextureView(), !(glowing && bloom >= 0), true);
			int[] area = glowing && bloom >= 0 ? reach() : null;
			if (area != null) {
				draw(draws, Post.beginGlow(), main.getDepthTextureView(), true, false);
				Post.endGlow(bloom, spread, area);
			}
		} finally {
			STAGED.endFrame();
			for (Layer l : LAYERS) l.size = 0;
			RenderSystem.getModelViewStack().popMatrix();
		}
	}

	/** Where on the screen there can be any glow, its bloom included, or null for nowhere. */
	private static int[] reach() {
		Projection.gather();
		for (Layer l : LAYERS) {
			if (!l.glows()) continue;
			for (int i = 0, k = 0; i < l.size; i++, k += 5) if (!Projection.gather(l.data[k], l.data[k + 1], l.data[k + 2])) return Projection.gathered(0);
		}
		return Projection.gathered(6 << spread);
	}

	private static void draw(StagedVertexBuffer.Draw[] draws, GpuTextureView color, GpuTextureView depth, boolean glowing, boolean plain) {
		// Matrices are written before the pass opens; nothing may be uploaded inside one.
		PreparedRenderType[] ready = new PreparedRenderType[LAYERS.length];
		StagedVertexBuffer.ExecuteInfo[] info = new StagedVertexBuffer.ExecuteInfo[LAYERS.length];
		for (Layer l : LAYERS) {
			int i = l.ordinal();
			if (draws[i] == null || !(l.glows() ? glowing : plain)) continue;
			ready[i] = l.type.prepare();
			info[i] = STAGED.getExecuteInfo(draws[i]);
		}
		try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "Glasune effects", color, Optional.empty(), depth, OptionalDouble.empty())) {
			for (int i = 0; i < ready.length; i++) {
				if (info[i] == null) continue;
				pass.setPipeline(ready[i].pipeline());
				RenderSystem.bindDefaultUniforms(pass);
				pass.setUniform("DynamicTransforms", ready[i].dynamicTransforms());
				for (PreparedRenderType.Texture t : ready[i].textures()) pass.bindTexture(t.name(), t.textureView(), t.sampler());
				pass.setVertexBuffer(0, info[i].vertexBuffer().slice());
				pass.setIndexBuffer(info[i].indexBuffer(), info[i].indexType());
				pass.drawIndexed(info[i].indexCount(), 1, info[i].firstIndex(), info[i].baseVertex(), 0);
			}
		}
	}

	/** Quick reject for things behind the camera or too far away to matter. */
	public static boolean visible(double x, double y, double z, double radius) {
		double dx = x - ex, dy = y - ey, dz = z - ez;
		if (dx * dx + dy * dy + dz * dz > (FAR + radius) * (FAR + radius)) return false;
		return dx * fx + dy * fy + dz * fz > -radius;
	}

	public static boolean visible(double x, double y, double z, double radius, double far) {
		double dx = x - ex, dy = y - ey, dz = z - ez;
		return dx * dx + dy * dy + dz * dz < far * far && dx * fx + dy * fy + dz * fz > -radius;
	}

	public static double eyeX() {
		return ex;
	}

	public static double eyeY() {
		return ey;
	}

	public static double eyeZ() {
		return ez;
	}

	// ---- shapes ----

	private static void sprite(Layer l, double x, double y, double z, double r, int color) {
		if (r <= 0.002 || (color >>> 24) < 2 || !visible(x, y, z, r)) return;
		double ax = rx * r, ay = ry * r, az = rz * r, bx = ux * r, by = uy * r, bz = uz * r;
		l.vertex(x - ax - bx, y - ay - by, z - az - bz, -1, -1, color);
		l.vertex(x + ax - bx, y + ay - by, z + az - bz, 1, -1, color);
		l.vertex(x + ax + bx, y + ay + by, z + az + bz, 1, 1, color);
		l.vertex(x - ax + bx, y - ay + by, z - az + bz, -1, 1, color);
	}

	/** Lock-on frame that always faces you and turns around its middle. */
	public static void reticle(double x, double y, double z, double r, double turn, int color) {
		if ((color >>> 24) < 2 || !visible(x, y, z, r)) return;
		double c = Math.cos(turn) * r, s = Math.sin(turn) * r;
		for (int i = 0; i < 4; i++) {
			double u = i == 0 || i == 3 ? -1 : 1, v = i < 2 ? -1 : 1, a = u * c - v * s, b = u * s + v * c;
			Layer.RETICLE.vertex(x + rx * a + ux * b, y + ry * a + uy * b, z + rz * a + uz * b, (float) u, (float) v, color);
		}
	}

	/** Upright tongue of fire standing on a point. */
	public static void flame(double x, double y, double z, double r, double height, int seed, int color) {
		if ((color >>> 24) < 3 || !visible(x, y + height / 2, z, r + height)) return;
		double len = Math.sqrt(rx * rx + rz * rz), ax = rx / len * r, az = rz / len * r;
		float u = (seed & 63) * 4;
		Layer.FLAME.vertex(x - ax, y, z - az, u - 1, 0, color);
		Layer.FLAME.vertex(x + ax, y, z + az, u + 1, 0, color);
		Layer.FLAME.vertex(x + ax, y + height, z + az, u + 1, 1, color);
		Layer.FLAME.vertex(x - ax, y + height, z - az, u - 1, 1, color);
	}

	/** Soft ball of light. */
	public static void orb(double x, double y, double z, double r, int color) {
		sprite(Layer.ORB, x, y, z, r, color);
	}

	/** Star with rays, for flashes. */
	public static void flare(double x, double y, double z, double r, int color) {
		sprite(Layer.FLARE, x, y, z, r, color);
	}

	private static void floor(Layer l, double x, double y, double z, double r, double turn, float edge, int color) {
		if ((color >>> 24) < 2 || !visible(x, y, z, r)) return;
		double c = Math.cos(turn) * r, s = Math.sin(turn) * r;
		l.vertex(x - c + s, y, z - s - c, -edge, -edge, color);
		l.vertex(x + c + s, y, z + s - c, edge, -edge, color);
		l.vertex(x + c - s, y, z + s + c, edge, edge, color);
		l.vertex(x - c - s, y, z - s + c, -edge, edge, color);
	}

	/** Rune circle lying flat. */
	public static void sigil(double x, double y, double z, double r, double turn, int color) {
		floor(Layer.SIGIL, x, y, z, r, turn, 1, color);
	}

	/** Shockwave lying flat, its front at the given radius. */
	public static void shock(double x, double y, double z, double r, int color) {
		floor(Layer.SHOCK, x, y, z, r * 1.4, 0, 1.4F, color);
	}

	/** Burning curtain around a point. A negative height hangs down. */
	public static void veil(double x, double y, double z, double r, double height, int color) {
		if ((color >>> 24) < 2 || !visible(x, y, z, r + Math.abs(height))) return;
		int n = 28;
		double lx = x + r, lz = z;
		for (int i = 1; i <= n; i++) {
			double a = Math.PI * 2 * i / n, nx = x + Math.cos(a) * r, nz = z + Math.sin(a) * r;
			float ua = (float) (Math.PI * 2 * (i - 1) / n), ub = (float) a;
			Layer.VEIL.vertex(lx, y, lz, ua, 0, color);
			Layer.VEIL.vertex(nx, y, nz, ub, 0, color);
			Layer.VEIL.vertex(nx, y + height, nz, ub, 1, color);
			Layer.VEIL.vertex(lx, y + height, lz, ua, 1, color);
			lx = nx;
			lz = nz;
		}
	}

	/** One corner of something that hides what is behind it; four make a piece. */
	public static void solid(double x, double y, double z, int color) {
		boolean before = bright;
		Layer.SOLID.vertex(x, y, z, 0, 0, color);
		bright = before;
	}

	/** Whether a side at this place that looks this way can be seen from here. */
	public static boolean faces(double x, double y, double z, double nx, double ny, double nz) {
		return (ex - x) * nx + (ey - y) * ny + (ez - z) * nz > 0;
	}

	/** One solid four-sided piece in four colours, both sides of it. */
	public static void facet(double[] x, double[] y, double[] z, int a, int b, int c, int d) {
		Layer.FACET.vertex(x[0], y[0], z[0], 0, 0, a);
		Layer.FACET.vertex(x[1], y[1], z[1], 0, 0, b);
		Layer.FACET.vertex(x[2], y[2], z[2], 0, 0, c);
		Layer.FACET.vertex(x[3], y[3], z[3], 0, 0, d);
	}

	/** Solid crystal shard: a long octahedron with flat-shaded faces. */
	public static void crystal(double x, double y, double z, double size, double spin, double tilt, int color) {
		if ((color >>> 24) < 2 || !visible(x, y, z, size * 2)) return;
		double tall = size * 1.9, st = Math.sin(tilt), ct = Math.cos(tilt);
		double tx = st * Math.cos(spin) * tall, ty = ct * tall, tz = st * Math.sin(spin) * tall;
		for (int i = 0; i < 4; i++) {
			double a = spin + i * Math.PI / 2, b = a + Math.PI / 2;
			double ax = Math.cos(a) * size, az = Math.sin(a) * size, bx = Math.cos(b) * size, bz = Math.sin(b) * size;
			for (int side = -1; side <= 1; side += 2) {
				// Light falls from the upper left; tops are brighter than undersides.
				double lit = 0.42 + 0.3 * Math.cos(a + 0.8) + (side > 0 ? 0.3 : 0.02);
				int c = shade(color, (float) Math.max(0.12, lit)), tip = shade(color, (float) Math.min(1.25, lit + 0.4));
				Layer.FACET.vertex(x + tx * side, y + ty * side, z + tz * side, 0, 0, tip);
				Layer.FACET.vertex(x + ax, y, z + az, 0, 0, c);
				Layer.FACET.vertex(x + bx, y, z + bz, 0, 0, c);
				Layer.FACET.vertex(x + bx, y, z + bz, 0, 0, c);
			}
		}
	}

	/** One piece of a long hanging curtain of light. */
	public static void curtain(double x0, double y0, double z0, double a0, int c0, double x1, double y1, double z1, double a1, int c1, double height) {
		Layer.VEIL.vertex(x0, y0, z0, (float) a0 * 3, 0, c0);
		Layer.VEIL.vertex(x1, y1, z1, (float) a1 * 3, 0, c1);
		Layer.VEIL.vertex(x1, y1 + height, z1, (float) a1 * 3, 1, c1);
		Layer.VEIL.vertex(x0, y0 + height, z0, (float) a0 * 3, 1, c0);
	}

	/** Small folded leaf, tumbling. */
	public static void petal(double x, double y, double z, double size, double spin, double fold, int color) {
		if ((color >>> 24) < 4 || !visible(x, y, z, size)) return;
		double c = Math.cos(spin) * size, s = Math.sin(spin) * size, lift = Math.sin(fold) * size * 0.8;
		int dark = shade(color, 0.72F);
		Layer.FACET.vertex(x - c, y, z - s, 0, 0, color);
		Layer.FACET.vertex(x - s * 0.6, y + lift, z + c * 0.6, 0, 0, color);
		Layer.FACET.vertex(x + c, y, z + s, 0, 0, color);
		Layer.FACET.vertex(x + c, y, z + s, 0, 0, color);
		Layer.FACET.vertex(x - c, y, z - s, 0, 0, dark);
		Layer.FACET.vertex(x + s * 0.6, y + lift, z - c * 0.6, 0, 0, dark);
		Layer.FACET.vertex(x + c, y, z + s, 0, 0, dark);
		Layer.FACET.vertex(x + c, y, z + s, 0, 0, dark);
	}

	private static final int[] EDGES = {0, 1, 0, 2, 0, 3, 0, 4, 5, 1, 5, 2, 5, 3, 5, 4, 1, 2, 2, 3, 3, 4, 4, 1};
	private static final double[] CORNER = new double[18];

	/** Octahedron drawn as glowing edges. */
	public static void wire(double x, double y, double z, double size, double spin, double tilt, int color) {
		if ((color >>> 24) < 4 || !visible(x, y, z, size)) return;
		double cs = Math.cos(spin), ss = Math.sin(spin), ct = Math.cos(tilt), st = Math.sin(tilt);
		for (int i = 0; i < 6; i++) {
			double a = i == 1 ? 1 : i == 3 ? -1 : 0, b = i == 0 ? 1.25 : i == 5 ? -1.25 : 0, c = i == 2 ? 1 : i == 4 ? -1 : 0;
			double bx = b * ct - c * st, bz = b * st + c * ct;
			CORNER[i * 3] = x + (a * cs - bz * ss) * size;
			CORNER[i * 3 + 1] = y + bx * size;
			CORNER[i * 3 + 2] = z + (a * ss + bz * cs) * size;
		}
		for (int e = 0; e < EDGES.length; e += 2) {
			int p = EDGES[e] * 3, q = EDGES[e + 1] * 3;
			point(CORNER[p], CORNER[p + 1], CORNER[p + 2], size * 0.13, color);
			point(CORNER[q], CORNER[q + 1], CORNER[q + 2], size * 0.13, color);
			finish(false);
		}
	}

	private static int shade(int color, float k) {
		int out = color & 0xFF000000;
		for (int s = 0; s < 24; s += 8) {
			float v = (color >> s & 255) * Math.min(1, k);
			if (k > 1) v += (255 - v) * (k - 1) * 1.6F;
			out |= Math.min(255, Math.round(v)) << s;
		}
		return out;
	}

	// ---- ribbons ----

	private static final double[] RIBBON = new double[3 * 256];
	private static final double[] WIDTH = new double[256];
	private static final int[] TINT = new int[256];
	private static int count;

	/** Adds a point to the ribbon being built. */
	public static void point(double x, double y, double z, double width, int color) {
		if (count == TINT.length) return;
		RIBBON[count * 3] = x;
		RIBBON[count * 3 + 1] = y;
		RIBBON[count * 3 + 2] = z;
		WIDTH[count] = width;
		TINT[count++] = color;
	}

	/**
	 * Draws the collected points as one strip turned toward the camera. Neighbouring pieces share their
	 * edge, so there are no gaps or spikes at the joints, even where the path runs straight at you.
	 */
	public static void finish(boolean closed) {
		int n = count;
		count = 0;
		if (n < 2) return;
		double px = 0, py = 0, pz = 0, ox = 0, oy = 0, oz = 0, travelled = 0;
		int steps = closed ? n + 1 : n;
		boolean started = false;
		for (int s = 0; s < steps; s++) {
			int i = s % n, a = closed ? (i + n - 1) % n : Math.max(0, i - 1), b = closed ? (i + 1) % n : Math.min(n - 1, i + 1);
			double x = RIBBON[i * 3], y = RIBBON[i * 3 + 1], z = RIBBON[i * 3 + 2];
			double tx = RIBBON[b * 3] - RIBBON[a * 3], ty = RIBBON[b * 3 + 1] - RIBBON[a * 3 + 1], tz = RIBBON[b * 3 + 2] - RIBBON[a * 3 + 2];
			double vx = ex - x, vy = ey - y, vz = ez - z;
			double sx = ty * vz - tz * vy, sy = tz * vx - tx * vz, sz = tx * vy - ty * vx;
			double len = Math.sqrt(sx * sx + sy * sy + sz * sz);
			double scale = Math.sqrt((tx * tx + ty * ty + tz * tz) * (vx * vx + vy * vy + vz * vz));
			if (len > scale * 0.02 && len > 1.0E-9) {
				sx /= len;
				sy /= len;
				sz /= len;
				if (started && sx * ox + sy * oy + sz * oz < 0) {
					sx = -sx;
					sy = -sy;
					sz = -sz;
				}
			} else if (started) {
				sx = ox;
				sy = oy;
				sz = oz;
			} else {
				sx = ux;
				sy = uy;
				sz = uz;
			}
			if (started) {
				int j = (i + n - 1) % n;
				double wa = WIDTH[j], wb = WIDTH[i];
				float ua = (float) travelled;
				travelled += Math.sqrt((x - px) * (x - px) + (y - py) * (y - py) + (z - pz) * (z - pz));
				float ub = (float) travelled;
				if ((TINT[j] >>> 24) + (TINT[i] >>> 24) > 2 && visible(x, y, z, 2)) {
					Layer.RIBBON.vertex(px + ox * wa, py + oy * wa, pz + oz * wa, ua, 1, TINT[j]);
					Layer.RIBBON.vertex(px - ox * wa, py - oy * wa, pz - oz * wa, ua, -1, TINT[j]);
					Layer.RIBBON.vertex(x - sx * wb, y - sy * wb, z - sz * wb, ub, -1, TINT[i]);
					Layer.RIBBON.vertex(x + sx * wb, y + sy * wb, z + sz * wb, ub, 1, TINT[i]);
				}
			}
			started = true;
			px = x;
			py = y;
			pz = z;
			ox = sx;
			oy = sy;
			oz = sz;
		}
	}
	/** One piece of a crescent: outer and inner place and how far along it is, for both ends. */
	public static void blade(double[] a, int ca, double[] b, int cb) {
		if (!visible(b[0], b[1], b[2], 4)) return;
		Layer.RIBBON.vertex(a[3], a[4], a[5], (float) a[6], -1, ca);
		Layer.RIBBON.vertex(b[3], b[4], b[5], (float) b[6], -1, cb);
		Layer.RIBBON.vertex(b[0], b[1], b[2], (float) b[6], 1, cb);
		Layer.RIBBON.vertex(a[0], a[1], a[2], (float) a[6], 1, ca);
	}

	/** Upright sheet between two columns, used by trails. */
	public static void sheet(double x0, double y0, double z0, int c0, double x1, double y1, double z1, int c1, double height, float u0, float u1) {
		if (!visible(x1, y1, z1, height + 1)) return;
		Layer.RIBBON.vertex(x0, y0, z0, u0, -1, c0);
		Layer.RIBBON.vertex(x1, y1, z1, u1, -1, c1);
		Layer.RIBBON.vertex(x1, y1 + height, z1, u1, 1, c1);
		Layer.RIBBON.vertex(x0, y0 + height, z0, u0, 1, c0);
	}
}
