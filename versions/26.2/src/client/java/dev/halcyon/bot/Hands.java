package dev.halcyon.bot;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** What the brain can do with a body. One version drives the practice bot, the other your own character. */
abstract class Hands {
	/** Movement keys: 1, 0 or -1. Left is positive. */
	int forward, strafe;
	boolean jump, sprint;

	final void letGo() {
		forward = strafe = 0;
		jump = sprint = false;
	}

	/** Direction the body will face when this tick's movement happens. */
	abstract float yaw();

	/** Presses the movement keys that come closest to a world direction. */
	final void walk(Vec3 direction) {
		double length = direction.horizontalDistance();
		if (length < 1.0E-4) return;
		double yaw = Math.toRadians(yaw());
		double ahead = (-Math.sin(yaw) * direction.x + Math.cos(yaw) * direction.z) / length;
		double left = (Math.cos(yaw) * direction.x + Math.sin(yaw) * direction.z) / length;
		forward = ahead > 0.38 ? 1 : ahead < -0.38 ? -1 : 0;
		strafe = left > 0.38 ? 1 : left < -0.38 ? -1 : 0;
	}

	abstract void look(float yaw, float pitch);

	/** Ticks between choosing a direction and throwing along it: your own turn only counts from the next tick. */
	int lag() {
		return 0;
	}

	/** Holds the item with this role from {@link Kit}; does nothing when there is none. */
	abstract void select(int role);

	abstract boolean holding(int role);

	abstract ItemStack item(int role);

	abstract void attack(Entity target);

	abstract void stab();

	abstract void use(InteractionHand hand);

	abstract void release();

	/** Spreads the elytra, as the jump key in the air does. */
	abstract void glide();

	/** Movement over the last tick, which thrown items inherit. */
	abstract Vec3 motion();

	/** Our pearl in flight, as the server has it, or null. */
	abstract Ballistics.Pearl pearl();

	/** Whether the hit the target is showing was ours. */
	abstract boolean struck(LivingEntity target);

	/** Puts a totem in the off hand, or the shield back. */
	abstract boolean totem(boolean back);

	/** Tops up the hotbar between exchanges. */
	abstract void restock();
}
