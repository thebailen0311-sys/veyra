package dev.halcyon.hud;

import dev.halcyon.core.Category;
import dev.halcyon.core.Module;
import dev.halcyon.core.Setting;
import net.minecraft.client.Minecraft;

/** Panels as frosted glass instead of matte black. */
public final class Frost extends Module {
	private static Frost self;
	private final Setting.Toggle menu = toggle("Menu", "", true);
	private final Setting.Toggle overlays = toggle("Overlays", "", true);
	private final Setting.Range dark = range("Darkness", "How much black is in the glass", 55, 10, 95, 5, "%");

	Frost() {
		super("Frosted Glass", "Menu and overlays show the world behind them, blurred", Category.HUD, false);
		self = this;
	}

	/** Whether the world has to be blurred for this frame at all. */
	public static boolean wanted() {
		return self != null && self.enabled() && !Simple.on() && (self.overlays.on || self.menu.on);
	}

	static boolean here() {
		return wanted() && (Minecraft.getInstance().gui.screen() instanceof dev.halcyon.gui.UiScreen ? self.menu.on : self.overlays.on);
	}

	static float dark() {
		return self.dark.f() / 100;
	}
}
