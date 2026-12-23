package dev.halcyon.visual;

import dev.halcyon.core.Category;
import dev.halcyon.core.Module;
import dev.halcyon.core.Modules;
import dev.halcyon.core.Setting;
import dev.halcyon.render.Post;
import dev.halcyon.render.World3D;

/** One switch that turns the whole world into somewhere else. Only on your screen. */
public final class WorldLook extends Module {
	private static WorldLook self;
	private static final int[][] PALETTE = {{0xFF16C8FF, 0xFFFF7A2E}, {0xFF9CCBFF, 0xFFF1F8FF}, {0xFFFF3A12, 0xFFFFC04A}, {0xFF141418, 0xFFF0ECE0}, {0xFF35E08C, 0xFFB9FFD8}, {0xFF1E7FC4, 0xFF9FF2F0}, {0xFFFFA04A, 0xFFFFE0B0}, {0xFF8FA8C0, 0xFFE8F2FF}, {0xFFFF1E2E, 0xFFFF8A70}, {0xFF14E060, 0xFFC8FFD8}, {0xFFD8C8A8, 0xFFFFF4E0}, {0xFF0F380F, 0xFF9BBC0F}};
	private final Setting.Choice style = choice("World", "", 0, "Neon rain", "Frozen", "Burning", "Ink drawing", "Radar", "Deep sea", "Golden hour", "Storm", "Blood moon", "Matrix", "Old film", "Game Boy");
	private final Setting.Toggle own = toggle("Its own colours", "The palette made for this world", true);
	private final Setting.Tint tint = when(tint("Colours", "", 0), () -> !own.on);
	private final Setting.Range strength = range("Strength", "", 90, 10, 100, 5, "%");
	private final Setting.Range clear = range("Clear around you", "Up close things keep their normal look, so opponents stay easy to see", 2, 0, 20, 1, " m");
	private final Setting.Range sky = range("Tint the sky", "", 35, 0, 100, 5, "%");
	private final Setting.Range pace = range("Movement", "", 1, 0, 3, 0.1, "×");

	private final Setting.Toggle rain = when(toggle("Falling rain", "Rain coming down from the sky in the rainy worlds. Off leaves the wet ground and the puddles", false), () -> style.index == 0 || style.index == 7);

	private WorldLook() {
		super("World Look", "Neon, ice, fire, ink, storm, matrix and more over the whole world", Category.AMBIENCE, false);
	}

	static WorldLook get() {
		return self;
	}

	void use(int look) {
		style.index = look;
		own.on = true;
		setEnabled(true);
	}

	static void register() {
		self = Modules.add(new WorldLook());
	}

	/** Before our own effects are drawn, so those stay bright on top. */
	public static void apply() {
		if (self == null || !self.enabled()) return;
		WorldLook w = self;
		int first = w.own.on ? PALETTE[w.style.index][0] : w.tint.a(), second = w.own.on ? PALETTE[w.style.index][1] : w.tint.b();
		Post.world(w.style.index, first, second, w.strength.f() / 100, w.clear.f(), w.sky.f() / 100, w.pace.f(), w.rain.on, World3D.eyeX(), World3D.eyeY(), World3D.eyeZ());
	}
}
