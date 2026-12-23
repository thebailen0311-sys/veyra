package dev.halcyon.combat;

import dev.halcyon.core.Category;
import dev.halcyon.core.Module;
import dev.halcyon.core.Modules;
import dev.halcyon.core.Setting;
import dev.halcyon.misc.ClickBridge;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * Makes your own clicks count. A swing at nothing is left out, since it would empty the attack meter, and clicks that
 * come too early turn into one full hit as soon as the meter allows it. Reach and aim stay yours.
 */
public final class HitFix extends Module {
	private final Setting.Toggle air = toggle("No empty swings", "A click with nobody in reach does not swing, so your attack meter stays full", true);
	private final Setting.Toggle spam = toggle("Fix spam clicks", "Clicking too fast gives one full hit instead of many weak ones", true);
	private final Setting.Range charge = when(range("Charge", "How full the attack meter must be for the hit", 95, 80, 100, 1, "%"), () -> spam.on);
	private final Setting.Range keep = range("Remember click", "A click just before they are in reach still hits", 8, 0, 12, 1, " ticks");
	private final Setting.Toggle blocks = toggle("Ignore blocks in a fight", "Clicks on the ground next to an opponent do not swing either", true);
	private final Setting.Toggle weapons = toggle("Weapons only", "Do nothing with other items in hand", true);
	private int left;

	public HitFix() {
		super("Hit Fix", "No swings at the air, and spam clicking gives full hits", Category.COMBAT, false);
	}

	@Override
	protected void onDisable() {
		left = 0;
	}

	private static LivingEntity on(HitResult seen) {
		return seen instanceof EntityHitResult hit && hit.getEntity() instanceof LivingEntity foe && foe.isAlive() ? foe : null;
	}

	/** Whether the meter matters for this hit: a falling mace lives from its height, a spear from its own charge. */
	private boolean full(LocalPlayer self) {
		return self.getAttackStrengthScale(0.5F) >= charge.get() / 100.0 || self.getMainHandItem().getItem() instanceof MaceItem && MaceItem.canSmashAttack(self);
	}

	/** One of your own clicks. True when it should not swing now. */
	public boolean hold() {
		LocalPlayer self = mc.player;
		if (!enabled() || self == null || self.isSpectator() || self.isUsingItem()) return false;
		ItemStack held = self.getMainHandItem();
		if (held.has(DataComponents.PIERCING_WEAPON) || weapons.on && !Targets.isWeapon(held)) return false;
		HitResult seen = Look.pick();
		if (on(seen) != null) {
			if (!spam.on || full(self)) {
				left = 0;
				mc.hitResult = seen;
				return false;
			}
			// Long enough for any weapon to fill up; aiming away forgets it.
			left = 30;
			return true;
		}
		// A crystal, a boat or a painting is hit as always.
		if (seen instanceof EntityHitResult) return false;
		if (seen != null && seen.getType() == HitResult.Type.BLOCK && !(blocks.on && fighting(self))) return false;
		if (!air.on) return false;
		left = Math.max(left, keep.i());
		return true;
	}

	private static boolean fighting(LocalPlayer self) {
		for (var e : self.level().getEntities(self, self.getBoundingBox().inflate(6), e -> e instanceof LivingEntity && Targets.valid(e, true, true, false))) if (self.hasLineOfSight(e)) return true;
		return false;
	}

	void tick(LocalPlayer self) {
		if (left <= 0 || !enabled()) return;
		left--;
		if (mc.gui.screen() != null || self.isUsingItem() || self.isHandsBusy()) {
			left = 0;
			return;
		}
		HitResult seen = Look.pick();
		if (on(seen) == null) {
			left = Math.min(left, keep.i());
			return;
		}
		if (Combat.acted() || spam.on && !full(self) || Modules.trap.running() || Modules.crossbowCart.running() || Modules.instantCart.running()) return;
		left = 0;
		mc.hitResult = seen;
		((ClickBridge) mc).halcyon$attack();
		// Clicks of the same tick are part of this one.
		while (mc.options.keyAttack.consumeClick()) {
		}
	}
}
