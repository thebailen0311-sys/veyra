package dev.halcyon.combat;

import dev.halcyon.core.Category;
import dev.halcyon.core.Legit;
import dev.halcyon.core.Module;
import dev.halcyon.core.Setting;
import dev.halcyon.core.Modules;
import dev.halcyon.misc.ClickBridge;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Clicks when the crosshair is on an opponent and the click is worth making.
 * All it does is press vanilla's own attack; reach, cooldown and packets stay the game's business.
 */
public final class TriggerBot extends Module {
	private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

	private final Setting.Choice crits = choice("Crits", "Smart waits for a crit only when it is close and useful", 0, "Smart", "Always", "Off");
	private final Setting.Range maxWait = when(range("Longest wait", "Ticks a ready hit is held for a crit; 0 always hits at once", 2, 0, 12, 1, " ticks"), () -> crits.is("Smart"));
	private final Setting.Range charge = range("Charge", "How full the attack meter must be", 95, 85, 100, 1, "%");
	private final Setting.Range reaction = range("Reaction", "Time on target before the first hit", 0, 0, 300, 10, " ms");
	private final Setting.Toggle early = toggle("Ignore early clicks", "Your own clicks in a fight would empty the attack meter before it is full", true);
	private final Setting.Toggle shields = toggle("Respect shields", "Hold hits a shield would eat, unless you hold an axe", true);
	private final Setting.Toggle weapons = toggle("Weapons only", "Do nothing with other items in hand", true);
	private final Setting.Toggle players = toggle("Players", "", true);
	private final Setting.Toggle hostiles = toggle("Hostile mobs", "", true);
	private final Setting.Toggle others = toggle("Other mobs", "", false);

	private LivingEntity target;
	private long acquired;
	private boolean releaseSprint;
	private String state = "";

	public TriggerBot() {
		super("Trigger Bot", "Hits what you aim at, exactly when it counts", Category.COMBAT, false);
		presets(1, new String[] {"Relaxed", "Balanced", "Fast"}, new double[][] {{100, 120, 6}, {95, 0, 2}, {90, 0, 0}}, charge, reaction, maxWait);
	}

	public boolean releasingSprint() {
		return enabled() && releaseSprint;
	}

	@Override
	protected void onDisable() {
		releaseSprint = false;
		target = null;
		state = "";
	}

	@Override
	public String status() {
		return state;
	}

	@Override
	public void plan(dev.halcyon.visual.Guide.Plan p) {
		if (target == null || !target.isAlive()) return;
		p.target(target).step(switch (state) {
			case "shield" -> "Shield up";
			case "smash" -> "Smash";
			case "hit" -> "Hit";
			default -> "Locked on";
		}, 0, 1);
	}

	public void beforeInput() {
		releaseSprint = false;
		if (!enabled()) return;
		LocalPlayer self = mc.player;
		state = "";
		if (mc.gui.screen() != null || self.isUsingItem() || self.isHandsBusy() || self.isSpectator()) {
			target = null;
			return;
		}

		// What lies under the crosshair now; the game last looked a frame ago.
		HitResult seen = Look.pick();
		LivingEntity aimed = seen instanceof EntityHitResult hit
			&& Targets.valid(hit.getEntity(), players.on, hostiles.on, others.on) ? (LivingEntity) hit.getEntity() : null;
		if (aimed == null) {
			// Slipping off for a moment does not restart the reaction timer for the same opponent.
			if (System.currentTimeMillis() - lastSeen > 400) target = null;
			else if (!weapons.on || Targets.isWeapon(self.getMainHandItem())) spare(self);
			return;
		}
		lastSeen = System.currentTimeMillis();
		if (aimed != target) {
			target = aimed;
			acquired = lastSeen;
		}

		ItemStack held = self.getMainHandItem();
		// Spear Aim stabs along its own line, and carts need the hands free.
		if (Modules.spear.target() != null || Modules.crossbowCart.running() || Modules.instantCart.running() || Modules.trap.running()) return;
		if (weapons.on && !Targets.isWeapon(held)) return;
		spare(self);
		if (lastSeen - acquired < Legit.atLeast(reaction.get(), 150)) return;
		if (shields.on && !Modules.breaker.applies(self, aimed) && !held.is(ItemTags.AXES) && Targets.blocksFrom(aimed, self)) {
			state = "shield";
			return;
		}

		if (!Combat.acted() && decide(self, aimed, held)) {
			mc.hitResult = seen;
			((ClickBridge) mc).halcyon$attack();
			state = "hit";
			struck = aimed;
			struckAt = self.tickCount;
			// A click of yours in the same tick would only follow with an empty meter.
			spare(self);
		}
	}

	private long lastSeen;
	private LivingEntity struck;
	private int struckAt;

	/** Drops clicks of yours that would land with a meter that is not full yet, and start it from zero. */
	private void spare(LocalPlayer self) {
		if (!early.on || self.getAttackStrengthScale(0.5F) >= charge.get() / 100.0) return;
		while (mc.options.keyAttack.consumeClick()) {
		}
	}

	/** Whether they still flash from a hit of ours. Fire or somebody else's hit is no reason to stand and wait. */
	private boolean ours(LocalPlayer self, LivingEntity aimed) {
		return aimed == struck && self.tickCount >= struckAt && self.tickCount - struckAt < 10;
	}

	private boolean decide(LocalPlayer self, LivingEntity aimed, ItemStack held) {
		boolean airborne = !self.onGround() && !self.onClimbable() && !self.isInWater() && !self.isPassenger();
		// A falling mace gets its bonus from height, not from the meter.
		if (held.getItem() instanceof MaceItem && airborne && !self.isFallFlying()) {
			if (MaceItem.canSmashAttack(self)) return true;
			if (ticksToFall(self) <= 8 && self.fallDistance + dropBelow(self) > MaceItem.SMASH_ATTACK_FALL_THRESHOLD) {
				state = "smash";
				return false;
			}
		}

		float meter = self.getAttackStrengthScale(0.5F);
		// Hits inside the hurt window only deal the difference, so wait it out.
		// The flash you see is as old as your ping, and your hit takes as long to arrive.
		int window = 1 + late();
		boolean fresh = aimed.hurtTime <= window || !ours(self, aimed), ready = meter >= charge.get() / 100.0 && fresh;

		boolean stab = held.has(DataComponents.PIERCING_WEAPON);
		if (crits.is("Off") || stab || !critPossible(self)) return ready;
		// No waiting asked for: a crit is taken when it is there, a plain hit otherwise.
		if (crits.is("Smart") && maxWait.i() == 0) return ready;

		if (airborne && self.fallDistance > 0) {
			boolean lastChance = ticksToLand(self) <= 1 && meter > 0.9F && fresh;
			if (self.isSprinting()) {
				// The server must see the sprint end a tick before the hit, or it will not be a crit.
				if (ready || self.getAttackStrengthScale(1.5F) >= charge.get() / 100.0) {
					// At the edge of reach a hit now beats a crit that never lands.
					if (ready && (ticksToLand(self) <= 1 || !stillReachable(self, aimed, 1))) return true;
					self.setSprinting(false);
					releaseSprint = true;
					state = "crit";
				}
				return false;
			}
			releaseSprint = true;
			state = "crit";
			return ready || lastChance;
		}

		if (!ready) return false;
		if (kills(self, aimed)) return true;

		boolean willJump = self.onGround() && mc.options.keyJump.isDown();
		if (!airborne && !willJump) return true;
		int wait = willJump ? 7 : ticksToFall(self);
		if (crits.is("Smart") && (wait > maxWait.i() || !stillReachable(self, aimed, wait))) return true;
		if (wait <= 1) {
			self.setSprinting(false);
			releaseSprint = true;
		}
		state = "crit in " + wait;
		return false;
	}

	private static int late() {
		var info = mc.isLocalServer() || mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(mc.player.getUUID());
		return info == null ? 0 : Math.min(6, info.getLatency() / 50);
	}

	private static boolean critPossible(LocalPlayer self) {
		return !self.onClimbable() && !self.isInWater() && !self.isMobilityRestricted() && !self.isPassenger()
			&& !self.getAbilities().flying && !self.isFallFlying();
	}

	/** Ticks until vertical motion turns downward, using vanilla gravity and drag. */
	private static int ticksToFall(LocalPlayer self) {
		double vy = self.getDeltaMovement().y;
		int ticks = 0;
		while (vy >= 0 && ticks < 40) {
			vy = (vy - self.getGravity()) * 0.98;
			ticks++;
		}
		return ticks;
	}

	private static int ticksToLand(LocalPlayer self) {
		double vy = self.getDeltaMovement().y, fallen = 0;
		double room = dropBelow(self);
		for (int t = 1; t <= 20; t++) {
			fallen -= vy;
			if (fallen >= room) return t;
			vy = (vy - self.getGravity()) * 0.98;
		}
		return 20;
	}

	private static double dropBelow(LocalPlayer self) {
		for (double d = 0; d < 6; d += 0.25) {
			if (!self.level().noCollision(self, self.getBoundingBox().move(0, -d, 0))) return Math.max(0, d - 0.25);
		}
		return 6;
	}

	/** Extrapolates both sides to see whether the opponent is still in reach when the crit comes up. */
	private static boolean stillReachable(LocalPlayer self, LivingEntity aimed, int ticks) {
		Vec3 mine = self.getDeltaMovement().multiply(1, 0, 1);
		Vec3 theirs = aimed.position().subtract(aimed.xo, aimed.yo, aimed.zo).multiply(1, 0, 1);
		var box = aimed.getBoundingBox().move(theirs.scale(ticks));
		return Math.sqrt(box.distanceToSqr(self.getEyePosition().add(mine.scale(ticks)))) <= self.entityInteractionRange();
	}

	private static boolean kills(LocalPlayer self, LivingEntity aimed) {
		double damage = self.getAttributeValue(Attributes.ATTACK_DAMAGE);
		double armor = aimed.getArmorValue();
		double toughness = aimed.getAttributeValue(Attributes.ARMOR_TOUGHNESS);
		double absorbed = Math.min(20, Math.max(armor * 0.2, armor - damage / (2 + toughness / 4)));
		damage *= 1 - absorbed / 25;
		// Protection levels are not something to rely on; assume plenty when any piece is enchanted.
		for (EquipmentSlot slot : ARMOR) {
			if (aimed.getItemBySlot(slot).isEnchanted()) {
				damage *= 0.4;
				break;
			}
		}
		return damage >= aimed.getHealth() + aimed.getAbsorptionAmount();
	}
}
