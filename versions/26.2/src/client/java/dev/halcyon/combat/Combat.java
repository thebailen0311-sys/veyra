package dev.halcyon.combat;

import dev.halcyon.core.Modules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.MaceItem;

/** Fixed order for everything that acts at the start of a tick, so two features never fight over a click. */
public final class Combat {
	private static boolean smashed, acted;
	/** Ticks with more than one click, and what was in the hand at each click; for the tests. */
	public static int doubles;
	public static StringBuilder log;

	/** One hand action per tick: true once a feature has clicked in this one. */
	static boolean acted() {
		return acted;
	}

	/** Vanilla's click routines report here while our own code is running. */
	public static void clicked() {
		if (acted) doubles++;
		LocalPlayer self = Minecraft.getInstance().player;
		if (log != null && self != null) log.append(self.tickCount).append(':').append(self.getMainHandItem().getItem()).append(' ');
		acted = true;
	}


	private Combat() {
	}

	public static void beforeInput() {
		acted = false;
		LocalPlayer self = Minecraft.getInstance().player;
		if (self != null) Modules.pilot.outcome(self);
		if (self == null || self.isDeadOrDying()) {
			Look.reset();
			HitSwap.reset();
			return;
		}
		// The server forgets a fall when you rise and after a smash. The client keeps counting unless told.
		if (self.getY() > self.yo || smashed) self.resetFallDistance();
		smashed = false;
		Modules.pilot.tick(self);
		if (Modules.pilot.driving()) {
			Look.reset();
			HitSwap.reset();
			return;
		}
		Modules.jumpReset.tick(self);
		Modules.sprintReset.tick(self);
		HitSwap.tick();
		Modules.totem.tick(self);
		Modules.lunge.tick(self);
		Modules.mace.tick(self);
		Modules.spear.beforeInput();
		Modules.trigger.beforeInput();
		Modules.hitFix.tick(self);
		Modules.crossbowCart.tick(self);
		Modules.instantCart.tick(self);
		Modules.hitCrystal.tick(self);
		Modules.autoCrystal.tick(self);
		Modules.anchor.tick(self);
		Modules.heal.tick(self);
		Modules.trap.tick(self);
		Modules.drain.tick(self);
		Look.tick();
	}

	/** The game reads no keys while a screen is open, so what works inside one runs after the tick. */
	public static void afterTick(LocalPlayer self) {
		if (self.isDeadOrDying()) {
			Look.reset();
			HitSwap.reset();
			return;
		}
		// A silent turn has to find its way back here too, or it would stay frozen behind the open screen.
		if (Minecraft.getInstance().gui.screen() != null) Look.tick();
		Modules.inventoryTotem.tick(self);
		Refill.tick(self);
		if (Minecraft.getInstance().gui.screen() != null) Modules.pilot.whileOpen(self);
	}

	public static void onAttack(Entity target) {
		LocalPlayer self = Minecraft.getInstance().player;
		smashed |= self.getMainHandItem().getItem() instanceof MaceItem && MaceItem.canSmashAttack(self);
		if (target instanceof LivingEntity && !Modules.pilot.driving()) Modules.sprintReset.hit(Minecraft.getInstance().player, target);
	}
}
