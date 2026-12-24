package dev.halcyon.visual;

import dev.halcyon.combat.Targets;
import dev.halcyon.core.Category;
import dev.halcyon.core.Module;
import dev.halcyon.core.Modules;
import dev.halcyon.core.Setting;
import dev.halcyon.core.Theme;
import dev.halcyon.render.Draw;
import dev.halcyon.render.Projection;
import dev.halcyon.render.Type;
import dev.halcyon.render.World3D;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.hurtingprojectile.windcharge.AbstractWindCharge;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** All world effects. They only read the game; nothing here changes what you can do. */
public final class VisualModules {
	private static final Minecraft mc = Minecraft.getInstance();
	private static final Random RANDOM = new Random();
	private static final double TAU = Math.PI * 2;
	private static final long START = System.nanoTime();

	private static Glow glow;
	private static TargetMark mark;
	private static HitBurst burst;
	private static SlamWave slam;
	private static Finisher finisher;
	private static DamageNumbers numbers;
	private static Trail trail;
	private static JumpRings jumps;
	private static ProjectileTrails shots;
	private static PearlPreview pearl;
	private static Flames flames;

	private static LivingEntity opponent;
	private static long opponentUntil;
	private static int healthOf = -1;
	private static float health;

	private VisualModules() {
	}

	public static void register() {
		glow = Modules.add(new Glow());
		mark = Modules.add(new TargetMark());
		burst = Modules.add(new HitBurst());
		slam = Modules.add(new SlamWave());
		finisher = Modules.add(new Finisher());
		numbers = Modules.add(new DamageNumbers());
		trail = Modules.add(new Trail());
		shots = Modules.add(new ProjectileTrails());
		jumps = Modules.add(new JumpRings());
		pearl = Modules.add(new PearlPreview());
		flames = Modules.add(new Flames());
		Swing.register();
	}

	/** Whoever you are fighting: the last one you hit or are aiming at, for a few seconds. */
	public static LivingEntity opponent() {
		if (opponent != null && (opponent.isRemoved() || System.currentTimeMillis() > opponentUntil)) opponent = null;
		return opponent;
	}

	private static void engage(LivingEntity e, long millis) {
		opponentUntil = Math.max(opponent == e ? opponentUntil : 0, System.currentTimeMillis() + millis);
		opponent = e;
		Kills.fight(e);
	}

	static void fell(Vec3 at, int id) {
		if (!finisher.enabled()) return;
		finisher.add(at);
		Shared.tell(3, at, at, 1, id);
	}

	/** What others with Glasune may see too. */
	static Map<String, Module> shown() {
		return Map.of("trail", trail, "jumps", jumps, "flames", flames, "slam", slam, "burst", burst, "finisher", finisher, "shots", shots);
	}

	public static void reset() {
		Shared.clear();
		Kills.clear();
		if (opponent == null && healthOf < 0 && trail.paths.isEmpty() && shots.paths.isEmpty()) return;
		opponent = null;
		healthOf = -1;
		burst.clear();
		slam.waves.clear();
		flames.fires.clear();
		finisher.list.clear();
		numbers.list.clear();
		trail.paths.clear();
		jumps.rings.clear();
		shots.paths.clear();
	}

	public static void onAttack(Player player, Entity target) {
		if (!(target instanceof LivingEntity living)) return;
		engage(living, 6000);
		boolean smash = player.getMainHandItem().getItem() instanceof MaceItem && MaceItem.canSmashAttack(player);
		boolean crit = player.fallDistance > 0 && !player.onGround() && !player.isSprinting() && player.getAttackStrengthScale(0.5F) > 0.9F;
		Vec3 at = target.getBoundingBox().getCenter();
		if (mc.hitResult instanceof EntityHitResult hit && hit.getEntity() == target) at = hit.getLocation();
		if (burst.enabled()) burst.fire(at, crit || smash);
		if (smash && slam.enabled()) slam.add(target.position(), Math.min(1.9, 0.9 + player.fallDistance / 14));
		if (flames.enabled()) flames.hit(living, smash);
		numbers.nextCrit = crit || smash;
		Shared.tell(smash ? 2 : crit ? 1 : 0, at, target.position(), Math.min(1.9, 0.9 + player.fallDistance / 14), target.getId());
	}

	/** Seconds since start; small enough to keep precision in float maths. */
	private static double now() {
		return (System.nanoTime() - START) / 1.0E9;
	}

	private static double easeOut(double t) {
		return 1 - Math.pow(1 - Mth.clamp(t, 0, 1), 3);
	}

	private static int glow(int color, double alpha) {
		return Theme.alpha(color, (float) alpha);
	}

	public static void tick() {
		if (mc.hitResult instanceof EntityHitResult hit && Targets.valid(hit.getEntity(), true, true, false) && mc.player.distanceTo(hit.getEntity()) < 8) {
			engage((LivingEntity) hit.getEntity(), 1200);
		}
		LivingEntity aimed = Modules.spear.target() != null ? Modules.spear.target() : Modules.aim.target();
		if (aimed != null) engage(aimed, 1200);

		Kills.tick();
		LivingEntity foe = opponent();
		if (foe != null) {
			float hp = foe.getHealth() + foe.getAbsorptionAmount();
			if (healthOf == foe.getId()) {
				if (health - hp > 0.05F && numbers.enabled()) numbers.add(foe, health - hp);
				if (health > 0 && foe.isDeadOrDying()) Kills.empty(foe);
			}
			healthOf = foe.getId();
			health = foe.isDeadOrDying() ? 0 : hp;
		}
		trail.tick();
		jumps.tick();
		shots.tick();
		flames.tick();
		Shared.tick();
		Esp.tick();
	}

	public static void render(float partial) {
		if (mc.player == null || mc.level == null) return;
		glow.apply();
		mark.render(partial);
		burst.render();
		slam.render();
		finisher.render();
		trail.render(partial);
		jumps.render();
		shots.render(partial);
		if (pearl.enabled()) pearl.render(partial);
		flames.render();
		Shared.render(partial);
		Swing.render();
		Guide.render(partial);
		Ambience.render();
		Extras.render(partial);
		dev.halcyon.cosmetic.Glows.render(partial);
		Esp.render(partial);
	}

	public static void overlay(Draw d, float partial) {
		Extras.overlay(d, partial);
		Guide.overlay(d, partial);
		Esp.overlay(d, partial);
		numbers.render(d);
	}

	/** How much the effects behave like real light. */
	static final class Glow extends Module {
		private final Setting.Choice strength = choice("Bloom", "", 1, "Soft", "Normal", "Strong", "Extreme");
		private final Setting.Range spread = range("Spread", "How far light bleeds into the air", 6, 3, 6, 1, "");
		private final Setting.Range shine = range("Light on surfaces", "Effects light up the ground, walls and players", 100, 0, 300, 10, "%");

		Glow() {
			super("Bloom", "Effects glow and light up what is around them", Category.VISUALS, true);
			bold();
		}

		void apply() {
			World3D.bloom = enabled() ? strength.index : -1;
			World3D.spread = Math.max(3, spread.i() - dev.halcyon.misc.Speed.less());
			World3D.shine = enabled() && dev.halcyon.misc.Speed.less() < 3 ? shine.f() / 100 : 0;
		}
	}

	// ---- target ----

	static final class TargetMark extends Module {
		private final Setting.Choice style = choice("Style", "", 0, "Souls", "Sigil", "Crystals", "Halo", "Reticle", "Box", "Inferno");
		private final Setting.Tint tint = tint("Colour", "", 2);
		private final Setting.Range size = range("Size", "", 1, 0.5, 2, 0.05, "×");
		private final Setting.Range pace = range("Speed", "", 1, 0, 3, 0.1, "×");
		private final Setting.Range opacity = range("Opacity", "", 100, 20, 100, 5, "%");
		private final Setting.Choice spin = when(choice("Turning", "", 0, "Back and forth", "Steady", "Still"), () -> style.index == 4);
		private final Setting.Range tails = when(range("Trail length", "", 18, 6, 32, 1, ""), () -> style.index == 0);
		private final Setting.Range arms = when(range("Count", "", 3, 1, 6, 1, ""), () -> style.index == 0);
		private final Setting.Toggle react = toggle("React to hits", "Snaps in and flashes when they take damage", true);
		private final Setting.Tint pain = when(tint("Hit colour", "", 7), () -> react.on);
		private float shown, struck;
		private double last, x, y, z;
		private LivingEntity on;

		TargetMark() {
			super("Target Mark", "Locks a marker onto your opponent", Category.VISUALS, true);
			bold();
		}

		void render(float partial) {
			double real = now(), dt = Math.min(0.1, real - last), t = real * pace.get();
			last = real;
			LivingEntity foe = enabled() ? opponent() : null;
			boolean visible = foe != null && foe.isAlive() && (!dev.halcyon.core.Edition.LEGIT || mc.player.hasLineOfSight(foe));
			if (visible && foe != on) {
				// Slides over from the last opponent if one was still marked.
				if (on == null || shown < 0.2F) {
					x = foe.getX();
					y = foe.getY();
					z = foe.getZ();
					shown = 0;
				}
				on = foe;
			}
			shown += (float) (((visible ? 1 : 0) - shown) * (1 - Math.exp(-(visible ? 11 : 8) * dt)));
			if (on == null || shown < 0.015F) {
				on = null;
				return;
			}
			double follow = 1 - Math.exp(-32 * dt);
			x += (Mth.lerp(partial, on.xo, on.getX()) - x) * follow;
			y += (Mth.lerp(partial, on.yo, on.getY()) - y) * follow;
			z += (Mth.lerp(partial, on.zo, on.getZ()) - z) * follow;
			double h = on.getBbHeight(), r = (on.getBbWidth() * 0.5 + 0.34) * size.get();
			if (!World3D.visible(x, y + h / 2, z, 3)) return;
			struck += (float) (((react.on && on.hurtTime > 0 ? 1 : 0) - struck) * (1 - Math.exp(-(on.hurtTime > 0 ? 26 : 7) * dt)));
			double a = shown * opacity.get() / 100, enter = 1 + (1 - easeOut(shown)) * 0.9;
			World3D.light(x, y + h * 0.55, z, 5.5, color(0.2F), a * (0.7 + struck * 1.6));
			switch (style.index) {
				case 0 -> {
					int n = tails.i();
					for (int arm = 0; arm < arms.i(); arm++) {
						double lift = h * (0.5 + 0.38 * Math.sin(t * 1.3 + arm * 2.1)), wide = r * enter;
						for (int i = 0; i < n; i++) {
							// Fat in front, thin behind: a comet bent around the body.
							double k = 1 - (double) i / n, ang = t * 3.6 - i * 0.085 + arm * TAU / arms.i();
							double px = x + Math.cos(ang) * wide, py = y + lift + Math.sin(ang * 1.5 + arm) * h * 0.09, pz = z + Math.sin(ang) * wide;
							int c = color(arm * 0.25F + i * 0.012F);
							World3D.point(px, py, pz, ((0.34 + struck * 0.14) * Math.pow(k, 0.8) + 0.01) * size.get(), glow(c, a * k));
							if (i > 0) continue;
							World3D.orb(px, py, pz, (0.42 + struck * 0.25) * size.get(), glow(c, a));
							World3D.light(px, py, pz, 4.5, c, 1.5 * a);
						}
						World3D.finish(false);
					}
				}
				case 1 -> {
					double wide = (r + 0.75) * easeOut(shown) * (1 + struck * 0.18), lift = h * (0.5 + 0.5 * Math.sin(t * 1.5)), way = Math.cos(t * 1.5);
					World3D.sigil(x, y + 0.03, z, wide, t * 0.3, glow(color(0), a));
					World3D.veil(x, y + 0.03, z, wide * 0.8, 0.75 + struck * 0.8, glow(color(0.4F), 0.5 * a));
					ring(x, y + lift, z, r * 0.95, 0.09, a);
					World3D.veil(x, y + lift, z, r * 0.95, -way * 0.6, glow(color(0), 0.55 * a));
					World3D.light(x, y + 0.4, z, 5, color(0), 1.6 * a);
				}
				case 2 -> {
					for (int i = 0; i < 9; i++) {
						double ang = t * 0.9 + TAU * i / 9, wide = (r + 0.28) * enter * (1 + struck * 0.3), cx = x + Math.cos(ang) * wide, cz = z + Math.sin(ang) * wide;
						double cy = y + h * (0.28 + 0.44 * ((i * 4) % 9) / 8.0) + Math.sin(t * 2 + i * 1.7) * 0.14;
						int c = color(i * 0.08F);
						World3D.crystal(cx, cy, cz, (0.075 + 0.03 * ((i * 7) % 3)) * size.get(), ang * 2 + t, 0.25, glow(c, a));
						World3D.orb(cx, cy, cz, 0.42 * size.get(), glow(c, 0.42 * a));
						if (i % 3 == 0) World3D.light(cx, cy, cz, 3.5, c, 0.8 * a);
					}
					World3D.sigil(x, y + 0.03, z, r + 0.45, -t * 0.2, glow(color(0), 0.45 * a));
				}
				case 3 -> {
					double lift = h * (0.5 + 0.5 * Math.sin(t * 2)), way = Math.cos(t * 2);
					ring(x, y + lift, z, r * enter, 0.12 + struck * 0.09, a);
					World3D.veil(x, y + lift, z, r * enter, -way * 0.95, glow(color(0.3F), 0.8 * a));
					World3D.light(x, y + lift, z, 5, color(0), 1.8 * a);
				}
				case 4 -> {
					double turn = spin.index == 0 ? Math.sin(t * 1.5) * Math.PI * 0.75 : spin.index == 1 ? t * 1.6 : 0;
					World3D.reticle(x, y + h * 0.52, z, 0.72 * size.get() * enter * (1 - struck * 0.16), turn + (1 - shown) * 1.6, glow(color(0), a));
				}
				case 6 -> {
					for (int i = 0; i < 14; i++) {
						double ang = TAU * i / 14 + t * 0.5, wide = r * enter * (1 + 0.08 * Math.sin(t * 3 + i * 2)), tall = (0.75 + 0.45 * ((i * 5) % 7) / 6.0 + struck * 0.8) * size.get();
						World3D.flame(x + Math.cos(ang) * wide, y, z + Math.sin(ang) * wide, 0.34 * size.get(), tall, i, glow(color(i * 0.03F), a));
					}
					World3D.light(x, y + 0.6, z, 7, color(0), (2.4 + 0.5 * Math.sin(real * 13) + 0.3 * Math.sin(real * 29)) * a);
				}
				default -> {
					double w = on.getBbWidth() / 2 * size.get() * enter + 0.05;
					World3D.box(x - w, y - 0.02, z - w, x + w, y + h + 0.05, z + w, glow(color(0), a), glow(color(0.4F), a), 0, false, 63);
				}
			}
		}

		private int color(float t) {
			return Theme.mix(tint.at(t), pain.at(t), struck);
		}

		private void ring(double x, double y, double z, double r, double width, double alpha) {
			for (int i = 0; i < 48; i++) {
				double a = TAU * i / 48;
				World3D.point(x + Math.cos(a) * r, y, z + Math.sin(a) * r, width, glow(color(i / 48F), alpha));
			}
			World3D.finish(true);
		}
	}

	// ---- hits ----

	static final class HitBurst extends Module {
		private final Setting.Tint tint = tint("Colour", "", 2);
		private final Setting.Range size = range("Size", "", 1, 0.4, 2.5, 0.1, "×");
		private final Setting.Range force = range("Force", "", 1, 0.3, 2.5, 0.1, "×");
		private final Setting.Toggle flash = toggle("Flash", "", true);
		private static final int CAP = 420;
		private final Setting.Range amount = range("Amount", "", 20, 6, 60, 2, "");
		private final Setting.Range life = range("Lifetime", "", 0.7, 0.3, 1.6, 0.1, " s");
		private final Setting.Toggle shards = toggle("Crystal shards", "Splinters on crits and smashes", true);

		// Plain arrays: hundreds of sparks without creating an object for any of them.
		private final double[] px = new double[CAP], py = new double[CAP], pz = new double[CAP];
		private final double[] vx = new double[CAP], vy = new double[CAP], vz = new double[CAP];
		private final double[] born = new double[CAP], lasts = new double[CAP];
		private final float[] tone = new float[CAP];
		private final boolean[] shard = new boolean[CAP];
		private int count;
		private final ArrayDeque<double[]> flashes = new ArrayDeque<>();
		private double last;

		HitBurst() {
			super("Hit Burst", "Sparks, a flash and splinters where you hit", Category.VISUALS, true);
			bold();
		}

		void clear() {
			count = 0;
			flashes.clear();
		}

		void fire(Vec3 at, boolean strong) {
			double t = now();
			if (flashes.size() > 8) flashes.removeFirst();
			flashes.add(new double[] {at.x, at.y, at.z, t, strong ? 1 : 0});
			int splinters = strong && shards.on ? 9 : 0, n = Math.round(amount.f() * (strong ? 1.8F : 1)) + splinters;
			for (int i = 0; i < n && count < CAP; i++) {
				double a = RANDOM.nextDouble() * TAU, up = RANDOM.nextDouble() * 1.7 - 0.6, flat = Math.sqrt(Math.max(0.05, 1 - up * up));
				boolean s = i < splinters;
				double force = this.force.get() * (strong ? 6 : 4) * (0.35 + RANDOM.nextDouble()) * (s ? 0.6 : 1);
				px[count] = at.x;
				py[count] = at.y;
				pz[count] = at.z;
				vx[count] = Math.cos(a) * flat * force;
				vy[count] = up * force + 1;
				vz[count] = Math.sin(a) * flat * force;
				born[count] = t;
				lasts[count] = life.get() * (0.5 + RANDOM.nextDouble() * 0.7) * (s ? 1.4 : 1);
				tone[count] = strong ? RANDOM.nextFloat() : RANDOM.nextFloat() * 0.6F;
				shard[count++] = s;
			}
		}

		void render() {
			double t = now(), dt = Math.min(0.05, t - last), drag = Math.exp(-1.9 * dt);
			last = t;
			for (int i = 0; i < count; i++) {
				double k = 1 - (t - born[i]) / lasts[i];
				if (k <= 0) {
					remove(i--);
					continue;
				}
				vx[i] *= drag;
				vz[i] *= drag;
				vy[i] = vy[i] * drag - 9 * dt;
				double ny = py[i] + vy[i] * dt;
				if (vy[i] < 0 && Mth.floor(ny) != Mth.floor(py[i])) {
					BlockPos below = BlockPos.containing(px[i], ny, pz[i]);
					var shape = mc.level.getBlockState(below).getCollisionShape(mc.level, below);
					if (!shape.isEmpty() && ny < below.getY() + shape.max(Direction.Axis.Y)) {
						vy[i] *= -0.45;
						vx[i] *= 0.6;
						vz[i] *= 0.6;
						ny = py[i];
					}
				}
				px[i] += vx[i] * dt;
				py[i] = ny;
				pz[i] += vz[i] * dt;
				int c = tint.at(tone[i]);
				if (shard[i]) {
					World3D.crystal(px[i], py[i], pz[i], 0.05 * size.get() * Math.min(1, k * 2), t * 7 + i, 0.6, glow(c, Math.min(1, k * 2)));
					
				} else {
					World3D.point(px[i], py[i], pz[i], (0.055 * k + 0.012) * size.get(), glow(c, k));
					World3D.point(px[i] - vx[i] * 0.05, py[i] - vy[i] * 0.05, pz[i] - vz[i] * 0.05, 0.01, c & 0xFFFFFF);
					World3D.finish(false);
				}
			}
			flashes.removeIf(f -> t - f[3] > 0.35);
			if (flash.on) for (double[] f : flashes) {
				double age = (t - f[3]) / 0.35, k = (1 - age) * (1 - age);
				World3D.light(f[0], f[1], f[2], f[4] > 0 ? 9 : 6, f[4] > 0 ? tint.b() : tint.a(), (f[4] > 0 ? 5 : 3) * k);
				World3D.flare(f[0], f[1], f[2], (f[4] > 0 ? 1.7 : 0.95) * (0.45 + 0.55 * easeOut(age * 2)), glow(f[4] > 0 ? tint.b() : tint.a(), k));
			}
		}

		private void remove(int i) {
			int j = --count;
			px[i] = px[j];
			py[i] = py[j];
			pz[i] = pz[j];
			vx[i] = vx[j];
			vy[i] = vy[j];
			vz[i] = vz[j];
			born[i] = born[j];
			lasts[i] = lasts[j];
			tone[i] = tone[j];
			shard[i] = shard[j];
		}
	}

	/** Jagged line that keeps its shape for the same seed. */
	private static void bolt(double x0, double y0, double z0, double x1, double y1, double z1, double rough, double width, long seed, int color, double alpha) {
		Random shape = new Random(seed);
		int n = 20;
		for (int i = 0; i <= n; i++) {
			double k = (double) i / n, off = rough * Math.sin(k * Math.PI);
			World3D.point(x0 + (x1 - x0) * k + (shape.nextDouble() - 0.5) * off, y0 + (y1 - y0) * k + (shape.nextDouble() - 0.5) * off * 0.4,
				z0 + (z1 - z0) * k + (shape.nextDouble() - 0.5) * off, width * (1 - k * 0.6), glow(color, alpha * (1 - k * 0.5)));
		}
		World3D.finish(false);
	}

	static final class SlamWave extends Module {
		private final Setting.Tint tint = tint("Colour", "", 2);
		private final Setting.Range size = range("Size", "", 1, 0.4, 2, 0.1, "×");
		private final Setting.Toggle cracks = toggle("Cracks", "", true);
		private final Setting.Toggle rune = toggle("Circle", "", true);
		private final Setting.Toggle wall = toggle("Wall", "", true);
		private static final double TIME = 1.25;
		final ArrayDeque<double[]> waves = new ArrayDeque<>();

		SlamWave() {
			super("Slam Wave", "Shockwave, rune scorch and cracks on mace smashes", Category.VISUALS, true);
			bold();
		}

		void add(Vec3 at, double power) {
			if (waves.size() >= 5) waves.removeFirst();
			waves.add(new double[] {at.x, at.y + 0.04, at.z, power, now()});
		}

		void render() {
			double t = now();
			waves.removeIf(w -> t - w[4] > TIME);
			for (double[] w : waves) {
				double x = w[0], y = w[1], z = w[2], p = w[3] * size.get(), age = (t - w[4]) / TIME, k = Math.pow(1 - age, 1.4);
				if (!World3D.visible(x, y, z, 8)) continue;
				World3D.shock(x, y, z, 0.3 + 4.6 * p * easeOut(age * 1.15), glow(tint.a(), 0.55 * k * k));
				World3D.shock(x, y + 0.02, z, 0.2 + 2.9 * p * easeOut(age * 1.5 - 0.12), glow(tint.b(), k));
				if (rune.on) World3D.sigil(x, y + 0.01, z, 2 * p * easeOut(age * 3), age * 1.4, glow(tint.b(), k));
				if (wall.on) World3D.veil(x, y, z, 0.3 + 1.7 * p * easeOut(age * 1.6), 1.7 * p * (1 - age), glow(tint.a(), 0.9 * k));
				for (int i = 0; i < 6; i++) {
					double a = TAU * i / 6, far = 0.3 + 4 * p * easeOut(age * 1.15);
					World3D.light(x + Math.cos(a) * far, y + 0.5, z + Math.sin(a) * far, 4.5, tint.at(i / 6F), 2.2 * k);
				}
				World3D.light(x, y + 1, z, 11, tint.a(), 3 * k * k);
				long seed = Double.doubleToLongBits(w[4]);
				double grown = Math.min(1, age * 7);
				for (int s = 0; cracks.on && s < 9; s++) {
					double a = TAU * s / 9 + (seed >> s & 7) * 0.09, reach = p * (1.8 + (seed >> s * 2 & 3) * 0.55) * grown;
					bolt(x, y + 0.01, z, x + Math.cos(a) * reach, y + 0.01, z + Math.sin(a) * reach, 0.55 * p, 0.12, seed + s, tint.at(s / 8F), k);
				}
				double flash = Math.max(0, 1 - age * 4);
				if (flash > 0) {
					World3D.flare(x, y + 0.7, z, 2.6 * p, glow(tint.b(), 0.7 * flash));
					World3D.orb(x, y + 0.5, z, 3.4 * p * flash, glow(tint.a(), 0.5 * flash));
				}
			}
		}
	}

	static final class Finisher extends Module {
		private final Setting.Choice style = choice("Style", "", 0, "Lightning", "Tung Tung Tung", "Ground Pound", "Belly Flop");
		private final Setting.Tint tint = tint("Colour", "", 2);
		private final Setting.Range size = range("Size", "", 1, 0.4, 2, 0.1, "×");
		private final Setting.Toggle bolts = when(toggle("Lightning", "", true), () -> style.index == 0);
		private final Setting.Toggle souls = when(toggle("Rising trails", "", true), () -> style.index == 0);
		private final Setting.Toggle loud = when(toggle("Sounds", "", true), () -> style.index > 0);
		private static final double TIME = 2.2;
		final ArrayDeque<double[]> list = new ArrayDeque<>();

		Finisher() {
			super("Finisher", "Lightning, or a character that shows up where an opponent falls", Category.VISUALS, true);
			bold();
		}

		void add(Vec3 at) {
			if (list.size() >= 4) list.removeFirst();
			// Turned so that you see it from the side and a little from the front.
			double yaw = mc.player == null ? 0 : Math.atan2(at.x - mc.player.getX(), at.z - mc.player.getZ()) + 1.95;
			list.add(new double[] {at.x, at.y, at.z, now(), yaw, 0});
		}

		// up, lean, chest, twist, nod, right arm: forward, out, elbow forward, elbow up, left arm, right thigh, knee, left thigh, knee, loose
		private static final float[] RAISED = {0, -0.10F, -0.12F, -0.35F, 0.10F, 2.75F, 0.15F, 0.55F, 0, 0.5F, 0.35F, 0.9F, 0, -0.15F, 0.10F, 0.35F, 0.25F, 0};
		private static final float[] STRUCK = {0, 0.42F, 0.22F, 0.40F, -0.25F, 0.35F, 0.05F, 0.10F, 0, -0.4F, 0.45F, 0.6F, 0, 0.10F, 0.35F, 0.85F, 0.75F, 0};
		private static final float[] PROUD = {0, -0.04F, -0.05F, 0.10F, 0, 0.5F, 0.35F, 1.5F, 0, 0, 0.55F, 1.2F, 0.6F, 0, 0.03F, 0.05F, 0.05F, 0};
		private static final float[] DIVING = {0, 0.25F, 0.20F, 0, 0.15F, 2.6F, 0.35F, 0.4F, 0, 2.6F, 0.35F, 0.4F, 0, 0.9F, 1.5F, 0.6F, 1.2F, 0};
		private static final float[] LANDED = {0, 0.75F, 0.40F, 0.15F, -0.45F, 0.85F, 0.05F, 0.10F, 0, -0.7F, 0.9F, 0.2F, 0, 1.75F, 1.75F, 0.55F, 1.75F, 0};
		private static final float[] FLEXING = {0, -0.05F, -0.08F, 0, -0.05F, 0, 1.55F, 0, 1.95F, 0, 1.55F, 0, 1.95F, 0.05F, 0.05F, 0.05F, 0.05F, 0};
		private static final float[] FLAT = {0, 1.57F, -0.05F, 0, -0.55F, 0.6F, 1.35F, 0.2F, 0, 0.6F, 1.35F, 0.2F, 0, -0.12F, 0.25F, -0.12F, 0.25F, 1};
		private static final double[] HITS = {0.75, 1.2, 1.65};
		private final float[] pose = new float[dev.halcyon.cosmetic.Person.POSE];

		private void between(float[] a, float[] b, double k) {
			float w = (float) Mth.clamp(k, 0, 1);
			w *= w * (3 - 2 * w);
			for (int i = 0; i < pose.length; i++) pose[i] = a[i] + (b[i] - a[i]) * w;
		}

		private void sound(double[] f, net.minecraft.sounds.SoundEvent what, double volume, double pitch) {
			if (loud.on) mc.level.playLocalSound(f[0], f[1], f[2], what, net.minecraft.sounds.SoundSource.PLAYERS, (float) volume, (float) pitch, false);
		}

		/** A ring that runs outwards from a blow, and its light. */
		private void blow(double[] f, double since, double power) {
			if (since < 0 || since > 0.9) return;
			double k = 1 - since / 0.9;
			World3D.shock(f[0], f[1] + 0.05, f[2], 0.2 + power * easeOut(since * 1.4), glow(tint.b(), k));
			World3D.shock(f[0], f[1] + 0.06, f[2], 0.1 + power * 0.6 * easeOut(since * 1.1), glow(tint.a(), k * 0.7));
			World3D.flare(f[0], f[1] + 0.35, f[2], power * 0.8 * Math.max(0, 1 - since * 5), glow(tint.b(), Math.max(0, 1 - since * 5)));
			World3D.light(f[0], f[1] + 1, f[2], 3 + power * 2, tint.b(), 5 * k * k);
			// Bits of light that are thrown up and fall again.
			for (int i = 0; i < 14; i++) {
				double a = i * 2.39996 + f[3], out = power * (0.25 + 0.05 * (i % 5)) * easeOut(since * 1.3), up = since * (3.2 + i % 4 * 0.8) - since * since * 6.5;
				if (up > 0) World3D.flare(f[0] + Math.cos(a) * out, f[1] + up, f[2] + Math.sin(a) * out, 0.16, glow(tint.at(i / 13F), k));
			}
		}

		/** Glowing cracks in the ground. */
		private void cracks(double[] f, double since, double length, double gone) {
			if (since < 0 || gone <= 0) return;
			java.util.Random r = new java.util.Random(Double.doubleToLongBits(f[3]));
			for (int i = 0; i < 9; i++) {
				double a = i * TAU / 9 + r.nextDouble() * 0.4, far = length * (0.6 + r.nextDouble() * 0.4) * easeOut(since * 4), x = f[0], z = f[2];
				for (int k = 0; k <= 6; k++) {
					World3D.point(x, f[1] + 0.04, z, 0.075 * (1 - k / 7.0) + 0.008, glow(tint.at(k / 6F), gone * (1 - k / 8.0)));
					a += (r.nextDouble() - 0.5) * 0.9;
					x += Math.cos(a) * far / 6;
					z += Math.sin(a) * far / 6;
				}
				World3D.finish(false);
			}
		}

		/** Once each: what is heard at this moment. */
		private boolean first(double[] f, double t, int nth, double at) {
			if (f[5] != nth || t < at) return false;
			f[5]++;
			return true;
		}

		private static double lasts(int style) {
			return new double[] {TIME, 2.9, 3.0, 2.7}[style];
		}

		private void act(double[] f, double t) {
			double end = lasts(style.index), s = size.get(), here = easeOut(t * 5) * Mth.clamp((end - t) * 6, 0, 1), sin = Math.sin(f[4]), cos = Math.cos(f[4]), flat = 1, back = 0, up = 0;
			if (style.index == 1) {
				if (t < HITS[0]) between(PROUD, RAISED, (t - 0.15) / 0.35);
				else {
					int n = t < HITS[1] ? 0 : t < HITS[2] ? 1 : 2;
					double since = t - HITS[n];
					if (n < 2) between(STRUCK, RAISED, (since - 0.08) / 0.22);
					else between(STRUCK, PROUD, (since - 0.25) / 0.35);
				}
				for (int i = 0; i < 3; i++) {
					double before = HITS[i] - t;
					if (before > 0 && before < 0.1) between(STRUCK, RAISED, before / 0.1);
					if (first(f, t, i, HITS[i])) {
						sound(f, net.minecraft.sounds.SoundEvents.ZOMBIE_ATTACK_WOODEN_DOOR, 0.7, 0.75 + i * 0.12);
						sound(f, net.minecraft.sounds.SoundEvents.WOOD_BREAK, 1, 0.6 + i * 0.1);
					}
					blow(f, t - HITS[i], (1.5 + i * 0.8) * s);
				}
				back = 0.95;
			} else if (style.index == 2) {
				double hit = 0.42;
				if (t < hit) {
					between(DIVING, LANDED, (t - hit + 0.1) / 0.1);
					up = 9 * (1 - t / hit * t / hit);
				} else if (t < 1.75) between(LANDED, FLEXING, (t - 1.05) / 0.5);
				else {
					between(FLEXING, FLEXING, 0);
					// Two squeezes.
					double squeeze = Math.max(0, Math.sin((t - 1.75) * 9)) * 0.22;
					pose[8] += squeeze;
					pose[12] += squeeze;
					pose[2] -= squeeze * 0.4;
				}
				if (t >= hit) flat = 1 - 0.16 * Math.exp(-(t - hit) * 9) * Math.cos((t - hit) * 22);
				if (first(f, t, 0, hit)) {
					sound(f, net.minecraft.sounds.SoundEvents.MACE_SMASH_GROUND_HEAVY, 0.9, 0.8);
					sound(f, net.minecraft.sounds.SoundEvents.GENERIC_EXPLODE.value(), 0.35, 1.3);
				}
				if (first(f, t, 1, 1.75)) sound(f, net.minecraft.sounds.SoundEvents.ARMOR_EQUIP_NETHERITE.value(), 0.8, 0.8);
				cracks(f, t - hit, 3.4 * s, Math.min(1, (end - t) * 1.4));
				blow(f, t - hit, 5 * s);
				blow(f, t - hit - 0.12, 3 * s);
				back = 0.45;
				here = t < hit ? 1 : here;
			} else {
				double hit = 0.48, again = 1.0, third = 1.28;
				between(FLAT, FLAT, 0);
				double kick = Math.sin(t * 17) * Math.exp(-Math.max(0, t - third) * 1.6);
				pose[13] += (float) kick * 0.28F;
				pose[15] -= (float) kick * 0.28F;
				pose[5] += (float) kick * 0.2F;
				pose[9] -= (float) kick * 0.2F;
				if (t < hit) up = 9 * (1 - t / hit * t / hit);
				else if (t < again) up = 0.75 * arc((t - hit) / (again - hit));
				else if (t < third) up = 0.2 * arc((t - again) / (third - again));
				double since = t - (t < again ? hit : t < third ? again : third);
				if (t >= hit) flat = 1 - (t < again ? 0.42 : t < third ? 0.22 : 0.12) * Math.exp(-since * 9) * Math.cos(since * 26);
				if (first(f, t, 0, hit)) {
					sound(f, net.minecraft.sounds.SoundEvents.SLIME_BLOCK_FALL, 1, 0.5);
					sound(f, net.minecraft.sounds.SoundEvents.MACE_SMASH_GROUND, 0.8, 0.7);
				}
				if (first(f, t, 1, again)) sound(f, net.minecraft.sounds.SoundEvents.SLIME_BLOCK_FALL, 0.8, 0.7);
				if (first(f, t, 2, third)) sound(f, net.minecraft.sounds.SoundEvents.SLIME_BLOCK_FALL, 0.5, 0.9);
				blow(f, t - hit, 4.4 * s);
				blow(f, t - again, 2.2 * s);
				blow(f, t - third, 1.2 * s);
				pose[0] = 31;
				back = 0.25;
				here = t < hit ? 1 : here;
			}
			if (here > 0.02) dev.halcyon.cosmetic.Person.stage(style.index - 1, pose, f[0] - sin * back * s, f[1] + up * s + 0.01, f[2] - cos * back * s, f[4], s * here, flat);
			if (t < 0.3 && style.index == 1) World3D.flare(f[0] - sin * back * s, f[1] + 1, f[2] - cos * back * s, 3 * (1 - t / 0.3), glow(tint.a(), 1 - t / 0.3));
		}

		private static double arc(double k) {
			return 4 * k * (1 - k);
		}

		void render() {
			double t = now();
			if (style.index > 0) {
				// Read before the first one is needed.
				dev.halcyon.cosmetic.Person.prepare(style.index - 1);
				list.removeIf(f -> t - f[3] > lasts(style.index));
				for (double[] f : list) if (World3D.visible(f[0], f[1] + 3, f[2], 9)) act(f, t - f[3]);
				return;
			}
			list.removeIf(f -> t - f[3] > TIME);
			for (double[] f : list) {
				double x = f[0], y = f[1], z = f[2], age = (t - f[3]) / TIME, k = Math.min(1, (1 - age) * 1.7);
				if (!World3D.visible(x, y + 3, z, 8)) continue;
				World3D.sigil(x, y + 0.04, z, 2.2 * size.get() * easeOut(age * 3), age * 2, glow(tint.a(), k));
				World3D.shock(x, y + 0.05, z, 0.3 + 5 * easeOut(age * 1.6), glow(tint.b(), Math.max(0, 1 - age * 1.8)));
				double strike = bolts.on ? Math.max(0, 1 - age * 4.5) : 0;
				if (strike > 0) {
					long seed = Double.doubleToLongBits(f[3]) + (long) (age * 34);
					for (int b = 0; b < 3; b++) bolt(x, y, z, x + (b - 1) * 1.6, y + 16, z + (b % 2) * 1.4, 3, (b == 1 ? 0.42 : 0.20) * strike, seed + b * 31, tint.at(b / 2F), strike);
					World3D.flare(x, y + 0.8, z, 4.2 * strike, glow(tint.b(), strike));
					World3D.light(x, y + 2, z, 18, tint.b(), 11 * strike);
				}
				double head = easeOut(age * 1.5);
				for (int arm = 0; souls.on && arm < 3; arm++) {
					int c = tint.at(arm / 2F);
					for (int i = 0; i <= 26; i++) {
						double along = head * (1 - i / 26.0 * 0.55), a = along * 11 + arm * TAU / 3 + age * 2, wide = 1.05 * (1 - along * 0.8), fade = 1 - i / 27.0;
						World3D.point(x + Math.cos(a) * wide, y + along * 5.5, z + Math.sin(a) * wide, 0.16 * fade + 0.01, glow(c, k * fade));
						if (i > 0) continue;
						World3D.flare(x + Math.cos(a) * wide, y + along * 5.5, z + Math.sin(a) * wide, 0.7, glow(c, k));
						World3D.light(x + Math.cos(a) * wide, y + along * 5.5, z + Math.sin(a) * wide, 6, c, 2 * k);
					}
					World3D.finish(false);
				}
			}
		}
	}

	static final class DamageNumbers extends Module {
		private final Setting.Tint tint = tint("Colour", "", 2);
		private final Setting.Choice size = choice("Size", "", 1, "Small", "Medium", "Large");
		private final Setting.Toggle fancy = toggle("Coloured crits", "", true);
		private final Setting.Range time = range("Lifetime", "", 1, 0.5, 2.5, 0.1, " s");
		final List<Number> list = new ArrayList<>();
		boolean nextCrit;

		DamageNumbers() {
			super("Damage Numbers", "What each hit really took off", Category.VISUALS, true);
		}

		record Number(Vec3 at, String text, boolean strong, double born, double drift) {
		}

		void add(LivingEntity e, float amount) {
			if (list.size() >= 24) list.removeFirst();
			Vec3 at = e.position().add(0, e.getBbHeight() * 0.8, 0);
			list.add(new Number(at, String.format(Locale.ROOT, "%.1f", amount), nextCrit, now(), RANDOM.nextDouble() * 2 - 1));
			nextCrit = false;
		}

		void render(Draw d) {
			if (list.isEmpty()) return;
			double t = now();
			list.removeIf(n -> t - n.born > time.get());
			for (Number n : list) {
				double age = (t - n.born) / time.get();
				float[] s = Projection.toScreen(n.at.add(0, 0.9 * easeOut(age), 0));
				if (s == null) continue;
				float x = s[0] / d.scale + (float) (n.drift * 34 * easeOut(age)), y = s[1] / d.scale, before = d.fade();
				d.fade(before * (float) Math.min(1, (1 - age) * 2.5));
				Type type = new Type[] {Type.STRONG, Type.TITLE, Type.DISPLAY, Type.DISPLAY}[size.index + (n.strong ? 1 : 0)];
				d.textCenter(type, n.text, x + 0.9F, y + 0.9F, 0xB0000000);
				if (n.strong && fancy.on) d.text(type, n.text, x - type.width(n.text) / 2, y, (u, v) -> tint.at(u * 0.4F));
				else d.textCenter(type, n.text, x, y, 0xFFFFFFFF);
				d.fade(before);
			}
		}
	}

	// ---- movement ----

	static final class Trail extends Module {
		private final Setting.Tint tint = tint("Colour", "", 2);
		private final Setting.Range strength = range("Opacity", "", 70, 10, 100, 5, "%");
		private final Setting.Choice style = choice("Style", "", 0, "Lines", "Ribbon");
		private final Setting.Range thick = when(range("Thickness", "", 1, 0.3, 3, 0.1, "×"), () -> style.index == 0);
		private final Setting.Toggle first = toggle("In first person", "", true);
		private final Setting.Range tall = range("Height", "", 84, 5, 100, 5, "%");
		private final Setting.Range length = range("Length", "", 16, 6, 32, 1, " ticks");
		private final Setting.Toggle foes = toggle("Opponent too", "", true);
		final Map<Integer, ArrayDeque<Vec3>> paths = new HashMap<>();

		Trail() {
			super("Motion Trail", "Curved lines or a burning ribbon behind movement", Category.VISUALS, true);
			bold();
		}

		void tick() {
			if (!enabled()) {
				paths.clear();
				return;
			}
			LivingEntity foe = foes.on ? opponent() : null;
			// They bring their own.
			if (Shared.trails(foe)) foe = null;
			trace(foe);
		}

		/** Somebody else's own trail. */
		void follow(Player p, boolean near) {
			paths.keySet().removeIf(id -> !near || id != p.getId());
			if (near) add(p);
		}

		private void trace(LivingEntity foe) {
			paths.keySet().removeIf(id -> id != mc.player.getId() && (foe == null || id != foe.getId()));
			if (first.on || !mc.options.getCameraType().isFirstPerson()) add(mc.player);
			else paths.remove(mc.player.getId());
			if (foe != null) add(foe);
		}

		private void add(Entity e) {
			ArrayDeque<Vec3> path = paths.computeIfAbsent(e.getId(), id -> new ArrayDeque<>());
			// A pearl or respawn is a jump, not a movement to draw through.
			if (!path.isEmpty() && path.getFirst().distanceToSqr(e.position()) > 36) path.clear();
			path.addFirst(e.position());
			while (path.size() > length.i()) path.removeLast();
		}

		void render(float partial) {
			for (var entry : paths.entrySet()) {
				Entity e = mc.level.getEntity(entry.getKey());
				if (e == null) continue;
				double h = e.getBbHeight() * tall.get() / 100, low = e.getBbHeight() * 0.08;
				double lx = Mth.lerp(partial, e.xo, e.getX()), ly = Mth.lerp(partial, e.yo, e.getY()), lz = Mth.lerp(partial, e.zo, e.getZ());
				boolean own = e == mc.player && mc.options.getCameraType().isFirstPerson();
				if (style.index == 0) {
					lines(entry.getValue(), lx, ly, lz, low, h, own);
					continue;
				}
				if (own) continue;
				int i = 0, n = entry.getValue().size();
				float u = 0;
				for (Vec3 p : entry.getValue()) {
					if (i++ == 0) continue;
					float ka = 1 - (i - 1F) / n, kb = 1 - (float) i / n, step = (float) Math.sqrt(p.distanceToSqr(lx, ly, lz));
					// Standing still leaves nothing behind.
					if (step > 0.02F) {
						World3D.sheet(lx, ly + low, lz, glow(tint.at(1 - ka), strength.get() / 100 * ka), p.x, p.y + low, p.z, glow(tint.at(1 - kb), strength.get() / 100 * kb), h, u, u + step);
					}
					u += step;
					lx = p.x;
					ly = p.y;
					lz = p.z;
				}
			}
		}

		/** Two fine lines, feet and shoulders, bent smoothly through the stored positions. */
		private double steep = 1;

		private void lines(ArrayDeque<Vec3> path, double lx, double ly, double lz, double low, double high, boolean own) {
			Vec3[] p = path.toArray(new Vec3[0]);
			if (p.length < 3) return;
			p[0] = new Vec3(lx, ly, lz);
			double run = 0;
			for (int i = 1; i < p.length; i++) run += p[i].distanceTo(p[i - 1]);
			if (run < 0.25) return;
			// Straight up or down the lines would stand on you like a pole, so they thin out the steeper you move.
			Vec3 whole = p[0].subtract(p[Math.min(p.length - 1, 5)]);
			double flat = whole.length() < 0.05 ? 1 : whole.horizontalDistance() / whole.length();
			steep += (Mth.clamp((flat - 0.12) / 0.5, 0, 1) - steep) * 0.12;
			if (steep < 0.02) return;
			// In your own eyes only the line at your feet, and not right under the camera.
			for (int line = 0; line < (own ? 1 : 2); line++) {
				double up = line == 0 ? low : high;
				int all = (p.length - 1) * 4;
				for (int s = 0; s <= all; s++) {
					int i = Math.min(p.length - 2, s / 4);
					double t = s / 4.0 - i, k = 1 - (double) s / all;
					Vec3 a = p[Math.max(0, i - 1)], b = p[i], c = p[i + 1], d = p[Math.min(p.length - 1, i + 2)];
					double alpha = strength.get() / 100 * k * (own ? Mth.clamp(s / 8.0 - 0.5, 0, 1) : Mth.clamp(s / 5.0, 0, 1)) * steep;
					World3D.point(bend(a.x, b.x, c.x, d.x, t), bend(a.y, b.y, c.y, d.y, t) + up, bend(a.z, b.z, c.z, d.z, t), 0.06 * thick.get() * k * (0.35 + 0.65 * k), glow(tint.at((float) (1 - k) * 0.7F), alpha));
				}
				World3D.finish(false);
			}
		}

		private static double bend(double a, double b, double c, double d, double t) {
			return 0.5 * (2 * b + (c - a) * t + (2 * a - 5 * b + 4 * c - d) * t * t + (3 * b - a - 3 * c + d) * t * t * t);
		}
	}

	static final class JumpRings extends Module {
		private final Setting.Tint tint = tint("Colour", "", 2);
		private final Setting.Choice style = choice("Style", "", 0, "Line", "Shockwave");
		private final Setting.Range size = range("Size", "", 1, 0.4, 3, 0.1, "×");
		private final Setting.Range life = range("Lifetime", "", 0.8, 0.3, 2, 0.1, " s");
		final ArrayDeque<double[]> rings = new ArrayDeque<>();
		private boolean grounded = true;

		JumpRings() {
			super("Jump Rings", "A ripple where you leave the ground", Category.VISUALS, true);
			bold();
		}

		void tick() {
			LocalPlayer p = mc.player;
			if (enabled() && grounded && !p.onGround() && p.getDeltaMovement().y > 0) {
				if (rings.size() >= 4) rings.removeFirst();
				rings.add(new double[] {p.xo, p.yo + 0.03, p.zo, now()});
			}
			grounded = p.onGround();
		}

		private int left;
		private double fromX, fromY, fromZ;

		/** For somebody else: leaving the ground is told a moment before they are seen to rise. */
		void follow(Player p, boolean near) {
			if (grounded && !p.onGround()) {
				left = 4;
				fromX = p.xo;
				fromY = p.yo;
				fromZ = p.zo;
			}
			grounded = p.onGround();
			if (left <= 0) return;
			left--;
			if (p.getY() - fromY < 0.12) return;
			left = 0;
			if (!near) return;
			if (rings.size() >= 4) rings.removeFirst();
			rings.add(new double[] {fromX, fromY + 0.03, fromZ, now()});
		}

		void render() {
			double t = now();
			rings.removeIf(r -> t - r[3] > life.get());
			for (double[] r : rings) {
				double age = (t - r[3]) / life.get();
				World3D.light(r[0], r[1] + 0.3, r[2], 3.5, tint.at((float) age), 1.4 * (1 - age));
				double wide = (0.3 + 1.5 * easeOut(age)) * size.get();
				if (style.index == 1) {
					World3D.shock(r[0], r[1], r[2], wide, glow(tint.at((float) age), 0.8 * (1 - age)));
					continue;
				}
				for (int i = 0; i < 64; i++) {
					double a = TAU * i / 64;
					World3D.point(r[0] + Math.cos(a) * wide, r[1] + 0.02, r[2] + Math.sin(a) * wide, 0.07 * (1 - age * 0.6), glow(tint.at(i / 64F), Math.min(1, (1 - age) * 1.6)));
				}
				World3D.finish(true);
			}
		}
	}

	static final class ProjectileTrails extends Module {
		private final Setting.Tint tint = tint("Colour", "", 2);
		private final Setting.Range width = range("Width", "", 1, 0.3, 3, 0.1, "×");
		private static final int KEEP = 22, CAP = 24;
		final Map<Integer, Path> paths = new HashMap<>();

		ProjectileTrails() {
			super("Projectile Trails", "Comet tails on pearls, arrows and wind charges", Category.VISUALS, true);
		}

		static final class Path {
			final ArrayDeque<Vec3> points = new ArrayDeque<>();
			float tone;
			boolean alive;
		}

		void tick() {
			if (!enabled()) {
				paths.clear();
				return;
			}
			follow(owner -> !Shared.shoots(owner));
		}

		/** @param whose the shots of whom, by their owner, who may be unknown (null) */
		void follow(java.util.function.Predicate<Entity> whose) {
			for (Path p : paths.values()) p.alive = false;
			for (Entity e : mc.level.getEntities(mc.player, mc.player.getBoundingBox().inflate(64), e -> e instanceof Projectile)) {
				if (e instanceof AbstractArrow && e.position().distanceToSqr(e.xo, e.yo, e.zo) < 1.0E-4) continue;
				if (!whose.test(((Projectile) e).getOwner())) continue;
				Path p = paths.get(e.getId());
				if (p == null) {
					if (paths.size() >= CAP) continue;
					paths.put(e.getId(), p = new Path());
				}
				p.tone = e instanceof ThrownEnderpearl ? 0 : e instanceof AbstractWindCharge ? 1 : 0.5F;
				p.points.addFirst(e.position().add(0, e.getBbHeight() / 2, 0));
				if (p.points.size() > KEEP) p.points.removeLast();
				p.alive = true;
			}
			paths.values().removeIf(p -> {
				if (!p.alive) p.points.pollLast();
				return p.points.isEmpty();
			});
		}

		void render(float partial) {
			for (var entry : paths.entrySet()) {
				Path path = entry.getValue();
				Entity e = path.alive ? mc.level.getEntity(entry.getKey()) : null;
				int c = tint.at(path.tone), i = 0;
				if (e != null) {
					double x = Mth.lerp(partial, e.xo, e.getX()), y = Mth.lerp(partial, e.yo, e.getY()) + e.getBbHeight() / 2, z = Mth.lerp(partial, e.zo, e.getZ());
					World3D.flare(x, y, z, 0.6 * width.get(), glow(c, 0.95));
					World3D.light(x, y, z, 5, c, 1.8);
					World3D.point(x, y, z, 0.2 * width.get(), glow(c, 1));
				}
				for (Vec3 p : path.points) {
					// The newest stored point is ahead of the smoothed position.
					if (i++ == 0 && e != null) continue;
					double k = 1 - (double) i / (KEEP + 1);
					World3D.point(p.x, p.y, p.z, (0.2 * k + 0.02) * width.get(), glow(Theme.mix(c, tint.b(), (float) (1 - k) * 0.6F), k));
				}
				World3D.finish(false);
			}
		}
	}

	/** Real looking fire: on whoever you hit, under your feet while sprinting, and in a ring around smashes. */
	static final class Flames extends Module {
		private static final int CAP = 140;
		private final Setting.Tint tint = tint("Colour", "", 7);
		private final Setting.Toggle hits = toggle("Burn on hit", "Fire climbs up whoever you hit", true);
		private final Setting.Toggle steps = toggle("Burning steps", "Fire where you sprint", true);
		private final Setting.Toggle rings = toggle("Ring on smashes", "", true);
		private final Setting.Range size = range("Size", "", 1, 0.4, 2, 0.1, "×");
		private final Setting.Range life = range("Lifetime", "", 1.1, 0.4, 3, 0.1, " s");
		/** x, y, z, born, height, seed, entity id or -1. */
		final ArrayDeque<double[]> fires = new ArrayDeque<>();
		private int seed;

		Flames() {
			super("Flames", "Fire on hits, smashes and sprinting steps", Category.VISUALS, true);
			bold();
		}

		private void add(double x, double y, double z, double tall, int on) {
			if (fires.size() >= CAP) fires.removeFirst();
			fires.add(new double[] {x, y, z, now(), tall, seed++, on});
		}

		void hit(LivingEntity e, boolean smash) {
			if (hits.on) {
				for (int i = 0; i < (smash ? 16 : 9); i++) {
					double a = TAU * i / 9 + RANDOM.nextDouble(), r = e.getBbWidth() * 0.5;
					add(Math.cos(a) * r, RANDOM.nextDouble() * e.getBbHeight() * 0.65, Math.sin(a) * r, 0.7 + RANDOM.nextDouble() * 0.6, e.getId());
				}
			}
			if (!smash || !rings.on) return;
			for (int i = 0; i < 26; i++) {
				double a = TAU * i / 26, r = 2.1 + RANDOM.nextDouble() * 0.5;
				add(e.getX() + Math.cos(a) * r, e.getY(), e.getZ() + Math.sin(a) * r, 0.9 + RANDOM.nextDouble() * 0.9, -1);
			}
		}

		void tick() {
			if (enabled()) step(mc.player);
		}

		private boolean theirs;

		void step(Player p) {
			theirs = p != mc.player;
			if (!steps.on || !p.isSprinting() || !p.onGround() || p.isInWater()) return;
			add(p.getX() + (RANDOM.nextDouble() - 0.5) * 0.35, p.getY(), p.getZ() + (RANDOM.nextDouble() - 0.5) * 0.35, 0.45 + RANDOM.nextDouble() * 0.35, -1);
		}

		void render() {
			if (fires.isEmpty()) return;
			double t = now(), last = life.get();
			fires.removeIf(f -> t - f[3] > last || !theirs && !enabled());
			int lit = 0;
			for (double[] f : fires) {
				double age = (t - f[3]) / last, k = Math.min(1, age * 9) * Math.pow(1 - age, 0.7), x = f[0], y = f[1], z = f[2];
				if (f[6] >= 0) {
					Entity e = mc.level.getEntity((int) f[6]);
					if (e == null) continue;
					float part = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
					x += Mth.lerp(part, e.xo, e.getX());
					y += Mth.lerp(part, e.yo, e.getY()) + age * 0.25;
					z += Mth.lerp(part, e.zo, e.getZ());
				}
				int c = tint.at((float) (f[5] % 7) * 0.04F);
				double tall = f[4] * size.get() * (0.35 + 0.65 * k);
				World3D.flame(x, y, z, (0.22 + 0.16 * f[4]) * size.get(), tall, (int) f[5], glow(c, k));
				if (((int) f[5]) % 5 == 0 && lit++ < 6) World3D.light(x, y + 0.4, z, 5, c, (1.3 + 0.35 * Math.sin(t * 17 + f[5])) * k);
			}
		}
	}

	static final class PearlPreview extends Module {
		private final Setting.Tint tint = tint("Colour", "", 2);
		private final Setting.Range width = range("Width", "", 1, 0.3, 3, 0.1, "×");
		PearlPreview() {
			super("Pearl Preview", "The arc and landing spot while you hold a pearl", Category.VISUALS, true);
		}

		void render(float partial) {
			LocalPlayer p = mc.player;
			if (!p.getMainHandItem().is(Items.ENDER_PEARL) && !p.getOffhandItem().is(Items.ENDER_PEARL)) return;
			Vec3 pos = p.getEyePosition(partial).add(0, -0.1, 0), moving = p.getKnownMovement();
			Vec3 v = p.getViewVector(partial).scale(1.5).add(moving.x, p.onGround() ? 0 : moving.y, moving.z);
			boolean lands = false;
			for (int i = 0; i < 120 && !lands; i++) {
				// Same order as the real pearl: gravity, drag, then move.
				v = v.add(0, -0.03, 0).scale(0.99);
				Vec3 next = pos.add(v);
				HitResult hit = mc.level.clip(new ClipContext(pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
				lands = hit.getType() != HitResult.Type.MISS;
				pos = lands ? hit.getLocation() : next;
				World3D.point(pos.x, pos.y, pos.z, 0.07 * width.get(), glow(tint.at(i / 40F), 0.85 * Mth.clamp((i - 1) / 5F, 0, 1)));
			}
			World3D.finish(false);
			if (lands) World3D.light(pos.x, pos.y + 0.5, pos.z, 4, tint.b(), 1.4);
			if (lands) World3D.sigil(pos.x, pos.y + 0.03, pos.z, 0.75 + 0.05 * Math.sin(now() * 4), now() * 0.5, tint.b());
		}
	}
}
