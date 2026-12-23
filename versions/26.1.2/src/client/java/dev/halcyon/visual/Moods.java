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
		mood("Neon night", 1, 0, 0xFF16C8FF, 0xFF1C3340, 0xFF24505E, "Aurora");
		mood("Ice age", 2, 1, 0xFF9CD8FF, 0xFFD6E6F2, 0xFFE6F2FA, "Glacier");
		mood("Hellfire", 5, 2, 0xFFFF4A12, 0xFF3A1A12, 0xFF6E2210, "Lava");
		mood("Comic", 3, 3, 0xFF6FA8D8, 0xFF8CC06A, 0xFF79AE55, "Mono");
		mood("Deep sea", 2, 5, 0xFF1E7FC4, 0xFF1F7A74, 0xFF2AA08E, "Ocean");
		mood("Golden hour", 3, 6, 0xFF4E8EA8, 0xFFC0A848, 0xFFD88A34, "Sunset");
		mood("Storm", 4, 7, 0xFF33505E, 0xFF3E5446, 0xFF40584A, "Graphite");
		mood("Blood moon", 4, 8, 0xFF8E0B1E, 0xFF4A1418, 0xFF6E1A20, "Blood");
		mood("Matrix", 1, 9, 0xFF0FA84A, 0xFF0C3A1E, 0xFF12602E, "Matrix");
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
