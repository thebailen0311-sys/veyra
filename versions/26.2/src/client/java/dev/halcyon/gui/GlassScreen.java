package dev.halcyon.gui;

import dev.halcyon.core.Category;
import dev.halcyon.core.Config;
import dev.halcyon.core.Edition;
import dev.halcyon.core.Legit;
import dev.halcyon.core.Module;
import dev.halcyon.core.Modules;
import dev.halcyon.core.Setting;
import dev.halcyon.core.Theme;
import dev.halcyon.hud.Sounds;
import dev.halcyon.render.Draw;
import dev.halcyon.render.Svg;
import dev.halcyon.render.Type;
import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import dev.halcyon.core.GLFW;

/**
 * Smoked glass menus: what the one panel and the dropdown share. Settings live on small panes that lift out of
 * whatever opened them, grow into place and come into focus on the way; panes open further panes.
 */
abstract class GlassScreen extends UiScreen {
	static final int WHITE = 0xFFF7F5F9, BOLD = 0xFFD2CED7, PLAIN = 0xFFC6C2CC, DIM = 0xFF8D8992, FAINT = 0xFF7D7884, RED = 0xFFE23A40;
	static final float ROW = 13.6F, PAD = 6.8F, PANE = 96, ROUND = 8, DARK = 0.72F, HEAD = 18;

	enum Kind { MODULE, KEY, COLOUR, PROFILE, THEMES, KEYS, CONFIG }

	/** One floating pane. */
	static final class Pane {
		final Kind kind;
		final Object of;
		float x, y, w, h, tall, in, scroll, off, room = 1000;
		/** The card it grew out of, or null when it opens in place. */
		float[] from;
		boolean closing;

		Pane(Kind kind, Object of, float w) {
			this.kind = kind;
			this.of = of;
			this.w = w;
		}
	}

	/** A colour being picked. */
	private static final class Pick {
		boolean second;
		float hue, sat, val, alpha = 1;
	}

	/** Something the search found: what it is part of, and where to go. */
	private record Hit(String[] path, Module module) {
	}

	final List<Pane> panes = new ArrayList<>();
	private final java.util.Map<Object, Pick> picks = new java.util.HashMap<>();
	private Module binds;
	/** What was closed by the click of this frame, so the same click does not open it again. */
	private Object shut;
	private float realX, realY;
	private String asked = "";
	private List<Hit> hits = List.of();
	private int walked;
	private float finding;

	GlassScreen(String title) {
		super(title, 0);
	}

	@Override
	final float size() {
		return Menu.size();
	}

	@Override
	final boolean bare() {
		return true;
	}

	/** The menu below all panes. */
	abstract void base(Draw d);

	/** The point everything opens from: x, y. */
	abstract float[] middle();

	/** Where the search pane sits: its centre and top. */
	abstract float[] searchSpot(Draw d);

	/** The search went to a module. */
	abstract void reveal(Module m);

	abstract void wheel(float amount);

	@Override
	final void draw(Draw d) {
		realX = mx;
		realY = my;
		shut = null;
		float[] mid = middle(), spot = searchSpot(d);
		finding = anim.from("find", 0, typing ? 1 : 0, typing ? 18 : 24);
		int layer = -1;
		for (int i = 0; i < panes.size(); i++) {
			Pane p = panes.get(i);
			if (!p.closing && realX >= p.x && realX < p.x + p.w && realY >= p.y && realY < p.y + p.tall) layer = i;
		}
		boolean search = typing && Math.abs(realX - spot[0]) < 79 && realY >= spot[1] && realY < spot[1] + anim.now("findh");
		if (click >= 0) {
			if (search) layer = panes.size();
			else if (typing) {
				typing = false;
				query = "";
			}
			// A click below a pane puts away whatever was opened from there; the settings of a module stay.
			for (int i = panes.size() - 1; i > layer; i--) {
				Pane p = panes.get(i);
				if (p.closing || p.kind == Kind.MODULE) continue;
				p.closing = true;
				shut = p.of;
			}
		}
		if (search) layer = panes.size();
		focus(d, mid, shown);
		aim(layer == -1);
		base(d);
		for (int i = 0; i < panes.size(); i++) {
			Pane p = panes.get(i);
			aim(layer == i);
			if (!pane(d, p, mid)) panes.remove(i--);
		}
		aim(search);
		if (finding > 0.02F) search(d, spot);
		d.zoom(0, 0, 1);
		d.blur(0);
		mx = realX;
		my = realY;
		// Nothing below may stop the typing.
		if (typing) click = -1;
		if (click >= 0) binds = null;
	}

	private void focus(Draw d, float[] at, float in) {
		d.zoom(at[0], at[1], in > 0.998F ? 1 : 0.6F + 0.4F * in);
		d.blur((1 - in) * 2.4F);
	}

	/** Only the topmost layer under the pointer gets to see it. */
	private void aim(boolean on) {
		boolean see = on || dragging();
		mx = see ? realX : -9999;
		my = see ? realY : -9999;
	}

	// ---- panes ----

	final Pane find(Kind kind, Object of) {
		for (Pane p : panes) if (p.kind == kind && !p.closing && p.of.equals(of)) return p;
		return null;
	}

	/** The pane of a module, open or on its way out, or null. */
	final Pane of(Module m) {
		for (Pane p : panes) if (p.kind == Kind.MODULE && p.of == m) return p;
		return null;
	}

	/** Opens the settings of a module next to the menu; the card at {@code from} becomes the pane. */
	final void settings(Module m, float[] from, float x, float y, float room) {
		Pane old = of(m);
		if (old != null && !old.closing) {
			close(old);
			return;
		}
		for (Pane p : panes) p.closing = true;
		panes.removeIf(p -> p.of == m);
		Pane p = add(Kind.MODULE, m, PANE, x, y, room);
		p.from = from;
	}

	private Pane add(Kind kind, Object of, float w, float x, float y, float room) {
		Pane p = new Pane(kind, of, w);
		p.room = room;
		p.x = x;
		p.y = y;
		panes.add(p);
		return p;
	}

	final void close(Pane p) {
		int at = panes.indexOf(p);
		for (int i = at; i < panes.size(); i++) panes.get(i).closing = true;
		Sounds.play("click", 0.92F);
	}

	/** A pane that hangs off a row: its corner lies on the row's end. */
	final void hang(Kind kind, Object of, float w, float x, float y) {
		if (of.equals(shut)) return;
		Pane p = add(kind, of, w, x, y, 1000);
		var s = Draw.size();
		if (p.x + w > s.w() - 4) p.x = Math.max(4, x - w - PANE + 8);
		Sounds.play("click");
	}

	private boolean pane(Draw d, Pane p, float[] mid) {
		float dt = anim.dt();
		if (p.tall == 0) {
			// Measured once unseen, so it knows how large it is going to be.
			float fade = d.fade(), x = mx;
			int press = click;
			d.fade(0);
			mx = -9999;
			click = -1;
			p.h = body(d, p, p.x, p.y + HEAD, false) + (p.kind == Kind.PROFILE ? 22 : HEAD);
			d.fade(fade);
			mx = x;
			click = press;
			p.tall = Math.min(p.h, Math.min(p.room, Draw.size().h() - 8));
		}
		p.in += ((p.closing ? 0 : 1) - p.in) * (1 - (float) Math.exp(-(p.closing ? 22 : 13) * dt));
		if (!p.closing && p.in > 0.999F) p.in = 1;
		if (p.closing && p.in < 0.04F) return false;
		var s = Draw.size();
		float want = Math.min(p.h, Math.min(p.room, s.h() - 8));
		p.tall += (want - p.tall) * (1 - (float) Math.exp(-18 * dt));
		if (Math.abs(want - p.tall) < 0.05F) p.tall = want;
		p.y = Math.max(4, Math.min(s.h() - 4 - p.tall, p.y));
		p.x = Math.max(4, Math.min(s.w() - 4 - p.w, p.x));
		float x = p.x, y = p.y, w = p.w, h = p.tall, k = p.in, base = d.fade();
		if (shown < 0.998F) focus(d, mid, shown);
		else if (p.from != null) {
			// The card itself travels over and unfolds.
			x = p.from[0] + (x - p.from[0]) * k;
			y = p.from[1] + (y - p.from[1]) * k;
			w = p.from[2] + (w - p.from[2]) * k;
			h = p.from[3] + (h - p.from[3]) * k;
			d.zoom(0, 0, 1);
			d.blur((1 - k) * 2.6F);
		} else focus(d, new float[] {x + w / 2, y + h / 2}, k);
		d.fade(base * Math.min(1, k * 2));
		d.smoke(x, y, w, h, ROUND, p.kind == Kind.PROFILE || p.kind == Kind.KEYS ? 0.84F : DARK);
		float head = p.kind == Kind.PROFILE ? 22 : HEAD;
		head(d, p, x, y, w);
		float most = Math.max(0, p.h - want);
		p.scroll = Math.max(0, Math.min(most, p.scroll));
		p.off += (p.scroll - p.off) * (1 - (float) Math.exp(-20 * dt));
		d.clip(x, y + head, w, h - head - (most > 0 ? 3 : 0));
		boolean inside = my >= y + head || dragging();
		float keep = mx;
		if (!inside) mx = -9999;
		p.h = body(d, p, x, y + head - p.off, true) + head;
		mx = keep;
		d.unclip();
		// What missed every control still belongs to this pane.
		if (over(x, y, w, h)) {
			if (click >= 0 && !typing) binds = null;
			click = -1;
		}
		d.fade(base);
		return true;
	}

	private void head(Draw d, Pane p, float x, float y, float w) {
		if (p.kind == Kind.PROFILE) {
			tile(d, x + 5.5F, y + 4, 14);
			d.text(Type.NAME, minecraft.getUser().getName(), x + 23, mid(y + 8.2F, Type.NAME), WHITE);
			d.text(Type.NOTE, count() + " modules on", x + 23, mid(y + 14.6F, Type.NOTE), DIM);
			return;
		}
		String title = switch (p.kind) {
			case MODULE -> ((Module) p.of).name;
			case KEY -> "Keybind";
			case COLOUR -> p.of instanceof Setting.Tint t ? t.name : (String) p.of;
			case THEMES -> "Edit Theme";
			case KEYS -> "All Hotkeys";
			default -> (String) p.of;
		};
		boolean centre = p.kind == Kind.KEYS;
		title = Type.HEAD.fit(title, w - PAD * 2 - 10);
		d.text(Type.HEAD, title, centre ? x + (w - Type.HEAD.width(title)) / 2 : x + PAD, mid(y + 10.1F, Type.HEAD), WHITE);
		float cx = x + w - PAD - 3.6F, hot = anim.to("x" + p.kind, hover("x" + p.kind, cx - 4, y + 4, 12, 12) ? 1 : 0, 18);
		float r = 1.25F;
		int ink = Theme.mix(PLAIN, 0xFFFFFFFF, hot);
		d.path(0.85F, ink, cx - r, y + 10.1F - r, cx + r, y + 10.1F + r);
		d.path(0.85F, ink, cx - r, y + 10.1F + r, cx + r, y + 10.1F - r);
		if (pressed(cx - 4, y + 4, 12, 12)) close(p);
	}

	/** Draws what a pane holds and says how tall that is. */
	private float body(Draw d, Pane p, float x, float y, boolean real) {
		return switch (p.kind) {
			case MODULE -> rows(d, (Module) p.of, x + PAD, y, p.w - PAD * 2, true) + 5;
			case KEY -> keys(d, (Module) p.of, x, y, p.w);
			case COLOUR -> colour(d, p.of, x + PAD, y, p.w - PAD * 2);
			case PROFILE -> profile(d, x, y, p.w);
			case THEMES -> themes(d, x + PAD, y, p.w - PAD * 2);
			case KEYS -> table(d, x, y, p.w);
			case CONFIG -> config(d, (String) p.of, x, y, p.w);
		};
	}

	// ---- controls ----

	/** Everything that can be set about a module. */
	final float rows(Draw d, Module m, float x, float y, float w, boolean enabled) {
		float cy = y, base = d.fade();
		boolean off = Legit.on() && !m.calm();
		if (off) d.fade(base * 0.45F);
		if (enabled) {
			if (toggle(d, m.name + "/on", "Enabled", m.enabled(), x, cy, w)) flip(m);
			cy += ROW;
		}
		String key = binds == m ? "Press a key" : m.key >= 0 ? Modules.keyName(m.key) : "";
		label(d, m.name + "/key", "Keybind", x, cy, w);
		if (key.isEmpty()) dots(d, x + w, cy + ROW / 2);
		else d.textRight(Type.ITEM, key, x + w, mid(cy + ROW / 2, Type.ITEM), binds == m ? Theme.primary() : BOLD);
		if (pressed(x, cy, w, ROW)) hang(Kind.KEY, m, 83, x + w + 2.8F, cy + ROW / 2 - 9);
		cy += ROW;
		for (Setting s : m.settings) if (s.visible()) cy += control(d, m.name, s, x, cy, w, () -> m.changed(s));
		d.fade(base);
		return cy - y;
	}

	final void flip(Module m) {
		m.toggle();
		if (Legit.on() && !m.calm()) Sounds.play("fail");
	}

	private void label(Draw d, String id, String text, float x, float y, float w) {
		float hot = anim.to(id + "h", hover(id, x, y, w, ROW) ? 1 : 0, 18);
		d.text(Type.TEXT, text, x, mid(y + ROW / 2, Type.TEXT), Theme.mix(PLAIN, 0xFFFFFFFF, hot));
	}

	private static void dots(Draw d, float right, float cy) {
		for (int i = 0; i < 3; i++) d.circle(right - 1.2F - i * 1.95F, cy, 0.62F, BOLD);
	}

	private boolean toggle(Draw d, String id, String text, boolean on, float x, float y, float w) {
		label(d, id, Type.TEXT.fit(text, w - 15), x, y, w);
		knob(d, x + w - 11.3F, y + ROW / 2 - 3.2F, anim.to(id, on ? 1 : 0, 16));
		if (!pressed(x, y, w, ROW)) return false;
		Sounds.play("click", on ? 0.92F : 1.1F);
		return true;
	}

	/** Off it is no more than a dot; on, the accent fills in behind it. */
	private static void knob(Draw d, float x, float y, float on) {
		d.rect(x, y, 11.3F, 6.4F, 3.2F, (u, v) -> Theme.mix(0x10FFFFFF, Theme.at(u * 0.8F), on));
		int white = light(Theme.primary()) ? 0xFF17151A : 0xFFFFFFFF;
		d.circle(x + 3.2F + 4.9F * on, y + 3.2F, 2.2F + 0.15F * on, Theme.mix(0xFFC9C5CF, white, on));
	}

	private float control(Draw d, String owner, Setting s, float x, float y, float w, Runnable changed) {
		String id = owner + "/" + s.name;
		if (!(s instanceof Setting.Action)) explain(id, s.hint, x, y, w, ROW);
		switch (s) {
			case Setting.Toggle t -> {
				if (toggle(d, id, t.name, t.on, x, y, w)) {
					t.on = !t.on;
					changed.run();
				}
				return ROW;
			}
			case Setting.Range r -> {
				String value = r.text();
				float vw = Type.ITEM.width(value) + (r.delay > 0 ? 10 : 0);
				label(d, id, Type.TEXT.fit(r.name, w - vw - 4), x, y, w);
				d.textRight(Type.ITEM, value, x + w, mid(y + ROW / 2, Type.ITEM), BOLD);
				if (r.delay > 0) {
					// Two little dots beside the value: random between them, or one fixed time.
					float on = anim.to(id + "r", r.random ? 1 : 0, 18), rx = x + w - vw, hot = anim.to(id + "rh", hover(id + "r", rx - 2, y, vw + 2, ROW) ? 1 : 0, 18);
					int ink = Theme.mix(Theme.mix(0x55FFFFFF, 0xAAFFFFFF, hot), Theme.primary(), on);
					d.circle(rx + 2, y + ROW / 2, 1.35F, ink);
					d.circle(rx + 2 + 3.4F * on, y + ROW / 2, 1.35F, ink);
					if (pressed(rx - 2, y, vw + 2, ROW)) {
						r.random = !r.random;
						if (r.random && r.high() <= r.get()) r.dot(true, r.get() + 50);
						Sounds.play("click", r.random ? 1.1F : 0.92F);
						changed.run();
					}
					Object which = grip(r, x, w);
					float at = drag(which, x - 3, y + 10.5F, w + 6, 8, x, w);
					if (!Float.isNaN(at)) {
						r.dot(which == r.upper, r.min + at * (r.max - r.min));
						notch(r.fraction(which == r.upper));
						changed.run();
					}
					slider(d, id, (float) r.fraction(), dragging(r), x, y + 14.3F, w, on, (float) r.fraction(true), dragging(r.upper));
					return 21;
				}
				float to = drag(r, x - 3, y + 10.5F, w + 6, 8, x, w);
				if (!Float.isNaN(to)) {
					r.set(r.min + to * (r.max - r.min));
					notch(r.fraction());
					changed.run();
				}
				slider(d, id, (float) r.fraction(), dragging(r), x, y + 14.3F, w);
				return 21;
			}
			case Setting.Choice c -> {
				d.text(Type.TEXT, Type.TEXT.fit(c.name, w), x, mid(y + ROW / 2, Type.TEXT), PLAIN);
				float top = y + 13.3F, h = 15 + 9.5F * (c.options.length - 1);
				d.rect(x, top, w, h, 4, 0x661A1A1C);
				for (int i = 0; i < c.options.length; i++) {
					float cy = top + 7.7F + i * 9.5F, on = anim.to(id + i, i == c.index ? 1 : 0, 18), hot = anim.to(id + i + "h", hover(id + i, x, cy - 4.75F, w, 9.5F) ? 1 : 0, 18);
					if (on > 0.02F) Svg.draw(d, "g/check", x + 5 + (1 - on) * -2, cy - 2.5F, 5, Theme.alpha(0xFFFFFFFF, on));
					d.text(Type.ITEM, Type.ITEM.fit(c.options[i], w - 16), x + 13.4F, mid(cy, Type.ITEM), Theme.mix(0xFFAFABB6, 0xFFFFFFFF, Math.max(on, hot * 0.6F)));
					if (pressed(x, cy - 4.75F, w, 9.5F)) {
						c.index = i;
						Sounds.play("click");
						changed.run();
					}
				}
				return 13.3F + h + 3.2F;
			}
			case Setting.Tint t -> {
				label(d, id, Type.TEXT.fit(t.name, w - 12), x, y, w);
				swatch(d, x + w - 6.4F, y + ROW / 2 - 3.2F, 6.4F, t.a(), t.b());
				if (pressed(x, y, w, ROW)) hang(Kind.COLOUR, t, PANE, x + w + 2.8F, y + ROW / 2 - 9);
				return ROW;
			}
			case Setting.Bind b -> {
				boolean on = listening(b);
				String key = on ? "Press a key" : b.key < 0 ? "Unbound" : Modules.keyName(b.key);
				label(d, id, Type.TEXT.fit(b.name, w - Type.ITEM.width(key) - 4), x, y, w);
				d.textRight(Type.ITEM, key, x + w, mid(y + ROW / 2, Type.ITEM), on ? Theme.primary() : BOLD);
				if (!on && pressed(x, y, w, ROW)) {
					listen(b);
					Sounds.play("click");
				}
				return ROW;
			}
			case Setting.Blocks b -> {
				d.text(Type.TEXT, b.name, x, mid(y + ROW / 2, Type.TEXT), PLAIN);
				d.textRight(Type.ITEM, b.ids.size() + " chosen", x + w, mid(y + ROW / 2, Type.ITEM), BOLD);
				return ROW;
			}
			case Setting.Action a -> {
				if (wide(d, id, a.label.get(), x, y + 1.5F, w)) a.run.run();
				return 16;
			}
			default -> {
				return 0;
			}
		}
	}

	/** A button as wide as the pane. */
	private boolean wide(Draw d, String id, String text, float x, float y, float w) {
		float hot = anim.to(id, hover(id, x, y, w, 12.5F) ? 1 : 0, 18);
		d.rect(x, y, w, 12.5F, 3.5F, Theme.mix(0x661A1A1C, 0x24FFFFFF, hot));
		d.textCenter(Type.TEXT, Type.TEXT.fit(text, w - 6), x + w / 2, mid(y + 6.25F, Type.TEXT), Theme.mix(PLAIN, 0xFFFFFFFF, hot));
		if (!pressed(x, y, w, 12.5F)) return false;
		Sounds.play("click");
		return true;
	}

	/** The knob stretches while it is held. */
	private void slider(Draw d, String id, float share, boolean held, float x, float cy, float w) {
		float at = anim.to(id + "v", share, 22), pull = anim.to(id + "p", held ? 1 : 0, 18), kw = 4.9F + 1.3F * pull, kh = 4.9F - 1.2F * pull;
		float cx = x + kw / 2 + (w - kw) * at;
		d.rect(x, cy - 0.9F, w, 1.8F, 0.9F, 0x0CFFFFFF);
		d.rect(x, cy - 0.9F, cx - x, 1.8F, 0.9F, (u, v) -> Theme.at(u * at));
		d.rect(cx - kw / 2, cy - kh / 2, kw, kh, kh / 2, 0xFFFFFFFF);
	}

	/** The same with a second dot; what lies between them is filled. */
	private void slider(Draw d, String id, float low, boolean held, float x, float cy, float w, float two, float high, boolean heldHigh) {
		float a = anim.to(id + "v", low, 22), b = a + (anim.to(id + "w", high, 22) - a) * two, room = w - 4.9F, ax = x + 2.45F + room * a, bx = x + 2.45F + room * b, from = ax + (x - ax) * (1 - two);
		d.rect(x, cy - 0.9F, w, 1.8F, 0.9F, 0x0CFFFFFF);
		d.rect(from, cy - 0.9F, Math.max(0.1F, bx - from), 1.8F, 0.9F, (u, v) -> Theme.at(a * two + u * (b - a * two)));
		for (int i = two > 0.02F ? 1 : 0; i >= 0; i--) {
			float pull = anim.to(id + "p" + i, (i == 0 ? held : heldHigh) ? 1 : 0, 18), kw = 4.9F + 1.3F * pull, kh = 4.9F - 1.2F * pull, cx = i == 0 ? ax : bx;
			d.rect(cx - kw / 2, cy - kh / 2, kw, kh, kh / 2, 0xFFFFFFFF);
		}
	}

	private static void swatch(Draw d, float x, float y, float s, int a, int b) {
		d.rect(x, y, s, s, 1.9F, (u, v) -> u < 0.5F ? a : b);
	}

	/** A line with an icon in front, in the panes that work like a menu. */
	private boolean item(Draw d, String id, String icon, String text, String value, float x, float y, float w, int ink) {
		float hot = anim.to(id, hover(id, x + 3, y, w - 6, ROW) ? 1 : 0, 20);
		if (hot > 0.02F) d.rect(x + 3, y + 0.6F, w - 6, ROW - 1.2F, 3, Theme.alpha(0x1EFFFFFF, hot));
		int shade = ink == PLAIN ? Theme.mix(PLAIN, 0xFFFFFFFF, hot) : ink;
		Svg.draw(d, icon, x + 7, y + ROW / 2 - 2.9F, 5.8F, shade);
		d.text(Type.TEXT, text, x + 17, mid(y + ROW / 2, Type.TEXT), shade);
		if (!value.isEmpty()) d.textRight(Type.ITEM, value, x + w - PAD, mid(y + ROW / 2, Type.ITEM), BOLD);
		if (!pressed(x + 3, y, w - 6, ROW)) return false;
		Sounds.play("click");
		return true;
	}

	private boolean itemSwitch(Draw d, String id, String icon, String text, boolean on, float x, float y, float w) {
		boolean hit = item(d, id, icon, text, "", x, y, w, PLAIN);
		knob(d, x + w - PAD - 11.3F, y + ROW / 2 - 3.2F, anim.to(id + "on", on ? 1 : 0, 16));
		return hit;
	}

	// ---- what the panes hold ----

	private float keys(Draw d, Module m, float x, float y, float w) {
		String now = binds == m ? "Press a key" : "Toggle \"" + (m.key < 0 ? "Unbound" : Modules.keyName(m.key)) + "\"";
		if (item(d, "k1", "keys", Type.TEXT.fit(now, w - 22), "", x, y, w, binds == m ? Theme.primary() : PLAIN)) binds = m;
		if (item(d, "k2", "g/hud", "All Hotkeys", "", x, y + ROW, w, PLAIN)) hotkeys();
		if (item(d, "k3", "close", "Reset", "", x, y + ROW * 2 + 3, w, RED)) {
			m.key = -1;
			binds = null;
		}
		return ROW * 3 + 6;
	}

	final void hotkeys() {
		var s = Draw.size();
		if (find(Kind.KEYS, "keys") == null) add(Kind.KEYS, "keys", 224, (s.w() - 224) / 2, s.h() / 2 - 70, s.h() - 60);
	}

	private float table(Draw d, float x, float y, float w) {
		float[] at = {12, 88, 138};
		String[] heads = {"Feature", "Key", "Category"};
		for (int i = 0; i < 3; i++) d.text(Type.ITEM, heads[i], x + at[i], mid(y + 6, Type.ITEM), WHITE);
		float cy = y + 13;
		int n = 0;
		for (Module m : Modules.all()) {
			if (m.key < 0 && binds != m) continue;
			n++;
			String id = "t" + m.name;
			float hot = anim.to(id, hover(id, x + 6, cy, w - 12, 11.5F) ? 1 : 0, 20);
			if (hot > 0.02F) d.rect(x + 6, cy, w - 12, 11.5F, 3, Theme.alpha(0x16FFFFFF, hot));
			float mid = cy + 5.75F;
			d.text(Type.TEXT, Type.TEXT.fit(m.name, 72), x + at[0], mid(mid, Type.TEXT), (u, v) -> m.enabled() ? Theme.at(u) : PLAIN);
			d.text(Type.TEXT, binds == m ? "Press a key" : Modules.keyName(m.key), x + at[1], mid(mid, Type.TEXT), binds == m ? Theme.primary() : BOLD);
			d.text(Type.TEXT, m.category.title, x + at[2], mid(mid, Type.TEXT), DIM);
			Svg.draw(d, "trash", x + w - 19, mid - 3, 6, hover(id + "x", x + w - 22, cy, 12, 11.5F) ? RED : DIM);
			if (pressed(x + w - 22, cy, 14, 11.5F)) {
				m.key = -1;
				binds = null;
				Sounds.play("off");
			} else if (pressed(x + 6, cy, w - 28, 11.5F)) {
				binds = m;
				Sounds.play("click");
				click = -1;
			}
			cy += 12.5F;
		}
		if (n == 0) {
			d.textCenter(Type.TEXT, "No keys yet", x + w / 2, mid(cy + 7, Type.TEXT), DIM);
			cy += 14;
		}
		return cy - y + 6;
	}

	final void profile(float x, float y) {
		if ("you".equals(shut)) return;
		add(Kind.PROFILE, "you", 118, x, y, 1000);
		Sounds.play("click");
	}

	private float profile(Draw d, float x, float y, float w) {
		Menu menu = Menu.get();
		float cy = y;
		if (!Edition.LEGIT) {
			if (itemSwitch(d, "p1", "g/combat", "Legit Mode", Legit.on(), x, cy, w)) Legit.set(!Legit.on());
			cy += ROW;
		}
		for (Module m : Modules.all()) {
			if (!m.name.equals("Notifications")) continue;
			Setting.Toggle sounds = (Setting.Toggle) m.setting("Sounds");
			if (itemSwitch(d, "p2", "m/notifications", "Notifications", m.enabled(), x, cy, w)) m.toggle();
			cy += ROW;
			if (itemSwitch(d, "p3", "ping", "Client Sounds", sounds.on, x, cy, w)) sounds.on = !sounds.on;
			cy += ROW;
		}
		cy += 3;
		if (item(d, "p4", "g/hud", "Menu Layout", menu.layout.get(), x, cy, w, PLAIN)) {
			menu.layout.index = (menu.layout.index + 1) % 3;
			leave(Menu.create());
		}
		cy += ROW;
		if (item(d, "p5", "g/visuals", "Interface Style", menu.style.get(), x, cy, w, PLAIN)) menu.style.index ^= 1;
		cy += ROW;
		if (item(d, "p6", "gear", "Menu Scale", menu.scale.get(), x, cy, w, PLAIN)) {
			menu.scale.index = (menu.scale.index + 1) % menu.scale.options.length;
			for (Pane p : panes) p.closing = true;
		}
		cy += ROW + 3;
		if (item(d, "p7", "keys", "All Hotkeys", "", x, cy, w, PLAIN)) hotkeys();
		cy += ROW;
		if (item(d, "p8", "themes", "Edit Theme", "", x, cy, w, PLAIN)) hang(Kind.THEMES, "themes", PANE, x + w - 4, cy + ROW / 2 - 9);
		return cy + ROW + 4 - y;
	}

	private float themes(Draw d, float x, float y, float w) {
		float cy = y;
		for (int i = 0; i < 2; i++) {
			String name = i == 0 ? "Primary" : "Secondary";
			label(d, "th" + i, name, x, cy, w);
			int c = i == 0 ? Theme.primary() : Theme.secondary();
			swatch(d, x + w - 6.4F, cy + ROW / 2 - 3.2F, 6.4F, c, c);
			if (pressed(x, cy, w, ROW)) hang(Kind.COLOUR, name, PANE, x + w + 2.8F, cy + ROW / 2 - 9);
			cy += ROW;
		}
		float h = 15 + 9.5F * (Theme.ALL.size() - 1);
		d.rect(x, cy, w, h, 4, 0x661A1A1C);
		for (int i = 0; i < Theme.ALL.size(); i++) {
			Theme t = Theme.ALL.get(i);
			float mid = cy + 7.7F + i * 9.5F, on = anim.to("tt" + i, t == Theme.current() ? 1 : 0, 18), hot = anim.to("ttt" + i, hover("tt" + i, x, mid - 4.75F, w, 9.5F) ? 1 : 0, 18);
			if (on > 0.02F) Svg.draw(d, "g/check", x + 5 + (1 - on) * -2, mid - 2.5F, 5, Theme.alpha(0xFFFFFFFF, on));
			d.text(Type.ITEM, t.name, x + 13.4F, mid(mid, Type.ITEM), Theme.mix(0xFFAFABB6, 0xFFFFFFFF, Math.max(on, hot * 0.6F)));
			d.rect(x + w - 19, mid - 1.7F, 14, 3.4F, 1.7F, (u, v) -> u < 0.5F ? t.first : t.second);
			if (pressed(x, mid - 4.75F, w, 9.5F)) {
				Theme.select(t.name);
				Sounds.play("click");
			}
		}
		return cy + h + 6 - y;
	}

	private float config(Draw d, String name, float x, float y, float w) {
		boolean done = false;
		if (item(d, "c1", "g/configs", "Load", "", x, y, w, PLAIN)) {
			Config.loadProfile(name);
			Sounds.play("success");
			done = true;
		}
		if (item(d, "c2", "configs", "Save over it", "", x, y + ROW, w, PLAIN)) {
			Config.saveProfile(name);
			done = true;
		}
		if (item(d, "c3", "trash", "Delete", "", x, y + ROW * 2 + 3, w, RED)) {
			Config.deleteProfile(name);
			done = true;
		}
		if (done) for (Pane p : panes) if (p.kind == Kind.CONFIG) p.closing = true;
		return ROW * 3 + 7;
	}

	// ---- colours ----

	private static int colourOf(Object of, boolean second) {
		if (of instanceof Setting.Tint t) return second ? t.b() : t.a();
		return of.equals("Primary") ? Theme.primary() : Theme.secondary();
	}

	private static void read(Pick p, int c) {
		float[] hsb = Color.RGBtoHSB(c >> 16 & 255, c >> 8 & 255, c & 255, null);
		if (hsb[1] > 0.01F && hsb[2] > 0.01F) p.hue = hsb[0];
		p.sat = hsb[1];
		p.val = hsb[2];
		p.alpha = (c >>> 24) / 255F;
	}

	private static void write(Pick p, Object of) {
		int c = Color.HSBtoRGB(p.hue, p.sat, p.val) & 0xFFFFFF | Math.round(p.alpha * 255) << 24;
		if (of instanceof Setting.Tint t) {
			if (t.theme) {
				t.first = t.a();
				t.second = t.b();
				t.theme = false;
			}
			if (p.second) t.second = c;
			else t.first = c;
			return;
		}
		Theme own = Theme.custom();
		if (Theme.current() != own) {
			own.first = Theme.current().first;
			own.second = Theme.current().second;
		}
		if (of.equals("Primary")) own.first = c | 0xFF000000;
		else own.second = c | 0xFF000000;
		Theme.select("Custom");
	}

	private float colour(Draw d, Object of, float x, float y, float w) {
		Pick p = picks.computeIfAbsent(of, k -> {
			Pick fresh = new Pick();
			read(fresh, colourOf(of, false));
			return fresh;
		});
		float h = 52, cy = y;
		int pure = Color.HSBtoRGB(p.hue, 1, 1);
		d.rect(x, cy, w, h, 4, (u, v) -> u < 0.5F ? 0xFFFFFFFF : pure);
		d.rect(x - 0.2F, cy - 0.2F, w + 0.4F, h + 0.4F, 4, (u, v) -> v < 0.5F ? 0 : 0xFF000000);
		float to = drag("sv" + System.identityHashCode(of), x, cy, w, h, x, w);
		if (!Float.isNaN(to)) {
			p.sat = to;
			p.val = 1 - Math.max(0, Math.min(1, (my - cy) / h));
			write(p, of);
			notch(to * 0.5 + p.val * 0.5);
		}
		float gx = x + anim.to("svx", p.sat, 24) * w, gy = cy + (1 - anim.to("svy", p.val, 24)) * h;
		d.circle(gx, gy, 3, 0xFFFFFFFF);
		d.circle(gx, gy, 2.1F, Color.HSBtoRGB(p.hue, p.sat, p.val));
		cy += h + 5;
		for (int i = 0; i < 6; i++) {
			int part = i;
			d.rect(x + w * i / 6 - (i > 0 ? 0.3F : 0), cy, w / 6 + 0.6F, 3, i == 0 || i == 5 ? 1.2F : 0, (u, v) -> Color.HSBtoRGB((part + u) / 6, 1, 1));
		}
		to = drag("hu" + System.identityHashCode(of), x, cy - 2, w, 7, x, w);
		if (!Float.isNaN(to)) {
			p.hue = Math.min(0.9999F, to);
			write(p, of);
			notch(to);
		}
		d.circle(x + anim.to("hux", p.hue, 24) * w, cy + 1.5F, 2.45F, 0xFFFFFFFF);
		cy += 8;
		if (!(of instanceof Setting.Tint t)) return cy - y + 3;
		int solid = Color.HSBtoRGB(p.hue, p.sat, p.val);
		d.rect(x, cy, w, 3, 1.5F, (u, v) -> u < 0.5F ? solid & 0xFFFFFF | 0x20000000 : solid);
		to = drag("al" + System.identityHashCode(of), x, cy - 2, w, 7, x, w);
		if (!Float.isNaN(to)) {
			p.alpha = to;
			write(p, of);
			notch(to);
		}
		d.circle(x + anim.to("alx", p.alpha, 24) * w, cy + 1.5F, 2.45F, 0xFFFFFFFF);
		cy += 8;
		// The two ends of the gradient.
		for (int i = 0; i < 2; i++) {
			boolean second = i == 1;
			float ex = x + i * (w / 2 + 1), ew = w / 2 - 1, on = anim.to("end" + i, p.second == second ? 1 : 0, 18);
			int c = colourOf(of, second);
			d.rect(ex, cy, ew, 8, 3, c);
			d.border(ex, cy, ew, 8, 3, 0.8F, Theme.alpha(0xFFFFFFFF, 0.12F + 0.8F * on));
			if (pressed(ex, cy, ew, 8)) {
				p.second = second;
				read(p, c);
				Sounds.play("click");
			}
		}
		cy += 12;
		int per = 7;
		for (int i = 0; i < Setting.Tint.PRESETS.length; i++) {
			int[] c = i == 0 ? new int[] {Theme.primary(), Theme.secondary()} : Setting.Tint.PRESETS[i];
			float px = x + (i % per) * (w - 7) / (per - 1), py = cy + i / per * 10;
			boolean on = i == 0 ? t.theme : !t.theme && t.first == c[0] && t.second == c[1];
			swatch(d, px, py, 7, c[0], c[1]);
			if (on || hover("pr" + i, px - 1, py - 1, 9, 9)) d.border(px - 1, py - 1, 9, 9, 2.6F, 0.7F, on ? 0xFFFFFFFF : 0x80FFFFFF);
			if (pressed(px - 1, py - 1, 9, 9)) {
				t.use(i);
				read(p, p.second ? t.b() : t.a());
				Sounds.play("click");
			}
		}
		cy += 20;
		if (toggle(d, "animate", "Animate", t.animate, x, cy, w)) t.animate = !t.animate;
		cy += ROW;
		label(d, "speed", "Speed", x, cy, w);
		d.textRight(Type.ITEM, Math.round(t.speed * 10) / 10F + "×", x + w, mid(cy + ROW / 2, Type.ITEM), BOLD);
		to = drag("sp" + System.identityHashCode(of), x - 3, cy + 10.5F, w + 6, 8, x, w);
		if (!Float.isNaN(to)) {
			t.speed = 0.1F + to * 3.9F;
			notch(to);
		}
		slider(d, "speed", (t.speed - 0.1F) / 3.9F, !Float.isNaN(to), x, cy + 14.3F, w);
		return cy + 21 + 2 - y;
	}

	// ---- search ----

	private void look() {
		if (query.equals(asked)) return;
		asked = query;
		walked = 0;
		List<Hit> found = new ArrayList<>();
		if (!query.isBlank()) {
			String q = query.toLowerCase(Locale.ROOT).trim();
			// Names that begin with it, then names that hold it, then their settings and options.
			for (int pass = 0; pass < 3; pass++) {
				for (Module m : Modules.all()) {
					if (found.size() >= 8) break;
					String name = m.name.toLowerCase(Locale.ROOT);
					if (pass < 2) {
						if (pass == 0 ? name.startsWith(q) : !name.startsWith(q) && name.contains(q)) found.add(new Hit(new String[] {m.category.title, m.name}, m));
						continue;
					}
					for (Setting s : m.settings) {
						if (!s.visible() || found.size() >= 8) continue;
						if (s.name.toLowerCase(Locale.ROOT).contains(q)) found.add(new Hit(new String[] {m.name, s.name}, m));
						if (s instanceof Setting.Choice c) for (String o : c.options) if (found.size() < 8 && o.toLowerCase(Locale.ROOT).startsWith(q)) found.add(new Hit(new String[] {m.name, s.name, o}, m));
					}
				}
			}
		}
		hits = found;
	}

	private void search(Draw d, float[] spot) {
		look();
		float w = 157.5F, x = spot[0] - w / 2, y = spot[1], base = d.fade(), rows = query.isBlank() ? 0 : hits.isEmpty() ? 14 : 9 + hits.size() * 12.6F + 3;
		float h = anim.to("findh", 17 + rows, 20);
		focus(d, new float[] {x + w / 2, y + h / 2}, shown < 0.998F ? shown : finding);
		d.fade(base * finding);
		d.smoke(x, y, w, h, ROUND, 0.9F);
		Svg.draw(d, "search", x + 8, y + 5.4F, 6.2F, BOLD);
		float tx = x + 18, mid = mid(y + 8.5F, Type.NAME);
		if (query.isEmpty()) d.text(Type.TEXT, "Search", tx, mid(y + 8.5F, Type.TEXT), FAINT);
		else {
			tx += d.text(Type.NAME, query, tx, mid, WHITE);
			// The rest of the best match waits behind what was typed.
			if (!hits.isEmpty()) {
				String best = hits.get(walked).path[hits.get(walked).path.length - 1];
				if (best.toLowerCase(Locale.ROOT).startsWith(query.toLowerCase(Locale.ROOT))) d.text(Type.NAME, best.substring(query.length()), tx + 0.3F, mid, FAINT);
			}
		}
		if (typing && System.currentTimeMillis() / 500 % 2 == 0) d.rect(tx + 0.1F, y + 5.2F, 0.6F, 6.6F, 0, WHITE);
		if (rows > 0) {
			d.clip(x, y + 16, w, h - 17);
			if (hits.isEmpty()) d.text(Type.TEXT, "Nothing matches", x + 8, mid(y + 22, Type.TEXT), DIM);
			else {
				d.text(Type.LABEL, "Results", x + 8, mid(y + 20, Type.LABEL), FAINT);
				for (int i = 0; i < hits.size(); i++) {
					Hit hit = hits.get(i);
					float cy = y + 25 + i * 12.6F;
					if (hover("hit" + i, x + 4, cy, w - 8, 12) && realX != lastX) walked = i;
					float on = anim.from("hit" + i, 0, i == walked ? 1 : 0, 24), px = x + 8;
					if (on > 0.02F) d.rect(x + 4, cy, w - 8, 12, 3, Theme.alpha(0x26FFFFFF, on));
					for (int k = 0; k < hit.path.length; k++) {
						if (k > 0) {
							d.circle(px + 3.2F, cy + 6, 0.6F, DIM);
							px += 6.4F;
						}
						String part = Type.ITEM.fit(hit.path[k], x + w - 10 - px);
						px += d.text(Type.ITEM, part, px, mid(cy + 6, Type.ITEM), k == hit.path.length - 1 ? WHITE : BOLD);
					}
					if (pressed(x + 4, cy, w - 8, 12)) go(hit);
				}
				lastX = realX;
			}
			d.unclip();
		}
		d.fade(base);
		if (over(x, y, w, h)) click = -1;
	}

	private float lastX;

	private void go(Hit hit) {
		typing = false;
		query = "";
		Sounds.play("click");
		reveal(hit.module);
	}

	final void search() {
		typing = true;
		lastX = realX;
		query = "";
		Sounds.play("click");
	}

	// ---- small things ----

	static long count() {
		long n = 0;
		for (Module m : Modules.all()) if (m.enabled() && m.category != Category.HUD) n++;
		return n;
	}

	/** Your first letter on a little tile. */
	final void tile(Draw d, float x, float y, float s) {
		d.rect(x, y, s, s, s * 0.24F, (u, v) -> v < 0.5F ? 0xFF35D6C8 : 0xFF23B7AE);
		d.textCenter(Type.HEAD, minecraft.getUser().getName().substring(0, 1).toUpperCase(Locale.ROOT), x + s / 2, mid(y + s / 2, Type.HEAD), 0xFFFFFFFF);
	}

	/** Puts a pane for a saved setup next to its card. */
	final void config(String name, float x, float y) {
		hang(Kind.CONFIG, name, 83, x, y);
	}

	// ---- input ----

	private void bind(int key) {
		binds.key = key;
		binds = null;
		Sounds.play(key < 0 ? "off" : "on");
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
		if (binds == null) return super.mouseClicked(event, doubled);
		bind(Modules.MOUSE + GLFW.button(event.button()));
		return true;
	}

	@Override
	public boolean mouseScrolled(double sx, double sy, double horizontal, double amount) {
		for (int i = panes.size() - 1; i >= 0; i--) {
			Pane p = panes.get(i);
			if (p.closing || mx < p.x || mx >= p.x + p.w || my < p.y || my >= p.y + p.tall) continue;
			p.scroll -= (float) amount * 26;
			return true;
		}
		wheel((float) amount);
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		int key = GLFW.fromGame(event.key());
		if (binds != null) {
			if (key == GLFW.GLFW_KEY_ESCAPE || key == GLFW.GLFW_KEY_DELETE || key == GLFW.GLFW_KEY_BACKSPACE) bind(-1);
			else if (key != GLFW.GLFW_KEY_RIGHT_SHIFT) bind(key);
			return true;
		}
		if (awaiting()) return super.keyPressed(event);
		if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_TAB) {
			if (typing) typing = false;
			else search();
			return true;
		}
		if (typing && !hits.isEmpty()) {
			if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_DOWN || key == org.lwjgl.glfw.GLFW.GLFW_KEY_UP) {
				walked = Math.floorMod(walked + (key == org.lwjgl.glfw.GLFW.GLFW_KEY_DOWN ? 1 : -1), hits.size());
				Sounds.play("hover");
				return true;
			}
			if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER) {
				look();
				if (!hits.isEmpty()) go(hits.get(Math.min(walked, hits.size() - 1)));
				return true;
			}
		}
		return super.keyPressed(event);
	}
}
