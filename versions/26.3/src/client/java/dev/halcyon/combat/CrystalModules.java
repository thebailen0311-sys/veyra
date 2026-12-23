package dev.halcyon.combat;

import dev.halcyon.core.Category;
import dev.halcyon.core.Module;
import dev.halcyon.core.Modules;
import dev.halcyon.core.Setting;
import dev.halcyon.hud.Toasts;
import dev.halcyon.misc.ClickBridge;
import java.util.function.Predicate;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Crystals and anchors. Every step is one normal click along the direction the server already has, one per
 * tick, with the item really in hand; nothing is placed or hit that the crosshair could not reach.
 */
public final class CrystalModules {
	private CrystalModules() {
	}

	/** What all of them share: turning to a spot, clicking with an item, giving the slot back. */
	abstract static class Hands extends Module {
		Setting.Choice aim;
		Setting.Range speed, smoothing;
		private int from = -1;

		Hands(String name, String description) {
			super(name, description, Category.COMBAT, false);
			bold();
		}

		final void aiming(int start) {
			aim = choice("Aim", "Off uses your own crosshair. Camera turns your view, Silent only what the server sees", start, "Off", "Camera", "Silent");
			speed = when(range("Aim speed", "", 9, 1, 10, 0.5, ""), () -> !aim.is("Off"));
			smoothing = when(range("Smoothing", "How softly a turn starts and settles", 2, 1, 10, 0.5, ""), () -> !aim.is("Off"));
		}

		/** For what cannot work without turning. */
		final void aiming() {
			aim = choice("Aim", "Camera turns your view, Silent only what the server sees", 0, "Camera", "Silent");
			speed = range("Aim speed", "", 9, 1, 10, 0.5, "");
			smoothing = range("Smoothing", "How softly a turn starts and settles", 2, 1, 10, 0.5, "");
		}

		final void toward(Vec3 point) {
			if (point != null && aim != null && !aim.is("Off")) Look.gently(point, aim.is("Silent"), speed.get(), smoothing.get());
		}

		static int slot(Predicate<ItemStack> wanted) {
			return HitSwap.slot(wanted);
		}

		private int since = -1, mine = -1, seen = -1, pause;
		private boolean used;

		/** Something you would eat, drink or throw. */
		private static boolean yours(ItemStack s) {
			return s.has(net.minecraft.core.component.DataComponents.CONSUMABLE) || s.is(Items.ENDER_PEARL) || s.is(Items.WIND_CHARGE) || s.is(Items.SPLASH_POTION) || s.is(Items.LINGERING_POTION) || s.is(Items.EXPERIENCE_BOTTLE);
		}

		final void begin(LocalPlayer self) {
			seen = self.getInventory().getSelectedSlot();
			pause = 0;
			used = false;
		}

		/** You switched to food or a pearl, or are eating: your hands stay yours until you are done. */
		final boolean yields(LocalPlayer self) {
			int now = self.getInventory().getSelectedSlot();
			boolean own = yours(self.getMainHandItem());
			if (now != seen && now != mine) pause = own ? 20 : 0;
			seen = now;
			if (self.isUsingItem() || own && now != mine && Keys.held(mc.options.keyUse)) {
				used = true;
				pause = Math.max(pause, 2);
			} else if (used) {
				used = false;
				pause = 1;
			}
			if (pause <= 0) return false;
			pause--;
			return true;
		}

		/** Takes the item into the hand. True once it has been there for a tick, so it is seen before it is used. */
		final boolean take(LocalPlayer self, int slot) {
			if (slot < 0) return false;
			if (from < 0) from = HitSwap.home(self);
			mine = seen = slot;
			if (self.getInventory().getSelectedSlot() != slot) {
				self.getInventory().setSelectedSlot(slot);
				since = self.tickCount;
			}
			return self.tickCount != since;
		}

		final void use(LocalPlayer self, HitResult at) {
			mc.hitResult = at;
			((ClickBridge) mc).halcyon$use();
		}

		final void hit(HitResult at) {
			mc.hitResult = at;
			HitSwap.direct(() -> ((ClickBridge) mc).halcyon$attack());
		}

		final void giveBack() {
			// Only what we changed: a slot you picked yourself stays.
			if (from >= 0 && mc.player != null && mc.player.getInventory().getSelectedSlot() == mine) mc.player.getInventory().setSelectedSlot(from);
			from = mine = -1;
		}

		@Override
		protected void onDisable() {
			giveBack();
		}

		/** A crystal needs obsidian or bedrock below and nothing in the way above. */
		static boolean holds(BlockPos base) {
			BlockState s = mc.level.getBlockState(base);
			if (!s.is(Blocks.OBSIDIAN) && !s.is(Blocks.BEDROCK) || !mc.level.getBlockState(base.above()).isAir()) return false;
			return mc.level.getEntities(null, new AABB(base.above()).expandTowards(0, 1, 0)).isEmpty();
		}

		private int hitId = -1, hitAt;

		/** The server needs a moment to take a crystal away; until then it is still there, but already hit. */
		final boolean fresh(LocalPlayer self, EndCrystal crystal) {
			return crystal.getId() != hitId || self.tickCount - hitAt > 10 || self.tickCount < hitAt;
		}

		final void burst(LocalPlayer self, EndCrystal crystal, HitResult at) {
			hitId = crystal.getId();
			hitAt = self.tickCount;
			hit(at);
		}

		/** Something else has used your hands this tick, or you are using an item yourself. */
		static boolean busy(LocalPlayer self) {
			return Combat.acted() || self.isUsingItem() || self.isHandsBusy() || self.isSpectator();
		}

		/** The way the game measures it: from your eyes to the nearest part of the box. */
		static boolean reaches(LocalPlayer self, AABB box) {
			double range = self.entityInteractionRange() - 0.05;
			return box.distanceToSqr(self.getEyePosition()) < range * range;
		}

		static Vec3 top(BlockPos block) {
			return new Vec3(block.getX() + 0.5, block.getY() + 1, block.getZ() + 0.5);
		}

		static boolean clear(LocalPlayer self, Vec3 to, BlockPos block) {
			var line = mc.level.clip(new ClipContext(self.getEyePosition(), to, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, self));
			return line.getType() == HitResult.Type.MISS || line.getBlockPos().equals(block);
		}
	}

	/** Obsidian, crystal, bang: one key. */
	public static final class HitCrystal extends Hands {
		private final Setting.Bind trigger = bind("Trigger key", "Keyboard or mouse; the module has to be on");
		private final Setting.Choice mode = choice("Key", "Hold works while the key is down, Press runs until it is done or you press again", 0, "Hold", "Press");
		private final Setting.Choice count = choice("Crystals", "", 2, "Single", "Double", "Endless");
		private final Setting.Range obsidian = delay("After obsidian", "Wait before the first crystal", 0, 0, 500);
		private final Setting.Range place = delay("Place delay", "Between a hit and the next crystal", 0, 0, 500);
		private final Setting.Range pop = delay("Hit delay", "Between placing a crystal and hitting it", 0, 0, 500);
		private final Setting.Range safe = range("Safe distance", "Leaves crystals alone that are closer to you", 1.5, 0, 5, 0.1, " m");
		private boolean active, laid;
		private int wait, done;
		private BlockPos base;

		public HitCrystal() {
			super("Hit Crystal", "Lays obsidian, places crystals and sets them off with one key");
			aiming(1);
			presets(1, new String[] {"Smooth", "Balanced", "Fast"}, new double[][] {{2, 2, 2, 6, 4}, {0, 0, 0, 9, 2}, {0, 0, 0, 10, 1}}, obsidian, place, pop, speed, smoothing);
		}

		@Override
		public void pressed(int key) {
			if (key != trigger.key) return;
			if (active && mode.is("Press")) {
				stop();
				return;
			}
			// With food or a pearl in your hand the same button means that item.
			if (mc.player == null || key == Modules.MOUSE + 1 && Hands.yours(mc.player.getMainHandItem())) return;
			begin(mc.player);
			active = true;
			laid = false;
			wait = done = 0;
			base = null;
		}

		private void stop() {
			active = false;
			base = null;
			giveBack();
		}

		@Override
		protected void onDisable() {
			stop();
		}

		@Override
		public void plan(dev.halcyon.visual.Guide.Plan p) {
			if (!active || mc.player == null) return;
			BlockPos on = base;
			if (on == null && mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) on = hit.getBlockPos();
			if (on == null) return;
			BlockState s = mc.level.getBlockState(on);
			boolean stone = s.is(Blocks.OBSIDIAN) || s.is(Blocks.BEDROCK), there = !mc.level.getEntitiesOfClass(EndCrystal.class, new AABB(on.above())).isEmpty();
			int now = there ? 2 : stone ? 1 : 0;
			p.step(new String[] {"Obsidian", "Crystal", "Hit"}[now], now, 3);
			BlockPos bottom = stone ? on : on.above();
			p.cell(bottom, 1, stone ? -1 : 0).cell(bottom.above(), 1.6, stone ? 0 : 1);
			p.aim(there ? top(on).add(0, 1, 0) : top(on));
			if (!aim.is("Off")) p.target(Targets.nearCrosshair(7, 120));
		}

		void tick(LocalPlayer self) {
			if (!active) return;
			if (!enabled() || mc.gui.screen() != null || mode.is("Hold") && !Modules.held(trigger.key)) {
				stop();
				return;
			}
			if (yields(self)) return;
			int crystals = slot(s -> s.is(Items.END_CRYSTAL)), stone = slot(s -> s.is(Items.OBSIDIAN));
			if (crystals < 0) {
				Toasts.fail(name, "no crystals in your hotbar");
				stop();
				return;
			}
			EndCrystal there = null;
			if (!aim.is("Off")) {
				if (base == null || top(base).distanceTo(self.getEyePosition()) > self.blockInteractionRange()) base = choose(self, stone >= 0 && !laid);
				if (base != null) {
					for (var e : mc.level.getEntitiesOfClass(EndCrystal.class, new AABB(base.above()))) there = e;
					toward(there != null ? there.getBoundingBox().getCenter() : top(base).add(0, -0.02, 0));
				}
			}
			if (wait > 0) {
				wait--;
				return;
			}
			if (busy(self)) return;
			HitResult seen = Look.pick();
			if (seen instanceof EntityHitResult e && e.getEntity() instanceof EndCrystal crystal) {
				if (crystal.distanceTo(self) < safe.get() || !fresh(self, crystal)) return;
				if (!reaches(self, crystal.getBoundingBox())) return;
				burst(self, crystal, seen);
				done++;
				if (count.index < 2 && done > count.index) {
					stop();
					return;
				}
				wait = place.i();
				return;
			}
			if (!(seen instanceof BlockHitResult block) || seen.getType() != HitResult.Type.BLOCK) return;
			if (!aim.is("Off") && base != null && !block.getBlockPos().equals(base) && !block.getBlockPos().equals(base.below())) return;
			BlockState on = mc.level.getBlockState(block.getBlockPos());
			if (on.is(Blocks.OBSIDIAN) || on.is(Blocks.BEDROCK)) {
				if (!holds(block.getBlockPos()) || !take(self, crystals)) return;
				if (block.getLocation().distanceTo(self.getEyePosition()) > self.blockInteractionRange()) return;
				use(self, seen);
				wait = pop.i();
				return;
			}
			// One block of obsidian per press: moving your aim along never leaves a trail of it.
			if (laid || stone < 0 || on.canBeReplaced()) return;
			BlockPos to = block.getBlockPos().relative(block.getDirection());
			if (!mc.level.getBlockState(to).canBeReplaced() || !mc.level.getEntities(null, new AABB(to)).isEmpty()) return;
			if (!take(self, stone)) return;
			use(self, seen);
			laid = true;
			if (!aim.is("Off")) base = to.immutable();
			wait = obsidian.i();
		}

		/** The block nearest to your opponent that can carry a crystal, or could with obsidian on it. */
		private static BlockPos choose(LocalPlayer self, boolean build) {
			LivingEntity foe = Targets.nearCrosshair(7, 120);
			if (foe == null) return null;
			BlockPos best = null, feet = BlockPos.containing(foe.getX(), foe.getY() - 0.2, foe.getZ());
			double score = Double.MAX_VALUE;
			for (BlockPos p : BlockPos.betweenClosed(feet.offset(-3, -1, -3), feet.offset(3, 1, 3))) {
				Vec3 at = top(p);
				if (at.distanceTo(self.getEyePosition()) > self.blockInteractionRange() - 0.2) continue;
				// A crystal there has to be in reach of the hit as well.
				if (!reaches(self, new AABB(at.x - 1, at.y, at.z - 1, at.x + 1, at.y + 2, at.z + 1).deflate(0.4, 0, 0.4))) continue;
				boolean ready = holds(p);
				if (!ready && !(build && mc.level.getBlockState(p).isFaceSturdy(mc.level, p, Direction.UP) && mc.level.getBlockState(p.above()).canBeReplaced() && mc.level.getBlockState(p.above(2)).isAir()
					&& mc.level.getEntities(null, new AABB(p.above()).expandTowards(0, 1, 0)).isEmpty())) continue;
				double s = at.distanceTo(foe.position()) + (ready ? 0 : 1.5);
				if (s >= score || !clear(self, at, p)) continue;
				score = s;
				best = p.immutable();
			}
			return best;
		}
	}

	/** Keeps crystals going on the block you look at while you hold right click. */
	public static final class AutoCrystal extends Hands {
		private final Setting.Bind trigger = bind("Trigger key", "Keyboard or mouse; right click by default", Modules.MOUSE + 1);
		private final Setting.Choice mode = choice("Key", "Hold works while the key is down, Press switches it on and off", 0, "Hold", "Press");
		private final Setting.Toggle always = toggle("Always", "Runs without a key", false);
		private final Setting.Toggle hand = toggle("Only with a crystal in hand", "", true);
		private final Setting.Range place = delay("Place delay", "Between a hit and the next crystal", 0, 0, 500);
		private final Setting.Range pop = delay("Hit delay", "Between placing a crystal and hitting it", 0, 0, 500);
		private final Setting.Range safe = range("Safe distance", "Leaves crystals alone that are closer to you", 1.5, 0, 5, 0.1, " m");
		private int wait;
		private boolean running, flipped;

		@Override
		public void pressed(int key) {
			if (key == trigger.key && mode.is("Press")) flipped = !flipped;
		}

		@Override
		protected void onDisable() {
			flipped = running = false;
			super.onDisable();
		}

		@Override
		public void plan(dev.halcyon.visual.Guide.Plan p) {
			if (!running || mc.player == null) return;
			HitResult seen = Look.pick();
			if (seen instanceof EntityHitResult e && e.getEntity() instanceof EndCrystal crystal) p.step("Hit", 1, 2).cell(crystal.blockPosition(), 1.6, 0).aim(crystal.getBoundingBox().getCenter());
			else if (seen instanceof BlockHitResult b && b.getType() == HitResult.Type.BLOCK && holds(b.getBlockPos())) p.step("Place", 0, 2).cell(b.getBlockPos().above(), 1.6, 0).aim(top(b.getBlockPos()));
			else return;
			if (!aim.is("Off")) p.target(Targets.nearCrosshair(7, 120));
		}

		public AutoCrystal() {
			super("Auto Crystal", "Places and hits crystals on the obsidian you aim at");
			aiming(0);
		}

		void tick(LocalPlayer self) {
			boolean run = enabled() && mc.gui.screen() == null && (always.on || (mode.is("Press") ? flipped : Modules.held(trigger.key))) && (!hand.on || self.getMainHandItem().is(Items.END_CRYSTAL) || self.getOffhandItem().is(Items.END_CRYSTAL));
			if (run && !running) {
				begin(self);
				// The press itself already places one.
				if (Keys.held(mc.options.keyUse)) wait = 1;
			}
			running = run;
			if (!run) {
				wait = 0;
				giveBack();
				return;
			}
			if (yields(self)) return;
			// The held button would click a second time in the same tick.
			((ClickBridge) mc).halcyon$rest(2);
			if (!aim.is("Off")) {
				EndCrystal near = null;
				for (var e : mc.level.getEntitiesOfClass(EndCrystal.class, self.getBoundingBox().inflate(self.entityInteractionRange()))) if (self.distanceTo(e) >= safe.get() && reaches(self, e.getBoundingBox()) && fresh(self, e) && (near == null || self.distanceTo(e) < self.distanceTo(near))) near = e;
				BlockPos base = near == null ? HitCrystal.choose(self, false) : null;
				toward(near != null ? near.getBoundingBox().getCenter() : base == null ? null : top(base).add(0, -0.02, 0));
			}
			if (wait > 0) {
				wait--;
				return;
			}
			if (busy(self)) return;
			HitResult seen = Look.pick();
			if (seen instanceof EntityHitResult e && e.getEntity() instanceof EndCrystal crystal) {
				if (crystal.distanceTo(self) < safe.get() || !fresh(self, crystal)) return;
				if (!reaches(self, crystal.getBoundingBox())) return;
				burst(self, crystal, seen);
				wait = place.i();
			} else if (seen instanceof BlockHitResult block && seen.getType() == HitResult.Type.BLOCK && holds(block.getBlockPos()) && block.getLocation().distanceTo(self.getEyePosition()) <= self.blockInteractionRange() && (self.getMainHandItem().is(Items.END_CRYSTAL) || hand.on && self.getOffhandItem().is(Items.END_CRYSTAL) || take(self, slot(s -> s.is(Items.END_CRYSTAL))))) {
				use(self, seen);
				((ClickBridge) mc).halcyon$rest(2);
				wait = pop.i();
			}
		}
	}

	/** Anchor, glowstone, bang. Safe Anchor is the same with a block between you and the blast. */
	public static final class AnchorMacro extends Hands {
		private enum Step { IDLE, PLACE, CHARGE, SHIELD, BLOW }

		private final Setting.Bind trigger = bind("Trigger key", "Charges and sets off the anchor you look at");
		private final Setting.Bind placing = bind("Place key", "Places an anchor first, then does the same");
		private final Setting.Choice mode = choice("Key", "Hold stops when you let go, Press finishes on its own", 1, "Hold", "Press");
		private final boolean safe;
		private final Setting.Range charge = delay("Charge delay", "Between placing and charging", 0, 0, 500);
		private Setting.Range shield;
		private final Setting.Range blow = delay("Explode delay", "Before the click that sets it off", 0, 0, 500);
		private final Setting.Range limit = range("Give up after", "Stops trying when the anchor has not gone off by then", 1500, 200, 5000, 100, " ms");
		private final Setting.Range hold = range("Explode with slot", "The item in hand for the last click; not glowstone", 1, 1, 9, 1, "");
		private Step step = Step.IDLE;
		private BlockPos anchor;
		private int wait, age, key, clicked = -1;
		private boolean stood;

		public AnchorMacro(boolean safe) {
			super(safe ? "Safe Anchor" : "Anchor Macro", safe ? "Anchor with glowstone between you and the blast" : "Places, charges and sets off respawn anchors");
			this.safe = safe;
			if (safe) {
				shield = delay("Cover delay", "Before the glowstone in front of you", 0, 0, 500);
				settings.remove(shield);
				settings.add(settings.indexOf(blow), shield);
				// The cover goes on the floor in front of the anchor, so it has to turn there and back.
				aiming();
			}
			String[] names = {"Smooth", "Balanced", "Fast"};
			if (safe) presets(1, names, new double[][] {{2, 2, 2, 6, 4}, {0, 0, 0, 9, 2}, {0, 0, 0, 10, 1}}, charge, shield, blow, speed, smoothing);
			else presets(1, new String[] {"Smooth", "Fast"}, new double[][] {{3, 3}, {0, 0}}, charge, blow);
		}

		@Override
		public void pressed(int pressed) {
			if (step != Step.IDLE || pressed < 0 || pressed != trigger.key && pressed != placing.key) return;
			if (mc.level.dimension() == Level.NETHER) {
				Toasts.fail(name, "anchors do not explode in the Nether");
				return;
			}
			key = pressed;
			wait = age = 0;
			clicked = -1;
			anchor = null;
			if (pressed == placing.key) step = Step.PLACE;
			else if (Look.pick() instanceof BlockHitResult hit && mc.level.getBlockState(hit.getBlockPos()).is(Blocks.RESPAWN_ANCHOR)) {
				anchor = hit.getBlockPos().immutable();
				step = Step.CHARGE;
			} else Toasts.fail(name, "look at an anchor, or use the place key");
		}

		private void stop(String why) {
			if (why != null) Toasts.fail(name, why);
			step = Step.IDLE;
			anchor = null;
			stand();
			giveBack();
		}

		@Override
		protected void onDisable() {
			stop(null);
		}

		@Override
		public void plan(dev.halcyon.visual.Guide.Plan p) {
			if (step == Step.IDLE || mc.player == null) return;
			int now = switch (step) {
				case PLACE -> 0;
				case CHARGE -> 1;
				case SHIELD -> 2;
				default -> safe ? 3 : 2;
			};
			p.step(switch (step) {
				case PLACE -> "Place";
				case CHARGE -> "Charge";
				case SHIELD -> "Cover";
				default -> "Explode";
			}, now, safe ? 4 : 3);
			if (anchor == null) {
				if (mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) p.cell(hit.getBlockPos().relative(hit.getDirection()), 1, 0);
				return;
			}
			BlockPos cover = safe && step != Step.BLOW ? cover(mc.player) : null;
			p.cell(anchor, 1, step == Step.SHIELD ? 1 : 0).cell(cover, 1, step == Step.SHIELD ? 0 : 1);
			p.aim(step == Step.SHIELD && cover != null ? top(cover.below()) : face(mc.player));
		}

		void tick(LocalPlayer self) {
			if (step == Step.IDLE) return;
			if (!enabled() || mc.gui.screen() != null || mode.is("Hold") && !Modules.held(key)) {
				stop(null);
				return;
			}
			if (step == Step.BLOW && clicked >= 0 && !mc.level.getBlockState(anchor).is(Blocks.RESPAWN_ANCHOR)) {
				Toasts.success(name, "Anchor set off");
				stop(null);
				return;
			}
			if (++age * 50 > limit.get()) {
				stop("the anchor did not go off in time");
				return;
			}
			// Crouching, a click puts the block down instead of using the anchor.
			if (self.isSecondaryUseActive()) {
				if (!stood) mc.options.keyShift.setDown(mc.options.toggleCrouch().get());
				stood = true;
				return;
			}
			int glow = slot(s -> s.is(Items.GLOWSTONE));
			if (glow < 0 && step != Step.BLOW) {
				stop("no glowstone in your hotbar");
				return;
			}
			BlockPos cover = step == Step.SHIELD ? cover(self) : null;
			if (step == Step.SHIELD && cover == null) step = Step.BLOW;
			if (anchor != null) toward(step == Step.SHIELD ? top(cover.below()).add(0, -0.02, 0) : face(self));
			if (wait > 0) {
				wait--;
				return;
			}
			if (busy(self)) return;
			if (!(Look.pick() instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return;
			boolean onAnchor = anchor != null && hit.getBlockPos().equals(anchor);
			switch (step) {
				case PLACE -> {
					int item = slot(s -> s.is(Items.RESPAWN_ANCHOR));
					if (item < 0) {
						stop("no anchor in your hotbar");
						return;
					}
					BlockPos to = mc.level.getBlockState(hit.getBlockPos()).canBeReplaced() ? hit.getBlockPos() : hit.getBlockPos().relative(hit.getDirection());
					if (!mc.level.getBlockState(to).canBeReplaced() || !mc.level.getEntities(null, new AABB(to)).isEmpty()) return;
					if (!take(self, item)) return;
					if (hit.getLocation().distanceTo(self.getEyePosition()) > self.blockInteractionRange()) return;
					use(self, hit);
					anchor = to.immutable();
					next(Step.CHARGE, charge);
				}
				case CHARGE -> {
					BlockState s = mc.level.getBlockState(anchor);
					if (!s.is(Blocks.RESPAWN_ANCHOR)) {
						if (age > 12) stop("the anchor is gone");
						return;
					}
					if (s.getValue(RespawnAnchorBlock.CHARGE) > 0) {
						next(safe ? Step.SHIELD : Step.BLOW, safe ? shield : blow);
						return;
					}
					if (!onAnchor) return;
					if (!take(self, glow)) return;
					if (hit.getLocation().distanceTo(self.getEyePosition()) > self.blockInteractionRange()) return;
					use(self, hit);
					next(safe ? Step.SHIELD : Step.BLOW, safe ? shield : blow);
				}
				case SHIELD -> {
					if (!hit.getBlockPos().equals(cover.below()) || hit.getDirection() != Direction.UP) return;
					if (!take(self, glow)) return;
					if (hit.getLocation().distanceTo(self.getEyePosition()) > self.blockInteractionRange()) return;
					use(self, hit);
					next(Step.BLOW, blow);
				}
				case BLOW -> {
					if (clicked >= 0) {
						// The answer takes a round trip. Without one it is clicked again.
						if (age - clicked < answer(self)) return;
						if (mc.level.getBlockState(anchor).getValue(RespawnAnchorBlock.CHARGE) == 0) {
							clicked = -1;
							step = Step.CHARGE;
							return;
						}
					}
					if (!onAnchor) return;
					int with = hold.i() - 1;
					if (self.getInventory().getItem(with).is(Items.GLOWSTONE)) with = slot(s -> !s.is(Items.GLOWSTONE));
					if (with < 0) {
						stop("only glowstone in your hotbar");
						return;
					}
					if (!take(self, with)) return;
					if (hit.getLocation().distanceTo(self.getEyePosition()) > self.blockInteractionRange()) return;
					use(self, hit);
					clicked = age;
				}
				default -> {
				}
			}
		}

		private static int answer(LocalPlayer self) {
			var info = self.connection.getPlayerInfo(self.getUUID());
			return 3 + (info == null ? 0 : Math.min(10, info.getLatency() / 50));
		}

		/** Down again, if your finger still is. */
		private void stand() {
			if (!stood) return;
			stood = false;
			if (mc.options.toggleCrouch().get() || Keys.held(mc.options.keyShift)) mc.options.keyShift.setDown(true);
		}

		private void next(Step to, Setting.Range delay) {
			step = to;
			wait = delay.i();
		}

		/** The spot beside the anchor on your side, if a block can stand there. */
		private BlockPos cover(LocalPlayer self) {
			if (anchor == null) return null;
			Vec3 d = self.position().subtract(Vec3.atBottomCenterOf(anchor));
			Direction side = Math.abs(d.x) > Math.abs(d.z) ? d.x > 0 ? Direction.EAST : Direction.WEST : d.z > 0 ? Direction.SOUTH : Direction.NORTH;
			BlockPos p = anchor.relative(side);
			boolean free = mc.level.getBlockState(p).canBeReplaced() && mc.level.getBlockState(p.below()).isFaceSturdy(mc.level, p.below(), Direction.UP) && mc.level.getEntities(null, new AABB(p)).isEmpty();
			return free && clear(self, top(p.below()), p.below()) ? p : null;
		}

		/** The top of the anchor can be seen over the cover; its side cannot. */
		private Vec3 face(LocalPlayer self) {
			Vec3 up = top(anchor).add(0, -0.02, 0);
			return self.getEyeY() > anchor.getY() + 1.05 ? up : Vec3.atCenterOf(anchor);
		}
	}

	/** Splash potions at your feet, or soup, before it gets tight. */
	public static final class AutoHeal extends Hands {
		private final Setting.Choice what = choice("Use", "", 0, "Potions", "Soup", "Both");
		private final Setting.Range below = range("Below", "Hearts left before it heals", 5, 1, 9.5, 0.5, " ♥");
		private final Setting.Range delay = range("Delay", "Between two", 6, 1, 30, 1, " ticks");
		private int wait, throwing = -1;

		public AutoHeal() {
			super("Auto Heal", "Throws healing potions, or right clicks soup on servers with instant soup");
			aiming(1);
		}

		@Override
		public void plan(dev.halcyon.visual.Guide.Plan p) {
			if (throwing < 0 || mc.player == null) return;
			BlockPos feet = mc.player.blockPosition();
			p.step("Heal", 0, 1).cell(feet, 0.1, 0);
		}

		private static boolean heals(ItemStack s) {
			if (!s.is(Items.SPLASH_POTION)) return false;
			var c = s.get(net.minecraft.core.component.DataComponents.POTION_CONTENTS);
			if (c == null) return false;
			for (var e : c.getAllEffects()) if (e.getEffect().equals(net.minecraft.world.effect.MobEffects.INSTANT_HEALTH)) return true;
			return false;
		}

		void tick(LocalPlayer self) {
			if (wait > 0) wait--;
			if (throwing < 0 && wait < delay.i()) giveBack();
			if (!enabled() || mc.gui.screen() != null || self.isUsingItem()) {
				throwing = -1;
				return;
			}
			if (Combat.acted()) return;
			if (throwing >= 0) {
				// Down first, then the throw along the direction the server has.
				Vec3 feet = self.getEyePosition().add(self.getDeltaMovement().x * 2, -4, self.getDeltaMovement().z * 2);
				if (aim.is("Off") || Look.settled(feet, 14)) {
					if (heals(self.getInventory().getItem(throwing))) {
						if (!take(self, throwing)) return;
						((ClickBridge) mc).halcyon$use();
					}
					throwing = -1;
					wait = delay.i();
				} else toward(feet);
				return;
			}
			if (wait > 0 || self.getHealth() > below.get() * 2) return;
			int soup = what.is("Potions") ? -1 : slot(s -> s.is(Items.MUSHROOM_STEW)), potion = what.is("Soup") ? -1 : slot(AutoHeal::heals);
			if (soup >= 0) {
				if (!take(self, soup)) return;
				((ClickBridge) mc).halcyon$use();
				wait = delay.i();
			} else if (potion >= 0) throwing = potion;
		}
	}
}
