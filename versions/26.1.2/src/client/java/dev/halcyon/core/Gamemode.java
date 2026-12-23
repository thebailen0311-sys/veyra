package dev.halcyon.core;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/** The ways to play, each with an icon and the modules that belong to it. A module can be in several. */
public enum Gamemode {
	SWORD("Sword", "Trigger Bot", "Hit Fix", "Aim Assist", "W-Tap / S-Tap", "Jump Reset", "Shield Breaker", "Auto Drain", "Rotations"),
	CRYSTAL("Crystal", "Hit Crystal", "Auto Crystal", "Anchor Macro", "Auto Totem", "Inventory Totem", "Auto Drain", "Rotations"),
	MACE("Mace", "Auto Mace", "Hit Fix", "Mace Bot", "Auto Rocket Mace", "Attribute Swap", "Shield Breaker", "Lunge Macro", "Spear Aim", "Sparring Bot", "Auto Drain", "Rotations"),
	CART("Cart", "Crossbow Cart", "Instant Cart", "Auto Totem", "Auto Drain", "Rotations"),
	AXE("Axe", "Shield Breaker", "Trigger Bot", "Hit Fix", "Aim Assist", "Attribute Swap", "Jump Reset", "Auto Drain"),
	POT("Pot", "Auto Heal", "Trigger Bot", "Hit Fix", "Aim Assist", "W-Tap / S-Tap", "Auto Totem", "Auto Drain"),
	UHC("UHC", "Auto Trap", "Trigger Bot", "Hit Fix", "Aim Assist", "Shield Breaker", "W-Tap / S-Tap", "Jump Reset", "Auto Drain"),
	SMP("SMP", "Auto Totem", "Hit Fix", "Auto Mace", "Shield Breaker", "Attribute Swap", "Auto Crystal", "Anchor Macro", "Auto Heal", "Crossbow Cart", "Auto Drain", "Auto Trap");

	public final String title, icon;
	private final String[] names;

	Gamemode(String title, String... names) {
		this.title = title;
		this.icon = "mode/" + name().toLowerCase(java.util.Locale.ROOT);
		this.names = names;
	}

	/** Its modules in order, without those this edition leaves out. */
	public List<Module> modules() {
		return Arrays.stream(names).map(n -> Modules.all().stream().filter(m -> m.name.equals(n)).findFirst().orElse(null)).filter(Objects::nonNull).toList();
	}

	public static Gamemode[] filled() {
		return Arrays.stream(values()).filter(g -> !g.modules().isEmpty()).toArray(Gamemode[]::new);
	}
}
