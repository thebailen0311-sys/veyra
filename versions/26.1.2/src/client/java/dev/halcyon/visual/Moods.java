package dev.halcyon.visual;

import dev.halcyon.core.Category;
import dev.halcyon.core.Module;
import dev.halcyon.core.Modules;
import dev.halcyon.core.Setting;
import dev.halcyon.core.Theme;
import dev.halcyon.hud.Toasts;

/** One click for everything at once: sky, world look, colours of the land and the theme. */
public final class Moods extends Module {
	private Moods() {
		super("Moods", "One click sets sky, world, colours and theme together", Category.AMBIENCE, false);
		//        name            sky world  water     grass     leaves    theme
		mood("Deep sea", 2, 0, 0xFF1E7FC4, 0xFF1F7A74, 0xFF2AA08E, "Ocean");
		mood("Living night", 2, 1, 0xFF10A890, 0xFF12504A, 0xFF1A7468, "Aurora");
		mood("Mirror", 4, 2, 0xFFB8C4D4, 0xFF8A929C, 0xFFA2ABB6, "Mono");
		mood("Glasshouse", 0, 3, 0xFFCDEBFF, 0xFFBFD8D2, 0xFFD6E6F2, "Glacier");
		mood("Inside the volcano", 5, 4, 0xFFFF4A12, 0xFF3A1A12, 0xFF6E2210, "Lava");
		mood("Under the ice", 2, 5, 0xFF9CD8FF, 0xFFD6E6F2, 0xFFE6F2FA, "Glacier");
		mood("Lost in space", 1, 6, 0xFF1F3C8C, 0xFF20283C, 0xFF2A3450, "Graphite");
		mood("Nothing left", 4, 7, 0xFF101418, 0xFF14161A, 0xFF1A1D22, "Mono");
		mood("Last sunset", 3, 8, 0xFF8E1B1E, 0xFF4A2418, 0xFF6E2A20, "Blood");
		action("Back to normal", "", () -> "Reset", () -> {
			WorldLook.get().setEnabled(false);
			Tones.get().setEnabled(false);
			Ambience.useSky(0);
			Theme.select("Mono");
		});
	}

	private void mood(String title, int sky, int world, int water, int grass, int leaves, String theme) {
		action(title, "", () -> "Use", () -> {
			Ambience.useSky(sky);
			WorldLook.get().use(world);
			Tones.get().use(water, grass, leaves);
			Theme.select(theme);
			Toasts.success(name, title);
		});
	}

	static void register() {
		Modules.add(new Moods());
	}
}
