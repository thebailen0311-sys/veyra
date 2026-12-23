package dev.halcyon.combat;

import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;

/** Fetches something from the inventory the way you would: open it, press the slot's number over the item, close it. */
final class Refill {
	private static final Minecraft mc = Minecraft.getInstance();
	private static Predicate<ItemStack> wanted;
	private static int slot, step, pause;

	private Refill() {
	}

	static boolean running() {
		return wanted != null;
	}

	/** Whether there is one outside the hotbar. */
	static boolean has(LocalPlayer self, Predicate<ItemStack> item) {
		return find(self, item) >= 0;
	}

	private static int find(LocalPlayer self, Predicate<ItemStack> item) {
		for (int i = 9; i < 36; i++) if (item.test(self.getInventory().getItem(i))) return i;
		return -1;
	}

	/** An empty hotbar slot, or this one when there is none. */
	static void fetch(LocalPlayer self, Predicate<ItemStack> item, int otherwise) {
		if (running() || mc.gui.screen() != null) return;
		slot = otherwise;
		for (int i = 0; i < 9; i++) {
			if (self.getInventory().getItem(i).isEmpty()) {
				slot = i;
				break;
			}
		}
		wanted = item;
		step = 0;
		pause = 1;
		mc.gui.setScreen(new InventoryScreen(self));
	}

	/** End of the tick; the game reads no keys while the screen is open. */
	static void tick(LocalPlayer self) {
		if (wanted == null) return;
		if (!(mc.gui.screen() instanceof InventoryScreen)) {
			wanted = null;
			return;
		}
		if (pause-- > 0) return;
		pause = 1;
		if (step++ == 0) {
			int from = find(self, wanted);
			if (from >= 0) mc.gameMode.handleContainerInput(self.inventoryMenu.containerId, from, slot, ContainerInput.SWAP, self);
		} else {
			self.closeContainer();
			wanted = null;
		}
	}
}
