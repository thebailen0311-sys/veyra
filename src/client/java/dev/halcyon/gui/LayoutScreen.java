package dev.halcyon.gui;

import dev.halcyon.core.Module;
import dev.halcyon.core.Setting;
import dev.halcyon.core.Theme;
import dev.halcyon.hud.HudElement;
import dev.halcyon.hud.HudModules;
import dev.halcyon.hud.Sounds;
import dev.halcyon.render.Draw;
import dev.halcyon.render.Type;

/** HUD editor: a list of every piece, thin frames to drag them by, and guides that catch them. */
public final class LayoutScreen extends UiScreen {
	private static final float W = 150;
	private static float px = 0.66F, py = 0.2F;
	private HudElement held;
	private boolean moving;
	private float grabX, grabY, lineX = -1, lineY = -1;
	private Module open;

	private Picker picker;

	public LayoutScreen() {
		super("HUD Editor", 3);
	}

	@Override
	void draw(Draw d) {
		float x = Math.max(0, Math.min(d.width() - W, px * d.width())), y = Math.max(38, Math.min(d.height() - 40, py * d.height()));
		if (moving) {
			if (!down) moving = false;
			else {
				px = (mx - grabX) / d.width();
				py = (my - grabY) / d.height();
			}
		}
		if (!down) held = null;
		lineX = lineY = -1;
		float h = tall();
		boolean panel = over(x, y, W, h) || picker != null && over(picker.x, picker.y, Picker.W, 260);
		HudElement hot = null;
		for (HudElement e : HudModules.elements()) {
			if (!e.enabled()) continue;
			if (e == held) drop(d, e);
			float ex = e.x(d.width()), ey = e.y(d.height());
			if (!panel && held == null && over(ex - 2, ey - 2, e.width() + 4, e.height() + 4)) hot = e;
		}
		for (HudElement e : HudModules.elements()) {
			if (!e.enabled()) continue;
			float ex = e.x(d.width()), ey = e.y(d.height());
			e.frame();
			e.draw(d, ex, ey, true);
			float on = anim.to(e.name, e == held || e == hot ? 1 : 0, 18);
			d.border(ex - 1, ey - 1, e.width() + 2, e.height() + 2, 9, 0.8F, Theme.mix(0x48FFFFFF, accent(), on));
		}
		if (lineX >= 0) d.rect(lineX - 0.4F, 0, 0.8F, d.height(), 0, Theme.alpha(accent(), 0.7F));
		if (lineY >= 0) d.rect(0, lineY - 0.4F, d.width(), 0.8F, 0, Theme.alpha(accent(), 0.7F));
		if (hot != null) {
			hover(hot.name, 0, 0, d.width(), d.height());
			if (click == 0) {
				held = hot;
				grabX = mx - hot.x(d.width());
				grabY = my - hot.y(d.height());
				Sounds.play("click");
				click = -1;
			} else if (click == 1) {
				open = open == hot ? null : hot;
				click = -1;
			}
		}
		list(d, x, y, h);
		if (picker != null && !picker.draw(d)) picker = null;
	}

	private final java.util.Map<Module, Float> extra = new java.util.HashMap<>();

	private float tall() {
		return 30 + (HudModules.elements().size() + 1) * 19 + (open == null ? 0 : extra.getOrDefault(open, 0F));
	}

	private void list(Draw d, float x, float y, float h) {
		HudElement.card(d, x, y, W, h, 8);
		d.textCenter(Type.STRONG, "HUD Editor", x + W / 2, y + 9, 0xFFFFFFFF);
		d.rect(x + 12, y + 23, W - 24, 1.2F, 0.6F, (u, v) -> Theme.at(u));
		if (pressed(x, y, W, 23)) {
			moving = true;
			grabX = mx - x;
			grabY = my - y;
		}
		float cy = y + 27;
		java.util.List<Module> all = new java.util.ArrayList<>();
		all.add(HudModules.crosshair);
		all.addAll(HudModules.elements());
		for (Module m : all) {
			float on = anim.to("on" + m.name, m.enabled() ? 1 : 0, 18), hot = anim.to("l" + m.name, hover("l" + m.name, x + 4, cy, W - 8, 18) ? 1 : 0, 18);
			d.rect(x + 4, cy, W - 8, 18, 7, (u, v) -> Theme.mix(Theme.mix(0x10FFFFFF, 0x26FFFFFF, hot), 0x24FFFFFF, on));
			d.rect(x + 6, cy + 4, 2, 10, 1, Theme.mix(0xFF34343C, Theme.primary(), on));
			d.text(Type.BODY, m.name, x + 12, mid(cy + 9, Type.BODY), Theme.mix(0xFF7A7A85, 0xFFFFFFFF, on));
			pill(d, x + W - 25, cy + 4.5F, on);
			if (pressed(x + 4, cy, W - 8, 18)) m.toggle();
			else if (pressed(x + 4, cy, W - 8, 18, 1)) {
				open = open == m ? null : m;
				picker = null;
				Sounds.play("click");
			}
			cy += 19;
			if (open == m) {
				float start = cy;
				cy += 3;
				for (Setting s : m.settings) if (s.visible() && !(s instanceof Setting.Action)) cy += setting(d, m.name, s, x + 12, cy, W - 24, () -> m.changed(s));
				extra.put(m, cy + 3 - start);
				cy += 3;
			}
		}
		pressed(x, y, W, h);
		d.textCenter(Type.SMALL, "Drag to move, right click for settings", d.width() / 2, d.height() - 88, Palette.SOFT);
	}

	@Override
	protected void pick(Setting.Tint tint) {
		picker = new Picker(this, tint);
		picker.x = px * Draw.size().w() - Picker.W - 6;
		picker.y = my - 40;
	}

	/** Moves the held piece, sticking to the middle of the screen and to the edges of the others. */
	private void drop(Draw d, HudElement e) {
		float x = mx - grabX, y = my - grabY, w = e.width(), h = e.height();
		float bestX = 4, bestY = 4, sx = x, sy = y;
		java.util.List<float[]> guides = new java.util.ArrayList<>();
		guides.add(new float[] {d.width() / 2, d.height() / 2, d.width() / 2, d.height() / 2});
		for (HudElement o : HudModules.elements()) {
			if (o != e && o.enabled()) guides.add(new float[] {o.x(d.width()), o.y(d.height()), o.x(d.width()) + o.width(), o.y(d.height()) + o.height()});
		}
		for (float[] g : guides) {
			for (int i = 0; i < 2; i++) {
				for (float part : g == guides.getFirst() ? new float[] {0.5F} : new float[] {0, 1}) {
					float dx = Math.abs(x + w * part - g[i * 2]), dy = Math.abs(y + h * part - g[i * 2 + 1]);
					if (dx < bestX) {
						bestX = dx;
						sx = g[i * 2] - w * part;
						lineX = g[i * 2];
					}
					if (dy < bestY) {
						bestY = dy;
						sy = g[i * 2 + 1] - h * part;
						lineY = g[i * 2 + 1];
					}
				}
			}
		}
		e.place(sx, sy, d.width(), d.height());
	}
}
