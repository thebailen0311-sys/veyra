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
		private final Setting.Range release = range("Release", "How long forward is let go", 2, 1, 5, 1, " ticks");
		private final Setting.Range delay = range("Delay", "Ticks after the hit", 0, 0, 4, 1, " ticks");
		private final Setting.Toggle ground = toggle("Only on the ground", "Leaves jumps and crits alone", true);
		private int wait = -1, left;

		public SprintReset() {
			super("Sprint Reset", "Taps forward so every hit knocks back fully", Category.COMBAT, false);
			presets(2, new String[] {"Relaxed", "Balanced", "Fast"}, new double[][] {{4, 1}, {3, 0}, {2, 0}}, release, delay);
		}

		void hit(LocalPlayer self) {
			if (enabled() && left == 0 && wait < 0 && (self.onGround() || !ground.on) && mc.options.keyUp.isDown()) wait = delay.i();
		}

		void tick(LocalPlayer self) {
			if (left > 0) {
				if (--left == 0) mc.options.keyUp.setDown(Keys.held(mc.options.keyUp) || synthetic);
				else mc.options.keyUp.setDown(false);
			} else if (wait >= 0 && wait-- == 0) {
				synthetic = !Keys.held(mc.options.keyUp) && mc.options.keyUp.isDown();
				mc.options.keyUp.setDown(false);
				left = release.i();
			}
		}

		/** Forward was held by something other than a finger, for example toggle-walk. */
		private boolean synthetic;
	}

	/** After a pop, moves a totem from the hotbar to the off hand with the normal swap key. */
	public static final class AutoTotem extends Module {
		private final Setting.Range delay = range("Delay", "Reaction before it swaps", 3, 1, 12, 1, " ticks");
		private int wait;
		private int back = -1;

		public AutoTotem() {
			super("Auto Totem", "Refills the off hand from your hotbar", Category.COMBAT, false);
			bold();
			presets(1, new String[] {"Relaxed", "Balanced", "Fast"}, new double[][] {{8}, {4}, {1}}, delay);
		}

		void tick(LocalPlayer self) {
			if (back >= 0) {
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
			wait = delay.i();
			int now = self.getInventory().getSelectedSlot();
			self.getInventory().setSelectedSlot(slot);
			Keys.press(mc.options.keySwapOffhand);
			back = now;
			dev.halcyon.hud.Toasts.success(name, "Totem back in your off hand");
		}
	}
}
