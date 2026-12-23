package dev.halcyon.gui;

import dev.halcyon.core.Category;
import dev.halcyon.core.Config;
import dev.halcyon.core.Legit;
import dev.halcyon.core.Module;
import dev.halcyon.core.Modules;
import dev.halcyon.core.Setting;
import dev.halcyon.core.Theme;
import dev.halcyon.hud.HudElement;
import dev.halcyon.hud.Sounds;
import dev.halcyon.render.Draw;
import dev.halcyon.render.Svg;
import dev.halcyon.render.Type;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import dev.halcyon.core.GLFW;

/**
 * The click GUI: one panel per category, side by side. Click a module and its settings drop down right under it;
 * the switch on the right or a right click turns it on and off. Panels go wherever you drag them.
 */
public final class HalcyonScreen extends UiScreen {
	private static final float PW = 127, HEAD = 26, ROW = 22, GAP = 6, W = 520, H = 366;
	private static final Category[] CATS = Category.filled();
	private static final int THEMES = CATS.length, CONFIGS = THEMES + 1;

	// Reopening the menu brings you back to where you were.
	private static Module selected;
	/** Modules whose settings are dropped down, and where each panel sits: x, y, folded. */
	private static final java.util.Set<String> OPEN = new java.util.HashSet<>();
	private static final java.util.Map<String, float[]> PLACES = new java.util.HashMap<>();
	private final java.util.Map<Category, Float> scrolls = new java.util.HashMap<>(), limits = new java.util.HashMap<>();
	private final java.util.List<Category> order = new java.util.ArrayList<>(List.of(CATS));
	private Category dragged, under;
	private Module binds;
	private static int page;

	private Picker picker;
	private boolean binding;
	private float ox, oy, grabX, grabY;

	public HalcyonScreen() {
		super("Modules", 0);
	}

	public static void open(Category to, Module module) {
		page = Math.max(0, Math.min(THEMES - 1, List.of(CATS).indexOf(to)));
		selected = module;
		if (module != null) OPEN.add(module.name);
	}

	/** Names of the modules whose settings are dropped down. */
	public static java.util.Set<String> opened() {
		return OPEN;
	}

	/** Panel places for the config file. */
	public static java.util.Map<String, float[]> places() {
		return PLACES;
	}

	public static void openThemes() {
		page = THEMES;
		selected = null;
	}

	/** The keybind manager. */
	public static net.minecraft.client.gui.screens.Screen keys() {
		return new KeysScreen();
	}

	private static String icon(Category c) {
		return c.name().toLowerCase(Locale.ROOT);
	}

	@Override
	void draw(Draw d) {
		boolean front = picker != null && over(picker.x, picker.y, Picker.W, 250);
		int press = click;
		if (front) click = -1;
		float wide = anim.to("wide", page >= THEMES ? 1 : 0, 16), before = d.fade();
		bar(d);
		if (wide < 0.98F) {
			d.fade(before * (1 - wide));
			int wait = click;
			if (page >= THEMES) click = -1;
			panels(d);
			if (page >= THEMES) click = wait;
		}
		if (wide > 0.02F) {
			d.fade(before * wide);
			window(d, (1 - wide) * 12);
		}
		d.fade(before);
		if (front) click = press;
		if (picker != null && !picker.draw(d)) {
			picker = null;
			Sounds.play("click");
		}
		if (click >= 0) binding = false;
	}

	/** Search, themes and configs, in one line at the bottom. */
	private void bar(Draw d) {
		float w = 398, x = (d.width() - w) / 2, y = d.height() - 36 + (1 - shown) * 14;
		HudElement.card(d, x, y, w, 26, 9);
		search(d, x + 4, y + 3, 176, "Search modules");
		float cx = x + 186;
		for (int i = THEMES; i <= CONFIGS; i++) {
			boolean on = page == i;
			float hot = anim.to("bar" + i, on ? 1 : hover("bar" + i, cx, y + 3, 68, 20) ? 0.4F : 0, 18);
			d.rect(cx, y + 3, 68, 20, 7, Theme.alpha(0xFFF4F4F6, on ? hot : hot * 0.35F));
			int ink = on ? 0xFF0C0C0D : Theme.mix(0xFF9A9AA4, 0xFFFFFFFF, hot);
			Svg.draw(d, i == THEMES ? "themes" : "configs", cx + 9, y + 8, 10, ink);
			d.text(Type.BODY, i == THEMES ? "Themes" : "Configs", cx + 23, mid(y + 13, Type.BODY), ink);
			if (pressed(cx, y + 3, 68, 20)) {
				page = on ? 0 : i;
				picker = null;
				binding = false;
				Sounds.play("click");
			}
			cx += 70;
		}
		if (button(d, "tidy", "Tidy", cx, y + 4, 62, 18, false)) {
			// Panels glide back; everything folded opens again.
			PLACES.clear();
			OPEN.clear();
			page = 0;
			Sounds.play("slide");
		}
		if (!query.isEmpty() && page >= THEMES) page = 0;
	}

	private void window(Draw d, float down) {
		ox = (d.width() - W) / 2;
		oy = Math.max(40, (d.height() - H) / 2 - 4) + down;
		HudElement.card(d, ox, oy, W, H, 11);
		d.text(Type.TITLE, page == CONFIGS ? "Configs" : "Themes", ox + 16, oy + 14, 0xFFFFFFFF);
		if (page == CONFIGS) configs(d);
		else themes(d);
	}

	// ---- panels ----

	private float[] place(Category c, Draw d) {
		float[] spot = PLACES.computeIfAbsent(c.name(), k -> {
			// As many side by side as fit; the others start a second row.
			int row = Math.max(1, Math.min(CATS.length, (int) ((d.width() - 12 + GAP) / (PW + GAP)))), i = List.of(CATS).indexOf(c), line = i / row, here = Math.min(row, CATS.length - line * row);
			float all = here * (PW + GAP) - GAP;
			return new float[] {(d.width() - all) / 2 + i % row * (PW + GAP), 42 + line * 210, 0};
		});
		// A smaller window never leaves a panel out of sight.
		spot[0] = Math.max(-PW + 30, Math.min(d.width() - 30, spot[0]));
		spot[1] = Math.max(2, Math.min(d.height() - HEAD - 4, spot[1]));
		return spot;
	}

	private void panels(Draw d) {
		if (dragged != null) {
			if (!down) dragged = null;
			else {
				float[] at = place(dragged, d);
				at[0] = Math.max(-PW + 30, Math.min(d.width() - 30, mx - grabX));
				at[1] = Math.max(2, Math.min(d.height() - HEAD - 4, my - grabY));
			}
		}
		// The one on top hears the mouse first.
		under = null;
		for (Category c : order.reversed()) {
			float[] at = place(c, d);
			if (over(at[0], at[1], PW, HEAD + anim.to("h" + c, 0, 0))) {
				under = c;
				break;
			}
		}
		Category front = null;
		for (Category c : List.copyOf(order)) if (panel(d, c)) front = c;
		if (front != null) {
			order.remove(front);
			order.add(front);
		}
	}

	/** Returns whether it was clicked. */
	private boolean panel(Draw d, Category c) {
		float[] at = place(c, d);
		int index = List.of(CATS).indexOf(c);
		List<Module> list = Modules.in(c).stream().filter(m -> query.isEmpty() || matches(m.name + " " + m.description)).toList();
		float in = Math.max(0, Math.min(1, shown * 1.6F - index * 0.08F)), x = at[0], y = at[1] - (1 - in) * 14, base = d.fade();
		boolean folded = at[2] > 0.5F && query.isEmpty(), mine = under == c || dragged == c, touched = false;
		float room = Math.min(d.height() - 46 - Math.max(0, at[1]), 430) - HEAD;
		float want = folded ? 0 : Math.min(room, limits.getOrDefault(c, (float) list.size() * ROW) + 4), body = anim.to("body" + c, want, 17);
		if (list.isEmpty()) body = 0;
		anim.set("h" + c, body);
		d.fade(base * in * (list.isEmpty() ? 0.35F : 1));
		int wait = click;
		if (!mine) click = -1;
		HudElement.card(d, x, y, PW, HEAD + body, 9);
		long n = Modules.in(c).stream().filter(Module::enabled).count();
		Svg.draw(d, icon(c), x + 9, y + 7.5F, 11, Theme.mix(0xFFFFFFFF, Theme.primary(), 0.6F));
		d.text(Type.STRONG, c.title, x + 26, mid(y + HEAD / 2, Type.STRONG), 0xFFFFFFFF);
		if (n > 0) d.textRight(Type.SMALL, Long.toString(n), x + PW - 10, mid(y + HEAD / 2, Type.SMALL), Palette.FAINT);
		if (body > 1) d.rect(x + 1, y + HEAD - 0.5F, PW - 2, 0.75F, 0, 0x16FFFFFF);
		if (pressed(x, y, PW, HEAD)) {
			dragged = c;
			grabX = mx - at[0];
			grabY = my - at[1];
			touched = true;
		} else if (pressed(x, y, PW, HEAD, 1)) {
			at[2] = 1 - at[2];
			Sounds.play("click");
			touched = true;
		}
		if (body > 1) {
			float top = y + HEAD, off = anim.to("s" + c, Math.max(0, Math.min(scrolls.getOrDefault(c, 0F), limits.getOrDefault(c, 0F) - room + 4)), 18), cy = top + 2 - off, start = cy;
			boolean inside = mine && over(x, top, PW, body);
			if (click >= 0 && inside) touched = true;
			d.clip(x, top, PW, body);
			int inner = click;
			if (!inside) click = -1;
			for (Module m : list) cy += row(d, m, x, cy, inside, top, top + body);
			click = click < 0 && inside ? click : inner;
			d.unclip();
			float tall = cy - start;
			limits.put(c, tall);
			if (tall > room) d.rect(x + PW - 3, top + 2 + (body - 4) * off / tall, 1.5F, (body - 4) * Math.min(1, room / tall), 0.75F, 0x40FFFFFF);
		}
		if (!mine) click = wait;
		d.fade(base);
		return touched;
	}

	/** A module and, when it is open, everything about it. Returns the height it took. */
	private float row(Draw d, Module m, float x, float y, boolean inside, float top, float bottom) {
		boolean shut = Legit.on() && !m.calm(), hot = inside && hover(m.name, x, y, PW, ROW);
		float base = d.fade(), on = anim.to("on" + m.name, m.enabled() ? 1 : 0, 14), h = anim.to("hot" + m.name, hot ? 1 : 0, 18), open = anim.to("open" + m.name, OPEN.contains(m.name) ? 1 : 0, 16);
		float body = anim.to("tall" + m.name, 0, 0) * open;
		if (y > bottom || y + ROW + body < top) return ROW + body;
		if (shut) d.fade(base * 0.4F);
		if (open > 0.02F) d.rect(x + 4, y + 1, PW - 8, ROW + body - 2, 7, Theme.alpha(dev.halcyon.hud.Frost.wanted() ? 0x40000000 : 0xFF161619, open));
		float light = Math.max(on * 0.55F, h * 0.4F);
		if (light > 0.02F) d.rect(x + 4, y + 1, PW - 8, ROW - 2, 7, Theme.alpha(0x26FFFFFF, light));
		// On: a small bar in the colours of the theme.
		if (on > 0.02F) d.rect(x + 4, y + ROW / 2 - 5 * on, 2, 10 * on, 1, (u, v) -> Theme.at(v));
		int ink = Theme.mix(0xFF8C8C96, 0xFFFFFFFF, Math.max(on, h * 0.7F));
		String key = m.key >= 0 ? Type.TINY.fit(Modules.keyName(m.key), 26) : "";
		float kw = key.isEmpty() ? 0 : Type.TINY.width(key) + 5;
		d.text(on > 0.5F ? Type.STRONG : Type.BODY, Type.STRONG.fit(m.name, PW - 54 - kw), x + 23, mid(y + ROW / 2, Type.BODY), ink);
		Svg.draw(d, Svg.of(m.name, icon(m.category)), x + 10, y + ROW / 2 - 4.75F, 9.5F, Theme.mix(ink, Theme.primary(), on * 0.5F));
		if (inside) explain(m.name, Type.STRONG.width(m.name) > PW - 54 - kw ? m.name + ": " + m.description : m.description, x, y, PW - 32, ROW);
		if (kw > 0) d.text(Type.TINY, key, x + PW - 29 - kw + 4, mid(y + ROW / 2, Type.TINY), 0xFF77777F);
		pill(d, x + PW - 26, y + ROW / 2 - 4.5F, on);
		if (pressed(x + PW - 32, y, 32, ROW) || pressed(x, y, PW, ROW, 1)) {
			m.toggle();
			if (shut) Sounds.play("fail");
			click = -1;
		} else if (pressed(x, y, PW, ROW)) {
			if (!OPEN.remove(m.name)) OPEN.add(m.name);
			selected = m;
			binding = false;
			Sounds.play("click");
			click = -1;
		}
		if (open < 0.02F) {
			d.fade(base);
			return ROW;
		}
		float ix = x + 11, iw = PW - 22, cy = y + ROW + 1, start = cy;
		d.fade(base * open * (shut ? 0.4F : 1));
		int wait = click;
		if (open < 0.8F) click = -1;
		boolean mine = binding && binds == m;
		String bound = mine ? "Press a key" : Modules.keyName(m.key);
		float bw = Type.SMALL.width(bound) + 12;
		d.text(Type.SMALL, "Key", ix, mid(cy + 7.5F, Type.SMALL), Palette.SOFT);
		d.rect(ix + iw - bw, cy + 1, bw, 13, 5, mine ? Theme.primary() : hover("bind" + m.name, ix, cy, iw, 15) ? 0x34FFFFFF : 0x1AFFFFFF);
		d.text(Type.SMALL, bound, ix + iw - bw + 6, mid(cy + 7.5F, Type.SMALL), mine && light(Theme.primary()) ? 0xFF111114 : 0xFFFFFFFF);
		if (!mine && pressed(ix, cy, iw, 15)) {
			binding = true;
			binds = selected = m;
			Sounds.play("click");
			click = wait = -1;
		}
		cy += 18;
		for (Setting s : m.settings) if (s.visible()) cy += setting(d, m.name, s, ix, cy, iw, () -> m.changed(s)) + 3;
		if (open < 0.8F) click = wait;
		anim.set("tall" + m.name, cy - start + 5);
		d.fade(base);
		return ROW + (cy - start + 5) * open;
	}

	@Override
	protected void pick(Setting.Tint tint) {
		if (picker != null && picker.of(tint)) {
			picker = null;
			return;
		}
		picker = new Picker(this, tint);
		picker.x = mx + 70 + Picker.W > Draw.size().w() ? mx - Picker.W - 70 : mx + 40;
		picker.y = Math.max(8, Math.min(Draw.size().h() - 262, my - 40));
	}

	// ---- themes and profiles ----

	private void themes(Draw d) {
		float x = ox + 14, top = oy + 36, w = W - 28, cw = (w - 21) / 4, ch = 43;
		for (int i = 0; i < Theme.ALL.size(); i++) {
			Theme t = Theme.ALL.get(i);
			float cx = x + i % 4 * (cw + 7), cy = top + i / 4 * (ch + 6);
			float on = anim.to("theme" + i, t == Theme.current() ? 1 : 0, 14), hot = anim.to("themeh" + i, hover("theme" + i, cx, cy, cw, ch) ? 1 : 0, 16);
			d.rect(cx, cy, cw, ch, 12, Theme.mix(0x10FFFFFF, 0x20FFFFFF, hot));
			d.rect(cx + 6, cy + 6, cw - 12, 18, 6, (u, v) -> Theme.mix(t.first, t.second, u));
			d.border(cx, cy, cw, ch, 12, 1, Theme.mix(0x10FFFFFF, t.first, on));
			d.text(on > 0.5F ? Type.STRONG : Type.BODY, t.name, cx + 11, mid(cy + 33.5F, Type.BODY), 0xFFFFFFFF);
			if (on > 0.02F) Svg.draw(d, "tick", cx + cw - 18, cy + 28.5F, 9, Theme.alpha(0xFFFFFFFF, on));
			if (pressed(cx, cy, cw, ch)) {
				Theme.select(t.name);
				Sounds.play("click");
			}
		}
		float y = top + (Theme.ALL.size() + 3) / 4 * (ch + 6) + 2, half = (w - 7) / 2;
		for (int i = 0; i < 2; i++) {
			boolean second = i == 1;
			float cx = x + i * (half + 7);
			d.rect(cx, y, half, 28, 11, hover("own" + i, cx, y, half, 28) ? 0x20FFFFFF : 0x10FFFFFF);
			d.text(Type.BODY, second ? "Secondary colour" : "Primary colour", cx + 12, mid(y + 14, Type.BODY), Palette.TEXT);
			d.circle(cx + half - 17, y + 14, 7, second ? Theme.secondary() : Theme.primary());
			if (!pressed(cx, y, half, 28)) continue;
			Sounds.play("click");
			Theme custom = Theme.custom();
			int now = second ? Theme.current().second : Theme.current().first;
			if (Theme.current() != custom) {
				custom.first = Theme.current().first;
				custom.second = Theme.current().second;
			}
			picker = new Picker(this, second ? "Secondary" : "Primary", now, c -> {
				if (second) custom.second = c;
				else custom.first = c;
				Theme.select("Custom");
			});
			picker.x = ox + W + 8;
			picker.y = y - 120;
		}
	}

	private void configs(Draw d) {
		float x = ox + 14, top = oy + 36, w = W - 28;
		List<String> names = Config.profiles();
		float cy = top;
		if (!dev.halcyon.core.Edition.LEGIT) {
			boolean calm = hover("legit", x, cy, w, 34);
			d.rect(x, cy, w, 34, 11, calm ? 0x20FFFFFF : 0x10FFFFFF);
			d.text(Type.STRONG, "Legit mode", x + 13, cy + 8, 0xFFFFFFFF);
			d.text(Type.SMALL, "Gentle help only: no macros, no loud visuals", x + 13, cy + 20, Palette.SOFT);
			pill(d, x + w - 30, cy + 12.5F, anim.to("legit", Legit.on() ? 1 : 0, 14));
			if (pressed(x, cy, w, 34)) Legit.set(!Legit.on());
			cy += 41;
		}
		for (String n : names.subList(0, Math.min(7, names.size()))) {
			boolean on = n.equals(Config.profile), hot = hover("cfg" + n, x, cy, w, 28);
			d.rect(x, cy, w, 28, 11, on ? 0x2CFFFFFF : hot ? 0x20FFFFFF : 0x10FFFFFF);
			d.text(on ? Type.STRONG : Type.BODY, n, x + 13, mid(cy + 14, Type.BODY), 0xFFFFFFFF);
			if (button(d, "load" + n, "Load", x + w - 158, cy + 6, 46, 16, true)) {
				Config.loadProfile(n);
				Sounds.play("success");
			}
			if (button(d, "save" + n, "Save", x + w - 107, cy + 6, 46, 16, false)) Config.saveProfile(n);
			if (button(d, "del" + n, "Delete", x + w - 56, cy + 6, 46, 16, false)) Config.deleteProfile(n);
			cy += 28 + 5;
		}
		if (button(d, "newcfg", "Save current setup as new", x, cy + 2, 160, 20, true)) {
			int n = 1;
			while (names.contains("Profile " + n)) n++;
			Config.saveProfile("Profile " + n);
		}
	}

	// ---- input ----

	private void bind(int key) {
		binds.key = key;
		binding = false;
		Sounds.play(key < 0 ? "off" : "on");
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
		if (binding && binds != null) {
			bind(Modules.MOUSE + GLFW.button(event.button()));
			return true;
		}
		return super.mouseClicked(event, doubled);
	}

	@Override
	public boolean mouseScrolled(double sx, double sy, double horizontal, double amount) {
		if (page >= THEMES) return true;
		for (Category c : order.reversed()) {
			float[] at = PLACES.get(c.name());
			if (at == null || !over(at[0], at[1], PW, HEAD + anim.to("h" + c, 0, 0))) continue;
			float most = Math.max(0, limits.getOrDefault(c, 0F) + 4 - (Math.min(Draw.size().h() - 46 - Math.max(0, at[1]), 430) - HEAD));
			scrolls.put(c, Math.max(0, Math.min(most, scrolls.getOrDefault(c, 0F) - (float) amount * 36)));
			break;
		}
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		int key = GLFW.fromGame(event.key());
		if (binding && binds != null) {
			if (key == GLFW.GLFW_KEY_ESCAPE || key == GLFW.GLFW_KEY_DELETE || key == GLFW.GLFW_KEY_BACKSPACE) bind(-1);
			else if (key != GLFW.GLFW_KEY_RIGHT_SHIFT) bind(key);
			return true;
		}
		return super.keyPressed(event);
	}
}
