package dev.halcyon.gui;

import dev.halcyon.core.Category;
import dev.halcyon.core.Legit;
import dev.halcyon.core.Module;
import dev.halcyon.core.Modules;
import dev.halcyon.core.Theme;
import dev.halcyon.hud.Sounds;
import dev.halcyon.render.Draw;
import dev.halcyon.render.Svg;
import dev.halcyon.render.Type;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * A column for every category. Left click switches a module, right click drops its settings down right below it; the
 * title moves the column, and right click on it rolls the column up.
 */
public final class DropScreen extends GlassScreen {
	private static final Category[] CATS = Category.filled();
	private static final float W = 100, GAP = 7.5F, HEAD_TALL = 20;
	private static final Set<String> OPEN = new HashSet<>();

	private final Map<Category, float[]> scroll = new HashMap<>();
	private int held = -1;
	private float grabX, grabY;

	public DropScreen() {
		super("Modules");
	}

	@Override
	float[] middle() {
		var s = Draw.size();
		return new float[] {s.w() / 2, s.h() / 2};
	}

	@Override
	float[] searchSpot(Draw d) {
		return new float[] {d.width() / 2, 10};
	}

	/** Column place: x, y, and 1 when it is rolled up. Kept with the other window places. */
	private float[] place(Draw d, int i) {
		return HalcyonScreen.places().computeIfAbsent("DROP " + CATS[i].name(), k -> {
			int per = Math.max(1, (int) ((d.width() - 8) / (W + GAP))), row = Math.min(per, CATS.length);
			return new float[] {(d.width() - row * (W + GAP) + GAP) / 2 + i % per * (W + GAP), 36 + i / per * 30, 0};
		});
	}

	@Override
	void base(Draw d) {
		if (!down) held = -1;
		for (int i = 0; i < CATS.length; i++) column(d, i);
		// Search and everything about you, out of the way at the bottom.
		float w = 74, x = (d.width() - w) / 2, y = d.height() - 24;
		d.smoke(x, y, w, 18, ROUND, DARK);
		String[] icons = {"search", "g/configs", "g/hud", "gear"}, names = {"Search", "Configs", "HUD editor", "Menu"};
		for (int i = 0; i < 4; i++) {
			float bx = x + 3 + i * 17, hot = anim.to("bar" + i, hover("bar" + i, bx, y + 2, 17, 14) ? 1 : 0, 18);
			d.rect(bx, y + 2, 17, 14, 4, Theme.alpha(0x1BFFFFFF, hot));
			Svg.draw(d, icons[i], bx + 5.2F, y + 5.7F, 6.6F, Theme.mix(PLAIN, 0xFFFFFFFF, hot));
			explain("bar" + i, names[i], bx, y + 2, 17, 14);
			if (!pressed(bx, y + 2, 17, 14)) continue;
			switch (i) {
				case 0 -> search();
				case 1 -> {
					Menu.layout(0);
					PanelScreen.configs();
					Sounds.play("click");
					leave(new PanelScreen());
				}
				case 2 -> {
					Sounds.play("click");
					leave(new LayoutScreen());
				}
				default -> profile(x + w + 4, y - 60);
			}
		}
	}

	private void column(Draw d, int i) {
		Category c = CATS[i];
		float[] at = place(d, i), roll = scroll.computeIfAbsent(c, k -> new float[1]);
		if (held == i) {
			at[0] = mx - grabX;
			at[1] = my - grabY;
		}
		at[0] = Math.max(8 - W / 2, Math.min(d.width() - W / 2, at[0]));
		at[1] = Math.max(2, Math.min(d.height() - HEAD_TALL - 2, at[1]));
		// Columns drop in one after the other.
		float in = closing ? 1 : Math.max(0, Math.min(1, shown * 1.9F - i * 0.13F)), base = d.fade();
		float x = at[0], y = at[1] - (1 - in) * 10;
		d.fade(base * in);
		List<Module> all = Modules.in(c);
		float full = anim.now("tall" + i), open = anim.to("roll" + i, at[2] > 0.5F ? 0 : 1, 16), room = Math.max(40, d.height() - 34 - at[1] - HEAD_TALL);
		float tall = Math.min(full, room) * open;
		d.smoke(x, y, W, HEAD_TALL + tall + (tall > 0.5F ? 3 : 0), ROUND, DARK);
		float hot = anim.to("head" + i, hover("head" + i, x, y, W, HEAD_TALL) ? 1 : 0, 18);
		String icon = c == Category.SPAR ? "spar" : "g/" + c.name().toLowerCase(Locale.ROOT);
		Svg.draw(d, icon, x + 7, y + HEAD_TALL / 2 - 3.3F, 6.6F, (u, v) -> Theme.at(u));
		d.text(Type.HEAD, c.title, x + 18, mid(y + HEAD_TALL / 2, Type.HEAD), WHITE);
		int on = 0;
		for (Module m : all) if (m.enabled()) on++;
		if (on > 0) d.textRight(Type.ITEM, Integer.toString(on), x + W - PAD, mid(y + HEAD_TALL / 2, Type.ITEM), Theme.mix(DIM, 0xFFFFFFFF, hot));
		if (pressed(x, y, W, HEAD_TALL)) {
			held = i;
			grabX = mx - at[0];
			grabY = my - at[1];
		} else if (pressed(x, y, W, HEAD_TALL, 1)) {
			at[2] = at[2] > 0.5F ? 0 : 1;
			Sounds.play("click");
		}
		if (tall > 0.5F) {
			float top = y + HEAD_TALL, most = Math.max(0, full - room);
			roll[0] = Math.max(0, Math.min(most, roll[0]));
			float off = anim.to("off" + i, roll[0], 20), cy = top - off, keep = mx;
			if (!dragging() && (my < top || my >= top + tall)) mx = -9999;
			d.clip(x, top, W, tall);
			for (Module m : all) cy += module(d, m, x, cy, top, top + tall);
			d.unclip();
			mx = keep;
			anim.set("tall" + i, cy + off - top);
			if (most > 0) d.rect(x + W - 2.4F, top + (tall - 4) * off / full + 2, 1, (tall - 4) * tall / full, 0.5F, 0x40FFFFFF);
		} else if (full == 0) anim.set("tall" + i, all.size() * 14.5F);
		if (over(x, y, W, HEAD_TALL + tall)) click = -1;
		d.fade(base);
	}

	/** One module and, below it, as much of its settings as has dropped down. */
	private float module(Draw d, Module m, float x, float y, float top, float end) {
		float step = 14.5F, open = anim.to("drop" + m.name, OPEN.contains(m.name) ? 1 : 0, 15), base = d.fade();
		float tall = anim.now("in" + m.name) * open;
		if (y + step + tall < top || y > end) return step + tall;
		boolean hover = hover(m.name, x + 3, y, W - 6, step);
		float hot = anim.to("hot" + m.name, hover ? 1 : 0, 18), on = anim.to("on" + m.name, m.enabled() ? 1 : 0, 16);
		d.rect(x + 3, y + 0.6F, W - 6, step - 1.2F + tall, 4, Theme.alpha(0x1BFFFFFF, hot * 0.6F * (1 - open)));
		if (open > 0.01F) d.rect(x + 3, y + 0.6F, W - 6, step - 1.2F + tall, 4, Theme.alpha(0x941A1A1C, open));
		if (Legit.on() && !m.calm()) d.fade(base * 0.4F);
		d.text(Type.NAME, Type.NAME.fit(m.name, W - 24), x + 7, mid(y + step / 2, Type.NAME), (u, v) -> Theme.mix(Theme.mix(0xFFA9A5B0, 0xFFFFFFFF, Math.max(hot, open) * 0.7F), Theme.at(u), on));
		// The arrow turns as the settings come down.
		float ax = x + W - 9.5F, ay = y + step / 2, a = (float) (open * Math.PI / 2), s = (float) Math.sin(a), k = (float) Math.cos(a);
		d.path(0.8F, Theme.mix(FAINT, WHITE, Math.max(hot, open)), ax + (-0.9F) * k + 1.8F * s, ay + (-0.9F) * s - 1.8F * k, ax + 0.9F * k, ay + 0.9F * s, ax + (-0.9F) * k - 1.8F * s, ay + (-0.9F) * s + 1.8F * k);
		d.fade(base);
		explain(m.name, m.description, x + 3, y, W - 6, step);
		if (pressed(x + 3, y, W - 6, step)) flip(m);
		else if (pressed(x + 3, y, W - 6, step, 1)) {
			if (!OPEN.remove(m.name)) OPEN.add(m.name);
			Sounds.play("click", OPEN.contains(m.name) ? 1.1F : 0.92F);
		}
		if (open < 0.01F) return step;
		d.clip(x, y + step, W, Math.max(0, tall));
		d.fade(base * open);
		if (shown > 0.998F) d.blur((1 - open) * 2.2F);
		float keep = mx;
		if (open < 0.9F) mx = -9999;
		anim.set("in" + m.name, rows(d, m, x + 9, y + step - (1 - open) * 6, W - 18, false) + 3);
		mx = keep;
		if (shown > 0.998F) d.blur(0);
		d.fade(base);
		d.unclip();
		return step + anim.now("in" + m.name) * open;
	}

	@Override
	void reveal(Module m) {
		OPEN.add(m.name);
		float[] at = HalcyonScreen.places().get("DROP " + m.category.name());
		if (at != null) at[2] = 0;
		scroll.computeIfAbsent(m.category, k -> new float[1])[0] = Math.max(0, Modules.in(m.category).indexOf(m) * 14.5F - 20);
		anim.set("hot" + m.name, 1);
	}

	@Override
	void wheel(float amount) {
		for (int i = 0; i < CATS.length; i++) {
			float[] at = HalcyonScreen.places().get("DROP " + CATS[i].name());
			if (at != null && mx >= at[0] && mx < at[0] + W && my >= at[1]) scroll.computeIfAbsent(CATS[i], k -> new float[1])[0] -= amount * 26;
		}
	}
}
