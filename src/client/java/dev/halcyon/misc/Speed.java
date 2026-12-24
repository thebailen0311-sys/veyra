package dev.halcyon.misc;

import dev.halcyon.core.Category;
import dev.halcyon.core.Module;
import dev.halcyon.core.Modules;
import dev.halcyon.core.Setting;
import dev.halcyon.visual.VisualModules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.Particle;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.phys.Vec3;

/** Leaves out work nobody sees. Players are always drawn. */
public final class Speed {
	private static final Minecraft mc = Minecraft.getInstance();
	private static Background background;
	private static Entities entities;
	private static Particles particles;
	private static Detail detail;

	private Speed() {
	}

	public static void register() {
		detail = Modules.add(new Detail());
		background = Modules.add(new Background());
		entities = Modules.add(new Entities());
		particles = Modules.add(new Particles());
	}

	static final class Background extends Module {
		private final Setting.Range limit = range("Frames per second", "While another window is in front", 20, 5, 60, 5, "");

		Background() {
			super("Background Limit", "Fewer frames while you are in another window", Category.SPEED, true);
		}
	}

	static final class Entities extends Module {
		private final Setting.Range items = range("Items", "Also experience and arrows lying around", 32, 8, 128, 8, " m");
		private final Setting.Range decor = range("Stands and frames", "Armour stands, item frames, paintings", 40, 8, 128, 8, " m");
		private final Setting.Range mobs = range("Mobs", "", 64, 16, 128, 8, " m");

		Entities() {
			super("Entity Limits", "Far items, stands and mobs are not drawn; players always are", Category.SPEED, true);
		}

		boolean drops(Entity e, double x, double y, double z) {
			if (e instanceof Player || e == VisualModules.opponent() || e.isVehicle()) return false;
			// An armour stand with only a name is how servers write in the air.
			if (e instanceof ArmorStand && e.isInvisible()) return false;
			double far = e instanceof ItemEntity || e instanceof ExperienceOrb || e instanceof AbstractArrow && e.getDeltaMovement().lengthSqr() < 0.01 ? items.get()
				: e instanceof ArmorStand || e instanceof HangingEntity ? decor.get() : e instanceof LivingEntity ? mobs.get() : 0;
			return far > 0 && e.distanceToSqr(x, y, z) > far * far;
		}
	}

	static final class Particles extends Module {
		private final Setting.Range far = range("Distance", "", 32, 4, 64, 4, " m");
		private final Setting.Range most = range("Most per tick", "Mace slams and explosions make thousands", 150, 10, 1000, 10, "");
		private final Setting.Range share = range("Keep", "", 100, 0, 100, 5, "%");
		private int count;
		private float owed;

		Particles() {
			super("Particle Limits", "Caps the game's own particles", Category.SPEED, true);
		}

		boolean drops(Particle p) {
			if (count >= most.i()) return true;
			Vec3 at = p.getBoundingBox().getCenter();
			if (mc.player != null && mc.player.getEyePosition().distanceToSqr(at) > far.get() * far.get()) return true;
			owed += share.f() / 100;
			if (owed < 0.999F) return true;
			owed -= 1;
			count++;
			return false;
		}
	}

	static final class Detail extends Module {
		private final Setting.Range goal = range("Keep above", "Sky, glow and air particles give way first", 60, 30, 240, 10, " fps");
		private int level, wait;

		Detail() {
			super("Smart Detail", "Lowers Glasune's effects while frames are tight", Category.SPEED, true);
			action("Fast video settings", "Shadows and clouds off, less blending", () -> "Apply", () -> {
				mc.options.entityShadows().set(false);
				mc.options.cloudStatus().set(net.minecraft.client.CloudStatus.OFF);
				mc.options.biomeBlendRadius().set(1);
				mc.options.save();
				dev.halcyon.hud.Toasts.success(name, "Video settings changed");
			});
		}

		@Override
		protected void onDisable() {
			level = 0;
		}

		void tick() {
			if (!enabled() || --wait > 0 || !mc.isWindowActive()) return;
			wait = 20;
			int limit = mc.getFramerateLimitTracker().getFramerateLimit(), fps = mc.getFps();
			double want = Math.min(goal.get(), limit * 0.9);
			if (fps <= 0) return;
			if (fps < want * 0.9 && level < 3) {
				level++;
				wait = 40;
			} else if (level > 0 && (fps > want * 1.35 || fps > limit * 0.97)) {
				// Slow to come back, so it does not swing up and down.
				level--;
				wait = 120;
			}
		}
	}

	/** 0 is everything, 3 the least. */
	public static int less() {
		return detail != null && detail.enabled() ? detail.level : 0;
	}

	public static void tick() {
		particles.count = 0;
		detail.tick();
	}

	public static int frames(int limit) {
		return background != null && background.enabled() && mc.getWindow() != null && !mc.isWindowActive() && mc.level != null ? Math.min(limit, background.limit.i()) : limit;
	}

	public static boolean drops(Entity e, double x, double y, double z) {
		return entities != null && entities.enabled() && entities.drops(e, x, y, z);
	}

	public static boolean drops(Particle p) {
		return particles != null && particles.enabled() && particles.drops(p);
	}
}
