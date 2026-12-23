package dev.halcyon.cosmetic;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

/**
 * Curved, smooth-shaded surfaces instead of boxes: swept tubes, stretched skins and blades. Everything is
 * a grid of points whose normals come from its neighbours. Works in blocks with y pointing up.
 */
final class Sculpt {
	/** Bends a finished point, for example along the fold of a wing. */
	interface Warp {
		void bend(Vector3f p);
	}

	private final PoseStack.Pose pose;
	private final VertexConsumer out;
	private final int light;
	private final Vector3f a = new Vector3f(), b = new Vector3f(), n = new Vector3f();
	private Vector3f[] grid = new Vector3f[0], normal = new Vector3f[0];
	Warp warp = p -> { };
	int color = -1;
	/** How much of the texture goes once around a tube; small tubes need little of it. */
	float around = 1;

	Sculpt(PoseStack.Pose pose, VertexConsumer out, int light) {
		this.pose = pose;
		this.out = out;
		this.light = light;
	}

	private Vector3f[] points(int count) {
		if (grid.length < count) {
			grid = new Vector3f[count];
			normal = new Vector3f[count];
			for (int i = 0; i < count; i++) {
				grid[i] = new Vector3f();
				normal[i] = new Vector3f();
			}
		}
		return grid;
	}

	/** Emits the grid of (rows + 1) by (columns + 1) points. Closed joins the last column to the first. */
	private void emit(int rows, int columns, boolean closed, float u0, float u1, float v0, float v1) {
		int w = columns + 1;
		for (int i = 0; i < (rows + 1) * w; i++) warp.bend(grid[i]);
		for (int r = 0; r <= rows; r++) {
			for (int c = 0; c <= columns; c++) {
				int left = c > 0 ? c - 1 : closed ? columns - 1 : 0, right = c < columns ? c + 1 : closed ? 1 : columns;
				a.set(grid[r * w + right]).sub(grid[r * w + left]);
				b.set(grid[Math.min(rows, r + 1) * w + c]).sub(grid[Math.max(0, r - 1) * w + c]);
				a.cross(b, normal[r * w + c]);
				if (normal[r * w + c].lengthSquared() < 1.0E-14F) normal[r * w + c].set(b).add(0, 1.0E-5F, 0);
				normal[r * w + c].normalize();
			}
		}
		// Every point is moved into the world once, though up to four faces share it.
		for (int i = 0; i < (rows + 1) * w; i++) place(grid[i], normal[i]);
		for (int r = 0; r < rows; r++) {
			float va = Mth.lerp((float) r / rows, v0, v1), vb = Mth.lerp((r + 1F) / rows, v0, v1);
			for (int c = 0; c < columns; c++) {
				float ua = Mth.lerp((float) c / columns, u0, u1), ub = Mth.lerp((c + 1F) / columns, u0, u1);
				vertex(r * w + c, ua, va);
				vertex(r * w + c + 1, ub, va);
				vertex((r + 1) * w + c + 1, ub, vb);
				vertex((r + 1) * w + c, ua, vb);
			}
		}
	}

	private void vertex(int i, float u, float v) {
		vertex(grid[i], normal[i], u, v);
	}

	private void vertex(Vector3f p, Vector3f q, float u, float v) {
		if (kept == null) {
			out.addVertex(p.x, p.y, p.z, color, u, v, OverlayTexture.NO_OVERLAY, light, q.x, q.y, q.z);
			return;
		}
		if (kept.size + 9 > kept.data.length) kept.data = java.util.Arrays.copyOf(kept.data, kept.data.length * 2);
		for (float f : new float[] {p.x, p.y, p.z, q.x, q.y, q.z, u, v, Float.intBitsToFloat(color)}) kept.data[kept.size++] = f;
	}

	private void place(Vector3f p, Vector3f q) {
		p.y = -p.y;
		q.y = -q.y;
		if (kept != null) return;
		pose.pose().transformPosition(p);
		pose.transformNormal(q.x, q.y, q.z, q);
	}

	private static final class Kept {
		float[] data = new float[4096];
		int size;
	}

	private static final java.util.Map<String, Kept> SHAPES = new java.util.HashMap<>();
	private Kept kept;

	/** For what never changes its shape: worked out the first time, only moved after that. */
	void keep(String name, java.util.function.Consumer<Sculpt> shape) {
		Kept k = SHAPES.get(name);
		if (k == null) {
			Sculpt s = new Sculpt(pose, out, light);
			s.kept = k = new Kept();
			shape.accept(s);
			SHAPES.put(name, k);
		}
		float[] d = k.data;
		for (int i = 0; i < k.size; i += 9) {
			pose.pose().transformPosition(a.set(d[i], d[i + 1], d[i + 2]));
			pose.transformNormal(d[i + 3], d[i + 4], d[i + 5], b);
			out.addVertex(a.x, a.y, a.z, Float.floatToRawIntBits(d[i + 8]), d[i + 6], d[i + 7], OverlayTexture.NO_OVERLAY, light, b.x, b.y, b.z);
		}
	}

	interface Surface {
		void at(float u, float v, Vector3f into);
	}

	void surface(int rows, int columns, float u0, float u1, float v0, float v1, Surface s) {
		points((rows + 1) * (columns + 1));
		for (int r = 0; r <= rows; r++) for (int c = 0; c <= columns; c++) s.at((float) c / columns, (float) r / rows, grid[r * (columns + 1) + c]);
		emit(rows, columns, false, u0, u1, v0, v1);
	}

	interface Radius {
		float at(float t);
	}

	/** Sweeps an ellipse along a path. The frame is carried along, so the tube never twists. */
	void tube(Vector3f[] path, int count, int sides, Radius wide, Radius thick, Vector3f side, float along) {
		points(count * (sides + 1));
		Vector3f t = new Vector3f(), x = new Vector3f(side), y = new Vector3f();
		for (int i = 0; i < count; i++) {
			t.set(path[Math.min(count - 1, i + 1)]).sub(path[Math.max(0, i - 1)]).normalize();
			x.sub(n.set(t).mul(t.dot(x)));
			if (x.lengthSquared() < 1.0E-6F) x.set(t.y, t.z, t.x);
			x.normalize();
			t.cross(x, y);
			float k = (float) i / (count - 1), rx = wide.at(k), ry = thick.at(k);
			for (int s = 0; s <= sides; s++) {
				float ang = Mth.TWO_PI * s / sides, c = Mth.cos(ang) * rx, d = Mth.sin(ang) * ry;
				grid[i * (sides + 1) + s].set(path[i]).add(x.x * c + y.x * d, x.y * c + y.y * d, x.z * c + y.z * d);
			}
		}
		emit(count - 1, sides, true, 0, around, 0, along);
	}

	void ball(float cx, float cy, float cz, float rx, float ry, float rz, int rows, int columns) {
		points((rows + 1) * (columns + 1));
		for (int r = 0; r <= rows; r++) {
			float p = Mth.PI * Mth.clamp((float) r / rows, 0.004F, 0.996F);
			for (int c = 0; c <= columns; c++) {
				float q = Mth.TWO_PI * c / columns;
				grid[r * (columns + 1) + c].set(cx + Mth.sin(p) * Mth.cos(q) * rx, cy + Mth.cos(p) * ry, cz - Mth.sin(p) * Mth.sin(q) * rz);
			}
		}
		emit(rows, columns, true, 0, 1, 0, 1);
	}

	/** Cut stone: every face keeps its own flat normal so it catches the light by itself. */
	void stone(Vector3f center, Vector3f right, Vector3f up, Vector3f front, float size, int faces) {
		Vector3f[] ring = new Vector3f[faces * 2 + 2];
		for (int i = 0; i <= faces; i++) {
			float ang = Mth.TWO_PI * i / faces, c = Mth.cos(ang), s = Mth.sin(ang);
			ring[i] = new Vector3f(center).add(new Vector3f(right).mul(c * size)).add(new Vector3f(up).mul(s * size * 1.25F));
			ring[faces + 1 + i] = new Vector3f(center).add(new Vector3f(right).mul(c * size * 0.55F)).add(new Vector3f(up).mul(s * size * 0.7F)).add(new Vector3f(front).mul(size * 0.55F));
		}
		Vector3f top = new Vector3f(center).add(new Vector3f(front).mul(size * 0.55F));
		for (int i = 0; i < faces; i++) {
			flat(ring[i], ring[i + 1], ring[faces + 2 + i], ring[faces + 1 + i], front);
			flat(ring[faces + 1 + i], ring[faces + 2 + i], top, top, front);
		}
	}

	private void flat(Vector3f p, Vector3f q, Vector3f r, Vector3f s, Vector3f front) {
		a.set(q).sub(p);
		b.set(r).sub(p);
		a.cross(b, n).normalize();
		if (n.dot(front) < 0) n.negate();
		Vector3f[] all = {p, q, r, s};
		for (int i = 0; i < 4; i++) {
			place(a.set(all[i]), b.set(n));
			vertex(a, b, i == 1 || i == 2 ? 0.8F : 0.2F, i > 1 ? 0.8F : 0.2F);
		}
	}
}
