package dev.halcyon.render;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/** Remembers the last world camera so the HUD can place things over 3D positions. */
public final class Projection {
	private static final Matrix4f MATRIX = new Matrix4f(), INVERSE = new Matrix4f();
	private static Vec3 origin = Vec3.ZERO;

	private Projection() {
	}

	public static void capture(Camera camera, Matrix4f projection, Matrix4f view) {
		MATRIX.set(projection).mul(view);
		origin = camera.position();
		MATRIX.invert(INVERSE);
	}

	/** The part of the screen that lights can reach, in pixels from the lower left, or null when that is nothing. */
	static int[] area(float[] lights, int count) {
		var main = Minecraft.getInstance().getWindow();
		float x0 = 1, y0 = 1, x1 = -1, y1 = -1;
		Vector4f v = new Vector4f();
		for (int i = 0; i < count; i++) {
			float r = lights[i * 8 + 3];
			for (int c = 0; c < 8; c++) {
				MATRIX.transform(v.set(lights[i * 8] + ((c & 1) == 0 ? -r : r), lights[i * 8 + 1] + ((c & 2) == 0 ? -r : r), lights[i * 8 + 2] + ((c & 4) == 0 ? -r : r), 1));
				// Reaching behind the camera means it can be anywhere.
				if (v.w <= 0.05F) return new int[] {0, 0, main.getWidth(), main.getHeight()};
				x0 = Math.min(x0, v.x / v.w);
				y0 = Math.min(y0, v.y / v.w);
				x1 = Math.max(x1, v.x / v.w);
				y1 = Math.max(y1, v.y / v.w);
			}
		}
		int left = Math.max(0, (int) ((x0 * 0.5F + 0.5F) * main.getWidth())), low = Math.max(0, (int) ((y0 * 0.5F + 0.5F) * main.getHeight()));
		int right = Math.min(main.getWidth(), (int) Math.ceil((x1 * 0.5F + 0.5F) * main.getWidth())), high = Math.min(main.getHeight(), (int) Math.ceil((y1 * 0.5F + 0.5F) * main.getHeight()));
		return right <= left || high <= low ? null : new int[] {left, low, right - left, high - low};
	}

	static Matrix4f matrix() {
		return MATRIX;
	}

	static Matrix4f inverse() {
		return INVERSE;
	}

	/** Screen rectangle around a box in GUI units: x0, y0, x1, y1, or null when any corner is behind the camera. */
	public static float[] around(net.minecraft.world.phys.AABB box) {
		float[] r = {Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
		for (int i = 0; i < 8; i++) {
			float[] s = toScreen(new Vec3((i & 1) == 0 ? box.minX : box.maxX, (i & 2) == 0 ? box.minY : box.maxY, (i & 4) == 0 ? box.minZ : box.maxZ));
			if (s == null) return null;
			r[0] = Math.min(r[0], s[0]);
			r[1] = Math.min(r[1], s[1]);
			r[2] = Math.max(r[2], s[0]);
			r[3] = Math.max(r[3], s[1]);
		}
		return r;
	}

	/** @return x, y in GUI units and the distance, or null when behind the camera */
	public static float[] toScreen(Vec3 world) {
		Vector4f v = new Vector4f((float) (world.x - origin.x), (float) (world.y - origin.y), (float) (world.z - origin.z), 1);
		MATRIX.transform(v);
		if (v.w <= 0.05F) return null;
		var window = Minecraft.getInstance().getWindow();
		float x = (v.x / v.w * 0.5F + 0.5F) * window.getGuiScaledWidth();
		float y = (0.5F - v.y / v.w * 0.5F) * window.getGuiScaledHeight();
		return new float[] {x, y, v.w};
	}
}
