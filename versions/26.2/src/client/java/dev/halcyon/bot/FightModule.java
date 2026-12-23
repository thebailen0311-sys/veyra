package dev.halcyon.bot;

import dev.halcyon.core.Category;
import dev.halcyon.core.Module;
import dev.halcyon.core.Setting;

/** The techniques a fighting brain may use, shared by the practice bot and the one that plays for you. */
abstract class FightModule extends Module {
	Setting.Choice style, height;
	Setting.Toggle pearlCatch, grapple, stunSlam, attributeSwap, reachSwap, lunge, defence;

	FightModule(String name, String description, Category category) {
		super(name, description, category, false);
		bold();
	}

	final void addTechniques() {
		style = choice("Style", "", 0, "Mixed", "Mace", "Spear");
		pearlCatch = toggle("Pearl catch", "Pearl up, wind charge into it, drop down", true);
		height = when(choice("Catch height", "Auto goes high when there is time and short under pressure", 0, "Auto", "High", "Short"), () -> pearlCatch.on);
		grapple = toggle("Pearl grapple", "Pearls after anyone who runs or flies", true);
		stunSlam = toggle("Stun slam", "Axe the shield, mace in the same tick", true);
		attributeSwap = toggle("Attribute swap", "Hits with one item, the stats of another", true);
		reachSwap = toggle("Reach swap", "Spear reach into a mace smash", true);
		lunge = toggle("Spear lunge", "Dashes, lance charges and double pops", true);
		defence = toggle("Defence", "Shields and dodges dives", true);
	}

	/** Never starts a fight just because the game was closed during one. */
	@Override
	public final boolean remembered() {
		return false;
	}
}
