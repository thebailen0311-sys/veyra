package dev.halcyon.combat;

import dev.halcyon.core.Category;
import dev.halcyon.core.Module;
import dev.halcyon.core.Modules;
import dev.halcyon.core.Setting;
import dev.halcyon.mixin.ContainerScreenAccessor;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Items;

/**
 * Totems out of the open inventory, with the keys you would press: swap over the totem for the off hand, a number for
 * the hotbar. Inventory Totem finds them itself, Hover Totem takes the one under your mouse.
 */
public final class TotemModule extends Module {
	private final boolean hover;
	private final Setting.Toggle open = toggle("Auto open inventory", "Opens it with your inventory key after a pop", false);
	private final Setting.Toggle close = toggle("Auto close", "Closes it once your totems are in place, also when you opened it", false);
	private final Setting.Toggle dynamic;
	private final Setting.Range span, openDelay, equip, closeDelay;
	private final Setting.Toggle both = toggle("Double hand", "Puts a totem into your hotbar too", true);
	private final Setting.Range slot = when(range("Hotbar slot", "", 9, 1, 9, 1, ""), () -> both.on);
	private final Setting.Toggle hold = when(toggle("Hold it after a pop", "Switches to that slot when it is done", false), () -> both.on);

	private int opening = -1, closing = -1, wait, last = -1, moved, before;
	private boolean inside, ours, popped, hadOff, hadMain;

	public TotemModule(boolean hover) {
		super(hover ? "Hover Totem" : "Inventory Totem", hover ? "Equips the totem under your mouse; hover another for the hotbar" : "Equips totems by itself while the inventory is open", Category.COMBAT, false);
		this.hover = hover;
		bold();
		dynamic = hover ? null : toggle("Dynamic delay (Beta)", "Random, and faster the more danger you are in: low health, falling, crystals or players close by", false);
		span = hover ? null : when(delay("Dynamic range", "First dot: in danger. Second dot: when it is calm", 40, 0, 600), () -> dynamic.on);
		if (span != null) span.dot(true, 220);
		openDelay = when(delay("Open delay", "From the pop until the inventory opens", 0, 0, 1000), () -> open.on && !dynamic());
		equip = when(delay("Re-equip delay", hover ? "From when your mouse is on the totem" : "Before each totem, off hand and hotbar", 0, 0, 1000), () -> !dynamic());
		closeDelay = when(delay("Close delay", "From the last totem until it closes", 0, 0, 1000), () -> close.on && !dynamic());
	}

	private boolean dynamic() {
		return dynamic != null && dynamic.on;
	}

	private int ticks(LocalPlayer self, Setting.Range plain) {
		if (!dynamic()) return plain.i();
		double calm = 1 - danger(self), ms = (span.get() + (span.high() - span.get()) * calm) * ThreadLocalRandom.current().nextDouble(0.8, 1.2);
		return (int) (ms / 50 + ThreadLocalRandom.current().nextDouble());
	}

	/** 0 when nothing is going on, 1 when the next hit ends it. */
	private static double danger(LocalPlayer self) {
		double d = Math.max(0, 14 - self.getHealth() - self.getAbsorptionAmount()) / 14 * 0.5;
		if (self.fallDistance > 3) d += 0.2;
		for (var e : mc.level.getEntities(self, self.getBoundingBox().inflate(6))) {
			if (e instanceof EndCrystal) d += self.getY() >= e.getY() && self.distanceTo(e) < 4 ? 0.4 : 0.25;
			else if (e instanceof Player) d += 0.15;
		}
		return Math.min(1, d);
	}

	private static boolean totem(LocalPlayer self, int index) {
		return self.inventoryMenu.getSlot(index).getItem().is(Items.TOTEM_OF_UNDYING);
	}

	/** The menu's own numbers: 9 to 35 the inventory, 36 to 44 the hotbar, 45 the off hand. */
	private int bar() {
		return 35 + slot.i();
	}

	private int find(LocalPlayer self, boolean off) {
		for (int i = 9; i < 36; i++) if (totem(self, i)) return i;
		for (int i = 36; i < 45; i++) if (i != bar() && totem(self, i)) return i;
		return off && totem(self, bar()) ? bar() : -1;
	}

	@Override
	protected void onDisable() {
		opening = -1;
		inside = ours = popped = false;
	}

	/** End of the tick: the game reads no keys while the screen is open. */
	void tick(LocalPlayer self) {
		boolean off = self.getOffhandItem().is(Items.TOTEM_OF_UNDYING), main = self.getMainHandItem().is(Items.TOTEM_OF_UNDYING);
		int all = self.getInventory().countItem(Items.TOTEM_OF_UNDYING);
		boolean pop = before - all == 1 && (hadOff && !off || hadMain && !main) && !Keys.held(mc.options.keyDrop);
		before = all;
		hadOff = off;
		hadMain = main;
		// With both on, the one that needs no mouse does it.
		if (!enabled() || hover && Modules.inventoryTotem.enabled() || Refill.running() || self.isSpectator() || self.hasInfiniteMaterials() || Modules.pilot.driving()) {
			opening = -1;
			inside = false;
			return;
		}
		if (pop) {
			popped = true;
			if (open.on && mc.gui.screen() == null && opening < 0 && find(self, true) >= 0) opening = ticks(self, openDelay);
		}
		if (opening >= 0 && mc.gui.screen() == null && opening-- == 0) {
			ours = true;
			if (mc.options.keyInventory.isUnbound()) mc.gui.setScreen(new InventoryScreen(self));
			else if (!mc.gameMode.isServerControlledInventory()) Keys.press(mc.options.keyInventory);
			return;
		}
		if (!(mc.gui.screen() instanceof InventoryScreen screen)) {
			if (inside) {
				ours = popped = inside = false;
			}
			if (mc.gui.screen() != null) opening = -1;
			return;
		}
		if (!inside) {
			inside = true;
			moved = 0;
			closing = last = -1;
			// It has to be seen before it is used.
			wait = Math.max(1, ticks(self, equip));
			return;
		}
		boolean needOff = !off, needBar = both.on && !totem(self, bar());
		int next = find(self, needOff);
		if (!needOff && !needBar || next < 0) {
			done(self);
			return;
		}
		closing = -1;
		// Something hangs on your mouse: the keys do nothing then.
		if (!self.inventoryMenu.getCarried().isEmpty()) return;
		if (hover) {
			var under = ((ContainerScreenAccessor) screen).halcyon$hovered();
			next = under != null && under.index >= 9 && under.index < 45 && (needOff || under.index != bar()) && under.getItem().is(Items.TOTEM_OF_UNDYING) ? under.index : -1;
			if (next != last) {
				last = next;
				wait = ticks(self, equip);
			}
			if (next < 0) return;
		}
		if (wait-- > 0) return;
		mc.gameMode.handleContainerInput(self.inventoryMenu.containerId, next, needOff ? 40 : slot.i() - 1, ContainerInput.SWAP, self);
		moved++;
		last = -1;
		wait = ticks(self, equip);
	}

	private void done(LocalPlayer self) {
		if (!close.on || moved == 0 && !ours) return;
		if (closing < 0) closing = Math.max(1, ticks(self, closeDelay));
		if (closing-- > 0) return;
		boolean take = popped && both.on && hold.on && totem(self, bar());
		self.closeContainer();
		if (take) self.getInventory().setSelectedSlot(slot.i() - 1);
	}
}
