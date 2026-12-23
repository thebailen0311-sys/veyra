package dev.halcyon.hud;

import dev.halcyon.core.Category;
import dev.halcyon.core.Module;
import dev.halcyon.core.Setting;
import dev.halcyon.gui.Anim;
import dev.halcyon.render.Draw;

/** A movable piece of HUD. Its place is stored as a share of the free space on each axis. */
public abstract class HudElement extends Module {
	private final Setting.Range px;
	private final Setting.Range py;
	protected final Anim anim = new Anim();
	protected float width = 80, height = 24;

	protected HudElement(String name, String description, boolean enabled, double x, double y) {
		super(name, description, Category.HUD, enabled);
		px = when(range("x", "", x, 0, 1, 0.0005, ""), () -> false);
		py = when(range("y", "", y, 0, 1, 0.0005, ""), () -> false);
	}

	public final void frame() {
		anim.frame();
	}

	public final float width() {
		return width;
	}

	public final float height() {
		return height;
	}

	public final float x(float screen) {
		return Math.round(8 + px.f() * (screen - width - 16));
	}

	public final float y(float screen) {
		return Math.round(8 + py.f() * (screen - height - 16));
	}

	protected final boolean onRight() {
		return px.get() > 0.5;
	}

	public final void place(float x, float y, float screenW, float screenH) {
		px.set((x - 8) / Math.max(1, screenW - width - 16));
		py.set((y - 8) / Math.max(1, screenH - height - 16));
	}

	/** @param preview true in the layout editor, when there may be nothing real to show */
	public abstract void draw(Draw d, float x, float y, boolean preview);

	/** Matte black panel, or frosted glass when that is switched on. */
	public static void card(Draw d, float x, float y, float w, float h, float r) {
		r = Math.min(Math.min(w, h) / 2, r * 1.3F);
		Draw.Paint shine = (u, v) -> dev.halcyon.core.Theme.at(u);
		if (Frost.here() && d.glass(x, y, w, h, r, Frost.dark(), shine)) {
			d.border(x, y, w, h, r, 0.75F, (u, v) -> v < 0.5F ? 0x38FFFFFF : 0x16FFFFFF);
			return;
		}
		d.panel(x, y, w, h, r, (u, v) -> dev.halcyon.core.Theme.alpha(shine.at(u, v), 0.98F));
	}
}
