package dev.halcyon.visual;

import dev.halcyon.core.Category;
import dev.halcyon.core.Module;
import dev.halcyon.core.Modules;
import dev.halcyon.core.Setting;
import dev.halcyon.render.Post;
import dev.halcyon.render.Projection;
import net.minecraft.world.phys.Vec3;

/** Bends the finished picture: shockwaves, a black hole, drawn impact frames and speed lines. */
public final class Impact extends Module {
	private static Impact self;
	private final Setting.Range power = range("Strength", "", 100, 20, 200, 10, "%");
	private final Setting.Toggle crits = toggle("Crits", "A small ripple on critical hits", true);
	private final Setting.Toggle smashes = toggle("Mace smashes", "A wave that bends everything behind it", true);
	private final Setting.Choice kill = choice("Kill", "What happens where an opponent falls", 0, "Black hole", "Shockwave", "Nothing");
	private final Setting.Toggle frames = toggle("Impact frame", "Two inked frames on smashes and kills, like in an anime", true);
	private final Setting.Toggle speed = toggle("Speed lines", "While you dive, dash or fly fast", true);
	private final Setting.Toggle split = toggle("Colour split", "Red and blue drift apart for a moment", true);

	private final double[][] rings = new double[3][];
	private int next;
	private double[] hole;
	private double hit = -10, strong, lines;

	private Impact() {
		super("Impact", "Hits bend the screen: shockwaves, black holes, impact frames, speed lines", Category.VISUALS, true);
		bold();
		self = this;
	}

	static void register() {
		Modules.add(new Impact());
	}

	private static double now() {
		return System.nanoTime() / 1.0E9;
	}

	static void ring(Vec3 at, double much) {
		if (self == null || !self.enabled()) return;
		self.rings[self.next++ % 3] = new double[] {at.x, at.y, at.z, now(), much};
	}

	static void hit(Vec3 at, boolean smash, boolean crit) {
		Impact s = self;
		if (s == null || !s.enabled() || !(smash ? s.smashes.on : crit && s.crits.on)) return;
		ring(at, smash ? 1.3 : 0.45);
		s.hit = now();
		s.strong = smash ? 1 : 0.3;
	}

	static void kill(Vec3 at) {
		Impact s = self;
		if (s == null || !s.enabled() || s.kill.index == 2) return;
		s.hit = now();
		s.strong = 1;
		if (s.kill.index == 0) s.hole = new double[] {at.x, at.y + 1.1, at.z, now()};
		else ring(at.add(0, 1, 0), 1.6);
	}

	/** After everything in the world is drawn. */
	public static void apply() {
		Impact s = self;
		if (s == null || !s.enabled() || mc.player == null) return;
		double t = now(), much = s.power.get() / 100, since = t - s.hit;
		float[] v = new float[24];
		boolean any = false;
		for (int i = 0; i < 3; i++) {
			double[] r = s.rings[i];
			if (r == null) continue;
			double age = (t - r[3]) / 0.75;
			if (age >= 1) {
				s.rings[i] = null;
				continue;
			}
			any |= spot(v, i * 4, new Vec3(r[0], r[1], r[2]), 7 * r[4] * (1 - Math.pow(1 - age, 3)), (1 - age) * (1 - age) * r[4] * much);
		}
		if (s.hole != null) {
			double age = (t - s.hole[3]) / 1.7;
			if (age >= 1) {
				ring(new Vec3(s.hole[0], s.hole[1], s.hole[2]), 1.5);
				s.hole = null;
			} else {
				double grown = Math.min(1, age * 5) * (age > 0.85 ? (1 - age) / 0.15 : 1);
				any |= spot(v, 12, new Vec3(s.hole[0], s.hole[1], s.hole[2]), 1.0 * grown * (1 + 0.04 * Math.sin(t * 30)), grown);
			}
		}
		double fast = s.speed.on ? Math.min(1, Math.max(0, mc.player.getDeltaMovement().length() - 0.75) * 0.9) : 0;
		s.lines += (fast - s.lines) * 0.08;
		var main = mc.getWindow();
		double punch = Math.max(0, 1 - since / 0.28) * s.strong;
		v[16] = (float) main.getWidth() / Math.max(1, main.getHeight());
		v[17] = (float) (s.split.on ? punch * 0.010 * much : 0);
		v[18] = (float) (punch * punch * 0.10 * much);
		v[19] = (float) (s.lines < 0.02 ? 0 : s.lines);
		v[20] = s.frames.on && s.strong >= 1 && since < 0.085 ? since < 0.045 ? 1 : -1 : 0;
		v[21] = (float) (t % 100);
		if (any || punch > 0 || v[19] > 0 || v[20] != 0) Post.bend(v);
	}

	/** Place on screen, radius in screen heights, strength. */
	private static boolean spot(float[] v, int i, Vec3 at, double r, double strength) {
		float[] c = Projection.toScreen(at);
		if (c == null) return false;
		var w = mc.getWindow();
		v[i] = c[0] / w.getGuiScaledWidth();
		v[i + 1] = 1 - c[1] / w.getGuiScaledHeight();
		v[i + 2] = (float) (r / Math.max(1.5, c[2]) * 0.75);
		v[i + 3] = (float) strength;
		return true;
	}
}
