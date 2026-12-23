package dev.halcyon.cosmetic;

import net.minecraft.util.Mth;
import org.joml.Vector3f;

/** What the cosmetics look like. All of it is curves: no boxes anywhere. */
final class Parts {
	private Parts() {
	}

	private static Vector3f v(float x, float y, float z) {
		return new Vector3f(x, y, z);
	}

	private static float smooth(float a, float b, float x) {
		float t = Mth.clamp((x - a) / (b - a), 0, 1);
		return t * t * (3 - 2 * t);
	}

	/** Cubic curve through four control points, sampled evenly. */
	private static Vector3f[] curve(int n, Vector3f p0, Vector3f p1, Vector3f p2, Vector3f p3) {
		Vector3f[] out = new Vector3f[n];
		for (int i = 0; i < n; i++) out[i] = bezier((float) i / (n - 1), p0, p1, p2, p3);
		return out;
	}

	private static Vector3f bezier(float t, Vector3f p0, Vector3f p1, Vector3f p2, Vector3f p3) {
		float s = 1 - t, a = s * s * s, b = 3 * s * s * t, c = 3 * s * t * t, d = t * t * t;
		return v(p0.x * a + p1.x * b + p2.x * c + p3.x * d, p0.y * a + p1.y * b + p2.y * c + p3.y * d, p0.z * a + p1.z * b + p2.z * c + p3.z * d);
	}

	/** How a wing stands at one moment. */
	record WingPose(float open, float beat, float force, float time) {
		/** Folds and flaps by bending the span: near the body first, the tip a little later. */
		Sculpt.Warp warp(int side) {
			float fold = 1 - open;
			float a0 = 0.34F + fold * 0.62F + Mth.sin(beat) * force * 0.75F;
			float a1 = 0.16F + fold * 0.42F + Mth.sin(beat - 0.8F) * force * 0.55F, a2 = -0.18F + fold * 0.34F + Mth.sin(beat - 1.6F) * force * 0.85F;
			int n = 28;
			float step = 2.4F / n;
			float[] xs = new float[n + 2], zs = new float[n + 2], angles = new float[n + 2];
			for (int i = 0; i <= n; i++) {
				float x = i * step;
				angles[i] = a0 + a1 * smooth(0.25F, 0.8F, x) + a2 * smooth(0.8F, 1.9F, x);
				xs[i + 1] = xs[i] + Mth.cos(angles[i]) * step;
				zs[i + 1] = zs[i] + Mth.sin(angles[i]) * step;
			}
			angles[n + 1] = angles[n];
			float roll = Mth.sin(beat + 0.4F) * force * 0.38F - fold * 0.20F, cr = Mth.cos(roll), sr = Mth.sin(roll);
			return p -> {
				float x = Math.max(0, p.x), f = Math.min(n - 0.001F, x / step), k = f - (int) f;
				int i = (int) f;
				float ang = Mth.lerp(k, angles[i], angles[i + 1]), off = p.z, y = p.y;
				float px = Mth.lerp(k, xs[i], xs[i + 1]) - Mth.sin(ang) * off + Math.min(0, p.x), pz = Mth.lerp(k, zs[i], zs[i + 1]) + Mth.cos(ang) * off;
				p.set(side * (px * cr - y * sr + 0.05F), px * sr + y * cr, pz);
			};
		}
	}

	private static final float[] FAN = {-4, -47, -75, -97}, LENGTH = {1.12F, 1.32F, 1.48F, 1.30F};

	private static Vector3f arm(float t) {
		return bezier(t, v(0, 0, 0), v(0.22F, 0.42F, 0), v(0.62F, 0.36F, -0.02F), v(0.92F, 0.62F, 0));
	}

	/** A finger, bowed outward; folding gathers the fan. */
	private static Vector3f finger(int i, float t, float open) {
		Vector3f wrist = arm(1);
		double ang = Math.toRadians(Mth.lerp((1 - open) * 0.62F, FAN[i], -88));
		float c = (float) Math.cos(ang), s = (float) Math.sin(ang), len = LENGTH[i], bow = Mth.sin(t * Mth.PI) * (0.13F - i * 0.035F) - t * t * 0.09F;
		return wrist.add(c * len * t - s * bow, s * len * t + c * bow, Mth.sin(t * Mth.PI) * 0.05F);
	}

	private static void finger(int i, float t, Vector3f wrist, float[] cos, float[] sin, Vector3f into) {
		float c = cos[i], s = sin[i], len = LENGTH[i], bow = Mth.sin(t * Mth.PI) * (0.13F - i * 0.035F) - t * t * 0.09F;
		into.set(wrist).add(c * len * t - s * bow, s * len * t + c * bow, Mth.sin(t * Mth.PI) * 0.05F);
	}

	/** Bones and claws: tapered, thicker at the joints. */
	static void wingBones(Sculpt s, WingPose pose, int side) {
		s.warp = pose.warp(side);
		Vector3f across = v(0, 0, 1);
		s.around = 0.20F;
		Vector3f[] path = new Vector3f[16];
		for (int i = 0; i < 16; i++) path[i] = arm(i / 15F);
		Sculpt.Radius upper = t -> 0.062F - 0.026F * t + 0.012F * bump(t, 0.52F, 0.07F) + 0.017F * bump(t, 1, 0.08F);
		s.tube(path, 16, 14, upper, t -> upper.at(t) * 0.92F, across, 0.9F);
		for (int f = 0; f < 4; f++) {
			for (int i = 0; i < 16; i++) path[i] = finger(f, i / 15F, pose.open);
			Sculpt.Radius r = t -> 0.031F * (1 - t * 0.86F) + 0.0075F * bump(t, 0.36F, 0.035F) + 0.005F * bump(t, 0.68F, 0.03F) + 0.012F * bump(t, 0, 0.06F);
			s.tube(path, 16, 10, r, r, across, 1.0F);
		}
	}

	static void wingClaws(Sculpt s, WingPose pose, int side) {
		s.warp = pose.warp(side);
		Vector3f w = arm(1);
		s.tube(curve(9, v(w.x - 0.01F, w.y, -0.01F), v(w.x - 0.05F, w.y + 0.10F, -0.02F), v(w.x + 0.01F, w.y + 0.19F, -0.03F), v(w.x + 0.10F, w.y + 0.21F, -0.03F)), 9, 10, t -> 0.030F * (1 - t) + 0.001F, t -> 0.024F * (1 - t) + 0.001F, v(0, 0, 1), 0.6F);
		Vector3f e = arm(0.5F);
		s.tube(curve(7, v(e.x, e.y + 0.02F, 0), v(e.x - 0.02F, e.y + 0.07F, 0), v(e.x, e.y + 0.11F, 0), v(e.x + 0.05F, e.y + 0.13F, 0)), 7, 8, t -> 0.018F * (1 - t) + 0.001F, t -> 0.016F * (1 - t) + 0.001F, v(0, 0, 1), 0.4F);
	}

	private static float bump(float t, float at, float width) {
		float d = (t - at) / width;
		return (float) Math.exp(-d * d);
	}

	/** Skin stretched between the fingers. It sags, billows with the beat, and hangs in arcs between the tips. */
	static void wingSkin(Sculpt s, WingPose pose, int side) {
		s.warp = pose.warp(side);
		float press = Mth.cos(pose.beat) * pose.force;
		// What all points share is worked out once.
		Vector3f wrist = arm(1), none = v(0, 0, 0), a = v(0, 0, 0), b = v(0, 0, 0), line = v(0, 0, 0);
		float[] cos = new float[4], sin = new float[4];
		for (int i = 0; i < 4; i++) {
			double ang = Math.toRadians(Mth.lerp((1 - pose.open) * 0.62F, FAN[i], -88));
			cos[i] = (float) Math.cos(ang);
			sin[i] = (float) Math.sin(ang);
		}
		for (int panel = 0; panel < 4; panel++) {
			int f = panel;
			s.surface(14, 11, panel * 0.25F, panel * 0.25F + 0.25F, 0, 1, (u, vv, p) -> {
				float scallop = f == 3 ? 0.20F : 0.24F, t = vv * (1 - scallop * Mth.sin(u * Mth.PI) * (0.92F + 0.08F * Mth.sin(u * 19)));
				finger(f, t, wrist, cos, sin, a);
				if (f < 3) finger(f + 1, t, wrist, cos, sin, b);
				else b.set(0.02F, -0.86F * t, 0.02F);
				a.lerp(b, u);
				if (f == 3) {
					// The top of this piece follows the arm back to the shoulder.
					Vector3f on = arm(1 - u);
					line.set(wrist).lerp(none, u);
					a.add(on.sub(line).mul((1 - t) * (1 - t)));
				}
				float belly = Mth.sin(u * Mth.PI) * Mth.sin(Math.min(1, t * 1.05F) * Mth.PI * 0.72F);
				a.z += belly * (0.10F + 0.05F * (1 - pose.open) + press * 0.20F) + Mth.sin(u * 9 + t * 7 + pose.time * 0.11F) * 0.006F * t;
				p.set(a);
			});
		}
		// The small sail in front of the elbow.
		s.surface(6, 10, 0.05F, 0.45F, 0.1F, 0.4F, (u, vv, p) -> {
			Vector3f on = arm(u), chord = v(0, 0, 0).lerp(arm(1), u);
			chord.y += Mth.sin(u * Mth.PI) * 0.13F;
			p.set(on.lerp(chord, vv));
			p.z -= Mth.sin(vv * Mth.PI) * 0.02F;
		});
	}

	/** Rows of single feathers, each a curved blade: long flight feathers below, short ones overlapping on top. */
	static void feathers(Sculpt s, WingPose pose, int side) {
		s.warp = pose.warp(side);
		int[] counts = {15, 15, 17, 19};
		float[] reach = {1.18F, 0.72F, 0.44F, 0.24F}, width = {0.225F, 0.200F, 0.165F, 0.135F};
		for (int row = 0; row < 4; row++) {
			for (int i = 0; i < counts[row]; i++) {
				float t = (i + 0.5F) / counts[row], own = Mth.frac(i * 0.618F + row * 0.37F);
				Vector3f root = arm(t * 0.98F);
				if (t > 0.86F) root.add((t - 0.86F) * 1.1F, -(t - 0.86F) * 0.35F, 0);
				float spread = Mth.lerp(1 - pose.open, (float) Math.pow(t, 1.7), (float) Math.pow(t, 1.7) * 0.42F);
				double ang = Math.toRadians(-97 + spread * 88 + (own - 0.5F) * 3);
				float len = reach[row] * (0.70F + 0.42F * Mth.sin(Mth.PI * (0.12F + 0.68F * t))) * (0.95F + own * 0.08F), wide = width[row];
				float c = (float) Math.cos(ang), n = (float) Math.sin(ang), lift = -0.012F - row * 0.017F + i * 0.0011F, droop = 0.10F * len;
				int shade = Math.round(255 * (0.90F + 0.10F * own - (row == 0 ? 0.05F : 0)));
				s.color = 0xFF000000 | shade << 16 | shade << 8 | shade;
				s.surface(8, 4, 0, 1, 0, 1, (u, vv, p) -> {
					float across = (u - 0.5F) * wide, along = vv * len, curl = vv * vv * droop;
					// Arched across the shaft and curving along its length.
					p.set(root.x + c * along - n * across - n * curl * 0.35F, root.y + n * along + c * across + c * curl * 0.35F - 0.02F, lift + (0.25F - (u - 0.5F) * (u - 0.5F)) * -0.05F + curl * 0.45F + Mth.sin(pose.time * 0.09F + t * 5) * 0.012F * vv);
				});
			}
		}
		s.color = 0xFFF0ECE4;
		Vector3f[] path = new Vector3f[14];
		for (int i = 0; i < 14; i++) path[i] = arm(i / 13F);
	}

	// ---- head ----

	static void horns(Sculpt s, boolean ram) {
		s.around = 0.5F;
		for (int side = -1; side <= 1; side += 2) {
			int n = ram ? 44 : 34;
			Vector3f[] path = new Vector3f[n];
			for (int i = 0; i < n; i++) {
				float t = i / (n - 1F);
				if (ram) {
					// Out of the temple, back, down and forward again.
					float a = 0.5F - t * 5.3F, r = 0.255F * (1 - 0.50F * t);
					path[i] = v(side * (0.17F + 0.05F * smooth(0, 0.12F, t) + 0.20F * t * t), -0.13F + Mth.sin(a + 1.2F) * r, 0.03F + Mth.cos(a + 1.2F) * -r * 0.95F + 0.04F);
				} else path[i] = bezier(t, v(side * 0.13F, -0.05F, -0.15F), v(side * 0.33F, 0.10F, -0.24F), v(side * 0.36F, 0.42F, -0.10F), v(side * 0.13F, 0.62F, -0.20F));
			}
			float base = ram ? 0.088F : 0.068F, rings = ram ? 150 : 88;
			Sculpt.Radius r = t -> base * (float) Math.pow(1 - t * 0.985F, 0.8) * (1 + (0.055F + 0.03F * Mth.sin(t * 37)) * (1 - t) * (float) Math.pow(0.5 + 0.5 * Mth.sin(t * rings), 2));
			s.tube(path, n, 18, r, t -> r.at(t) * (ram ? 0.78F : 0.88F), v(1, 0, 0), ram ? 1.6F : 1);
		}
	}

	private static float crest(float a) {
		float big = (float) Math.pow(Math.abs(Mth.cos(a * 4)), 7), small = (float) Math.pow(Math.abs(Mth.sin(a * 4)), 9);
		return 0.105F + 0.125F * big + 0.045F * small;
	}

	static void crown(Sculpt s) {
		// The band leans outward; inside and outside are separate walls joined along the top.
		for (int wall = 0; wall < 2; wall++) {
			boolean outer = wall == 0;
			s.surface(8, 112, 0, 6, 0, 1, (u, vv, p) -> {
				float a = (outer ? -u : u) * Mth.TWO_PI, h = crest(a) * vv, r = (outer ? 0.300F : 0.284F) + h * 0.20F;
				p.set(Mth.sin(a) * r, h - 0.02F, Mth.cos(a) * r);
			});
		}
		s.surface(1, 112, 0, 6, 0, 0.05F, (u, vv, p) -> {
			float a = -u * Mth.TWO_PI, h = crest(a), r = Mth.lerp(vv, 0.300F, 0.284F) + h * 0.20F;
			p.set(Mth.sin(a) * r, h - 0.02F, Mth.cos(a) * r);
		});
		for (float[] hoop : new float[][] {{-0.012F, 0.300F, 0.016F}, {0.066F, 0.314F, 0.010F}}) {
			Vector3f[] path = new Vector3f[65];
			for (int i = 0; i < 65; i++) path[i] = v(Mth.sin(i * Mth.TWO_PI / 64) * hoop[1], hoop[0], Mth.cos(i * Mth.TWO_PI / 64) * hoop[1]);
			s.tube(path, 65, 10, t -> hoop[2], t -> hoop[2], v(0, 1, 0), 8);
		}
		for (int i = 0; i < 8; i++) {
			float a = i * Mth.PI / 4, h = crest(a), r = 0.292F + h * 0.20F;
			s.ball(Mth.sin(a) * r, h - 0.005F, Mth.cos(a) * r, 0.022F, 0.022F, 0.022F, 8, 12);
		}
	}

	static void gems(Sculpt s) {
		for (int i = 0; i < 16; i++) {
			float a = i * Mth.PI / 8, h = 0.028F, r = 0.303F + h * 0.2F;
			Vector3f front = v(Mth.sin(a), 0.1F, Mth.cos(a)).normalize(), right = v(Mth.cos(a), 0, -Mth.sin(a));
			boolean big = i % 2 == 0;
			s.color = big ? 0xFFFFFFFF : 0xFF7FB4FF;
			s.stone(v(Mth.sin(a) * r, h, Mth.cos(a) * r), right, v(0, 1, 0), front, big ? 0.027F : 0.014F, 8);
		}
	}

	// ---- tail ----

	static void tail(Sculpt s, float time, float step, float move, float sway) {
		int n = 34;
		s.around = 0.28F;
		Vector3f[] path = new Vector3f[n];
		Vector3f at = v(0, 0, 0);
		float len = 1.45F / (n - 1);
		for (int i = 0; i < n; i++) {
			path[i] = v(at.x, at.y, at.z);
			float t = i / (n - 1F);
			// Falls from the back, then curls up; the swing travels down it like a wave.
			float pitch = -0.95F + move * 0.55F + smooth(0.25F, 1, t) * (1.75F - move * 0.6F) + (Mth.sin(time * 0.13F - t * 4) * 0.20F + Mth.sin(time * 0.31F - t * 6) * 0.07F * t) * sway;
			float yaw = (Mth.sin(time * 0.12F - t * 4.2F) * (0.24F + t * 0.85F) + Mth.sin(step - t * 3) * 0.35F * move) * sway;
			at.add(Mth.sin(yaw) * len, Mth.sin(pitch) * len * Mth.cos(yaw), Mth.cos(pitch) * len * Mth.cos(yaw));
		}
		Sculpt.Radius r = t -> 0.070F * (float) Math.pow(1 - t, 0.75) + 0.014F;
		s.tube(path, n, 16, r, t -> r.at(t) * 0.92F, v(1, 0, 0), 1.1F);
		// The spade: the last stretch flares out flat and runs to a point.
		Vector3f dir = v(0, 0, 0).add(path[n - 1]).sub(path[n - 3]).normalize();
		int m = 20;
		Vector3f[] blade = new Vector3f[m];
		for (int i = 0; i < m; i++) {
			float t = i / (m - 1F);
			blade[i] = v(path[n - 2].x + dir.x * t * 0.34F, path[n - 2].y + dir.y * t * 0.34F + t * t * 0.03F, path[n - 2].z + dir.z * t * 0.34F);
		}
		s.tube(blade, m, 20, t -> 0.012F + 0.125F * (float) Math.pow(Mth.sin(Mth.PI * (float) Math.pow(t, 0.55)), 1.25) * (1 - t * 0.25F), t -> 0.014F + 0.018F * Mth.sin(Mth.PI * t) - 0.012F * t, v(1, 0, 0), 0.3F);
	}
}
