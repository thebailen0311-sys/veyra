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
	static final String[] NAMES = {"Deep sea", "Living night", "Liquid chrome", "Prism glass", "Magma core", "Deep ice", "Open space", "Void", "Eclipse", "Oil painting", "Hologram"};
	static final int[][] PALETTE = {{0xFF1E7FC4, 0xFF9FF2F0}, {0xFF1CFFC0, 0xFF3AA8FF}, {0xFFE8F0FF, 0xFF9AB4D8}, {0xFFFFFFFF, 0xFFB8E8FF}, {0xFFFF3A0A, 0xFFFFB23A}, {0xFF46E8C0, 0xFFA8E4FF}, {0xFF1F5CFF, 0xFFFF6A2A}, {0xFFFFFFFF, 0xFF7FE0FF}, {0xFFFF3A14, 0xFF8A1420}, {0xFFFFC060, 0xFF4A90D8}, {0xFF28D8FF, 0xFFB8FFF4}};
	private final Setting.Choice style = choice("World", "", 0, NAMES);
	private final Setting.Toggle own = toggle("Its own colours", "The palette made for this world", true);
	private final Setting.Tint tint = when(tint("Colours", "", 0), () -> !own.on);
	private final Setting.Range strength = range("Strength", "", 90, 10, 100, 5, "%");
	private final Setting.Range clear = range("Clear around you", "Up close things keep their normal look, so opponents stay easy to see", 2, 0, 20, 1, " m");
	private final Setting.Range sky = range("Sky", "", 100, 0, 100, 5, "%");
	private final Setting.Range pace = range("Movement", "", 1, 0, 3, 0.1, "×");
	private final Setting.Choice detail = choice("Detail", "Auto lowers it when your frame rate drops", 0, "Auto", "Full", "Half", "Third");

	private WorldLook() {
		super("World Look", "The whole world becomes the deep sea, liquid chrome, open space, a magma core and more", Category.AMBIENCE, false);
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
		if (self != null) self.waves();
		Domain.apply();
	}

	private int shown = -1, before = -1;
	private long since;

	/** A new world runs outward from you and pushes the last one away. */
	private void waves() {
		int want = enabled() ? style.index : -1;
		if (want != shown) {
			before = shown;
			shown = want;
			since = System.nanoTime();
		}
		float age = (System.nanoTime() - since) / 1.5E9F, r = 0.5F + 170 * age * age, sky = age * age * (3 - 2 * age);
		if (age >= 1) before = -1;
		if (before >= 0) paint(1, before, new float[] {r, 1, 0, 1, 0, 0, 0, sky});
		if (shown >= 0) paint(0, shown, age >= 1 ? new float[8] : new float[] {r, 0, 0, 1, 0, 0, 0, sky});
	}

	private static int auto = 2;
	private static long checked;

	/** How many times smaller than the screen the looks are drawn. */
	static int divide() {
		int want = self == null ? 0 : self.detail.index;
		if (want > 0) return want;
		long now = System.nanoTime();
		if (now - checked > 2.0E9) {
			checked = now;
			int fps = net.minecraft.client.Minecraft.getInstance().getFps();
			// Far apart, so it does not jump back and forth.
			if (fps < 60) auto = 3;
			else if (fps > 110) auto = 2;
		}
		return auto;
	}

	private void paint(int slot, int look, float[] wave) {
		WorldLook w = this;
		int first = w.own.on ? PALETTE[look][0] : w.tint.a(), second = w.own.on ? PALETTE[look][1] : w.tint.b();
		Post.world(slot, look, divide(), first, second, w.strength.f() / 100, w.clear.f(), w.sky.f() / 100 * (look == 0 ? 0.4F : 1), w.pace.f(), World3D.eyeX(), World3D.eyeY(), World3D.eyeZ(), wave, first, second);
	}
}
