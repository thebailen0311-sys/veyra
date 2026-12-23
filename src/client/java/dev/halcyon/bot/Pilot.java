package dev.halcyon.bot;

import dev.halcyon.combat.Keys;
import dev.halcyon.combat.Targets;
import dev.halcyon.core.Category;
import dev.halcyon.core.Setting;
import dev.halcyon.misc.ClickBridge;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Plays spear mace with your character. It presses your keys, turns your camera and clicks through
 * vanilla's own routines, so what reaches the server is what your own hands would have sent.
 */
public final class Pilot extends FightModule {
	private final Setting.Range turn = range("Aim speed", "Most degrees it turns in a tick", 62, 12, 90, 1, "°");
	private final Setting.Range reaction = range("Reaction", "How late it sees what the opponent does", 1, 0, 8, 1, " ticks");
	private final Setting.Range error = range("Aim error", "", 0.4, 0, 4, 0.1, "°");
	private final Setting.Range range = range("Find targets within", "", 32, 8, 64, 2, " m");
	private final Setting.Toggle yield = toggle("Your keys win", "Hold any movement key to steer yourself", true);
	private final Setting.Choice offhand = choice("Off hand", "", 0, "Totem", "Shield");
	private final Setting.Toggle learn = toggle("Learn", "Remembers what works, for everyone and per opponent", true);
	private final Setting.Toggle mobs = toggle("Hostile mobs too", "", false);

	private final Mine hands = new Mine();
	private BotBrain brain;
	private Skill skill;
	private LivingEntity target;
	private boolean driving, wasAlive;
	private int look;
	private final dev.halcyon.core.Setting.Choice gear;
	/** Set while Auto Rocket Mace flies: its settings count then, not the ones here. */
	private RocketModule rocket;
	private Learned learned;
	private float lastHealth;

	public Pilot() {
		super("Mace Bot", "Plays the mace kit or the spear mace kit for you", Category.COMBAT);
		gear = choice("Kit", "Auto uses what is in your hotbar: a spear, or an elytra with rockets", 0, "Auto", "Mace only");
		addTechniques();
		action("Forget everything", "", () -> "Forget what it learned", () -> memory().forget());
		presets(1, new String[] {"Smooth", "Balanced", "Fast"}, new double[][] {{32, 3, 1.0}, {62, 1, 0.3}, {90, 0, 0.05}}, turn, reaction, error);
	}

	/** Auto Rocket Mace takes over, or hands back with null. The Mace Bot does not have to be on for it. */
	void fly(RocketModule by) {
		stop();
		rocket = by;
		brain = null;
		target = null;
		look = 0;
	}

	private boolean active() {
		return enabled() || rocket != null;
	}

	private boolean mobs() {
		return rocket != null ? rocket.mobs.on : mobs.on;
	}

	@Override
	public String status() {
		return !driving || brain == null ? "waiting" : brain.status();
	}

	/** What it is doing, for whichever of the two modules has the controls. */
	void show(dev.halcyon.visual.Guide.Plan p) {
		if (!driving || target == null || !target.isAlive()) return;
		String doing = status();
		p.target(target).step(doing.isEmpty() ? "Fighting" : Character.toUpperCase(doing.charAt(0)) + doing.substring(1), 0, 1).falling().aim(target.getBoundingBox().getCenter());
	}

	@Override
	public void plan(dev.halcyon.visual.Guide.Plan p) {
		if (rocket == null) show(p);
	}

	private Learned memory() {
		if (learned == null) learned = new Learned("halcyon-learned.json");
		return learned;
	}

	public String learnedSummary() {
		return memory().summary();
	}

	/** Whether it has the controls right now; the other combat modules stand aside while it does. */
	public boolean driving() {
		return active() && driving;
	}

	/** Techniques that connected since it was switched on; used by the tests. */
	public java.util.Map<String, Integer> tally() {
		return brain == null ? java.util.Map.of() : java.util.Map.copyOf(brain.tally);
	}

	@Override
	protected void onEnable() {
		if (rocket == null) brain = null;
	}

	@Override
	protected void onDisable() {
		if (rocket == null) stop();
	}

	private void stop() {
		stop(true);
	}

	/** While you only steer yourself the weapon stays in hand; otherwise your own item comes back. */
	private void stop(boolean over) {
		if (over && mc.player != null) hands.giveBack(mc.player);
		if (!driving) return;
		if (learned != null) learned.save();
		driving = false;
		hands.drop();
	}

	/** End of a tick with a screen open. */
	public void whileOpen(LocalPlayer self) {
		if (active()) hands.whileOpen(self);
	}

	/** Start of the tick, where the mouse and keyboard are read. */
	public void tick(LocalPlayer self) {
		if (!active()) return;
		if (hands.refilling(self)) return;
		RocketModule rocket = this.rocket;
		boolean yours = (rocket != null ? rocket.yield.on : yield.on) && (Keys.held(mc.options.keyUp) || Keys.held(mc.options.keyDown) || Keys.held(mc.options.keyLeft) || Keys.held(mc.options.keyRight));
		if (yours || mc.screen != null || self.isPassenger() || self.isSpectator() || !find(self)) {
			stop(!yours);
			return;
		}
		Skill now = rocket != null ? new Skill("You", "", rocket.reaction.i(), rocket.turn.f(), rocket.error.f(), 1, 0) : new Skill("You", "", reaction.i(), turn.f(), error.f(), 1, 0);
		FightModule moves = rocket != null ? rocket : this;
		if (brain == null || !now.equals(skill)) {
			BotBrain next = new BotBrain(self, hands, now, moves);
			if (brain != null) next.tally.putAll(brain.tally);
			brain = next;
			skill = now;
		}
		if (brain.self() != self) {
			// A respawn makes a new player object.
			BotBrain next = new BotBrain(self, hands, now, moves);
			next.tally.putAll(brain.tally);
			brain = next;
		}
		if (!driving) {
			driving = true;
			hands.grab(self);
		}
		brain.learned = learn.on && rocket == null ? memory() : null;
		brain.totemFirst = rocket != null || offhand.is("Totem");
		survey(self);
		brain.setTarget(target);
		brain.rocketsOnly = rocket != null;
		brain.fightOn = rocket == null || rocket.fight.on;
		brain.rocketHeight = rocket != null ? rocket.height.get() : 0;
		brain.rocketGap = rocket != null ? rocket.boost.i() : 12;
		brain.healBelow = rocket != null ? rocket.heal.get() * 2 : -1;
		hands.leaveSpear = rocket == null && gear.is("Mace only");
		hands.rockets = rocket != null;
		hands.free(rocket != null && rocket.silent.on);
		hands.before(self);
		brain.tick();
		hands.after(self);
		if (rocket != null) rocket.check(self);
	}

	/** Our own death or theirs settles the last decision. */
	public void outcome(LocalPlayer self) {
		boolean alive = self.isAlive();
		if (brain != null && wasAlive && !alive) {
			brain.ended(false);
			memory().save();
		}
		wasAlive = alive;
	}

	/**
	 * Picks a fight and keeps it, but not blindly: every half second everyone in range is weighed by
	 * distance, health and whether they are coming for us, and a clearly better choice wins.
	 */
	private boolean find(LocalPlayer self) {
		double range = rocket != null ? rocket.range.get() : this.range.get();
		boolean valid = target != null && Targets.valid(target, true, mobs(), false) && target.level() == self.level() && self.distanceTo(target) < range * 1.3;
		if (!valid && target != null && target.isDeadOrDying() && brain != null) brain.ended(true);
		if (valid && --look > 0) return true;
		look = 10;
		LivingEntity best = null;
		double bestScore = Double.MAX_VALUE;
		for (LivingEntity e : enemies(self, range)) {
			double score = self.distanceTo(e) + (e.getHealth() + e.getAbsorptionAmount()) * 0.3;
			if (coming(self, e) > 0.1) score -= 3;
			if (!self.hasLineOfSight(e)) score += 12;
			if (e == target) score -= 5;
			if (score < bestScore) {
				bestScore = score;
				best = e;
			}
		}
		target = best;
		return best != null;
	}

	private java.util.List<LivingEntity> enemies(LocalPlayer self, double reach) {
		return self.level().getEntitiesOfClass(LivingEntity.class, self.getBoundingBox().inflate(reach), e -> Targets.valid(e, true, mobs(), false));
	}

	/** Speed toward us in blocks per tick. */
	private static double coming(LocalPlayer self, LivingEntity e) {
		Vec3 to = self.position().subtract(e.position()).multiply(1, 0, 1);
		return to.lengthSqr() < 0.01 ? 0 : new Vec3(e.getX() - e.xo, 0, e.getZ() - e.zo).dot(to.normalize());
	}

	/** Everyone who is not the target: keep them off our back and out of our blind spot. */
	private void survey(LocalPlayer self) {
		Vec3 push = Vec3.ZERO;
		int near = 0;
		for (LivingEntity e : enemies(self, 14)) {
			if (e == target) continue;
			Vec3 away = self.position().subtract(e.position());
			double flat = Math.max(0.5, away.horizontalDistance());
			if (flat < 7) {
				near++;
				push = push.add(away.multiply(1, 0, 1).normalize().scale((7 - flat) / 7));
			}
			Vec3 moving = e.position().subtract(e.xo, e.yo, e.zo);
			double above = e.getY() - self.getY();
			if (above > 2 && moving.y < -0.3 && flat < 5 && Ballistics.fallTicks(moving.y, above - 2) <= 9) brain.evade(e.position(), moving, true);
			else if (coming(self, e) > 0.5 && flat < 9 || e.isUsingItem() && e.getUseItem().has(DataComponents.KINETIC_WEAPON) && coming(self, e) > 0.12 && flat < 8) brain.evade(e.position(), moving, false);
		}
		brain.crowd = push;
		brain.others = near;
	}

	/** Every frame: the camera travels evenly between the directions of two ticks. */
	public boolean frame(float partial, double mouseX, double mouseY) {
		if (!driving() || mc.player == null) return false;
		hands.mouse(mouseX, mouseY);
		hands.frame(partial);
		return true;
	}

	/** Your own view as {yaw, pitch} while the bot turns without the camera, otherwise null. */
	public float[] view() {
		return driving() && hands.free ? new float[] {hands.viewYaw, hands.viewPitch} : null;
	}

	private static final class Mine extends Hands {
		/** The mouse moves only the camera; the body, its keys and its clicks all follow the bot. */
		private boolean free;
		private float viewYaw, viewPitch;

		void free(boolean on) {
			if (on == free) return;
			if (on) {
				viewYaw = self.getYRot();
				viewPitch = self.getXRot();
			} else look();
			free = on;
		}

		/** The body turns back to where you are looking. */
		private void look() {
			self.setYRot(self.getYRot() + Mth.wrapDegrees(viewYaw - self.getYRot()));
			self.setXRot(viewPitch);
			self.yRotO = self.getYRot();
			self.xRotO = self.getXRot();
		}

		void mouse(double x, double y) {
			if (!free) return;
			double sens = mc.options.sensitivity().get() * 0.6 + 0.2, step = sens * sens * sens * 8 * 0.15;
			viewYaw += (float) (x * step * (mc.options.invertMouseX().get() ? -1 : 1));
			viewPitch = Mth.clamp(viewPitch + (float) (y * step * (mc.options.invertMouseY().get() ? -1 : 1)), -90, 90);
		}

		private final Minecraft mc = Minecraft.getInstance();
		private LocalPlayer self;
		private float fromYaw, fromPitch, toYaw, toPitch, nextYaw, nextPitch, shownYaw, shownPitch;
		private final int[] slots = new int[Kit.ROLES];
		private Ballistics.Pearl flying;
		private int flyingFor;
		private Vec3 thrownFrom, thrownAt, thrownWith;
		private boolean measured;
		boolean leaveSpear, rockets;
		/**
		 * Elytra activation state machine — simulates the real jump sequence Grim expects.
		 * 0 = idle, 1 = want to glide (release jump this tick), 2 = jump released for one tick (re-press now).
		 */
		private int glideState;

		void grab(LocalPlayer self) {
			refillFrom = -1;
			this.self = self;
			fromYaw = toYaw = nextYaw = shownYaw = self.getYRot();
			fromPitch = toPitch = nextPitch = shownPitch = self.getXRot();
			flying = null;
			laterSlot = thenSlot = offSlot = -1;
			laterTarget = null;
			laterUse = false;
			if (own < 0) own = dev.halcyon.combat.HitSwap.home(self);
			put = self.getInventory().getSelectedSlot();
		}

		/** The slot you had before the fight, and the one the bot chose last. */
		private int own = -1, put = -1;

		private void hold(int slot) {
			self.getInventory().setSelectedSlot(put = slot);
		}

		/** Your own item again, unless you picked another one yourself since. */
		void giveBack(LocalPlayer player) {
			if (own >= 0 && player == self && player.getInventory().getSelectedSlot() == put) player.getInventory().setSelectedSlot(own);
			own = -1;
		}

		/** Hands every key back to the fingers. */
		void drop() {
			if (free && self != null) look();
			free = false;
			glideState = 0;
			for (KeyMapping key : new KeyMapping[] {mc.options.keyUp, mc.options.keyDown, mc.options.keyLeft, mc.options.keyRight, mc.options.keyJump, mc.options.keySprint, mc.options.keyUse}) {
				key.setDown(Keys.held(key));
			}
		}

		void before(LocalPlayer self) {
			this.self = self;
			letGo();
			// Landing or entering water cancels a pending elytra open.
			if (glideState > 0 && (self.onGround() || self.isInWater() || self.isFallFlying())) glideState = 0;
			// Someone else turned us, a teleport for example: carry on from there instead of snapping back.
			if (Math.abs(Mth.wrapDegrees(self.getYRot() - shownYaw)) > 0.05F || Math.abs(self.getXRot() - shownPitch) > 0.05F) {
				fromYaw = toYaw = self.getYRot();
				fromPitch = toPitch = self.getXRot();
			}
			// The frame in between may have stopped short; the server was told the full turn.
			face(toYaw, toPitch);
			nextYaw = toYaw;
			nextPitch = toPitch;
			seen = self.raycastHitResult(1, self);
			sort();
			if (!swapping()) later();
			if (flying != null) {
				flying.step();
				if (!measured) measure();
				// Gone once we have been moved, or after longer than any throw takes.
				if (++flyingFor > 60 || flyingFor > 3 && self.position().distanceTo(thrownFrom) > 5 + flyingFor * 0.6) flying = null;
			}
		}

		/** Throws scatter a little. Once the real pearl shows up, its speed tells which way it truly left. */
		private void measure() {
			for (var e : self.level().getEntitiesOfClass(net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl.class, self.getBoundingBox().inflate(24), e -> e.getOwner() == self)) {
				Vec3 v = e.getDeltaMovement(), best = null;
				double off = 0.12;
				// Undo gravity and drag until it matches what was thrown.
				for (int k = 0; k <= flyingFor + 2; k++) {
					double miss = v.distanceTo(thrownWith);
					if (miss < off) {
						off = miss;
						best = v;
					}
					v = v.scale(1 / 0.99).add(0, 0.03, 0);
				}
				if (best == null) continue;
				flying = new Ballistics.Pearl(thrownAt, best);
				for (int i = 0; i <= flyingFor; i++) flying.step();
				measured = true;
				return;
			}
		}

		/** Keys for this tick's movement. The rotation stays what before() set so sendPosition matches the attack. */
		void after(LocalPlayer self) {
			fromYaw = toYaw;
			fromPitch = toPitch;
			toYaw = nextYaw;
			toPitch = nextPitch;
			// Don't face() here — before() of the next tick applies the rotation.
			// This keeps sendPosition's rotation equal to the rotation active during brain.tick() attacks.
			mc.options.keyUp.setDown(forward > 0);
			mc.options.keyDown.setDown(forward < 0);
			mc.options.keyLeft.setDown(strafe > 0);
			mc.options.keyRight.setDown(strafe < 0);
			// Elytra sequence: release jump for one tick, then re-press so vanilla's aiStep opens the elytra.
			if (glideState == 1) {
				mc.options.keyJump.setDown(false);
				glideState = 2;
			} else if (glideState == 2) {
				mc.options.keyJump.setDown(true);
				glideState = self.isFallFlying() ? 0 : 2;
			} else {
				mc.options.keyJump.setDown(jump);
			}
			if (self.isFallFlying()) glideState = 0;
			mc.options.keySprint.setDown(sprint);
			if (!sprint && self.isSprinting()) self.setSprinting(false);
			mc.options.keyUse.setDown(self.isUsingItem());
		}

		private void face(float yaw, float pitch) {
			self.setYRot(shownYaw = yaw);
			self.setXRot(shownPitch = pitch);
		}

		void frame(float partial) {
			face(Mth.lerp(partial, fromYaw, toYaw), Mth.lerp(partial, fromPitch, toPitch));
			self.yRotO = self.getYRot();
			self.xRotO = self.getXRot();
		}

		/** Finds the kit wherever it is in the hotbar. */
		private void sort() {
			java.util.Arrays.fill(slots, -1);
			float meal = 0;
			for (int i = 8; i >= 0; i--) {
				ItemStack s = self.getInventory().getItem(i);
				if (s.is(ItemTags.SWORDS)) slots[Kit.SWORD] = i;
				else if (s.is(ItemTags.AXES)) slots[Kit.AXE] = i;
				else if (s.getItem() instanceof MaceItem) slots[has(s, Enchantments.BREACH) ? Kit.BREACH : Kit.MACE] = i;
				else if (s.has(DataComponents.PIERCING_WEAPON) && !leaveSpear) slots[Kit.SPEAR] = i;
				else if (s.is(Items.SHIELD)) slots[Kit.SHIELD] = i;
				else if (s.is(Items.ENDER_PEARL)) slots[Kit.PEARL] = i;
				else if (s.is(Items.WIND_CHARGE)) slots[Kit.WIND] = i;
				else if (s.is(Items.FIREWORK_ROCKET)) slots[Kit.ROCKET] = i;
				else if (s.is(Items.ELYTRA)) slots[Kit.ELYTRA] = i;
				else if (s.is(ItemTags.CHEST_ARMOR)) slots[Kit.CHEST] = i;
				else if (s.is(Items.GOLDEN_APPLE) || s.is(Items.ENCHANTED_GOLDEN_APPLE)) slots[Kit.APPLE] = i;
				else if (filling(s) > meal) {
					meal = filling(s);
					slots[Kit.FOOD] = i;
				}
			}
			// Make do with what there is.
			if (slots[Kit.MACE] < 0) slots[Kit.MACE] = slots[Kit.BREACH];
			if (slots[Kit.SWORD] < 0) slots[Kit.SWORD] = slots[Kit.AXE] >= 0 ? slots[Kit.AXE] : slots[Kit.SPEAR];
		}

		/** Steak and the like: plain food without side effects, by how much it gives. */
		private static float filling(ItemStack s) {
			var food = s.get(DataComponents.FOOD);
			var eaten = s.get(DataComponents.CONSUMABLE);
			return food == null || eaten == null || !eaten.onConsumeEffects().isEmpty() ? 0 : food.nutrition() + food.saturation();
		}

		private static boolean has(ItemStack stack, ResourceKey<Enchantment> enchantment) {
			for (Holder<Enchantment> h : stack.getEnchantments().keySet()) if (h.is(enchantment)) return true;
			return false;
		}

		@Override
		int lag() {
			return 1;
		}

		@Override
		float yaw() {
			return nextYaw;
		}

		@Override
		void look(float yaw, float pitch) {
			// Whole mouse counts at your sensitivity.
			double sens = mc.options.sensitivity().get() * 0.6 + 0.2, step = sens * sens * sens * 8 * 0.15;
			nextYaw = toYaw + (float) (Math.rint(Mth.wrapDegrees(yaw - toYaw) / step) * step);
			nextPitch = Mth.clamp(toPitch + (float) (Math.rint((pitch - toPitch) / step) * step), -90, 90);
		}

		private int clicked = -1, laterSlot = -1, thenSlot = -1;
		private LivingEntity laterTarget;
		private boolean laterUse;
		/** What was under the crosshair as the tick began, with the item held then. */
		private net.minecraft.world.phys.HitResult seen;
		/** Slot of the item on its way to the off hand, and how far that has come. */
		private int offSlot = -1, offStep, offHome;
		private Item offItem;

		/** One click per tick: whatever a plan wants on top waits for the next one, with the item really changed. */
		private boolean spent() {
			return offSlot >= 0 || clicked == self.tickCount;
		}

		/** Slot, hit, slot: in the order the plan asked for them. */
		private void later() {
			if (laterSlot >= 0) hold(laterSlot);
			LivingEntity target = laterTarget;
			int then = thenSlot;
			laterSlot = thenSlot = -1;
			laterTarget = null;
			boolean use = laterUse;
			laterUse = false;
			if (target != null && target.isAlive()) attack(target);
			else if (use && self.getMainHandItem().has(DataComponents.KINETIC_WEAPON)) use(InteractionHand.MAIN_HAND);
			if (then < 0) return;
			if (spent()) laterSlot = then;
			else hold(then);
		}

		/**
		 * The server hears about a new slot at the start of the next tick, and the off hand key does not wait for
		 * that: pressed too early it swaps whatever was held before. So: hold it, swap, and back.
		 */
		private boolean swapping() {
			if (offSlot < 0) return false;
			boolean held = self.getInventory().getSelectedSlot() == offSlot;
			if (offStep++ == 0 && held && self.getMainHandItem().is(offItem) && !self.isUsingItem()) {
				Keys.press(mc.options.keySwapOffhand);
				return true;
			}
			offSlot = -1;
			if (held) hold(offHome);
			return false;
		}

		@Override
		void select(int role) {
			if (spent()) {
				if (slots[role] < 0) return;
				if (laterTarget != null) thenSlot = slots[role];
				else laterSlot = slots[role];
				return;
			}
			if (slots[role] < 0 || slots[role] == self.getInventory().getSelectedSlot()) return;
			if (self.isUsingItem() && self.getUsedItemHand() == InteractionHand.MAIN_HAND) release();
			hold(slots[role]);
		}

		@Override
		boolean holding(int role) {
			return slots[role] >= 0 && self.getInventory().getSelectedSlot() == slots[role];
		}

		@Override
		ItemStack item(int role) {
			return slots[role] < 0 ? ItemStack.EMPTY : self.getInventory().getItem(slots[role]);
		}

		@Override
		void attack(Entity target) {
			if (spent()) {
				laterTarget = target instanceof LivingEntity l ? l : null;
				return;
			}
			// Only what the crosshair is really on, with the item held a moment ago or with this one.
			var hit = on(seen, target) ? seen : self.raycastHitResult(1, self);
			if (!on(hit, target)) return;
			clicked = self.tickCount;
			release();
			mc.hitResult = hit;
			((ClickBridge) mc).halcyon$attack();
		}

		private static boolean on(net.minecraft.world.phys.HitResult hit, Entity target) {
			return hit instanceof EntityHitResult e && e.getEntity() == target;
		}

		@Override
		void glide() {
			if (self.isFallFlying()) return;
			// Begin the real jump sequence: release → re-press → vanilla opens the elytra.
			if (glideState == 0) glideState = 1;
		}

		@Override
		void stab() {
			if (spent()) return;
			clicked = self.tickCount;
			release();
			mc.hitResult = self.raycastHitResult(1, self);
			((ClickBridge) mc).halcyon$attack();
		}

		@Override
		void use(InteractionHand hand) {
			// An item in use is already doing its job; a second click would start it over.
			if (spent()) {
				// A dash and then the lowered spear: the spear is the next click, not a lost one.
				laterUse = offSlot < 0 && self.getItemInHand(hand).has(DataComponents.KINETIC_WEAPON);
				return;
			}
			if (self.isUsingItem()) return;
			clicked = self.tickCount;
			boolean pearl = self.getItemInHand(hand).is(Items.ENDER_PEARL) && !self.getCooldowns().isOnCooldown(self.getItemInHand(hand));
			mc.hitResult = self.raycastHitResult(1, self);
			((ClickBridge) mc).halcyon$use();
			if (pearl) {
				Vec3 m = motion();
				flying = new Ballistics.Pearl(self.getEyePosition().add(0, -0.1, 0), self.getLookAngle().scale(Ballistics.THROW).add(m.x, self.onGround() ? 0 : m.y, m.z));
				flyingFor = 0;
				measured = false;
				thrownAt = flying.pos;
				thrownWith = flying.vel;
				thrownFrom = self.position();
			}
		}

		@Override
		void release() {
			if (self.isUsingItem()) mc.gameMode.releaseUsingItem(self);
			mc.options.keyUse.setDown(false);
		}

		@Override
		Vec3 motion() {
			return self.position().subtract(self.xo, self.yo, self.zo);
		}

		@Override
		Ballistics.Pearl pearl() {
			return flying;
		}

		@Override
		boolean struck(LivingEntity target) {
			return true;
		}

		@Override
		boolean totem(boolean back) {
			if (spent() || self.isUsingItem()) return false;
			for (int i = 0; i < 9; i++) {
				if (!self.getInventory().getItem(i).is(back ? Items.SHIELD : Items.TOTEM_OF_UNDYING)) continue;
				offHome = self.getInventory().getSelectedSlot();
				offItem = self.getInventory().getItem(i).getItem();
				offStep = 0;
				hold(i);
				offSlot = i;
				return true;
			}
			refill(back ? Items.SHIELD : Items.TOTEM_OF_UNDYING, Inventory.SLOT_OFFHAND);
			return false;
		}

		@Override
		void restock() {
			if (rockets && slots[Kit.ROCKET] < 0) {
				for (int i = 0; i < 9; i++) {
					if (!self.getInventory().getItem(i).isEmpty()) continue;
					refill(Items.FIREWORK_ROCKET, i);
					return;
				}
			}
			Item missing = slots[Kit.FOOD] < 0 && self.getInventory().countItem(Items.COOKED_BEEF) > 0 ? Items.COOKED_BEEF : slots[Kit.PEARL] < 0 ? Items.ENDER_PEARL : null;
			if (missing != null) {
				for (int i = 0; i < 9; i++) {
					if (self.getInventory().getItem(i).isEmpty()) {
						refill(missing, i);
						return;
					}
				}
			}
		}

		private int refillFrom = -1, refillTo, refillStep, refillAt;

		private void refill(Item item, int to) {
			for (int i = 9; i < 36; i++) {
				if (!self.getInventory().getItem(i).is(item)) continue;
				refillFrom = i;
				refillTo = to;
				refillStep = 0;
				return;
			}
		}

		/** The game reads no keys while the inventory is open, so the last two steps are called from the end of the tick. */
		void whileOpen(LocalPlayer self) {
			if (refillFrom >= 0 && refillAt != self.tickCount) refilling(self);
		}

		/** Opens the inventory, presses the swap key over the item, closes it. Hands are off the keys meanwhile. */
		boolean refilling(LocalPlayer self) {
			if (refillFrom < 0) return false;
			refillAt = self.tickCount;
			boolean open = mc.screen instanceof InventoryScreen;
			if (refillStep++ == 0) {
				if (mc.screen != null || self.isUsingItem()) {
					refillFrom = -1;
					return false;
				}
				KeyMapping.releaseAll();
				mc.setScreen(new InventoryScreen(self));
			} else if (!open) {
				refillFrom = -1;
			} else if (refillStep == 2) {
				mc.gameMode.handleInventoryMouseClick(self.inventoryMenu.containerId, refillFrom, refillTo, ClickType.SWAP, self);
			} else {
				self.closeContainer();
				refillFrom = -1;
			}
			return true;
		}
	}
}
