package dev.halcyon.gui;

import dev.halcyon.core.Category;
import dev.halcyon.core.Config;
import dev.halcyon.core.Gamemode;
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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import dev.halcyon.core.GLFW;

/**
 * The menu: one panel that drops open. A row per gamemode, its modules under it, and the settings of a module right
 * under that one. Below the gamemodes come everything you only look at, and themes, configs and the other screens.
 */
public final class HalcyonScreen extends UiScreen {
	private static final float INNER = 270, TOP = 42, ROW = 24, TALL = 460;
	private static final Gamemode[] MODES = Gamemode.filled();
	private static final Category[] KINDS = java.util.Arrays.stream(Category.filled()).filter(c -> c != Category.COMBAT && c != Category.SPAR).toArray(Category[]::new);
	/** Rows of the panel: the gamemodes, then the kinds of visuals, then the rest. */
	private static final int LOOKS = MODES.length, MORE = LOOKS + KINDS.length;
	private static final String[] LINKS = {"Themes", "Configs", "Keybinds", "ESP Preview", "HUD Editor"}, LINK_ICONS = {"themes", "configs", "keys", "visuals", "hud"};

	// Reopening the menu brings you back to where you were.
	private static int page = -1, more = -1;
	private static Module open;
	private static final Set<String> STARRED = new LinkedHashSet<>();
	private static final Map<String, float[]> PLACES = new HashMap<>();

	private Picker picker;
	private boolean binding, dragged, reveal = true;
	private Module binds;
	private int focused = -1;
	private float ox, oy, tall, grabX, grabY, scroll, whole = 200, unfolded = 90;

	public HalcyonScreen() {
		super("Modules", 0);
	}

	public static void open(Category to, Module module) {
		more = -1;
		open = module;
		int k = List.of(KINDS).indexOf(to);
		if (k >= 0) {
			page = LOOKS + k;
			return;
		}
		page = module == null ? -1 : 0;
		for (int i = MODES.length - 1; i >= 0; i--) if (module != null && MODES[i].modules().contains(module)) page = i;
	}

	/** Names of your favourites: they come first in every list. */
	public static Set<String> starred() {
		return STARRED;
	}

	/** Where the panel sits, for the config file. */
	public static Map<String, float[]> places() {
		return PLACES;
	}

	/** Left, top, width and height of the panel. */
	public float[] box() {
		return new float[] {ox, oy, INNER, tall};
	}

	public static void openThemes() {
		page = MORE;
		more = 0;
	}

	/** The keybind manager. */
	public static net.minecraft.client.gui.screens.Screen keys() {
		return new KeysScreen();
	}

	private List<Module> list() {
		List<Module> found = new ArrayList<>();
		if (!query.isEmpty()) {
			// Names first, then whatever only mentions it.
			for (Module m : Modules.all()) if (matches(m.name)) found.add(m);
			for (Module m : Modules.all()) if (!found.contains(m) && (matches(m.description) || m.settings.stream().anyMatch(s -> s.visible() && matches(s.name)))) found.add(m);
			return found;
		}
		if (page >= 0) found.addAll(of(page));
		return found;
	}

	private static final Map<Integer, List<Module>> KEPT = new HashMap<>();

	/** The modules of a row, favourites first. */
	private static List<Module> of(int section) {
		if (section >= MORE) return List.of();
		List<Module> found = new ArrayList<>(KEPT.computeIfAbsent(section, i -> i < LOOKS ? MODES[i].modules() : Modules.in(KINDS[i - LOOKS])));
		if (!STARRED.isEmpty()) found.sort(java.util.Comparator.comparingInt(m -> STARRED.contains(m.name) ? 0 : 1));
		return found;
	}

	/** Drops a row open, or closes it again. */
	private void go(int to) {
		page = to == page ? -1 : to;
		more = -1;
		query = "";
		typing = binding = false;
		picker = null;
		focused = -1;
		reveal = page >= 0;
		Sounds.play("click", page < 0 ? 0.92F : 1.1F);
	}

	private void sheet(int which) {
		more = which;
		picker = null;
		anim.set("turn", 0);
		Sounds.play("click");
	}

	@Override
	void draw(Draw d) {
		boolean picking = picker != null && over(picker.x, picker.y, Picker.W, 250);
		int press = click;
		if (picking) click = -1;
		float limit = Math.min(TALL, d.height() - 24);
		float[] at = PLACES.computeIfAbsent("panel", k -> new float[] {(d.width() - INNER) / 2, (d.height() - limit) / 2, 0});
		if (!down) dragged = false;
		if (dragged) {
			at[0] = mx - grabX;
			at[1] = my - grabY;
		}
		// A smaller game window never leaves it out of reach.
		at[0] = Math.max(60 - INNER, Math.min(d.width() - 60, at[0]));
		at[1] = Math.max(2, Math.min(d.height() - 60, at[1]));
		ox = at[0];
		oy = at[1] + (1 - shown) * 10;
		boolean sheet = more >= 0 && query.isEmpty();
		float want = sheet ? more == 0 ? TOP + (Theme.ALL.size() + 2) / 3 * 46 + 46 : 400 : TOP + whole + 6;
		tall = anim.to("tall", Math.min(Math.min(limit, d.height() - 6 - at[1]), want), 20);
		HudElement.card(d, ox, oy, INNER, tall, 13);
		float before = d.fade(), turn = anim.to("turn", 1, 16);
		d.clip(ox, oy, INNER, tall);
		if (sheet) {
			d.fade(before * turn);
			back(d);
			if (more == 0) themes(d);
			else configs(d);
		} else {
			Svg.draw(d, "logo", ox + 13, oy + 14, 14, (u, v) -> Theme.at(u));
			d.text(Type.LOGO, dev.halcyon.Halcyon.NAME, ox + 32, mid(oy + 21, Type.LOGO), 0xFFFFFFFF);
			search(d, ox + INNER - 122, oy + 11, 110, "Search");
			d.fade(before * turn);
			modules(d);
		}
		d.unclip();
		d.fade(before);
		// Whatever is left of the top moves the panel.
		if (pressed(ox, oy, INNER, TOP)) {
			dragged = true;
			grabX = mx - at[0];
			grabY = my - at[1];
		}
		if (picking) click = press;
		if (picker != null && !picker.draw(d)) {
			picker = null;
			Sounds.play("click");
		}
		if (click >= 0) binding = false;
	}

	private void back(Draw d) {
		float hot = anim.to("back", hover("back", ox + 6, oy + 9, 100, 24) ? 1 : 0, 18);
		d.path(1.5F, Theme.mix(0xFF9C9CA6, 0xFFFFFFFF, hot), ox + 19, oy + 17, ox + 15, oy + 21, ox + 19, oy + 25);
		d.text(Type.TITLE, LINKS[more], ox + 29, mid(oy + 21, Type.TITLE), 0xFFFFFFFF);
		if (pressed(ox + 6, oy + 9, 100, 24)) sheet(-1);
	}

	private static String title(int section) {
		return section < LOOKS ? MODES[section].title : section < MORE ? KINDS[section - LOOKS].title : "More";
	}

	private static String icon(int section) {
		return section < LOOKS ? MODES[section].icon : section == MORE ? "gear" : switch (KINDS[section - LOOKS]) {
			case VISUALS -> "mode/look";
			default -> KINDS[section - LOOKS].name().toLowerCase(Locale.ROOT);
		};
	}

	/** One row of the panel: click it and what belongs to it drops open. */
	private void head(Draw d, int section, float x, float y, float w, float part) {
		float hot = anim.to("head" + section, hover("head" + section, x, y, w, ROW - 1) ? 1 : 0, 20), cy = y + (ROW - 1) / 2;
		if (hot > 0.02F) d.rect(x, y, w, ROW - 1, 7, Theme.alpha(0x14FFFFFF, hot));
		int ink = Theme.mix(0xFFB4B4BE, 0xFFFFFFFF, Math.max(hot, part));
		Svg.draw(d, icon(section), x + 8, cy - 6.5F, 13, ink);
		d.text(Type.STRONG, title(section), x + 29, mid(cy, Type.STRONG), ink);
		// The arrow turns down as the row opens.
		float mx = x + w - 13;
		double turn = part * Math.PI / 2;
		float sin = (float) Math.sin(turn), cos = (float) Math.cos(turn);
		float ax = -1.5F, ay = -3, bx = 1.5F, by = 0, ex = -1.5F, ey = 3;
		d.path(1.3F, Theme.mix(0xFF5C5C66, 0xFFFFFFFF, Math.max(hot, part)), mx + ax * cos - ay * sin, cy + ax * sin + ay * cos, mx + bx * cos - by * sin, cy + bx * sin + by * cos, mx + ex * cos - ey * sin, cy + ex * sin + ey * cos);
		if (pressed(x, y, w, ROW - 1)) go(section);
	}

	private void links(Draw d, float x, float cy, float w, boolean inside) {
		for (int i = 0; i < LINKS.length; i++) {
			if (i == 3 && dev.halcyon.core.Edition.LEGIT) continue;
			float hot = anim.to("link" + i, inside && hover("link" + i, x, cy, w, ROW - 1) ? 1 : 0, 20);
			d.rect(x, cy, w, ROW - 1, 7, Theme.alpha(0x14FFFFFF, hot));
			int ink = Theme.mix(0xFF9C9CA6, 0xFFFFFFFF, hot);
			Svg.draw(d, LINK_ICONS[i], x + 9, cy + 6, 11, ink);
			d.text(Type.BODY, LINKS[i], x + 29, mid(cy + 11.5F, Type.BODY), ink);
			if (inside && pressed(x, cy, w, ROW - 1)) {
				if (i < 2) sheet(i);
				else {
					Sounds.play("click");
					leave(i == 2 ? new KeysScreen() : i == 3 ? new PreviewScreen() : new LayoutScreen());
				}
			}
			cy += ROW;
		}
		float hot = anim.to("simple", inside && hover("simple", x, cy, w, ROW - 1) ? 1 : 0, 20), on = anim.to("simpleon", dev.halcyon.hud.Simple.on() ? 1 : 0, 18);
		d.rect(x, cy, w, ROW - 1, 7, Theme.alpha(0x14FFFFFF, hot));
		int ink = Theme.mix(0xFF9C9CA6, 0xFFFFFFFF, Math.max(hot, on));
		Svg.draw(d, "m/simplemode", x + 9, cy + 6, 11, ink);
		d.text(Type.BODY, "Simple Mode", x + 29, mid(cy + 11.5F, Type.BODY), ink);
		pill(d, x + w - 26, cy + 7, on);
		if (!inside) return;
		explain("simple", "Sharp black boxes, one bold font, no animation", x, cy, w - 34, ROW - 1);
		if (pressed(x, cy, w, ROW - 1)) dev.halcyon.hud.Simple.flip();
	}

	private void modules(Draw d) {
		float x = ox + 8, w = INNER - 16, top = oy + TOP, room = oy + tall - top - 6;
		boolean found = !query.isEmpty();
		List<Module> all = list();
		float most = Math.max(0, whole - room);
		if (reveal && page >= 0 && !found) scroll = Math.max(0, (all.contains(open) ? page + all.indexOf(open) - 1 : page - 1) * ROW);
		reveal = reveal && anim.to("sec" + page, 1, 0) < 0.99F;
		if (!reveal) scroll = Math.max(0, Math.min(most, scroll));
		float off = anim.to("list", Math.max(0, Math.min(most, scroll)), 20), cy = top - off;
		boolean inside = over(x, top, w, room) || dragging();
		int wait = click;
		if (!inside) click = -1;
		d.clip(x, top, w, room);
		if (found) {
			if (all.isEmpty()) d.text(Type.BODY, "Nothing found", x + 10, mid(top + ROW / 2, Type.BODY), Palette.SOFT);
			cy += Math.max(ROW, rows(d, all, x, cy, w, top, room, inside));
		} else for (int i = 0; i <= MORE; i++) {
			float part = anim.to("sec" + i, i == page ? 1 : 0, 18);
			if (cy + ROW > top && cy < top + room) head(d, i, x, cy, w, part);
			cy += ROW;
			if (part < 0.01F) continue;
			List<Module> here = i == page ? all : of(i);
			float full = i == MORE ? (LINKS.length + (dev.halcyon.core.Edition.LEGIT ? 0 : 1)) * ROW : here.size() * ROW + (here.contains(open) ? unfolded : 0), high = full * part, base = d.fade();
			boolean steady = inside && i == page && part > 0.6F;
			d.clip(x, Math.max(top, cy), w, Math.max(0, Math.min(top + room, cy + high) - Math.max(top, cy)));
			d.fade(base * part);
			// It slides out from under its row.
			float from = cy + high - full;
			if (i == MORE) links(d, x, from, w, steady);
			else rows(d, here, x, from, w, top, room, steady);
			d.fade(base);
			d.unclip();
			cy += high;
		}
		d.unclip();
		if (!inside) click = wait;
		whole = cy + off - top;
		if (most > 0.5F) d.rect(ox + INNER - 4.5F, top + (room - 6) * off / whole, 1.5F, (room - 6) * room / whole, 0.75F, 0x38FFFFFF);
	}

	/** Modules under each other, the open one with its settings. Returns the height. */
	private float rows(Draw d, List<Module> all, float x, float y, float w, float top, float room, boolean inside) {
		float cy = y, base = d.fade();
		int wait = click;
		if (!inside) click = -1;
		for (int i = 0; i < all.size(); i++) {
			Module m = all.get(i);
			boolean mine = m == open;
			float part = anim.to("open" + m.name, mine ? 1 : 0, 20), extra = mine ? anim.to("room" + m.name, unfolded, 22) : 0;
			if (mine) d.rect(x, cy, w, ROW - 1 + extra, 8, 0x0DFFFFFF);
			if (cy + ROW > top && cy < top + room) row(d, m, i, x, cy, w, inside && !dragging(), part);
			cy += ROW;
			if (!mine) {
				anim.set("room" + m.name, 0);
				continue;
			}
			d.clip(x, Math.max(top, cy), w, Math.max(0, Math.min(top + room, cy + extra) - Math.max(top, cy)));
			d.fade(base * part);
			unfolded = settings(d, m, x + 12, cy, w - 24) + 2;
			d.fade(base);
			d.unclip();
			cy += extra;
		}
		if (!inside) click = wait;
		return cy - y;
	}

	private void row(Draw d, Module m, int index, float x, float y, float w, boolean inside, float part) {
		boolean shut = Legit.on() && !m.calm(), hot = inside && hover(m.name, x, y, w, ROW - 1);
		float base = d.fade(), on = anim.to("on" + m.name, m.enabled() ? 1 : 0, 18), h = anim.to("hot" + m.name, hot || index == focused ? 1 : 0, 20), cy = y + (ROW - 1) / 2;
		if (shut) d.fade(base * 0.4F);
		if (h > 0.02F) d.rect(x, y, w, ROW - 1, 7, Theme.alpha(0x12FFFFFF, h));
		if (index == focused) d.border(x, y, w, ROW - 1, 7, 0.75F, 0x50FFFFFF);
		int ink = Theme.mix(0xFF9C9CA6, 0xFFFFFFFF, Math.max(on, Math.max(h * 0.7F, part)));
		float tw = d.text(on > 0.5F ? Type.STRONG : Type.BODY, m.name, x + 10, mid(cy, Type.BODY), ink);
		if (STARRED.contains(m.name)) Svg.draw(d, "star", x + 15 + tw, cy - 3.5F, 7, Theme.primary());
		if (m.key >= 0) d.textRight(Type.SMALL, Modules.keyName(m.key), x + w - 36, mid(cy, Type.SMALL), 0xFF7C7C86);
		pill(d, x + w - 26, cy - 4.5F, on);
		if (m != open) explain(m.name, m.description, x, y, w - 34, ROW - 1);
		if (pressed(x + w - 34, y, 34, ROW - 1) || pressed(x, y, w, ROW - 1, 1)) {
			m.toggle();
			if (shut) Sounds.play("fail");
		} else if (pressed(x, y, w, ROW - 1)) unfold(m);
		d.fade(base);
	}

	private void unfold(Module m) {
		boolean was = open == m;
		open = was ? null : m;
		binding = false;
		Sounds.play("click", was ? 0.92F : 1.1F);
	}

	/** Everything about a module, under its row. Returns the height. */
	private float settings(Draw d, Module m, float x, float y, float w) {
		float cy = y + 3;
		boolean shut = Legit.on() && !m.calm(), mine = binding && binds == m, star = STARRED.contains(m.name);
		if (shut) d.fade(d.fade() * 0.4F);
		String bound = mine ? "Press a key" : Modules.keyName(m.key);
		float bw = Type.SMALL.width(bound) + 14;
		d.text(Type.BODY, "Key", x, mid(cy + 8.5F, Type.BODY), Palette.TEXT);
		float glow = anim.to("star", star ? 1 : hover("star", x + 22, cy, 16, 17) ? 0.5F : 0, 18);
		Svg.draw(d, "star", x + 25, cy + 3.5F, 10, Theme.mix(0xFF55555E, Theme.primary(), glow));
		explain("star", star ? "Remove from favourites" : "Add to favourites", x + 22, cy, 16, 17);
		if (pressed(x + 22, cy, 16, 17)) {
			if (!STARRED.remove(m.name)) STARRED.add(m.name);
			Sounds.play("click", star ? 0.92F : 1.1F);
		}
		d.rect(x + w - bw, cy + 1.5F, bw, 14, 5, mine ? Theme.primary() : hover("bind", x + 40, cy, w - 40, 17) ? 0x34FFFFFF : 0x1AFFFFFF);
		d.text(Type.SMALL, bound, x + w - bw + 7, mid(cy + 8.5F, Type.SMALL), mine && light(Theme.primary()) ? 0xFF111114 : 0xFFFFFFFF);
		if (!mine && pressed(x + 40, cy, w - 40, 17)) {
			binding = true;
			binds = m;
			Sounds.play("click");
		}
		cy += 21;
		for (Setting s : m.settings) if (s.visible()) cy += setting(d, m.name, s, x, cy, w, () -> m.changed(s)) + 4;
		return cy - y + 3;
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
		float x = ox + 14, top = oy + TOP + 2, w = INNER - 28, cw = (w - 14) / 3, ch = 41;
		for (int i = 0; i < Theme.ALL.size(); i++) {
			Theme t = Theme.ALL.get(i);
			float cx = x + i % 3 * (cw + 7), cy = top + i / 3 * (ch + 5);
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
		float y = top + (Theme.ALL.size() + 2) / 3 * (ch + 5) + 2, half = (w - 7) / 2;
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
		float x = ox + 14, top = oy + TOP + 2, w = INNER - 28;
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
		for (String n : names.subList(0, Math.min(6, names.size()))) {
			boolean on = n.equals(Config.profile), hot = hover("cfg" + n, x, cy, w, 28);
			d.rect(x, cy, w, 28, 11, on ? 0x2CFFFFFF : hot ? 0x20FFFFFF : 0x10FFFFFF);
			d.text(on ? Type.STRONG : Type.BODY, Type.BODY.fit(n, w - 175), x + 11, mid(cy + 14, Type.BODY), 0xFFFFFFFF);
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
		scroll -= (float) amount * ROW * 1.6F;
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
		if ((key == GLFW.GLFW_KEY_LEFT || key == GLFW.GLFW_KEY_RIGHT) && !typing) {
			go(Math.floorMod(page + (key == GLFW.GLFW_KEY_RIGHT ? 1 : -1), MORE + 1));
			return true;
		}
		List<Module> all = more >= 0 && query.isEmpty() ? List.of() : list();
		if (!all.isEmpty() && (key == GLFW.GLFW_KEY_UP || key == GLFW.GLFW_KEY_DOWN)) {
			focused = focused < 0 ? 0 : Math.floorMod(focused + (key == GLFW.GLFW_KEY_DOWN ? 1 : -1), all.size());
			float room = tall - TOP - 6, y = (focused + (query.isEmpty() ? page + 1 : 0)) * ROW;
			scroll = Math.max(Math.min(scroll, y), y + ROW - room);
			Sounds.play("hover");
			return true;
		}
		if (!all.isEmpty() && key == GLFW.GLFW_KEY_ENTER && (focused >= 0 || !query.isEmpty())) {
			Module m = all.get(Math.max(0, Math.min(focused, all.size() - 1)));
			if (event.hasShiftDown()) unfold(m);
			else m.toggle();
			return true;
		}
		return super.keyPressed(event);
	}
}
