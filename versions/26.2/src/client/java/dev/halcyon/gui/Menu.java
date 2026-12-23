package dev.halcyon.gui;

import dev.halcyon.core.Category;
import dev.halcyon.core.Module;
import dev.halcyon.core.Setting;
import net.minecraft.client.gui.screens.Screen;

/** Which menu the menu key opens, and how it looks. */
public final class Menu extends Module {
	private static Menu self;
	final Setting.Choice layout = choice("Layout", "", 0, "One panel", "Dropdown", "Window");
	final Setting.Choice style = choice("Style", "Blur shows the world behind the menu", 0, "Blur", "Solid");
	final Setting.Choice scale = choice("Menu scale", "", 1, "75%", "100%", "125%", "150%", "200%");

	public Menu() {
		super("Click GUI", "Which menu opens, its size and its glass", Category.HUD, true);
		self = this;
	}

	static Menu get() {
		return self;
	}

	/** The menu in the layout that was chosen. */
	public static Screen create() {
		return switch (self.layout.index) {
			case 0 -> new PanelScreen();
			case 1 -> new DropScreen();
			default -> new HalcyonScreen();
		};
	}

	/** 0 one panel, 1 dropdown, 2 the window with everything in it. */
	public static void layout(int index) {
		self.layout.index = index;
	}

	/** Whether the overlays make room for this screen; the glass menus leave them where they are. */
	public static boolean hides(Screen screen) {
		return screen instanceof UiScreen && !(screen instanceof GlassScreen);
	}

	/** Whether an open menu needs the blurred world. */
	public static boolean glass() {
		return self != null && self.style.index == 0 && mc.gui.screen() instanceof GlassScreen;
	}

	static float size() {
		return Integer.parseInt(self.scale.get().replace("%", "")) / 100F;
	}

	@Override
	protected boolean announces() {
		return false;
	}
}
