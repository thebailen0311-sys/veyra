package dev.halcyon.bot;

import dev.halcyon.core.Category;
import dev.halcyon.core.Modules;
import dev.halcyon.core.Setting;
import dev.halcyon.hud.Toasts;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Items;

/** One key for the rocket mace: elytra, rocket, dive, chestplate, smash, and again off the wind burst. */
public final class RocketModule extends FightModule {
	final Setting.Range height = range("Dive height", "Blocks above them before it turns down. Low is the most smashes, high the hardest ones", 8, 5, 40, 1, " m");
	final Setting.Range turn = range("Aim speed", "Most degrees it turns in a tick", 120, 20, 180, 5, "°");
	final Setting.Range reaction = range("Reaction", "How late it sees what the opponent does", 0, 0, 8, 1, " ticks");
	final Setting.Range error = range("Aim error", "", 0.05, 0, 4, 0.05, "°");
	final Setting.Range boost = range("Between rockets", "Shortest time from one rocket to the next", 8, 4, 30, 1, " ticks");
	final Setting.Range range = range("Find targets within", "", 48, 8, 64, 2, " m");
	final Setting.Range heal = range("Eat below", "Hearts left before it lands for a golden apple; 0 never does", 4, 0, 9, 0.5, " ♥");
	final Setting.Toggle silent = toggle("Silent aim", "It turns and flies, your camera stays yours", false);
	final Setting.Toggle fight = toggle("Fight on without rockets", "Goes on like the Mace Bot; off, it stops when they run out", false);
	final Setting.Toggle yield = toggle("Your keys win", "Hold any movement key to steer yourself", true);
	final Setting.Toggle mobs = toggle("Hostile mobs too", "", false);
	private int grounded;

	public RocketModule() {
		super("Auto Rocket Mace", "Elytra and rockets into one mace smash after the other; needs both in your hotbar", Category.COMBAT);
		presets(2, new String[] {"Smooth", "Balanced", "Fast"}, new double[][] {{45, 2, 0.6, 14}, {80, 1, 0.2, 10}, {120, 0, 0.05, 8}}, turn, reaction, error, boost);
		stunSlam = toggle("Axe first on shields", "", true);
		// The rest only matters once it fights on without rockets.
		style = new Setting.Choice("Style", "", 0, "Mixed", "Mace", "Spear");
		height(new Setting.Choice("Catch height", "", 0, "Auto", "High", "Short"));
		pearlCatch = grapple = attributeSwap = reachSwap = lunge = defence = new Setting.Toggle("", "", true);
	}

	private void height(Setting.Choice catches) {
		super.height = catches;
	}

	@Override
	public void plan(dev.halcyon.visual.Guide.Plan p) {
		Modules.pilot.show(p);
	}

	@Override
	public String status() {
		return enabled() ? Modules.pilot.status() : "";
	}

	/** What is missing for a flight, or null. */
	private static String missing(LocalPlayer self) {
		var bag = self.getInventory();
		if (!self.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA) && bag.countItem(Items.ELYTRA) == 0) return "an elytra";
		if (bag.countItem(Items.FIREWORK_ROCKET) == 0) return "rockets";
		return bag.countItem(Items.MACE) == 0 ? "a mace" : null;
	}

	/** Nothing left to fly with and back on the ground: off, instead of turning into another bot. */
	void check(LocalPlayer self) {
		String missing = self.onGround() && !fight.on ? missing(self) : null;
		grounded = missing == null ? 0 : grounded + 1;
		if (grounded < 10) return;
		Toasts.fail(name, "you need " + missing);
		setEnabled(false);
	}

	@Override
	protected void onEnable() {
		grounded = 0;
		Modules.pilot.fly(this);
	}

	@Override
	protected void onDisable() {
		Modules.pilot.fly(null);
	}
}
