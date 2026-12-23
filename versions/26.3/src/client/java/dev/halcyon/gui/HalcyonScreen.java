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
 * The click GUI, three panes in one window: categories, the modules of one of them, and everything about the
 * module you picked. Nothing opens on top of anything else.
 */
public final class HalcyonScreen extends UiScreen {
	private static final float SIDE = 52, W = 610, H = 384, LIST = 226, CARD = 28, CGAP = 3;
	private static final Category[] CATS = Category.filled();
	private static final int THEMES = CATS.length, CONFIGS = THEMES + 1;

	// Reopening the menu brings you back to where you were.
	private static Module selected;
	private static int page;
	private static float moveX, moveY;

	private Picker picker;
	private boolean binding, moving;
	private float scroll, limit, popScroll, popMax, popX, popY, ox, oy, grabX, grabY;

	public HalcyonScreen() {
		super("Modules", 0);
	}

	public static void open(Category to, Module module) {
		page = Math.max(0, List.of(CATS).indexOf(to));
		selected = module;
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
		if (moving) {
			if (!down) moving = false;
			else {
				moveX = mx - grabX;
				moveY = my - grabY;
			}
		}
		float room = d.width() - W;
		moveX = Math.max(-room / 2, Math.min(Math.max(0, room / 2), moveX));
		moveY = Math.max(-40, Math.min(d.height() - H - 48, moveY));
		ox = room / 2 + moveX;
		oy = Math.max(42, (d.height() - H) / 2 + 10) + moveY + (1 - shown) * 14;
		popX = ox + SIDE + LIST;
		popY = oy;
		boolean front = picker != null && over(picker.x, picker.y, Picker.W, 250);
		int press = click;
		if (front) click = -1;
		HudElement.card(d, ox, oy, W, H, 14);
		d.vapor(ox, oy, W, H, 14, (u, v) -> Theme.alpha(Theme.at(v), 0.08F));
		sidebar(d);
		boolean wide = query.isEmpty() && page >= THEMES;
		if (wide) {
			header(d, W - SIDE - 24);
			if (page == THEMES) themes(d);
			else configs(d);
		} else {
			header(d, LIST - 20);
			modules(d);
			details(d);
		}
		if (!front && click == 0 && over(ox, oy, W, 30)) {
			moving = true;
			grabX = mx - moveX;
			grabY = my - moveY;
			click = -1;
		}
		if (front) click = press;
		if (picker != null && !picker.draw(d)) {
			picker = null;
			Sounds.play("click");
		}
		if (click >= 0) binding = false;
	}

	/** A narrow rail of icons; the name comes out when you point at one. */
	private void sidebar(Draw d) {
		float x = ox + 9, y = oy + 14, w = SIDE - 18;
		d.rect(ox + 1, oy + 1, SIDE - 1, H - 2, 13, 0x2E000000);
		float at = anim.to("mark", page, 18), on = anim.to("markon", query.isEmpty() ? 1 : 0, 16);
		float gap = Math.max(0, Math.min(1, at - THEMES + 1)) * 14;
		d.rect(x, y + at * 38 + gap, w, 32, 11, (u, v) -> Theme.alpha(Theme.mix(0xFFF4F4F6, Theme.at(v), 0.25F), on));
		for (int i = 0; i <= CONFIGS; i++) {
			if (i == THEMES) y += 14;
			String name = i == THEMES ? "Themes" : i == CONFIGS ? "Configs" : CATS[i].title, icon = i == THEMES ? "themes" : i == CONFIGS ? "configs" : icon(CATS[i]);
			boolean chosen = i == page && query.isEmpty(), over = hover("side" + i, x, y, w, 32);
			float hot = anim.to("side" + i, chosen ? 1 : over ? 0.7F : 0, 18);
			if (!chosen && hot > 0.02F) d.rect(x, y, w, 32, 11, Theme.alpha(0x16FFFFFF, hot));
			Svg.draw(d, icon, x + w / 2 - 7.5F, y + 8.5F, 15, Theme.mix(0xFF7C7C84, chosen ? 0xFF0C0C0D : 0xFFFFFFFF, hot));
			float tip = anim.to("tip" + i, over && !chosen ? 1 : 0, 18);
			if (tip > 0.02F) {
				float before = d.fade(), tw = Type.BODY.width(name) + 18;
				d.fade(before * tip);
				d.rect(ox - tw - 6 - (1 - tip) * -5, y + 6, tw, 20, 8, 0xF8141416);
				d.text(Type.BODY, name, ox - tw + 3 + (1 - tip) * 5, mid(y + 16, Type.BODY), 0xFFFFFFFF);
				d.fade(before);
			}
			if (pressed(x, y, w, 32) && !chosen) {
				page = i;
				query = "";
				scroll = 0;
				if (i < THEMES && (selected == null || selected.category != CATS[i])) show(Modules.in(CATS[i]).stream().findFirst().orElse(null));
				anim.forget("list");
				Sounds.play("click");
			}
			y += 38;
		}
		if (minecraft.player == null || shown <= 0.6F) return;
		float fy = oy + H - 38;
		var pose = d.graphics().pose();
		pose.pushMatrix();
		pose.scale(d.scale);
		net.minecraft.client.gui.components.PlayerFaceExtractor.extractRenderState(d.graphics(), minecraft.player.getSkin(), Math.round(ox + SIDE / 2 - 10), Math.round(fy), 20);
		pose.popMatrix();
	}

	private void header(Draw d, float w) {
		float x = ox + SIDE + 12;
		String title = !query.isEmpty() ? "Search" : page == THEMES ? "Themes" : page == CONFIGS ? "Configs" : CATS[page].title;
		d.text(Type.TITLE, title, x + 2, oy + 16, 0xFFFFFFFF);
		if (query.isEmpty() && page < THEMES) {
			long n = Modules.in(CATS[page]).stream().filter(Module::enabled).count();
			d.text(Type.SMALL, n + " on", x + 10 + Type.TITLE.width(title), oy + 19, Palette.FAINT);
		}
		if (page >= THEMES && query.isEmpty()) d.text(Type.SMALL, page == THEMES ? "Two colours drive everything" : "Save a setup and come back to it", x + 10 + Type.TITLE.width(title), oy + 19, Palette.FAINT);
		else search(d, x, oy + 36, w, "Search all modules");
	}

	// ---- modules ----

	private void modules(Draw d) {
		List<Module> list = query.isEmpty() ? Modules.in(CATS[Math.min(page, THEMES - 1)]) : Modules.all().stream().filter(m -> matches(m.name + " " + m.description)).toList();
		float x = ox + SIDE + 12, top = oy + 66, w = LIST - 20, h = H - 76, step = CARD + CGAP;
		limit = Math.max(0, list.size() * step - CGAP - h);
		scroll = Math.max(0, Math.min(limit, scroll));
		float off = anim.to("scroll", scroll, 18), in = anim.from("list", 0, 1, 9), base = d.fade();
		boolean inside = over(x, top, w, h);
		if (list.isEmpty()) d.textCenter(Type.BODY, "Nothing matches \"" + query + "\"", x + w / 2, top + 40, Palette.SOFT);
		d.clip(ox + SIDE + 1, top - 1, LIST, h + 2);
		for (int i = 0; i < list.size(); i++) {
			float cy = top + i * step - off;
			if (cy > top + h || cy + CARD < top) continue;
			float k = Math.max(0, Math.min(1, in * 1.7F - i * 0.06F));
			d.fade(base * k);
			card(d, list.get(i), x - (1 - k) * 10, cy, w, inside);
		}
		d.fade(base);
		d.unclip();
		if (limit > 0) d.rect(ox + SIDE + LIST - 5, top + (h - h * h / (h + limit)) * off / limit, 2, h * h / (h + limit), 1, 0x38FFFFFF);
	}

	private void card(Draw d, Module m, float x, float y, float w, boolean inside) {
		boolean hot = inside && hover(m.name, x, y, w, CARD), off = Legit.on() && !m.calm();
		float base = d.fade(), on = anim.to("on" + m.name, m.enabled() ? 1 : 0, 14), h = anim.to("hot" + m.name, hot ? 1 : 0, 16), sel = anim.to("sel" + m.name, m == selected ? 1 : 0, 16);
		if (off) d.fade(base * 0.4F);
		float light = Math.max(sel, h * 0.45F);
		if (light > 0.01F) d.rect(x, y, w, CARD, 10, Theme.alpha(0x20FFFFFF, light));
		if (sel > 0.02F) d.vapor(x, y, w, CARD, 10, (u, v) -> Theme.alpha(Theme.at(u), 0.22F * sel));
		float move = sel * 3;
		d.text(sel > 0.5F || on > 0.5F ? Type.STRONG : Type.BODY, Type.STRONG.fit(m.name, w - 84), x + 11 + move, mid(y + CARD / 2, Type.BODY), Theme.mix(0xFF8E8E97, 0xFFFFFFFF, Math.max(on, Math.max(sel, h * 0.7F))));
		pill(d, x + w - 28, y + CARD / 2 - 4.5F, on);
		if (m.key >= 0) {
			String key = Type.TINY.fit(Modules.keyName(m.key), 34);
			float kw = Type.TINY.width(key) + 8;
			d.rect(x + w - 34 - kw, y + CARD / 2 - 5.5F, kw, 11, 5.5F, 0x22FFFFFF);
			d.text(Type.TINY, key, x + w - 30 - kw, mid(y + CARD / 2, Type.TINY), 0xFFE0E0EA);
		}
		d.fade(base);
		if (!inside) return;
		// The switch switches, the rest of the row opens the settings; right click switches from anywhere.
		if (pressed(x + w - 36, y, 36, CARD) || pressed(x, y, w, CARD, 1)) {
			m.toggle();
			if (off) Sounds.play("fail");
		} else if (pressed(x, y, w, CARD)) select(m);
	}

	private void show(Module m) {
		if (m != selected) anim.forget("sheet");
		selected = m;
		picker = null;
		binding = false;
		popScroll = 0;
	}

	private void select(Module m) {
		Sounds.play("click");
		show(m);
	}

	// ---- settings ----

	private void details(Draw d) {
		if (selected == null) show(Modules.in(CATS[Math.min(page, THEMES - 1)]).stream().findFirst().orElse(null));
		if (selected == null) return;
		Module m = selected;
		float base = d.fade(), x = popX + 4, y = oy + 10, w = W - SIDE - LIST - 14, h = H - 20, ix = x + 18, iw = w - 36, in = anim.from("sheet", 0, 1, 13);
		d.rect(x, y, w, h, 13, 0xFF111113);
		d.vapor(x, y, w, 62, 13, (u, v) -> Theme.alpha(Theme.at(u), 0.26F * (1 - v)));
		d.fade(base * in);
		float rise = (1 - in) * 8;
		d.text(Type.DISPLAY, Type.DISPLAY.fit(m.name, iw - 40), ix, y + 16 + rise, 0xFFFFFFFF);
		d.text(Type.SMALL, Type.SMALL.fit(Legit.on() && !m.calm() ? "Not available in Legit mode" : m.description, iw), ix, y + 40 + rise, Palette.SOFT);
		pill(d, ix + iw - 17, y + 20, anim.to("son" + m.name, m.enabled() ? 1 : 0, 14));
		if (pressed(ix + iw - 30, y + 10, 34, 28)) m.toggle();

		float top = y + 62, tall = h - 72, off = anim.to("popS", popScroll, 18), cy = top - off + rise, start = cy;
		d.clip(x, top, w, tall);
		int wait = click;
		if (!over(x, top, w, tall)) click = -1;
		String key = binding ? "Press a key or button" : Modules.keyName(m.key);
		float kw = Type.SMALL.width(key) + 14;
		d.text(Type.BODY, "Switch with", ix, mid(cy + 8.5F, Type.BODY), Palette.TEXT);
		d.rect(ix + iw - kw, cy + 1.5F, kw, 14, 7, binding ? Theme.primary() : hover("bind", ix, cy, iw, 17) ? 0x34FFFFFF : 0x1AFFFFFF);
		d.text(Type.SMALL, key, ix + iw - kw + 7, mid(cy + 8.5F, Type.SMALL), binding && light(Theme.primary()) ? 0xFF111114 : 0xFFFFFFFF);
		if (!binding && pressed(ix, cy, iw, 17)) {
			binding = true;
			Sounds.play("click");
			wait = -1;
		}
		cy += 23;
		for (Setting s : m.settings) if (s.visible()) cy += setting(d, m.name, s, ix, cy, iw, () -> m.changed(s)) + 4;
		if (m.settings.stream().noneMatch(Setting::visible)) d.text(Type.SMALL, "Nothing else to set here.", ix, cy + 4, Palette.FAINT);
		if (!over(x, top, w, tall)) click = wait;
		d.unclip();
		popMax = Math.max(0, cy - start - tall + 6);
		popScroll = Math.max(0, Math.min(popMax, popScroll));
		if (popMax > 0) d.rect(x + w - 6, top + (tall - tall * tall / (tall + popMax)) * off / popMax, 2, tall * tall / (tall + popMax), 1, 0x38FFFFFF);
		d.fade(base);
	}

	@Override
	protected void pick(Setting.Tint tint) {
		if (picker != null && picker.of(tint)) {
			picker = null;
			return;
		}
		picker = new Picker(this, tint);
		picker.x = ox + W + 8 + Picker.W > Draw.size().w() ? popX - Picker.W - 8 : ox + W + 8;
		picker.y = my - 40;
	}

	// ---- themes and profiles ----

	private void themes(Draw d) {
		float x = ox + SIDE + 12, top = oy + 42, w = W - SIDE - 24, cw = (w - 14) / 3, ch = 55;
		for (int i = 0; i < Theme.ALL.size(); i++) {
			Theme t = Theme.ALL.get(i);
			float cx = x + i % 3 * (cw + 7), cy = top + i / 3 * (ch + 7);
			float on = anim.to("theme" + i, t == Theme.current() ? 1 : 0, 14), hot = anim.to("themeh" + i, hover("theme" + i, cx, cy, cw, ch) ? 1 : 0, 16);
			d.rect(cx, cy, cw, ch, 12, Theme.mix(0x10FFFFFF, 0x20FFFFFF, hot));
			d.rect(cx + 7, cy + 7, cw - 14, 24, 8, (u, v) -> Theme.mix(t.first, t.second, u));
			d.border(cx, cy, cw, ch, 12, 1, Theme.mix(0x10FFFFFF, t.first, on));
			d.text(on > 0.5F ? Type.STRONG : Type.BODY, t.name, cx + 11, mid(cy + 43, Type.BODY), 0xFFFFFFFF);
			if (on > 0.02F) Svg.draw(d, "tick", cx + cw - 20, cy + 38, 10, Theme.alpha(0xFFFFFFFF, on));
			if (pressed(cx, cy, cw, ch)) {
				Theme.select(t.name);
				Sounds.play("click");
			}
		}
		float y = top + 4 * (ch + 7) + 2, half = (w - 7) / 2;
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
		float x = ox + SIDE + 12, top = oy + 42, w = W - SIDE - 24;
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
		selected.key = key;
		binding = false;
		Sounds.play(key < 0 ? "off" : "on");
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
		if (binding && selected != null) {
			bind(Modules.MOUSE + GLFW.button(event.button()));
			return true;
		}
		return super.mouseClicked(event, doubled);
	}

	@Override
	public boolean mouseScrolled(double sx, double sy, double horizontal, double amount) {
		if (selected != null && mx >= popX) popScroll = Math.max(0, Math.min(popMax, popScroll - (float) amount * 30));
		else scroll = Math.max(0, Math.min(limit, scroll - (float) amount * 40));
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		int key = GLFW.fromGame(event.key());
		if (binding && selected != null) {
			if (key == GLFW.GLFW_KEY_ESCAPE || key == GLFW.GLFW_KEY_DELETE || key == GLFW.GLFW_KEY_BACKSPACE) bind(-1);
			else if (key != GLFW.GLFW_KEY_RIGHT_SHIFT) bind(key);
			return true;
		}
		return super.keyPressed(event);
	}
}
