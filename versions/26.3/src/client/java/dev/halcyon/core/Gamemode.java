package dev.halcyon.core;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/** The ways to play, each with an icon and the modules that belong to it. A module can be in several. */
public enum Gamemode {
	SWORD("Sword", "Trigger Bot", "Aim Assist", "W-Tap / S-Tap", "Jump Reset", "Shield Breaker", "Rotations"),
	CRYSTAL("Crystal", "Hit Crystal", "Auto Crystal", "Anchor Macro", "Safe Anchor", "Inventory Totem", "Hover Totem", "Rotations"),
	MACE("Mace", "Auto Mace", "Mace Bot", "Auto Rocket Mace", "Attribute Swap", "Shield Breaker", "Lunge Macro", "Spear Aim", "Sparring Bot", "Rotations"),
	CART("Cart", "Crossbow Cart", "Instant Cart", "Inventory Totem", "Hover Totem", "Rotations"),
	AXE("Axe", "Shield Breaker", "Trigger Bot", "Aim Assist", "Attribute Swap", "Jump Reset"),
	POT("Pot", "Auto Heal", "Trigger Bot", "Aim Assist", "W-Tap / S-Tap", "Inventory Totem"),
	UHC("UHC", "Trigger Bot", "Aim Assist", "Shield Breaker", "W-Tap / S-Tap", "Jump Reset"),
	SMP("SMP", "Inventory Totem", "Hover Totem", "Auto Mace", "Shield Breaker", "Attribute Swap", "Auto Crystal", "Anchor Macro", "Safe Anchor", "Auto Heal", "Crossbow Cart");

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
