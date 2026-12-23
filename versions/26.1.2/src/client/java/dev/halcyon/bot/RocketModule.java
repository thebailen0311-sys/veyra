package dev.halcyon.bot;

import dev.halcyon.core.Category;
import dev.halcyon.core.Module;
import dev.halcyon.core.Modules;
import dev.halcyon.hud.Toasts;
import net.minecraft.world.item.Items;

/** One key for the rocket mace: elytra, rocket, dive, chestplate, smash, and again off the wind burst. */
public final class RocketModule extends Module {
	private final dev.halcyon.core.Setting.Choice pace = choice("Pace", "Fastest dives from 8 blocks for the most smashes, Trained from the height that won most duels, Hardest from 26", 0, "Fastest", "Trained", "Hardest");

	public RocketModule() {
		super("Auto Rocket Mace", "Elytra and rockets into one mace smash after the other; needs both in your hotbar", Category.COMBAT, false);
		bold();
	}

	private double height() {
		return pace.index == 0 ? 8 : pace.index == 1 ? 0 : 26;
	}

	@Override
	public boolean remembered() {
		return false;
	}

	@Override
	public String status() {
		Modules.pilot.rocketHeight = height();
		return enabled() ? Modules.pilot.status() : "";
	}

	@Override
	protected void onEnable() {
		boolean elytra = false, rockets = false;
		if (mc.player != null) {
			elytra = mc.player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST).is(Items.ELYTRA);
			for (int i = 0; i < 9; i++) {
				elytra |= mc.player.getInventory().getItem(i).is(Items.ELYTRA);
				rockets |= mc.player.getInventory().getItem(i).is(Items.FIREWORK_ROCKET);
			}
		}
		if (!elytra || !rockets) Toasts.fail(name, "put an elytra and rockets in your hotbar");
		Modules.pilot.rocketHeight = height();
		Modules.pilot.rockets = true;
		Modules.pilot.setEnabled(true);
	}

	@Override
	protected void onDisable() {
		Modules.pilot.rockets = false;
		Modules.pilot.setEnabled(false);
	}
}
