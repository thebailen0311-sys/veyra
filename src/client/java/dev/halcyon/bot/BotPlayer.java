package dev.halcyon.bot;

import com.mojang.authlib.GameProfile;
import dev.halcyon.core.Modules;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.UseEffects;
import net.minecraft.world.phys.Vec3;

/**
 * A server player with no client. It moves with vanilla player physics and does everything else by
 * handing the server the packets a client would send, so reach, cooldowns and swap timing are the real ones.
 */
public final class BotPlayer extends ServerPlayer {
	final BotBrain brain;
	private Vec3 pendingMotion;

	private final Theirs hands = new Theirs();

	BotPlayer(MinecraftServer server, ServerLevel level, GameProfile profile, ClientInformation info, Skill skill) {
		super(server, level, profile, info);
		this.brain = new BotBrain(this, hands, skill, Modules.spar);
		this.brain.totemFirst = skill.totems() > 0;
	}

	void receiveMotion(Vec3 motion) {
		pendingMotion = motion;
	}

	/** Simulate movement here instead of waiting for a client to report it. */
	@Override
	public boolean isClientAuthoritative() {
		return false;
	}

	@Override
	public void tick() {
		super.tick();
		if (pendingMotion != null) {
			setDeltaMovement(pendingMotion);
			pendingMotion = null;
		}
		hands.letGo();
		if (isAlive()) {
			brain.tick();
			applyKeys();
		}

		Vec3 before = position();
		doTick();
		Vec3 moved = position().subtract(before);
		setKnownMovement(moved);
		if (moved.y > 0) resetFallDistance();
		if (onGround() || isInWater()) tryResetCurrentImpulseContext();
		level().getChunkSource().move(this);
	}

	/** Mirrors how the client turns keys into movement input. */
	private void applyKeys() {
		float scale = 1;
		boolean sprint = hands.sprint && hands.forward > 0 && !horizontalCollision && getFoodData().getFoodLevel() > 6;
		if (isUsingItem()) {
			UseEffects effects = getUseItem().getOrDefault(DataComponents.USE_EFFECTS, UseEffects.DEFAULT);
			scale *= effects.speedMultiplier();
			sprint &= effects.canSprint();
		}
		if (sprint != isSprinting()) {
			connection.handlePlayerCommand(new ServerboundPlayerCommandPacket(this,
				sprint ? ServerboundPlayerCommandPacket.Action.START_SPRINTING : ServerboundPlayerCommandPacket.Action.STOP_SPRINTING));
		}
		zza = hands.forward * scale;
		xxa = hands.strafe * scale;
		setJumping(hands.jump);
	}

	private final class Theirs extends Hands {
		@Override
		float yaw() {
			return getYRot();
		}

		@Override
		void look(float yaw, float pitch) {
			setYRot(Mth.wrapDegrees(yaw));
			setXRot(Mth.clamp(pitch, -90, 90));
			setYHeadRot(getYRot());
		}

		/** The mace kit has a breach mace where the other one has its spear, and no food. */
		private int slot(int role) {
			ItemStack third = getInventory().getItem(Kit.SPEAR);
			return switch (role) {
				case Kit.SPEAR -> third.has(DataComponents.PIERCING_WEAPON) ? Kit.SPEAR : -1;
				case Kit.BREACH -> third.getItem() instanceof net.minecraft.world.item.MaceItem ? Kit.SPEAR : -1;
				case Kit.WIND -> getInventory().getItem(Kit.WIND).is(Items.WIND_CHARGE) ? Kit.WIND : -1;
				case Kit.ROCKET -> getInventory().getItem(Kit.WIND).is(Items.FIREWORK_ROCKET) ? Kit.WIND : -1;
				// Elytra and chestplate take turns in the same slot.
				case Kit.ELYTRA -> getInventory().getItem(Kit.FOOD).is(Items.ELYTRA) ? Kit.FOOD : -1;
				case Kit.CHEST -> getInventory().getItem(Kit.FOOD).is(net.minecraft.tags.ItemTags.CHEST_ARMOR) ? Kit.FOOD : -1;
				case Kit.FOOD -> getInventory().getItem(Kit.FOOD).has(DataComponents.FOOD) ? Kit.FOOD : -1;
				default -> role;
			};
		}

		@Override
		void select(int role) {
			int slot = slot(role);
			if (slot >= 0 && getInventory().getSelectedSlot() != slot) connection.handleSetCarriedItem(new ServerboundSetCarriedItemPacket(slot));
		}

		@Override
		boolean holding(int role) {
			return getInventory().getSelectedSlot() == slot(role);
		}

		@Override
		ItemStack item(int role) {
			int slot = slot(role);
			return slot < 0 ? ItemStack.EMPTY : getInventory().getItem(slot);
		}

		@Override
		void attack(Entity target) {
			connection.handleInteract(ServerboundInteractPacket.createAttackPacket(target, isShiftKeyDown()));
			connection.handleAnimate(new ServerboundSwingPacket(InteractionHand.MAIN_HAND));
		}

		@Override
		void stab() {
			connection.handlePlayerAction(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.STAB, BlockPos.ZERO, Direction.DOWN));
			connection.handleAnimate(new ServerboundSwingPacket(InteractionHand.MAIN_HAND));
		}

		@Override
		void use(InteractionHand hand) {
			connection.handleUseItem(new ServerboundUseItemPacket(hand, 0, getYRot(), getXRot()));
		}

		@Override
		void glide() {
			if (!isFallFlying()) connection.handlePlayerCommand(new ServerboundPlayerCommandPacket(BotPlayer.this, ServerboundPlayerCommandPacket.Action.START_FALL_FLYING));
		}

		@Override
		void release() {
			if (!isUsingItem()) return;
			connection.handlePlayerAction(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.RELEASE_USE_ITEM, BlockPos.ZERO, Direction.DOWN));
		}

		@Override
		Vec3 motion() {
			return getKnownMovement();
		}

		@Override
		Ballistics.Pearl pearl() {
			for (ThrownEnderpearl p : getEnderPearls()) if (!p.isRemoved()) return new Ballistics.Pearl(p.position(), p.getDeltaMovement());
			return null;
		}

		@Override
		boolean struck(LivingEntity target) {
			return target.getLastHurtByMob() == BotPlayer.this;
		}

		@Override
		boolean totem(boolean back) {
			for (int i = 9; i < 36; i++) {
				if (!getInventory().getItem(i).is(back ? Items.SHIELD : Items.TOTEM_OF_UNDYING)) continue;
				ItemStack off = getOffhandItem();
				setItemInHand(InteractionHand.OFF_HAND, getInventory().getItem(i));
				getInventory().setItem(i, off);
				return false;
			}
			return false;
		}

		@Override
		void restock() {
			if (!getInventory().getItem(Kit.PEARL).isEmpty() || !getInventory().getItem(18).is(Items.ENDER_PEARL)) return;
			getInventory().setItem(Kit.PEARL, getInventory().getItem(18));
			getInventory().setItem(18, ItemStack.EMPTY);
		}
	}

	// ---- housekeeping ----

	@Override
	protected void dropAllDeathLoot(ServerLevel level, DamageSource source) {
		getInventory().clearContent();
	}
}
