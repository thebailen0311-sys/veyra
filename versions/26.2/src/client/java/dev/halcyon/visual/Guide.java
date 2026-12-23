package dev.halcyon.visual;

import dev.halcyon.core.Category;
import dev.halcyon.core.Edition;
import dev.halcyon.core.Module;
import dev.halcyon.core.Modules;
import dev.halcyon.core.Setting;
import dev.halcyon.core.Theme;
import dev.halcyon.hud.HudElement;
import dev.halcyon.render.Draw;
import dev.halcyon.render.Projection;
import dev.halcyon.render.Type;
import dev.halcyon.render.World3D;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Shows in the world what a module is doing: whom it has picked, where it aims, what goes where and which step it is on. */
public final class Guide extends Module {
	/** What one module wants shown this frame. It only reads what the module has already decided. */
	public static final class Plan {
		LivingEntity target;
		Vec3 aim;
		String step = "";
		int at, of;
		boolean fall;
		final List<Cell> cells = new ArrayList<>();

		record Cell(BlockPos pos, double tall, int state) {
		}

		private void clear() {
			target = null;
			aim = null;
			step = "";
			at = of = 0;
			fall = false;
			cells.clear();
		}

		private boolean empty() {
			return target == null && aim == null && cells.isEmpty() && !fall;
		}

		private void copy(Plan from) {
			clear();
			target = from.target;
			aim = from.aim;
			step = from.step;
			at = from.at;
			of = from.of;
			fall = from.fall;
			cells.addAll(from.cells);
		}

		public Plan target(LivingEntity e) {
			if (e != null && e.isAlive()) target = e;
			return this;
		}

		public Plan aim(Vec3 point) {
			aim = point;
			return this;
		}

		/** The name of the step, which one it is counted from 0, and how many there are. */
		public Plan step(String name, int now, int all) {
			step = name;
			at = now;
			of = all;
			return this;
		}

		/** Something that goes into this cell. State below 0 is done, 0 is being done now, above 0 comes later. */
		public Plan cell(BlockPos pos, double tall, int state) {
			if (pos != null) cells.add(new Cell(pos, tall, Integer.signum(state)));
			return this;
		}

		/** The way down and the place you land. */
		public Plan falling() {
			fall = true;
			return this;
		}
	}

	private static final class Shown {
		final Module module;
		final Plan plan = new Plan();
		float alpha, age, turn;
		Vec3 aim;

		Shown(Module module) {
			this.module = module;
		}
	}

	private static final Minecraft mc = Minecraft.getInstance();
	private static final Plan FRESH = new Plan();
	private static final List<Shown> ALL = new ArrayList<>();
	private static Guide self;
	private static long last;

	private final Setting.Tint tint = tint("Colour", "", 0);
	private final Setting.Toggle blocks = toggle("Planned blocks", "Where a rail, cart, fire, crystal or anchor goes", true);
	private final Setting.Toggle line = toggle("Aim line", "From you to the point it aims at", true);
	private final Setting.Toggle steps = toggle("Current step", "A small label beside it", true);
	private final Setting.Toggle marks = toggle("Target marker", "", true);
	private final Setting.Range width = range("Line width", "", 1, 0.4, 2.5, 0.1, "×");
	private final Setting.Range power = range("Glow", "", 100, 20, 150, 5, "%");

	private Guide() {
		super("Module Renders", "The look of every module's own \"Show in the world\"", Category.VISUALS, true);
		action("Show all", "", () -> all() ? "Hide for every module" : "Show for every module", () -> {
			boolean on = !all();
			for (Shown s : ALL) s.module.shown.on = on;
		});
	}

	private static boolean all() {
		return !ALL.isEmpty() && ALL.stream().allMatch(s -> s.module.shown.on);
	}

	/** Every module here gets its own switch, off to begin with. */
	public static void register(Module... modules) {
		self = Modules.add(new Guide());
		for (Module m : modules) {
			if (!Modules.all().contains(m)) continue;
			m.showable();
			ALL.add(new Shown(m));
		}
	}

	static void render(float partial) {
		long now = System.nanoTime();
		float dt = Math.min(0.1F, (now - last) / 1.0E9F);
		last = now;
		if (self == null) return;
		for (Shown s : ALL) {
			boolean wanted = self.enabled() && s.module.shown.on && s.module.enabled();
			if (!wanted && s.alpha == 0) continue;
			FRESH.clear();
			if (wanted) s.module.plan(FRESH);
			boolean live = !FRESH.empty();
			if (live) s.plan.copy(FRESH);
			// In at once, out slowly: a cart is down in half a second and you still want to have seen it.
			s.alpha += ((live ? 1 : 0) - s.alpha) * (1 - (float) Math.exp(-(live ? 20 : 3.5F) * dt));
			if (!live && s.alpha < 0.02F) {
				s.alpha = s.age = 0;
				s.aim = null;
				s.plan.clear();
				continue;
			}
			s.age += dt;
			self.draw(s, partial, dt);
		}
	}

	private int ink(float at, double alpha) {
		return Theme.alpha(tint.at(at), (float) Math.min(1, alpha * power.get() / 100));
	}

	private void draw(Shown s, float partial, float dt) {
		LocalPlayer me = mc.player;
		Plan p = s.plan;
		double a = s.alpha;
		s.turn += dt;
		if (marks.on && p.target != null && !p.target.isRemoved() && (!Edition.LEGIT || me.hasLineOfSight(p.target))) target(p.target, partial, a, s);
		if (blocks.on) {
			int i = 0;
			for (Plan.Cell c : p.cells) block(c, a * Mth.clamp(s.age * 9 - i++ * 0.35, 0, 1), s.turn);
		}
		if (line.on && p.aim != null) {
			// Glides between two spots instead of jumping there.
			s.aim = s.aim == null || s.aim.distanceTo(p.aim) > 12 ? p.aim : s.aim.lerp(p.aim, 1 - Math.exp(-24 * dt));
			line(me, s.aim, partial, a, s.turn);
		}
		if (p.fall && !me.onGround() && !me.isFallFlying()) fall(me, partial, a);
	}

	private void block(Plan.Cell c, double a, double t) {
		boolean now = c.state == 0;
		double e = now ? 0.02 + 0.012 * Math.sin(t * 7) : 0.012, x = c.pos.getX(), y = c.pos.getY(), z = c.pos.getZ();
		double k = a * (now ? 1 : c.state > 0 ? 0.42 : 0.24);
		World3D.guide(x - e, y + 0.006, z - e, x + 1 + e, y + c.tall + e, z + 1 + e, ink(0, k), ink(1, k));
		if (!now) return;
		World3D.sigil(x + 0.5, y + 0.03, z + 0.5, 0.46, t * 0.8, ink(0.5F, a * 0.55));
		World3D.light(x + 0.5, y + 0.6, z + 0.5, 3.5, tint.at(0.4F), a * 0.8);
	}

	private void target(LivingEntity e, float partial, double a, Shown s) {
		double x = Mth.lerp(partial, e.xo, e.getX()), y = Mth.lerp(partial, e.yo, e.getY()), z = Mth.lerp(partial, e.zo, e.getZ());
		double h = e.getBbHeight(), w = e.getBbWidth() / 2 + 0.06, in = 1 + 0.6 * Math.exp(-s.age * 9);
		World3D.guide(x - w * in, y + 0.01, z - w * in, x + w * in, y + h + 0.06, z + w * in, ink(0, a * 0.6), ink(1, a * 0.6));
		// A small arrowhead that hangs over them and turns.
		double top = y + h + 0.42 + 0.05 * Math.sin(s.turn * 3);
		World3D.wire(x, top, z, 0.13, s.turn * 1.8, 0, ink(0.6F, a));
		World3D.shock(x, y + 0.03, z, w * 1.5 + 0.25 * (s.turn * 0.8 % 1), ink(0.2F, a * 0.5 * (1 - s.turn * 0.8 % 1)));
	}

	private void line(LocalPlayer me, Vec3 to, float partial, double a, double t) {
		// Starts beside the hand, so it never runs through the middle of the picture.
		Vec3 eye = me.getEyePosition(partial), look = me.getViewVector(partial), side = look.cross(new Vec3(0, 1, 0));
		side = side.lengthSqr() < 1.0E-4 ? new Vec3(1, 0, 0) : side.normalize();
		Vec3 from = eye.add(look.scale(0.7)).add(side.scale(0.38)).add(0, -0.34, 0), way = to.subtract(from);
		double far = way.length(), w = 0.045 * width.get();
		if (far < 0.4) return;
		int n = (int) Mth.clamp(far * 3, 8, 40);
		for (int i = 0; i <= n; i++) {
			double k = (double) i / n, pulse = Math.pow(0.5 + 0.5 * Math.cos((k * far * 0.35 - t * 1.6) * Math.PI * 2), 6);
			Vec3 at = from.add(way.scale(k)).add(0, Math.sin(k * Math.PI) * Math.min(0.12, far * 0.02), 0);
			World3D.point(at.x, at.y, at.z, w * (0.7 + 0.8 * pulse), ink((float) k, a * Math.min(1, k * 5) * (0.35 + 0.65 * pulse)));
		}
		World3D.finish(false);
		World3D.orb(to.x, to.y, to.z, 0.12 * width.get(), ink(1, a));
		World3D.reticle(to.x, to.y, to.z, 0.13 + 0.02 * Math.sin(t * 6), t * 0.9, ink(0.8F, a));
	}

	/** The game's own fall: gravity, then drag. */
	private void fall(LocalPlayer me, float partial, double a) {
		Vec3 pos = me.getPosition(partial), v = me.getDeltaMovement();
		World3D.point(pos.x, pos.y + 0.1, pos.z, 0.03, ink(0, 0));
		for (int i = 0; i < 70; i++) {
			Vec3 next = pos.add(v);
			HitResult hit = mc.level.clip(new ClipContext(pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, me));
			boolean lands = hit.getType() != HitResult.Type.MISS;
			pos = lands ? hit.getLocation() : next;
			World3D.point(pos.x, pos.y + 0.05, pos.z, 0.05 * width.get(), ink(i / 30F, a * Math.min(0.8, i * 0.16)));
			if (lands) {
				World3D.sigil(pos.x, pos.y + 0.04, pos.z, 0.6, i * 0.02, ink(1, a * 0.8));
				break;
			}
			v = new Vec3(v.x * 0.91, (v.y - 0.08) * 0.98, v.z * 0.91);
		}
		World3D.finish(false);
	}

	static void overlay(Draw d, float partial) {
		if (self == null || !self.steps.on) return;
		for (Shown s : ALL) {
			Plan p = s.plan;
			if (s.alpha < 0.05F || p.step.isEmpty()) continue;
			Vec3 at = null;
			for (Plan.Cell c : p.cells) if (at == null || c.state == 0) at = new Vec3(c.pos.getX() + 0.5, c.pos.getY() + c.tall + 0.45, c.pos.getZ() + 0.5);
			// Beside somebody, not above: that is where the bar of the HUD is.
			boolean beside = at == null && p.target != null;
			if (beside) at = p.target.getPosition(partial).add(0, p.target.getBbHeight() * 0.7, 0);
			if (at == null) at = p.aim;
			float[] on = at == null || Edition.LEGIT && p.target != null && !mc.player.hasLineOfSight(p.target) ? null : Projection.toScreen(at);
			if (on == null) continue;
			float nw = Type.STRONG.width(p.step), mw = Type.TINY.width(s.module.name), w = Math.max(Math.max(nw, mw), p.of * 9 - 3) + 18, h = p.of > 1 ? 31 : 25;
			float x = Math.round(on[0] / d.scale + (beside ? 12 + 330 / Math.max(2, on[2]) : -w / 2)), y = Math.round(on[1] / d.scale - (beside ? h / 2 : h)), before = d.fade();
			d.fade(before * s.alpha);
			HudElement.card(d, x, y, w, h, 7);
			d.text(Type.TINY, s.module.name, x + 9, y + 6, 0xFF9A9AA4);
			d.text(Type.STRONG, p.step, x + 9, y + 14, 0xFFFFFFFF);
			// One dash per step, filled up to the one it is on.
			if (p.of > 1) {
				float each = (w - 18 - (p.of - 1) * 3) / p.of;
				for (int i = 0; i < p.of; i++) {
					float k = i / (float) p.of;
					if (i <= p.at) d.rect(x + 9 + i * (each + 3), y + h - 6, each, 2, 1, (u, v) -> self.tint.at(k));
					else d.rect(x + 9 + i * (each + 3), y + h - 6, each, 2, 1, 0x30FFFFFF);
				}
			}
			d.fade(before);
		}
	}
}
