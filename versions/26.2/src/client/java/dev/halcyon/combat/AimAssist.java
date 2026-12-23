package dev.halcyon.combat;

import dev.halcyon.core.Category;
import dev.halcyon.core.Legit;
import dev.halcyon.core.Module;
import dev.halcyon.core.Setting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Eases the crosshair toward an opponent by adding whole mouse counts to the player's own movement,
 * so turning has the same grain as a real mouse at the current sensitivity.
 */
public final class AimAssist extends Module {
	private final Setting.Range speed = range("Strength", "How firmly it pulls", 4, 1, 10, 0.5, "");
	private final Setting.Range fov = range("Field of view", "Only helps inside this cone", 70, 10, 180, 5, "°");
	private final Setting.Range distance = range("Distance", "", 5, 2, 8, 0.25, " m");
	private final Setting.Choice spot = choice("Aim at", "Nearest stops as soon as you are on the body", 0, "Nearest", "Chest");
	private final Setting.Range vertical = range("Vertical", "Share of the pull used up and down", 50, 0, 100, 5, "%");
	private final Setting.Toggle moving = toggle("Only while aiming", "Helps your own mouse movement, never moves alone", false);
	private final Setting.Toggle clicking = toggle("Only while attacking", "Needs the attack button held", false);
	private final Setting.Toggle weapons = toggle("Weapons only", "", true);
	private final Setting.Toggle players = toggle("Players", "", true);
	private final Setting.Toggle hostiles = toggle("Hostile mobs", "", true);
	private final Setting.Toggle others = toggle("Other mobs", "", false);

	private static final double[] NONE = {0, 0};

	private LivingEntity target;
	private final Glide yawGlide = new Glide();
	private final Glide pitchGlide = new Glide();
	private double restX, restY;
	private double sinceMouse = 1;

	public AimAssist() {
		super("Aim Assist", "Smooth pull toward your opponent", Category.COMBAT, false);
		presets(1, new String[] {"Smooth", "Balanced", "Fast"}, new double[][] {{2.5, 50, 35}, {4, 70, 50}, {8, 110, 80}}, speed, fov, vertical);
	}

	public LivingEntity target() {
		return enabled() ? target : null;
	}

	@Override
	public void plan(dev.halcyon.visual.Guide.Plan p) {
		if (target() == null || !target.isAlive()) return;
		p.target(target).step("Aiming", 0, 1).aim(target.getBoundingBox().getCenter());
	}

	@Override
	protected void onDisable() {
		release();
	}

	private void release() {
		target = null;
		yawGlide.stop();
		pitchGlide.stop();
		restX = restY = 0;
	}

	/** @return extra mouse counts for this frame */
	public double[] mouseCounts(double userX, double userY, double seconds) {
		LocalPlayer self = mc.player;
		if (self != null && dev.halcyon.core.Modules.pilot.frame(mc.getDeltaTracker().getGameTimeDeltaPartialTick(true), userX, userY)) {
			release();
			// Cancels the mouse while the bot has the camera.
			return new double[] {-userX, -userY};
		}
		double[] steered = self == null ? null : Look.frame(Math.min(seconds, 0.05));
		if (steered != null) {
			release();
			return steered;
		}
		if (!enabled() || self == null || mc.level == null || mc.gui.screen() != null || mc.options.smoothCamera || self.isScoping()) {
			release();
			return NONE;
		}
		seconds = Math.min(seconds, 0.05);
		sinceMouse = userX != 0 || userY != 0 ? 0 : sinceMouse + seconds;
		if (weapons.on && !Targets.isWeapon(self.getMainHandItem())
			|| (moving.on || Legit.on()) && sinceMouse > 0.12
			|| clicking.on && !mc.options.keyAttack.isDown()) {
			release();
			return NONE;
		}

		float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
		Vec3 eye = self.getEyePosition(partial);
		LivingEntity next = pick(self, eye, partial);
		target = next;
		if (next == null) {
			release();
			return NONE;
		}

		double[] error = error(self, eye, aimPoint(self, next, eye, partial));
		// Eases through velocity, so the pull starts from rest, glides, and settles without a jolt.
		double pull = Legit.atMost(speed.get(), 2.5), smooth = 0.40 / (0.6 + pull * 0.55), cap = 110 + pull * 85;
		double yaw = yawGlide.step(error[0], smooth, cap, seconds);
		double pitch = pitchGlide.step(error[1], smooth * 1.15, cap, seconds) * vertical.get() / 100;

		double sens = mc.options.sensitivity().get() * 0.6 + 0.2;
		double degreesPerCount = sens * sens * sens * 8 * 0.15;
		double countX = yaw / degreesPerCount * (mc.options.invertMouseX().get() ? -1 : 1);
		double countY = pitch / degreesPerCount * (mc.options.invertMouseY().get() ? -1 : 1);
		// Gives way when the player deliberately pulls the other way.
		if (userX * countX < 0) countX *= 0.2;
		if (userY * countY < 0) countY *= 0.2;

		restX += countX;
		restY += countY;
		double wholeX = Math.rint(restX), wholeY = Math.rint(restY);
		restX -= wholeX;
		restY -= wholeY;
		return new double[] {wholeX, wholeY};
	}

	private LivingEntity pick(LocalPlayer self, Vec3 eye, float partial) {
		LivingEntity best = null;
		double bestScore = Double.MAX_VALUE;
		AABB area = self.getBoundingBox().inflate(distance.get() + 1);
		for (Entity e : mc.level.getEntities(self, area, e -> Targets.valid(e, players.on, hostiles.on, others.on))) {
			AABB box = box(e, partial);
			if (box.distanceToSqr(eye) > distance.get() * distance.get()) continue;
			double[] err = error(self, eye, box.getCenter());
			double angle = Math.hypot(err[0], err[1]);
			if (angle > Legit.atMost(fov.get(), 45) / 2 || !self.hasLineOfSight(e)) continue;
			// The current opponent keeps a head start so the pull does not flip between two people.
			double score = angle + Math.sqrt(box.distanceToSqr(eye)) * 2 - (e == target ? 12 : 0);
			if (score < bestScore) {
				bestScore = score;
				best = (LivingEntity) e;
			}
		}
		return best;
	}

	static AABB box(Entity e, float partial) {
		return e.getBoundingBox().move(e.getPosition(partial).subtract(e.position()));
	}

	private Vec3 aimPoint(LocalPlayer self, LivingEntity e, Vec3 eye, float partial) {
		AABB box = box(e, partial);
		if (spot.is("Chest")) return new Vec3(box.getCenter().x, box.minY + box.getYsize() * 0.68, box.getCenter().z);
		AABB inner = box.deflate(box.getXsize() * 0.22, box.getYsize() * 0.12, box.getZsize() * 0.22);
		Vec3 along = eye.add(self.getViewVector(partial).scale(eye.distanceTo(box.getCenter())));
		return new Vec3(
			Mth.clamp(along.x, inner.minX, inner.maxX),
			Mth.clamp(along.y, inner.minY, inner.maxY),
			Mth.clamp(along.z, inner.minZ, inner.maxZ)
		);
	}

	static double[] error(LocalPlayer self, Vec3 eye, Vec3 point) {
		Vec3 d = point.subtract(eye);
		double yaw = Math.toDegrees(Math.atan2(d.z, d.x)) - 90;
		double pitch = -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance()));
		return new double[] {Mth.wrapDegrees(yaw - self.getYRot()), pitch - self.getXRot()};
	}
}
