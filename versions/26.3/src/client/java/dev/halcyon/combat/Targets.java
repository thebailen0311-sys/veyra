package dev.halcyon.combat;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.phys.Vec3;

/** Shared rules for who counts as an opponent. */
public final class Targets {
	private Targets() {
	}

	public static boolean valid(Entity entity, boolean players, boolean hostiles, boolean others) {
		LocalPlayer self = Minecraft.getInstance().player;
		if (!(entity instanceof LivingEntity living) || self == null || living == self) return false;
		if (!living.isAlive() || living.isSpectator() || living instanceof ArmorStand) return false;
		if (living instanceof Player player) {
			// Servers often put everyone on one team for names or collisions. Only skip people the game itself will not let you hit.
			return players && !player.isCreative() && self.canHarmPlayer(player);
		}
		return living instanceof Enemy ? hostiles : others;
	}

	/** The opponent closest to the crosshair, for features that act at a distance. */
	public static LivingEntity nearCrosshair(double reach, double cone) {
		return nearCrosshair(reach, cone, true);
	}

	public static LivingEntity nearCrosshair(double reach, double cone, boolean mobs) {
		LocalPlayer self = Minecraft.getInstance().player;
		LivingEntity best = null;
		double bestAngle = cone;
		for (Entity e : self.level().getEntities(self, self.getBoundingBox().inflate(reach), e -> valid(e, true, mobs, false))) {
			Vec3 to = e.getBoundingBox().getCenter().subtract(self.getEyePosition());
			double angle = Math.toDegrees(Math.acos(Math.min(1, to.normalize().dot(self.getLookAngle()))));
			if (angle < bestAngle && to.length() <= reach && self.hasLineOfSight(e)) {
				bestAngle = angle;
				best = (LivingEntity) e;
			}
		}
		return best;
	}

	public static boolean isWeapon(ItemStack stack) {
		return stack.is(ItemTags.SWORDS) || stack.is(ItemTags.AXES) || stack.getItem() instanceof MaceItem
			|| stack.getItem() instanceof TridentItem || stack.has(DataComponents.PIERCING_WEAPON);
	}

	/** True when a hit from the attacker would land on a raised shield. */
	public static boolean blocksFrom(LivingEntity target, Entity attacker) {
		if (!target.isBlocking()) return false;
		Vec3 toAttacker = attacker.position().subtract(target.position()).multiply(1, 0, 1).normalize();
		Vec3 facing = Vec3.directionFromRotation(0, target.getYHeadRot());
		return toAttacker.dot(facing) > 0;
	}
}
