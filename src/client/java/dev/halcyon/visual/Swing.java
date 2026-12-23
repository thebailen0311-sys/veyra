package dev.halcyon.visual;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.halcyon.core.Category;
import dev.halcyon.core.Module;
import dev.halcyon.core.Modules;
import dev.halcyon.core.Setting;
import dev.halcyon.core.Theme;
import dev.halcyon.render.World3D;
import java.util.ArrayDeque;
import net.minecraft.world.phys.Vec3;

/** How your own hand swings, and the light the blade leaves behind. Hits land exactly when they always did. */
public final class Swing extends Module {
	private static Swing self;
	/** Time, then place (right, up, back) and turn (x, y, z in degrees); every move starts and ends at rest. */
	private static final float[][] SWEEP = {{0.14F, 0.18F, 0.10F, 0.05F, 8, -30, -34}, {0.42F, -0.78F, 0.02F, -0.22F, -58, 40, 78}, {0.55F, -0.84F, -0.06F, -0.18F, -60, 44, 86}},
		BACK = {{0.14F, -0.55F, 0.06F, -0.05F, -40, 40, 70}, {0.42F, 0.28F, 0.08F, -0.30F, -62, -46, -58}, {0.55F, 0.34F, 0.02F, -0.24F, -60, -50, -64}},
		RISE = {{0.16F, 0.05F, -0.34F, 0.05F, -96, 0, -30}, {0.42F, -0.32F, 0.42F, -0.25F, 6, 12, 38}, {0.55F, -0.34F, 0.46F, -0.20F, 14, 12, 40}},
		SLAM = {{0.26F, -0.08F, 0.42F, 0.16F, 46, 0, 4}, {0.46F, -0.22F, -0.24F, -0.40F, -104, 0, 10}, {0.62F, -0.22F, -0.28F, -0.38F, -108, 0, 10}},
		STAB = {{0.18F, 0.02F, 0.04F, 0.28F, -66, 0, 0}, {0.38F, -0.30F, 0.16F, -0.78F, -84, 8, 0}, {0.54F, -0.30F, 0.16F, -0.74F, -84, 8, 0}},
		FLIP = {{0.25F, -0.08F, 0.16F, -0.10F, -90, 0, 0}, {0.50F, -0.18F, 0.22F, -0.20F, -180, 0, 0}, {0.75F, -0.10F, 0.12F, -0.10F, -270, 0, 0}, {1, 0, 0, 0, -360, 0, 0}},
		SAW = {{0.25F, -0.20F, 0.10F, -0.20F, -40, 0, 90}, {0.50F, -0.34F, 0.14F, -0.34F, -60, 0, 180}, {0.75F, -0.20F, 0.08F, -0.20F, -40, 0, 270}, {1, 0, 0, 0, 0, 0, 360}},
		TOSS = {{0.25F, -0.05F, 0.40F, -0.05F, -180, 0, 0}, {0.50F, -0.10F, 0.58F, -0.10F, -360, 0, 0}, {0.75F, -0.05F, 0.36F, -0.05F, -540, 0, 0}, {1, 0, 0, 0, -720, 0, 0}},
		REAP = {{0.20F, 0.30F, 0.36F, 0.10F, 30, -50, -48}, {0.46F, -0.80F, -0.30F, -0.30F, -96, 58, 60}, {0.62F, -0.86F, -0.36F, -0.24F, -100, 62, 66}},
		PUNCH = {{0.20F, -0.06F, 0.05F, -0.22F, -14, 0, 4}, {0.45F, 0, 0.01F, 0.05F, 5, 0, 0}},
		ORBIT = {{0.25F, -0.40F, 0.30F, -0.25F, -45, 90, 20}, {0.50F, -0.95F, 0.05F, -0.30F, -70, 180, 0}, {0.75F, -0.45F, -0.22F, -0.20F, -45, 270, -20}, {1, 0, 0, 0, 0, 360, 0}};
	private static final float[][][] MOVES = {SWEEP, BACK, RISE, SLAM, STAB, FLIP, SAW, TOSS, REAP, PUNCH, ORBIT};
	/** Which way the light runs for each move, in degrees; 999 is a thrust. */
	private static final float[] ROLL = {168, -12, 68, -90, 999, -90, 180, -90, -145, 999, 180};
	private static final int[] COMBO = {0, 1, 8, 2, 3}, CROSS = {0, 1};

	private final Setting.Choice style = choice("Animation", "", 0, "Combo", "Left and right", "Sweep", "Backhand", "Uppercut", "Slam", "Stab", "Flip", "Buzz saw", "Toss", "Reaper", "Punch", "Orbit", "Vanilla");
	private final Setting.Range time = range("Length", "How long one swing takes on your screen", 340, 120, 900, 20, " ms");
	private final Setting.Range much = range("Strength", "", 100, 20, 150, 5, "%");
	private final Setting.Toggle steady = toggle("No dip", "The item stays up while the attack meter fills", true);
	private final Setting.Range side = range("Hand sideways", "", 0, -50, 50, 2, "");
	private final Setting.Range high = range("Hand height", "", 0, -50, 50, 2, "");
	private final Setting.Range deep = range("Hand distance", "", 0, -50, 50, 2, "");
	private final Setting.Range size = range("Item size", "", 100, 40, 160, 5, "%");
	private final Setting.Toggle slash = toggle("Slash light", "A crescent of light behind the blade", true);
	private final Setting.Tint tint = when(tint("Slash colour", "", 2), () -> slash.on);
	private final Setting.Range wide = when(range("Slash size", "", 1, 0.5, 2, 0.1, "×"), () -> slash.on);
	private final Setting.Toggle flying = when(toggle("Flying slash", "Full hits send the crescent off", true), () -> slash.on);

	private static final class Hand {
		long start;
		float last;
		int move, turn;
	}

	private record Arc(Vec3 at, Vec3 front, Vec3 along, double born, boolean flies, boolean thrust) {
	}

	private final Hand right = new Hand(), left = new Hand();
	private final ArrayDeque<Arc> arcs = new ArrayDeque<>();
	private double lastArc;

	private Swing() {
		super("Swing Style", "Your own swing animations, item position and light behind the blade", Category.VISUALS, false);
		bold();
		self = this;
	}

	static void register() {
		Modules.add(new Swing());
	}

	private static double now() {
		return System.nanoTime() / 1.0E9;
	}

	/** Moves the hand; false leaves it to the game. */
	public static boolean swing(PoseStack pose, float vanilla, int k) {
		Swing s = self;
		if (s == null || !s.enabled()) return false;
		Hand h = k > 0 ? s.right : s.left;
		long t = System.nanoTime();
		if (vanilla > 0 && (h.last == 0 || vanilla < h.last - 0.02F)) {
			h.start = t;
			int i = s.style.index;
			h.move = i == 13 ? -1 : i == 0 ? COMBO[h.turn++ % COMBO.length] : i == 1 ? CROSS[h.turn++ % 2] : i - 2;
			if (s.slash.on && mc.player != null && !mc.player.getMainHandItem().isEmpty()) s.arc(h.move < 0 ? 0 : h.move, k);
		}
		h.last = vanilla;
		if (s.style.index == 13 || h.move < 0) return false;
		float p = (t - h.start) / 1.0E6F / s.time.f();
		if (p >= 1) return true;
		move(pose, MOVES[h.move], p, k, s.much.f() / 100);
		return true;
	}

	private static void move(PoseStack pose, float[][] keys, float p, int k, float much) {
		float[] a = null, b = null;
		for (float[] key : keys) {
			if (p < key[0]) {
				b = key;
				break;
			}
			a = key;
		}
		float from = a == null ? 0 : a[0], to = b == null ? 1 : b[0], u = (p - from) / Math.max(0.001F, to - from);
		boolean turns = keys[keys.length - 1][0] == 1;
		// Whole turns run evenly; strikes snap out and settle back softly.
		if (!turns) u = b == null ? u * u * (3 - 2 * u) : a == null ? u * (2 - u) : 1 - (1 - u) * (1 - u) * (1 - u);
		float[] v = new float[6];
		for (int i = 0; i < 6; i++) {
			float x = a == null ? 0 : a[i + 1], y = b == null ? 0 : b[i + 1];
			v[i] = (x + (y - x) * u) * (turns && i > 2 ? 1 : much);
		}
		pose.translate(v[0] * k, v[1], v[2]);
		pose.mulPose(Axis.YP.rotationDegrees(v[4] * k));
		pose.mulPose(Axis.ZP.rotationDegrees(v[5] * k));
		pose.mulPose(Axis.XP.rotationDegrees(v[3]));
	}

	/** How far the item has sunk while the meter fills. */
	public static float dip(float vanilla) {
		return self != null && self.enabled() && self.steady.on ? 0 : vanilla;
	}

	/** Your own place and size for the item. */
	public static void hold(PoseStack pose, int k) {
		Swing s = self;
		if (s == null || !s.enabled()) return;
		if (s.side.get() != 0 || s.high.get() != 0 || s.deep.get() != 0) pose.translate(k * s.side.f() / 100, s.high.f() / 100, -s.deep.f() / 100);
		if (s.size.get() != 100) pose.scale(s.size.f() / 100, s.size.f() / 100, s.size.f() / 100);
	}

	// ---- the light ----

	private void arc(int move, int k) {
		if (now() - lastArc < 0.09) return;
		lastArc = now();
		double yaw = Math.toRadians(mc.player.getYRot()), roll = Math.toRadians(ROLL[move] == 999 ? 0 : k > 0 ? ROLL[move] : 180 - ROLL[move]);
		Vec3 front = mc.player.getLookAngle(), side = new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw)), up = side.cross(front);
		if (arcs.size() > 6) arcs.removeFirst();
		arcs.add(new Arc(mc.player.getEyePosition().add(0, -0.22, 0), front, side.scale(Math.cos(roll)).add(up.scale(Math.sin(roll))), now(), flying.on && mc.player.getAttackStrengthScale(0.5F) > 0.92F, ROLL[move] == 999));
	}

	static void render() {
		Swing s = self;
		if (s == null || s.arcs.isEmpty()) return;
		double t = now();
		s.arcs.removeIf(a -> t - a.born > (a.flies ? 0.62 : 0.34));
		for (Arc a : s.arcs) s.draw(a, t - a.born);
	}

	private void draw(Arc a, double age) {
		double r = 2.3 * wide.get(), life = a.flies ? 0.62 : 0.34, fade = Math.pow(1 - age / life, 1.3), head = Math.min(1, age / 0.11);
		head = 1 - (1 - head) * (1 - head);
		Vec3 c = a.at.add(a.front.scale(a.flies ? Math.max(0, age - 0.07) * 24 : 0));
		if (a.thrust) {
			Vec3 up = a.along.cross(a.front);
			for (int ring = 0; ring < 2; ring++) {
				double rr = (0.18 + age * (1.6 + ring)) * wide.get(), far = 1.3 + ring * 0.7 + age * 5;
				for (int i = 0; i < 28; i++) {
					double q = Math.PI * 2 * i / 28;
					Vec3 p = c.add(a.front.scale(far)).add(a.along.scale(Math.cos(q) * rr)).add(up.scale(Math.sin(q) * rr));
					World3D.point(p.x, p.y, p.z, 0.05, Theme.alpha(tint.at(ring), (float) fade));
				}
				World3D.finish(true);
			}
			return;
		}
		double open = 1.25;
		int n = 26;
		for (int layer = 0; layer < 2; layer++) {
			double thick = layer == 0 ? 0.85 : 0.16, out = layer == 0 ? r : r * 1.02;
			double[] was = null;
			int old = 0;
			for (int i = 0; i <= n; i++) {
				double part = i / (double) n * head, q = -open + 2 * open * part, body = Math.pow(Math.sin(Math.PI * Math.min(0.999, part * 0.92 + 0.04)), 0.7) * thick;
				Vec3 dir = a.front.scale(Math.cos(q) * 0.92).add(a.along.scale(Math.sin(q)));
				Vec3 o = c.add(dir.scale(out)), in = c.add(dir.scale(out - body * wide.get()));
				double[] now = {o.x, o.y, o.z, in.x, in.y, in.z, part * 3};
				int colour = Theme.alpha(layer == 1 ? Theme.mix(tint.at((float) part), 0xFFFFFFFF, 0.7F) : tint.at((float) part), (float) (fade * (0.25 + 0.75 * part / Math.max(0.01, head))));
				if (was != null) World3D.blade(was, old, now, colour);
				was = now;
				old = colour;
			}
		}
		Vec3 lit = c.add(a.front.scale(r * 0.9));
		World3D.light(lit.x, lit.y, lit.z, 7, tint.a(), 2.4 * fade);
	}
}
