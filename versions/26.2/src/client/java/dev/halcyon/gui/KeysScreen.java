package dev.halcyon.gui;

import dev.halcyon.core.Module;
import dev.halcyon.core.Modules;
import dev.halcyon.core.Theme;
import dev.halcyon.hud.HudElement;
import dev.halcyon.hud.Sounds;
import dev.halcyon.render.Draw;
import dev.halcyon.render.Svg;
import dev.halcyon.render.Type;
import java.util.List;
import net.minecraft.client.input.KeyEvent;

/** A keyboard and a mouse with every bind on it. Click a key, then the modules it should switch. */
final class KeysScreen extends UiScreen {
	private record Key(String label, int code, float x, float y, float w, float h) {
	}

	private static final float U = 27, G = 2.5F;
	private static final List<Key> KEYS = new java.util.ArrayList<>();
	private static final float BOARD_W = 15 * U + 0.4F * U + 3 * U, BOARD_H = 6.35F * U;

	static {
		row(0, "Esc:256 _:1 F1:290 F2:291 F3:292 F4:293 _:0.5 F5:294 F6:295 F7:296 F8:297 _:0.5 F9:298 F10:299 F11:300 F12:301");
		row(1.35F, "`:96 1:49 2:50 3:51 4:52 5:53 6:54 7:55 8:56 9:57 0:48 -:45 =:61 Back:259:2");
		row(2.35F, "Tab:258:1.5 Q:81 W:87 E:69 R:82 T:84 Y:89 U:85 I:73 O:79 P:80 [:91 ]:93 \\:92:1.5");
		row(3.35F, "Caps:280:1.75 A:65 S:83 D:68 F:70 G:71 H:72 J:74 K:75 L:76 ;:59 ':39 Enter:257:2.25");
		row(4.35F, "Shift:340:2.25 Z:90 X:88 C:67 V:86 B:66 N:78 M:77 ,:44 .:46 /:47 Shift:344:2.75");
		row(5.35F, "Ctrl:341:1.25 Win:343:1.25 Alt:342:1.25 Space:32:6.25 Alt:346:1.25 Win:347:1.25 Menu:348:1.25 Ctrl:345:1.25");
		String[] side = {"Ins:260", "Home:268", "PgUp:266", "Del:261", "End:269", "PgDn:267"};
		for (int i = 0; i < 6; i++) {
			int c = side[i].indexOf(':');
			KEYS.add(new Key(side[i].substring(0, c), Integer.parseInt(side[i].substring(c + 1)), 15.4F + i % 3, 1.35F + i / 3, 1, 1));
		}
		KEYS.add(new Key("↑", 265, 16.4F, 4.35F, 1, 1));
		KEYS.add(new Key("←", 263, 15.4F, 5.35F, 1, 1));
		KEYS.add(new Key("↓", 264, 16.4F, 5.35F, 1, 1));
		KEYS.add(new Key("→", 262, 17.4F, 5.35F, 1, 1));
	}

	private static void row(float y, String text) {
		float x = 0;
		for (String part : text.split(" ")) {
			String[] p = part.split(":");
			if (p[0].equals("_")) {
				x += Float.parseFloat(p[1]);
				continue;
			}
			if (part.startsWith(";")) p = new String[] {";", "59"};
			float w = p.length > 2 ? Float.parseFloat(p[2]) : 1;
			KEYS.add(new Key(p[0], Integer.parseInt(p[1]), x, y, w, 1));
			x += w;
		}
	}

	private int chosen = -1;
	private float scroll, limit;

	KeysScreen() {
		super("Keybinds", 1);
	}

	private static List<Module> on(int code) {
		return Modules.all().stream().filter(m -> m.key == code).toList();
	}

	@Override
	void draw(Draw d) {
		float mouseW = 112, all = BOARD_W + 24 + 10 + mouseW, x = Math.round((d.width() - all) / 2), y = 48 + (1 - shown) * 10, h = BOARD_H + 24;
		HudElement.card(d, x, y, BOARD_W + 24, h, 11);
		for (Key k : KEYS) cap(d, k.label, k.code, x + 12 + k.x * U, y + 12 + k.y * U, k.w * U - G, k.h * U - G, 5);
		mouse(d, x + BOARD_W + 34, y, mouseW, h);
		list(d, x, y + h + 10, all, d.height() - y - h - 24);
	}

	private void cap(Draw d, String label, int code, float x, float y, float w, float h, float r) {
		List<Module> bound = on(code);
		boolean menu = code == 344, live = bound.stream().anyMatch(Module::enabled);
		float hot = anim.to("k" + code, hover("k" + code, x, y, w, h) ? 1 : 0, 18), pick = anim.to("p" + code, code == chosen ? 1 : 0, 18), has = bound.isEmpty() && !menu ? 0 : 1;
		int body = Theme.mix(Theme.mix(0x17FFFFFF, 0x26FFFFFF, hot), Theme.alpha(Theme.primary(), live ? 0.95F : 0.24F), has);
		d.rect(x, y + 1.2F, w, h, r, 0x38000000);
		d.rect(x, y - pick, w, h, r, (u, v) -> v < 0.5F ? Theme.mix(body, 0xFFFFFFFF, 0.05F) : body);
		d.border(x, y - pick, w, h, r, 0.8F, Theme.mix(0x16FFFFFF, accent(), pick));
		if (has == 0 || w < 20) {
			boolean ink = has > 0 && live && light(Theme.primary());
			d.textCenter(Type.SMALL, label, x + w / 2, mid(y + h / 2 - pick, Type.SMALL), ink ? 0xFF0C0C0D : Theme.mix(0xFF8A8A95, 0xFFFFFFFF, Math.max(hot, has)));
		} else {
			boolean ink = live && light(Theme.primary());
			d.text(Type.TINY, label, x + 4, y + 5 - pick, ink ? 0xC0000000 : 0xB0FFFFFF);
			String text = menu ? "Menu" : bound.size() > 1 ? bound.size() + " binds" : bound.getFirst().name;
			d.text(Type.TINY, Type.TINY.fit(text, w - 6), x + 4, y + h - 9 - pick, ink ? 0xFF000000 : 0xFFFFFFFF);
		}
		if (!menu && pressed(x, y, w, h)) {
			chosen = code == chosen ? -1 : code;
			Sounds.play("click");
		} else if (!menu && pressed(x, y, w, h, 1) && !bound.isEmpty()) {
			bound.forEach(m -> m.key = -1);
			Sounds.play("off");
		}
	}

	private void mouse(Draw d, float x, float y, float w, float h) {
		HudElement.card(d, x, y, w, h, 11);
		float bx = x + 23, by = y + 14, bw = w - 40, bh = h - 28;
		// The shell, then the buttons where they are on a real one.
		d.rect(bx, by + 1.5F, bw, bh, bw / 2, 0x38000000);
		d.rect(bx, by, bw, bh, bw / 2, (u, v) -> v < 0.5F ? 0x24FFFFFF : 0x10FFFFFF);
		d.border(bx, by, bw, bh, bw / 2, 0.8F, 0x1CFFFFFF);
		float half = bw / 2 - 3;
		half(d, "Left", 0, bx + 2, by + 2, half - 1, 66, false);
		half(d, "Right", 1, bx + half + 5, by + 2, half - 1, 66, true);
		cap(d, "", Modules.MOUSE + 2, bx + bw / 2 - 5, by + 15, 10, 28, 5);
		cap(d, "5", Modules.MOUSE + 4, bx - 8, by + 72, 14, 24, 6);
		cap(d, "4", Modules.MOUSE + 3, bx - 8, by + 99, 14, 24, 6);
		Svg.draw(d, "logo", bx + bw / 2 - 8, by + bh - 40, 16, 0x50FFFFFF);
	}

	private void half(Draw d, String label, int button, float x, float y, float w, float h, boolean right) {
		int code = Modules.MOUSE + button;
		List<Module> bound = on(code);
		float hot = anim.to("k" + code, hover("k" + code, x, y, w, h) ? 1 : 0, 18), pick = anim.to("p" + code, code == chosen ? 1 : 0, 18);
		int body = Theme.mix(Theme.mix(0x18FFFFFF, 0x30FFFFFF, hot), Theme.primary(), bound.isEmpty() ? pick * 0.35F : 0.5F);
		d.rect(x, y + (right ? 0 : 0), w, h, w * 0.45F, body);
		d.textCenter(Type.SMALL, label, x + w / 2 + (right ? 3 : -3), y + 30, 0xFFD0D0D8);
		if (!bound.isEmpty()) d.textCenter(Type.TINY, Type.TINY.fit(bound.getFirst().name, w - 2), x + w / 2, y + 40, 0xFFFFFFFF);
		if (pressed(x, y, w, h)) {
			chosen = code == chosen ? -1 : code;
			Sounds.play("click");
		}
	}

	private void list(Draw d, float x, float y, float w, float h) {
		List<Module> shown = Modules.all().stream().filter(m -> (chosen >= 0 || m.key >= 0 || !query.isEmpty()) && matches(m.name))
			.sorted(java.util.Comparator.comparing((Module m) -> chosen < 0 || m.key != chosen)).toList();
		// No taller than what it holds.
		h = anim.to("listh", Math.min(h, 46 + Math.max(1, (shown.size() + 4) / 5) * 24), 16);
		HudElement.card(d, x, y, w, h, 11);
		String title = chosen < 0 ? "Bound modules" : "Modules on " + Modules.keyName(chosen);
		d.text(Type.TITLE, title, x + 14, y + 13, 0xFFFFFFFF);
		d.text(Type.SMALL, chosen < 0 ? "Click a key or a mouse button to change what it does" : "Click a module to bind or unbind it", x + 24 + Type.TITLE.width(title), y + 16, Palette.FAINT);
		search(d, x + w - 164, y + 7, 154, "Search modules");
		int columns = 5;
		float cw = (w - 20 - (columns - 1) * 5) / columns, top = y + 34, tall = h - 42;
		limit = Math.max(0, (shown.size() + columns - 1) / columns * 24 - tall);
		scroll = Math.max(0, Math.min(limit, scroll));
		float off = anim.to("list", scroll, 20);
		if (shown.isEmpty()) d.textCenter(Type.BODY, "Nothing is bound yet", x + w / 2, y + h / 2, Palette.FAINT);
		d.clip(x, top, w, tall);
		boolean inside = over(x, top, w, tall);
		for (int i = 0; i < shown.size(); i++) {
			Module m = shown.get(i);
			float cx = x + 10 + i % columns * (cw + 5), cy = top + i / columns * 24 - off;
			boolean mine = chosen >= 0 && m.key == chosen;
			float hot = anim.to("m" + m.name, inside && hover("m" + m.name, cx, cy, cw, 21) ? 1 : 0, 18);
			d.rect(cx, cy, cw, 21, 9, Theme.mix(mine ? 0x30FFFFFF : 0x12FFFFFF, 0x34FFFFFF, hot * 0.7F));
			d.text(mine ? Type.STRONG : Type.BODY, Type.BODY.fit(m.name, cw - 64), cx + 20, mid(cy + 10.5F, Type.BODY), Palette.TEXT);
			Svg.draw(d, Svg.of(m.name, "keys"), cx + 7, cy + 5.75F, 9.5F, m.enabled() ? accent() : Palette.SOFT);
			if (inside) explain(m.name, m.description, cx, cy, cw, 21);
			if (m.key >= 0) d.textRight(Type.SMALL, Type.SMALL.fit(Modules.keyName(m.key), 44), cx + cw - 8, mid(cy + 10.5F, Type.SMALL), accent());
			if (inside && pressed(cx, cy, cw, 21)) {
				if (chosen >= 0) {
					m.key = mine ? -1 : chosen;
					Sounds.play(mine ? "off" : "on");
				} else if (m.key >= 0) {
					chosen = m.key;
					Sounds.play("click");
				}
			} else if (inside && pressed(cx, cy, cw, 21, 1)) {
				m.key = -1;
				Sounds.play("off");
			}
		}
		d.unclip();
	}

	@Override
	public boolean mouseScrolled(double sx, double sy, double horizontal, double amount) {
		scroll -= (float) amount * 24;
		return true;
	}

	/** Pressing a key picks it, like clicking it. */
	@Override
	public boolean keyPressed(KeyEvent event) {
		if (super.keyPressed(event)) return true;
		if (typing || KEYS.stream().noneMatch(k -> k.code == dev.halcyon.core.GLFW.fromGame(event.key()))) return false;
		chosen = dev.halcyon.core.GLFW.fromGame(event.key());
		Sounds.play("click");
		return true;
	}
}
