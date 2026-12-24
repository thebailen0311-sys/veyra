package dev.halcyon.combat;

import dev.halcyon.core.Category;
import dev.halcyon.core.Module;
import dev.halcyon.core.Modules;
import dev.halcyon.core.Setting;
import dev.halcyon.hud.Toasts;
import dev.halcyon.misc.ClickBridge;
import java.util.Random;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Mace and spear macros. They change the held slot and press attack the way your own hands would. */
public final class MaceModules {
	private static final Random RANDOM = new Random();

	private MaceModules() {
	}

	public static final class AutoMace extends Module {
		private final Setting.Range fall = range("Minimum fall", "Blocks fallen before it swings", 1.6, 1.5, 12, 0.1, " m");
		private final Setting.Range reaction = reaction("Time on target before the hit");
		private final Setting.Range chance = range("Hit chance", "", 100, 10, 100, 5, "%");
		private final Setting.Toggle swap = toggle("Swap from any item", "Off: only with the mace in hand", true);
		private final Setting.Range back = delay("Swap back", "", 50, 50, 500);
		private final Setting.Toggle stun = toggle("Auto stun slam", "Axe on a raised shield, then the mace", true);
		private final Setting.Range stunChance = when(range("Stun chance", "", 100, 0, 100, 5, "%"), () -> stun.on);
		private final Setting.Range stunDelay = when(delay("Axe to mace delay", "The mace is in your hand from the tick after the axe", 50, 50, 250), () -> stun.on);
		private final Setting.Choice breach = choice("Breach mace", "Auto uses it on short falls against armour", 0, "Auto", "Always", "Never");
		private final Setting.Range breachBelow = when(range("Breach below", "Fall where density takes over", 4, 1.5, 12, 0.5, " m"), () -> breach.is("Auto"));
		private final Setting.Toggle ground = toggle("Breach on the ground", "Charged hits land with the breach mace", false);
		private final Setting.Toggle spearReach = toggle("Spear reach", "Stabs with the spear when it reaches first during a fall", false);
		private final Setting.Toggle players = toggle("Players", "", true);
		private final Setting.Toggle hostiles = toggle("Hostile mobs", "", true);

		private final Setting.Toggle silent = toggle("Silent aim", "Turns to your opponent while you fall; your camera stays where it is", false);
		private final Setting.Range cone = when(range("Silent angle", "How far from your crosshair an opponent may be", 120, 10, 180, 5, "°"), () -> silent.on);
		private final Setting.Range height = when(range("Silent height", "Blocks you have to be above your opponent before it starts turning", 3, 0, 12, 0.5, " m"), () -> silent.on);
		private final Setting.Range pace = when(range("Silent speed", "", 8, 1, 10, 0.5, ""), () -> silent.on && Rotations.own());
		private final Setting.Range ease = when(range("Silent smoothing", "", 4, 1, 10, 0.5, ""), () -> silent.on && Rotations.own());

		private LivingEntity target, slam, diving;
		private long acquired;
		private int returnTo = -1, returnIn, slamIn, rest, mine = -1;
		private boolean skip, plain;

		public AutoMace() {
			super("Auto Mace", "Smashes when you fall onto someone", Category.COMBAT, false);
			bold();
			presets(1, new String[] {"Relaxed", "Balanced", "Fast"}, new double[][] {{120, 85, 6, 2}, {30, 100, 4, 1}, {0, 100, 3, 1}}, reaction, chance, back, stunDelay);
		}

		@Override
		protected void onDisable() {
			if (returnTo >= 0 && mc.player != null) mc.player.getInventory().setSelectedSlot(returnTo);
			returnTo = -1;
			target = slam = diving = null;
		}

		@Override
		public void plan(dev.halcyon.visual.Guide.Plan p) {
			LivingEntity on = slam != null ? slam : diving != null ? diving : target;
			if (on == null || !on.isAlive() || mc.player == null) return;
			p.target(on).step(slam != null ? "Stun slam" : mc.player.onGround() ? "Ready" : "Falling", 0, 1).falling();
			if (!mc.player.onGround()) p.aim(on.getBoundingBox().getCenter());
		}

		void tick(LocalPlayer self) {
			if (returnTo >= 0 && self.getInventory().getSelectedSlot() != mine) returnTo = -1;
			if (returnTo >= 0 && slam == null && --returnIn <= 0) {
				self.getInventory().setSelectedSlot(returnTo);
				returnTo = -1;
			}
			if (rest > 0) rest--;
			if (!enabled() || mc.gui.screen() != null || self.isUsingItem() || self.isSpectator()) {
				slam = null;
				return;
			}
			// A turn started now goes out with this tick's movement packet; the hit follows once the server has it.
			LivingEntity below = silent.on && !self.onGround() && (slam != null || self.fallDistance >= Math.min(1, fall.get()) && mace(self) >= 0) ? slam != null ? slam : Targets.nearCrosshair(9, cone.get() / 2, hostiles.on) : null;
			// Once it has begun it stays with the same opponent until you have landed.
			if (self.onGround() || diving != null && (!diving.isAlive() || self.distanceTo(diving) > 14)) diving = null;
			if (diving != null && silent.on && slam == null) below = diving;
			else if (below != null && self.getY() - below.getY() < height.get()) below = null;
			diving = below;
			if (below != null && Targets.valid(below, players.on, hostiles.on, false)) {
				AABB box = below.getBoundingBox();
				Vec3 eye = self.getEyePosition(), closing = below.position().subtract(below.xo, below.yo, below.zo).subtract(self.position().subtract(self.xo, self.yo, self.zo));
				Look.toward(new Vec3(box.getCenter().x, Mth.clamp(eye.y, box.minY + 0.4, box.maxY - 0.3), box.getCenter().z).add(closing), true, pace.get(), ease.get());
			}
			// While a silent turn is on, only what lies along the server's direction counts.
			HitResult seen = Look.silentNow() ? Look.pick() : mc.hitResult;
			LivingEntity aimed = seen instanceof EntityHitResult hit && Targets.valid(hit.getEntity(), players.on, hostiles.on, false) ? (LivingEntity) hit.getEntity() : null;
			if (slam != null) {
				if (--slamIn > 0) return;
				if (aimed == slam && MaceItem.canSmashAttack(self)) strike(self, mace(self, aimed), "Stun slam");
				slam = null;
				return;
			}
			// You see them long before they are in reach, so the reaction time runs during the fall.
			LivingEntity coming = aimed != null ? aimed : self.onGround() ? null : Targets.nearCrosshair(9, 25, hostiles.on);
			if (coming == null) {
				target = null;
				return;
			}
			long now = System.currentTimeMillis();
			if (coming != target) {
				target = coming;
				acquired = now;
				skip = RANDOM.nextDouble() * 100 >= chance.get();
				plain = RANDOM.nextDouble() * 100 >= stunChance.get();
			}
			if (self.onGround()) skip = RANDOM.nextDouble() * 100 >= chance.get();
			if (aimed == null && spearReach.on && !self.onGround() && MaceItem.canSmashAttack(self)
				&& self.fallDistance >= fall.get() && !Combat.acted() && rest <= 0 && !skip
				&& now - acquired >= reaction.roll(acquired)) {
				int spear = HitSwap.slot(s -> s.has(DataComponents.PIERCING_WEAPON));
				if (spear >= 0) {
					int from = HitSwap.home(self);
					if (returnTo < 0 && from != spear) returnTo = from;
					returnIn = back.i();
					self.getInventory().setSelectedSlot(mine = spear);
					mc.hitResult = Look.pick();
					if (mc.hitResult instanceof EntityHitResult ehr
						&& Targets.valid(ehr.getEntity(), players.on, hostiles.on, false)
						&& ehr.getEntity().distanceTo(self) <= self.entityInteractionRange()) {
						HitSwap.direct(() -> ((ClickBridge) mc).halcyon$attack());
						rest = 4;
						Toasts.success(name, "Spear reach");
					} else {
						self.getInventory().setSelectedSlot(from);
						if (returnTo >= 0 && returnTo == from) returnTo = -1;
					}
					return;
				}
			}
			if (aimed == null || Combat.acted() || rest > 0 || skip || now - acquired < reaction.roll(acquired)) return;
			if (!swap.on && !(self.getMainHandItem().getItem() instanceof MaceItem)) return;

			if (MaceItem.canSmashAttack(self) && self.fallDistance >= fall.get()) {
				int mace = mace(self, aimed), axe = HitSwap.slot(s -> s.is(ItemTags.AXES));
				if (mace < 0) return;
				if (Targets.blocksFrom(aimed, self)) {
					if (!stun.on || plain || axe < 0) return;
					hit(self, axe);
					slam = aimed;
					slamIn = stunDelay.i();
				} else strike(self, mace, "Smash");
			} else if (ground.on && self.onGround() && !Targets.blocksFrom(aimed, self) && Targets.isWeapon(self.getMainHandItem()) && self.getAttackStrengthScale(0.5F) >= 1 && aimed.hurtTime <= 1) {
				int mace = HitSwap.slot(s -> s.getItem() instanceof MaceItem && HitSwap.has(s, Enchantments.BREACH));
				if (mace >= 0) hit(self, mace);
			}
		}

		boolean pending() {
			return returnTo >= 0;
		}

		private static int mace(LocalPlayer self) {
			return HitSwap.slot(s -> s.getItem() instanceof MaceItem);
		}

		private int mace(LocalPlayer self, LivingEntity aimed) {
			int sharp = HitSwap.slot(s -> s.getItem() instanceof MaceItem && HitSwap.has(s, Enchantments.BREACH));
			int heavy = HitSwap.slot(s -> s.getItem() instanceof MaceItem && !HitSwap.has(s, Enchantments.BREACH));
			boolean pierce = breach.is("Always") || breach.is("Auto") && self.fallDistance < breachBelow.get() && aimed.getArmorValue() >= 10;
			return pierce && sharp >= 0 || heavy < 0 ? sharp : heavy;
		}

		private void strike(LocalPlayer self, int slot, String what) {
			if (slot < 0) return;
			hit(self, slot);
			rest = 4;
			Toasts.success(name, what);
		}

		private void hit(LocalPlayer self, int slot) {
			int from = HitSwap.home(self);
			if (returnTo < 0 && from != slot) returnTo = from;
			returnIn = back.i();
			self.getInventory().setSelectedSlot(mine = slot);
			if (Look.silentNow()) mc.hitResult = Look.pick();
			if (mc.hitResult instanceof EntityHitResult ehr && ehr.getEntity().distanceTo(self) > self.entityInteractionRange()) return;
			HitSwap.direct(() -> ((ClickBridge) mc).halcyon$attack());
		}
	}

	/** Its key is the trigger: one press, one dash. */
	public static final class LungeMacro extends Module {
		private final Setting.Choice mode = choice("Attribute swap", "The dash uses the charge of the item you hold", 0, "On", "Off");
		private final Setting.Toggle jump = toggle("Jump first", "On the ground the dash dies quickly", true);
		private final Setting.Range before = when(delay("Jump to dash", "", 50, 50, 300), () -> jump.on);
		private final Setting.Range hold = delay("Swap to stab", "0 stabs with the charge of the item you held before, more lets you see the spear first", 0, 0, 500);
		private final Setting.Range back = delay("Swap back", "", 200, 50, 600);
		private int from = -1, step, wait, age;

		public LungeMacro() {
			super("Lunge Macro", "Bind a key: jumps, dashes with the spear, swaps back", Category.COMBAT, false);
			bold();
		}

		@Override
		public boolean remembered() {
			return false;
		}

		@Override
		protected boolean announces() {
			return false;
		}

		@Override
		protected void onEnable() {
			step = wait = age = 0;
			from = -1;
		}

		@Override
		protected void onDisable() {
			if (from >= 0 && mc.player != null) mc.player.getInventory().setSelectedSlot(from);
			from = -1;
		}

		@Override
		public void plan(dev.halcyon.visual.Guide.Plan p) {
			if (mc.player == null) return;
			p.step(new String[] {"Jump", "Spear", "Dash", "Swap back"}[Math.min(3, step)], Math.min(3, step), 4).aim(mc.player.getEyePosition().add(mc.player.getLookAngle().scale(6)));
		}

		private void stop(String why) {
			if (why != null) Toasts.fail(name, why);
			setEnabled(false);
		}

		void tick(LocalPlayer self) {
			if (!enabled() || mc.gui.screen() != null || self.isUsingItem() || Combat.acted()) return;
			int spear = HitSwap.slot(s -> s.has(DataComponents.PIERCING_WEAPON));
			if (spear < 0) {
				stop("no spear in your hotbar");
				return;
			}
			if (self.getFoodData().getFoodLevel() <= 6 && !self.getAbilities().mayfly) {
				stop("too hungry to lunge, eat first");
				return;
			}
			if (++age > 60) {
				stop("the spear never charged");
				return;
			}
			if (wait > 0) {
				wait--;
				return;
			}
			if (step == 0) {
				boolean swapping = mode.is("On");
				if (!swapping && from < 0) {
					from = HitSwap.home(self);
					self.getInventory().setSelectedSlot(spear);
					return;
				}
				if (self.getAttackStrengthScale(0) < 1) return;
				if (jump.on && self.onGround()) {
					self.jumpFromGround();
					wait = before.i() - 1;
				}
				step = 1;
				return;
			}
			if (step == 1) {
				boolean held = self.getInventory().getSelectedSlot() == spear;
				if (from < 0) from = HitSwap.home(self);
				self.getInventory().setSelectedSlot(spear);
				step = 2;
				int pause = held ? 0 : hold.i();
				if (pause > 0) {
					wait = pause - 1;
					return;
				}
			}
			if (step == 2) {
				if (self.getAttackStrengthScale(0) < 1) return;
				mc.hitResult = Look.pick();
				if (mc.hitResult instanceof EntityHitResult ehr && ehr.getEntity().distanceTo(self) > self.entityInteractionRange()) return;
				HitSwap.direct(() -> ((ClickBridge) mc).halcyon$attack());
				Toasts.success(name, "Lunged");
				step = 3;
				wait = Math.max(1, back.i()) - 1;
				return;
			}
			stop(null);
		}
	}
}
