package dev.halcyon.combat;

import dev.halcyon.core.Category;
import dev.halcyon.core.Module;
import dev.halcyon.core.Setting;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.world.item.Items;

/** Well-timed key presses. They press and release your own keys, so everything after that is vanilla. */
public final class Movement {
	private static final Minecraft mc = Minecraft.getInstance();

	private Movement() {
	}

	/** Jumping on the tick knockback arrives replaces part of the push with your own forward motion. */
	public static final class JumpReset extends Module {
		private final Setting.Range chance = range("Chance", "", 100, 10, 100, 5, "%");
		private final Setting.Toggle forward = toggle("Only moving forward", "", true);
		private boolean pressed;

		public JumpReset() {
			super("Jump Reset", "Jumps as you get hit to cut the knockback", Category.COMBAT, false);
			presets(1, new String[] {"Relaxed", "Balanced", "Every hit"}, new double[][] {{45}, {75}, {100}}, chance);
		}

		void tick(LocalPlayer self) {
			if (pressed) {
				mc.options.keyJump.setDown(Keys.held(mc.options.keyJump));
				pressed = false;
			}
			if (!enabled() || mc.gui.screen() != null || self.hurtTime == 0 || self.hurtTime != self.hurtDuration || !self.onGround()) return;
			if (forward.on && !mc.options.keyUp.isDown() || self.isInWater()) return;
			if (ThreadLocalRandom.current().nextDouble() * 100 >= chance.get()) return;
			mc.options.keyJump.setDown(true);
			pressed = true;
		}
	}

	/**
	 * A sprinting hit knocks further, but only the first one: the server drops your sprint and waits for
	 * the client to stop and start again. Letting go of forward for a moment does exactly that.
	 */
	public static final class SprintReset extends Module {
		private final Setting.Choice mode = choice("Tap", "W-tap lets go of forward, S-tap steps back as well and keeps you out of reach", 0, "W-tap", "S-tap", "Both in turn");
		private final Setting.Range release = when(range("W-tap length", "How long forward is let go", 2, 1, 6, 1, " ticks"), () -> !mode.is("S-tap"));
		private final Setting.Range back = when(range("S-tap length", "How long you step back", 2, 1, 6, 1, " ticks"), () -> !mode.is("W-tap"));
		private final Setting.Range delay = range("Delay", "Ticks after the hit", 0, 0, 4, 1, " ticks");
		private final Setting.Range chance = range("Chance", "", 100, 10, 100, 5, "%");
		private final Setting.Range near = range("Closer than", "S-taps only when they are this close", 6, 1, 6, 0.1, " m");
		private final Setting.Toggle ground = toggle("Only on the ground", "Leaves jumps and crits alone", true);
		private final Setting.Toggle again = toggle("Sprint again", "Starts the sprint for you right after the tap", true);
		private int wait = -1, left, start, ran;
		private boolean pull, turn, synthetic;

		public SprintReset() {
			super("W-Tap / S-Tap", "W-taps or S-taps so every hit knocks back fully", Category.COMBAT, false);
			presets(2, new String[] {"Relaxed", "Balanced", "Fast"}, new double[][] {{4, 3, 1}, {3, 2, 0}, {2, 1, 0}}, release, back, delay);
		}

		void hit(LocalPlayer self, net.minecraft.world.entity.Entity target) {
			if (!enabled() || left > 0 || wait >= 0 || !self.onGround() && ground.on || !mc.options.keyUp.isDown()) return;
			if (ThreadLocalRandom.current().nextDouble() * 100 >= chance.get()) return;
			pull = mode.is("S-tap") || mode.is("Both in turn") && (turn = !turn);
			if (pull && self.distanceTo(target) > near.get()) pull = false;
			wait = delay.i();
		}

		@Override
		protected void onDisable() {
			if (left > 0) finish();
			wait = -1;
			left = start = 0;
		}

		private void finish() {
			mc.options.keyUp.setDown(Keys.held(mc.options.keyUp) || synthetic);
			if (pull) mc.options.keyDown.setDown(Keys.held(mc.options.keyDown));
		}

		void tick(LocalPlayer self) {
			if (self.isSprinting()) ran = self.tickCount;
			if (start > 0) {
				// The sprint key only has to be down as forward comes back. A toggled one stays on by itself.
				boolean toggled = mc.options.toggleSprint().get();
				if (--start == 0) {
					if (!toggled) mc.options.keySprint.setDown(Keys.held(mc.options.keySprint));
				} else if (!toggled) mc.options.keySprint.setDown(true);
			}
			if (left > 0) {
				if (--left == 0) {
					finish();
					if (again.on && mc.options.keyUp.isDown() && !mc.options.toggleSprint().get()) {
						mc.options.keySprint.setDown(true);
						start = 3;
					}
				} else hold();
			} else if (wait >= 0 && wait-- == 0) {
				if (self.tickCount - ran > 6) return;
				synthetic = !Keys.held(mc.options.keyUp) && mc.options.keyUp.isDown();
				left = pull ? back.i() : release.i();
				hold();
			}
		}

		private void hold() {
			mc.options.keyUp.setDown(false);
			if (pull) mc.options.keyDown.setDown(true);
		}
	}

	/** After a pop, moves a totem from the hotbar to the off hand with the normal swap key. */
	public static final class AutoTotem extends Module {
		private final Setting.Range delay = range("Delay", "Reaction before it swaps", 3, 1, 12, 1, " ticks");
		private int wait;
		private int back = -1, hold;

		public AutoTotem() {
			super("Auto Totem", "Refills the off hand from your hotbar", Category.COMBAT, false);
			bold();
			presets(1, new String[] {"Relaxed", "Balanced", "Fast"}, new double[][] {{8}, {4}, {1}}, delay);
		}

		void tick(LocalPlayer self) {
			if (back >= 0) {
				// The totem is in your hand for a tick, then goes over, then your own item comes back.
				if (hold > 0 && !self.getInventory().getItem(self.getInventory().getSelectedSlot()).is(Items.TOTEM_OF_UNDYING) && hold > 1) {
					// Another slot was chosen before the swap: nothing goes over, and that slot stays.
					hold = 0;
					back = -1;
					return;
				}
				if (hold > 0 && --hold == 1 && mc.gui.screen() == null) Keys.press(mc.options.keySwapOffhand);
				if (hold > 0) return;
				self.getInventory().setSelectedSlot(back);
				back = -1;
				return;
			}
			int slot = HitSwap.slot(s -> s.is(Items.TOTEM_OF_UNDYING));
			if (!enabled() || slot < 0 || self.getOffhandItem().is(Items.TOTEM_OF_UNDYING) || self.isUsingItem() || mc.gui.screen() != null) {
				wait = delay.i();
				return;
			}
			if (--wait > 0) return;
			// One swap at a time.
			if (HitSwap.pending() || dev.halcyon.core.Modules.mace.pending()) {
				wait = 1;
				return;
			}
			wait = delay.i();
			int now = self.getInventory().getSelectedSlot();
			self.getInventory().setSelectedSlot(slot);
			hold = 3;
			back = now;
			dev.halcyon.hud.Toasts.success(name, "Totem back in your off hand");
		}
	}
}
