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
 * The click GUI, one window: where to look on the left, the modules in the middle, everything about the chosen one on
 * the right. Search looks through all of them at once. Arrow keys walk through it, Enter switches, Tab searches.
 */
public final class HalcyonScreen extends UiScreen {
	private static final float W = 612, H = 384, RAIL = 118, LIST = 216, ROW = 31, TOP = 44, INNER = W - RAIL;
	private static final Category[] CATS = Category.filled();
	private static final int NOW = -2, STARS = -1, THEMES = CATS.length, CONFIGS = THEMES + 1;

	// Reopening the menu brings you back to where you were.
	private static Module selected;
	private static int page;
	private static final java.util.Set<String> STARRED = new java.util.LinkedHashSet<>();
	private static final java.util.Map<String, float[]> PLACES = new java.util.HashMap<>();

	private Picker picker;
	private boolean binding, dragged, reveal = true;
	private Module binds;
	private String asked = "";
	private float wx, wy, ox, oy, grabX, grabY, listOff, listTall, setOff, setTall;

	public HalcyonScreen() {
		super("Modules", 0);
	}

	public static void open(Category to, Module module) {
		page = Math.max(0, Math.min(THEMES - 1, List.of(CATS).indexOf(to)));
		selected = module;
	}

	/** Names of your favourites. */
	public static java.util.Set<String> starred() {
		return STARRED;
	}

	/** Where the window sits, for the config file. */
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

	private static String icon(int page) {
		return page == NOW ? "speed" : page == STARS ? "star" : page == THEMES ? "themes" : page == CONFIGS ? "configs" : icon(CATS[page]);
	}

	private static String title(int page) {
		return page == NOW ? "On now" : page == STARS ? "Favourites" : page == THEMES ? "Themes" : page == CONFIGS ? "Configs" : CATS[page].title;
	}

	/** What the middle column shows. */
	private List<Module> list() {
		if (!query.isEmpty()) {
			// Names first, then whatever only mentions it.
			List<Module> found = new java.util.ArrayList<>(Modules.all().stream().filter(m -> matches(m.name)).toList());
			for (Module m : Modules.all()) if (!found.contains(m) && (matches(m.description) || m.settings.stream().anyMatch(s -> s.visible() && matches(s.name)))) found.add(m);
			return found;
		}
		if (page == NOW) return Modules.all().stream().filter(Module::enabled).toList();
		if (page == STARS) return Modules.all().stream().filter(m -> STARRED.contains(m.name)).toList();
		return page < THEMES ? Modules.in(CATS[page]) : List.of();
	}

	private void go(int to) {
		if (to == page && query.isEmpty()) return;
		page = to;
		query = "";
		typing = binding = false;
		picker = null;
		listOff = setOff = 0;
		anim.set("list", 0);
		anim.set("turn", 0);
		List<Module> all = list();
		selected = all.isEmpty() ? null : all.getFirst();
		Sounds.play("click");
	}

	private void choose(Module m) {
		if (m == selected) return;
		selected = m;
		binding = false;
		setOff = 0;
		anim.set("sets", 0);
		anim.set("swap", 0);
	}

	@Override
	void draw(Draw d) {
		boolean front = picker != null && over(picker.x, picker.y, Picker.W, 250);
		int press = click;
		if (front) click = -1;
		float[] at = PLACES.computeIfAbsent("WINDOW", k -> new float[] {(d.width() - W) / 2, 40 + Math.max(0, (d.height() - 40 - H) / 2 - 6), 0});
		if (dragged && !down) dragged = false;
		if (dragged) {
			at[0] = mx - grabX;
			at[1] = my - grabY;
		}
		// A smaller game window never leaves it out of reach.
		at[0] = Math.max(80 - W, Math.min(d.width() - 80, at[0]));
		at[1] = Math.max(2, Math.min(d.height() - 40, at[1]));
		wx = at[0];
		wy = at[1] + (1 - shown) * 12;
		ox = wx + RAIL;
		oy = wy;
		HudElement.card(d, wx, wy, W, H, 11);
		rail(d);
		float before = d.fade(), turn = anim.to("turn", 1, 15);
		d.fade(before * turn);
		if (page >= THEMES && query.isEmpty()) {
			d.text(Type.DISPLAY, title(page), ox + 16, wy + 15, 0xFFFFFFFF);
			if (page == CONFIGS) configs(d);
			else themes(d);
		} else {
			List<Module> all = list();
			if (selected == null && !all.isEmpty()) selected = all.getFirst();
			// What is on the right always belongs to what was searched for.
			if (!query.equals(asked)) {
				asked = query;
				listOff = 0;
				if (!query.isEmpty() && !all.isEmpty()) choose(all.getFirst());
			}
			modules(d, all, (1 - turn) * 8);
			details(d);
		}
		d.fade(before);
		// Whatever is left of the top edge moves the window.
		if (pressed(wx, wy, W, TOP)) {
			dragged = true;
			grabX = mx - at[0];
			grabY = my - at[1];
		}
		if (front) click = press;
		if (picker != null && !picker.draw(d)) {
			picker = null;
			Sounds.play("click");
		}
		if (click >= 0) binding = false;
	}

	// ---- left: where to look ----

	private void rail(Draw d) {
		float x = wx + 8, y = wy + 12, w = RAIL - 14;
		boolean searching = !query.isEmpty();
		// One light that glides to where you are.
		float to = 0, cy = y;
		for (int i = NOW; i <= CONFIGS; i++) {
			if (i == 0 || i == THEMES) cy += 9;
			if (i == page) to = cy;
			cy += 26;
		}
		float spot = anim.to("spot", to - wy, 20) + wy, lit = anim.to("spotted", searching ? 0 : 1, 16);
		d.flow(x, spot, w, 24, 7, (u, v) -> Theme.alpha(Theme.at(u), lit * (0.20F - 0.15F * u)));
		d.rect(x, spot + 6, 2, 12, 1, (u, v) -> Theme.alpha(Theme.at(v), lit));
		cy = y;
		for (int i = NOW; i <= CONFIGS; i++) {
			if (i == 0 || i == THEMES) {
				d.rect(x + 6, cy + 3.5F, w - 12, 0.75F, 0, 0x16FFFFFF);
				cy += 9;
			}
			int n = i;
			boolean on = i == page && !searching;
			float hot = anim.to("rail" + i, on ? 1 : hover("rail" + i, x, cy, w, 24) ? 0.6F : 0, 18);
			int ink = Theme.mix(0xFF8C8C96, 0xFFFFFFFF, hot);
			if (!on && hot > 0.02F) d.rect(x, cy, w, 24, 7, Theme.alpha(0x10FFFFFF, hot));
			Svg.draw(d, icon(i), x + 9, cy + 6.5F, 11, Theme.mix(ink, Theme.primary(), on ? 0.6F : 0));
			d.text(on ? Type.STRONG : Type.BODY, title(i), x + 27, mid(cy + 12, Type.BODY), ink);
			long count = i == NOW ? Modules.all().stream().filter(Module::enabled).count() : i == STARS ? STARRED.size() : i < THEMES ? Modules.in(CATS[i]).stream().filter(Module::enabled).count() : 0;
			if (count > 0) d.textRight(Type.TINY, Long.toString(count), x + w - 8, mid(cy + 12, Type.TINY), Palette.FAINT);
			if (pressed(x, cy, w, 24)) go(n);
			cy += 26;
		}
		d.rect(wx + RAIL - 0.5F, wy + 10, 0.75F, H - 20, 0, 0x14FFFFFF);
	}

	// ---- middle: the modules ----

	private void modules(Draw d, List<Module> all, float down_) {
		float x = ox + 8, w = LIST - 8, top = wy + TOP + 24, room = H - TOP - 32;
		search(d, x + 2, wy + 12, w - 4, "Search everything (Tab)");
		d.text(Type.SMALL_STRONG, query.isEmpty() ? title(page) : all.size() + (all.size() == 1 ? " result" : " results"), x + 6, mid(wy + TOP + 9, Type.SMALL_STRONG), 0xFFFFFFFF);
		if (query.isEmpty() && page >= 0) d.textRight(Type.TINY, CATS[page].blurb, x + w - 6, mid(wy + TOP + 9, Type.TINY), Palette.FAINT);
		if (all.isEmpty()) {
			String say = !query.isEmpty() ? "Nothing matches" : page == STARS ? "Click the star on a module" : "Nothing is on";
			d.textCenter(Type.BODY, say, x + w / 2, top + 40, Palette.SOFT);
		}
		listTall = all.size() * ROW;
		float most = Math.max(0, listTall - room);
		if (reveal) {
			// The chosen one is always on screen when you come back or walk with the keys.
			int i = all.indexOf(selected);
			if (i >= 0) listOff = Math.max(Math.min(listOff, i * ROW), (i + 1) * ROW - room);
			reveal = false;
		}
		listOff = Math.max(0, Math.min(most, listOff));
		float off = anim.to("list", listOff, 20), cy = top - off + down_;
		boolean inside = over(x, top, w, room);
		int wait = click;
		if (!inside) click = -1;
		d.clip(x, top, w, room);
		for (Module m : all) {
			if (cy + ROW > top && cy < top + room) row(d, m, x, cy, w, inside);
			cy += ROW;
		}
		d.unclip();
		if (!inside) click = wait;
		if (most > 0) d.rect(x + w + 0.5F, top + (room - 4) * off / listTall, 1.5F, (room - 4) * room / listTall, 0.75F, 0x38FFFFFF);
	}

	private void row(Draw d, Module m, float x, float y, float w, boolean inside) {
		boolean shut = Legit.on() && !m.calm(), hot = inside && hover(m.name, x, y, w, ROW - 2), mine = m == selected, star = STARRED.contains(m.name);
		float base = d.fade(), on = anim.to("on" + m.name, m.enabled() ? 1 : 0, 16), h = anim.to("hot" + m.name, mine ? 1 : hot ? 0.5F : 0, 20);
		if (shut) d.fade(base * 0.4F);
		if (h > 0.02F) d.rect(x, y, w, ROW - 2, 7, Theme.alpha(0x17FFFFFF, h));
		if (mine) d.border(x, y, w, ROW - 2, 7, 0.75F, 0x2CFFFFFF);
		int ink = Theme.mix(0xFFA6A6B0, 0xFFFFFFFF, Math.max(on, h));
		Svg.draw(d, Svg.of(m.name, icon(m.category)), x + 9, y + 8.5F, 12, Theme.mix(ink, Theme.primary(), on * 0.7F));
		String key = m.key >= 0 ? Type.TINY.fit(Modules.keyName(m.key), 34) : "";
		float kw = key.isEmpty() ? 0 : Type.TINY.width(key) + 8, room = w - 62 - kw - 12;
		d.text(Type.STRONG, Type.STRONG.fit(m.name, room), x + 29, y + 6.5F, ink);
		d.text(Type.TINY, Type.TINY.fit(m.description, w - 62 - kw), x + 29, y + 18, 0xFF7E7E88);
		if (kw > 0) {
			d.rect(x + w - 30 - kw, y + 9, kw, 11, 3.5F, 0x1AFFFFFF);
			d.text(Type.TINY, key, x + w - 26 - kw, mid(y + 14.5F, Type.TINY), 0xFFB4B4BE);
		}
		if (star) Svg.draw(d, "star", x + 32 + Math.min(room, Type.STRONG.width(m.name)), y + 6, 7, Theme.primary());
		pill(d, x + w - 25, y + 10, on);
		if (pressed(x + w - 31, y, 31, ROW - 2) || pressed(x, y, w, ROW - 2, 1)) {
			m.toggle();
			if (shut) Sounds.play("fail");
		} else if (pressed(x, y, w, ROW - 2)) {
			choose(m);
			Sounds.play("click");
		}
		d.fade(base);
	}

	// ---- right: everything about one ----

	private void details(Draw d) {
		float x = ox + LIST + 6, y = wy + 8, w = W - RAIL - LIST - 14, h = H - 16;
		boolean glass = dev.halcyon.hud.Frost.wanted();
		d.rect(x, y, w, h, 9, glass ? 0x38000000 : 0xFF131315);
		Module m = selected;
		if (m == null) return;
		float base = d.fade(), swap = anim.to("swap", 1, 18);
		boolean shut = Legit.on() && !m.calm(), star = STARRED.contains(m.name);
		String pic = Svg.of(m.name, icon(m.category));
		// Its icon, huge and faint, running off the corner.
		d.clip(x, y, w, 62);
		Svg.draw(d, pic, x + w - 150 + (1 - swap) * 10, y - 16, 92, (u, v) -> Theme.alpha(Theme.at(u), 0.085F * swap));
		d.unclip();
		d.fade(base * swap);
		float in = anim.to("on" + m.name, m.enabled() ? 1 : 0, 16);
		d.text(Type.TITLE, Type.TITLE.fit(m.name, w - 78), x + 13, y + 13, 0xFFFFFFFF);
		List<String> lines = wrap(m.description, w - 26);
		for (int i = 0; i < Math.min(2, lines.size()); i++) d.text(Type.SMALL, lines.get(i), x + 13, y + 30 + i * 10, Palette.SOFT);
		float sx = x + w - 58;
		float glow = anim.to("star", star ? 1 : hover("star", sx - 4, y + 6, 20, 20) ? 0.5F : 0, 18);
		Svg.draw(d, "star", sx, y + 10.5F, 11, Theme.mix(0xFF55555E, Theme.primary(), glow));
		explain("star", star ? "Remove from favourites" : "Add to favourites", sx - 4, y + 6, 20, 20);
		if (pressed(sx - 4, y + 6, 20, 20)) star(m);
		d.flow(x + w - 38, y + 9, 26, 14, 7, (u, v) -> Theme.mix(0xFF34343A, Theme.at(u * 0.5F), in));
		d.circle(x + w - 31 + 12 * in, y + 16, 5, Theme.mix(0xFF8A8A94, light(Theme.primary()) ? 0xFF0C0C0D : 0xFFFFFFFF, in));
		if (pressed(x + w - 42, y + 5, 34, 22)) {
			m.toggle();
			if (shut) Sounds.play("fail");
		}

		float top = y + 56, room = h - 60, ix = x + 13, iw = w - 26;
		float most = Math.max(0, setTall - room);
		setOff = Math.max(0, Math.min(most, setOff));
		float off = anim.to("sets", setOff, 20), cy = top + 4 - off, start = cy;
		d.rect(ix, top - 1, iw, 0.75F, 0, 0x16FFFFFF);
		boolean inside = over(x, top, w, room) || dragging();
		int wait = click;
		if (!inside) click = -1;
		d.clip(x, top, w, room);
		if (shut) d.fade(d.fade() * 0.4F);
		boolean mine = binding && binds == m;
		String bound = mine ? "Press a key" : Modules.keyName(m.key);
		float bw = Type.SMALL.width(bound) + 14;
		d.text(Type.BODY, "Key", ix, mid(cy + 8.5F, Type.BODY), Palette.TEXT);
		d.rect(ix + iw - bw, cy + 1.5F, bw, 14, 5, mine ? Theme.primary() : hover("bind" + m.name, ix, cy, iw, 17) ? 0x34FFFFFF : 0x1AFFFFFF);
		d.text(Type.SMALL, bound, ix + iw - bw + 7, mid(cy + 8.5F, Type.SMALL), mine && light(Theme.primary()) ? 0xFF111114 : 0xFFFFFFFF);
		if (!mine && pressed(ix, cy, iw, 17)) {
			binding = true;
			binds = m;
			Sounds.play("click");
			wait = -1;
		}
		cy += 22;
		for (Setting s : m.settings) if (s.visible()) cy += setting(d, m.name, s, ix, cy, iw, () -> m.changed(s)) + 5;
		d.unclip();
		if (!inside) click = wait;
		setTall = cy - start + 8;
		d.fade(base);
		if (most > 0) d.rect(x + w - 4, top + 2 + (room - 6) * off / setTall, 1.5F, (room - 6) * room / setTall, 0.75F, 0x40FFFFFF);
	}

	private static void star(Module m) {
		boolean on = !STARRED.remove(m.name);
		if (on) STARRED.add(m.name);
		Sounds.play("click", on ? 1.1F : 0.92F);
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
		float x = ox + 14, top = oy + 42, w = INNER - 28, cw = (w - 21) / 4, ch = 41;
		for (int i = 0; i < Theme.ALL.size(); i++) {
			Theme t = Theme.ALL.get(i);
			float cx = x + i % 4 * (cw + 7), cy = top + i / 4 * (ch + 5);
			float on = anim.to("theme" + i, t == Theme.current() ? 1 : 0, 14), hot = anim.to("themeh" + i, hover("theme" + i, cx, cy, cw, ch) ? 1 : 0, 16);
			d.rect(cx, cy, cw, ch, 12, Theme.mix(0x10FFFFFF, 0x20FFFFFF, hot));
			d.flow(cx + 6, cy + 6, cw - 12, 18, 6, (u, v) -> Theme.mix(t.first, t.second, u));
			d.border(cx, cy, cw, ch, 12, 1, Theme.mix(0x10FFFFFF, t.first, on));
			d.text(on > 0.5F ? Type.STRONG : Type.BODY, t.name, cx + 11, mid(cy + 33.5F, Type.BODY), 0xFFFFFFFF);
			if (on > 0.02F) Svg.draw(d, "tick", cx + cw - 18, cy + 28.5F, 9, Theme.alpha(0xFFFFFFFF, on));
			if (pressed(cx, cy, cw, ch)) {
				Theme.select(t.name);
				Sounds.play("click");
			}
		}
		float y = top + (Theme.ALL.size() + 3) / 4 * (ch + 5) + 2, half = (w - 7) / 2;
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
			picker.x = Math.min(d.width() - Picker.W - 8, ox + INNER + 8);
			picker.y = y - 120;
		}
	}

	private void configs(Draw d) {
		float x = ox + 14, top = oy + 42, w = INNER - 28;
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
		if (mx > ox + LIST) setOff -= (float) amount * 38;
		else if (mx > ox) listOff -= (float) amount * ROW * 1.5F;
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
		if (awaiting()) return super.keyPressed(event);
		if (key == GLFW.GLFW_KEY_TAB) {
			typing = !typing;
			return true;
		}
		if (key == GLFW.GLFW_KEY_UP || key == GLFW.GLFW_KEY_DOWN) {
			List<Module> all = list();
			if (all.isEmpty()) return true;
			int now = all.indexOf(selected);
			choose(all.get(Math.floorMod(now + (key == GLFW.GLFW_KEY_DOWN ? 1 : now < 0 ? 0 : -1), all.size())));
			reveal = true;
			Sounds.play("hover");
			return true;
		}
		if ((key == GLFW.GLFW_KEY_LEFT || key == GLFW.GLFW_KEY_RIGHT) && !typing) {
			go(Math.floorMod(page - NOW + (key == GLFW.GLFW_KEY_RIGHT ? 1 : -1), CONFIGS - NOW + 1) + NOW);
			return true;
		}
		if (key == GLFW.GLFW_KEY_ENTER && selected != null && list().contains(selected)) {
			selected.toggle();
			return true;
		}
		return super.keyPressed(event);
	}
}
