package dev.halcyon.combat;

import dev.halcyon.core.Category;
import dev.halcyon.core.Module;
import dev.halcyon.core.Setting;
import dev.halcyon.misc.ClickBridge;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Points the spear at an opponent, silently or with the camera, and jabs when it will connect. */
public final class SpearAim extends Module {
	private final Setting.Toggle silent = toggle("Silent", "Your camera stays where it is", false);
	private final Setting.Range speed = when(range("Speed", "Top turning speed", 5, 1, 10, 0.5, ""), Rotations::own);
	private final Setting.Range smoothing = when(range("Smoothing", "How softly it starts and stops", 3.5, 1, 10, 0.5, ""), Rotations::own);
	private final Setting.Range fov = range("Field of view", "How far from your crosshair it may reach", 90, 20, 180, 5, "°");
	private final Setting.Range distance = range("Distance", "Tracks early so a charge is already lined up", 9, 4, 16, 0.5, " m");
	private final Setting.Toggle jab = toggle("Auto jab", "Stabs when charged, in reach and lined up", true);
	private final Setting.Toggle players = toggle("Players", "", true);
	private final Setting.Toggle hostiles = toggle("Hostile mobs", "", true);

	private LivingEntity target;
	private String state = "";

	public SpearAim() {
		super("Spear Aim", "Smooth aim and jabs for the spear", Category.COMBAT, false);
		bold();
		presets(1, new String[] {"Smooth", "Balanced", "Fast"}, new double[][] {{3, 6.5, 60}, {5, 3.5, 90}, {9, 1.5, 140}}, speed, smoothing, fov);
	}

	@Override
	public String status() {
		return state;
	}

	public LivingEntity target() {
		return enabled() ? target : null;
	}

	private Vec3 point;

	@Override
	public void plan(dev.halcyon.visual.Guide.Plan p) {
		if (target() == null || !target.isAlive()) return;
		p.target(target).step(state.equals("jab") ? "Jab" : "Tracking", 0, 1).aim(point);
	}

	void beforeInput() {
		LocalPlayer self = mc.player;
		state = "";
		target = enabled() && mc.gui.screen() == null && self.getMainHandItem().has(DataComponents.PIERCING_WEAPON) ? pick(self) : null;
		if (target == null) return;

		// The jab goes out before this tick's movement packet, so it lands along the direction sent last tick.
		if (jab.on && !Combat.acted() && !self.isUsingItem() && self.getAttackStrengthScale(0) >= 1 && linedUp(self)) {
			((ClickBridge) mc).halcyon$attack();
			state = "jab";
		} else state = "tracking";

		Vec3 lead = target.position().subtract(target.xo, target.yo, target.zo).subtract(self.position().subtract(self.xo, self.yo, self.zo));
		AABB box = target.getBoundingBox();
		point = new Vec3(box.getCenter().x, Mth.clamp(self.getEyeY(), box.minY + 0.4, box.maxY - 0.35), box.getCenter().z).add(lead);
		Look.toward(point, silent.on, speed.get(), smoothing.get());
	}

	private LivingEntity pick(LocalPlayer self) {
		LivingEntity best = null;
		double bestScore = Double.MAX_VALUE;
		Vec3 eye = self.getEyePosition();
		for (Entity e : mc.level.getEntities(self, self.getBoundingBox().inflate(distance.get() + 1), e -> Targets.valid(e, players.on, hostiles.on, false))) {
			AABB box = e.getBoundingBox();
			if (box.distanceToSqr(eye) > distance.get() * distance.get()) continue;
			double[] err = AimAssist.error(self, eye, box.getCenter());
			double angle = Math.hypot(err[0], err[1]);
			if (angle > fov.get() / 2 || !self.hasLineOfSight(e)) continue;
			double score = angle + self.distanceTo(e) * 3 - (e == target ? 15 : 0);
			if (score < bestScore) {
				bestScore = score;
				best = (LivingEntity) e;
			}
		}
		return best;
	}

	private boolean linedUp(LocalPlayer self) {
		var range = self.getAttackRangeWith(self.getMainHandItem());
		Vec3 eye = self.getEyePosition();
		var hit = target.getBoundingBox().clip(eye, eye.add(Look.sent().scale(range.effectiveMaxRange(self))));
		return hit.isPresent() && hit.get().distanceTo(eye) >= range.effectiveMinRange(self);
	}
}
