package dev.halcyon.hud;

import dev.halcyon.core.Category;
import dev.halcyon.core.Module;

/** Everything plain: sharp black boxes, one bold font, nothing moves except the array list. */
public final class Simple extends Module {
	private static Simple self;

	Simple() {
		super("Simple Mode", "Menu and overlays become sharp black boxes in Inter Bold without animation. Only the array list keeps moving", Category.HUD, false);
		self = this;
	}

	public static boolean on() {
		return self != null && self.enabled();
	}

	public static void flip() {
		self.toggle();
	}
}
