package dev.halcyon.hud;

import dev.halcyon.core.Module;
import dev.halcyon.core.Setting;
import dev.halcyon.core.Theme;
import dev.halcyon.gui.Palette;
import dev.halcyon.render.Draw;
import dev.halcyon.render.Svg;
import dev.halcyon.render.Type;
import java.util.ArrayList;
import java.util.List;

/** Notifications: a green tick for on, a red cross for off, a blue i when a macro worked. */
public final class Toasts extends HudElement {
	private enum Kind {
		ON("tick", 0xFF35C46A), OFF("close", 0xFFE5484D), INFO("info", 0xFF3B82F6);

		final String icon;
		final int color;

		Kind(String icon, int color) {
			this.icon = icon;
			this.color = color;
		}
	}

	private static final class Toast {
		final String title;
		Kind kind;
		String text;
		long born = System.currentTimeMillis();
		float y = -1;

		Toast(Kind kind, String title, String text) {
			this.kind = kind;
			this.title = title;
			this.text = text;
		}
	}

	private static final float H = 30, W = 138;
	private static final List<Toast> LIST = new ArrayList<>();
	private static Toasts self;

	private final Setting.Range stay = range("Stay", "", 1.8, 0.8, 5, 0.1, " s");
	private final Setting.Toggle macros = toggle("Macro problems", "Says why a macro stopped", true);
	private final Setting.Toggle wins = toggle("Every macro use", "A card each time a macro has done its job", false);
	private final Setting.Toggle sounds = toggle("Sounds", "Every sound Glasune makes, menus included", true);
	private final Setting.Toggle moduleSounds = when(toggle("Module sounds", "Modules switching on and off", true), () -> sounds.on);
	private final Setting.Range volume = when(range("Volume", "", 60, 0, 100, 5, "%"), () -> sounds.on);

	/** Works whether or not the notifications themselves are shown. */
	static float volume() {
		return self == null ? 0.6F : self.sounds.on ? self.volume.f() / 100 : 0;
	}

	private static void sound(String name) {
		if (self.moduleSounds.on) Sounds.play(name);
	}

	Toasts() {
		super("Notifications", "Modules switching on and off, and macros that worked", true, 1, 1);
		width = W;
		height = H;
		self = this;
	}

	public static void toggled(Module m, boolean on) {
		if (mc.player == null || self == null) return;
		if (!mc.isSameThread()) {
			mc.execute(() -> toggled(m, on));
			return;
		}
		sound(on ? "on" : "off");
		add(on ? Kind.ON : Kind.OFF, m.name, on ? "Enabled" : "Disabled");
	}

	public static void success(String title, String text) {
		if (self == null || !self.wins.on) return;
		add(Kind.INFO, title, text);
	}

	/** Something from outside the fight, like a message. */
	public static void tell(String title, String text) {
		if (self != null) add(Kind.INFO, title, text);
	}

	public static void fail(String title, String why) {
		if (self == null || !self.macros.on) return;
		add(Kind.OFF, title, Character.toUpperCase(why.charAt(0)) + why.substring(1));
	}

	private static void add(Kind kind, String title, String text) {
		if (!self.enabled()) return;
		long now = System.currentTimeMillis();
		// Flipping the same module again updates its card instead of stacking another.
		for (Toast t : LIST) {
			if (!t.title.equals(title) || now - t.born > self.stay.get() * 1000) continue;
			t.kind = kind;
			t.text = text;
			t.born = Math.min(t.born + 100000, now - 260);
			return;
		}
		if (LIST.size() >= 5) LIST.removeFirst();
		LIST.add(new Toast(kind, title, text));
	}

	/** Overshoots a little and settles, like something with weight. */
	private static float spring(float t) {
		return t >= 1 ? 1 : (float) (1 - Math.exp(-6.5 * t) * Math.cos(7.2 * t));
	}

	@Override
	public void draw(Draw d, float x, float y, boolean preview) {
		List<Toast> shown = LIST;
		if (preview && LIST.isEmpty()) {
			Toast sample = new Toast(Kind.ON, "Trigger Bot", "Enabled");
			sample.born -= 700;
			shown = List.of(sample);
		}
		long now = System.currentTimeMillis();
		float life = (float) (stay.get() * 1000);
		LIST.removeIf(t -> now - t.born > life + 320);
		boolean right = onRight(), up = y > d.height() / 2;
		float base = d.fade(), step = 0;
		for (int i = shown.size() - 1; i >= 0; i--) {
			Toast t = shown.get(i);
			float age = now - t.born, in = spring(Math.min(1, age / 620F)), out = Math.max(0, Math.min(1, (age - life) / 300F));
			out = out * out;
			float goal = up ? -step : step;
			t.y = t.y == -1 ? goal : t.y + (goal - t.y) * (1 - (float) Math.exp(-14 * anim.dt()));
			if (t.y == -1) t.y = -1.01F;
			float slide = ((1 - in) * (W + 14) + out * (W + 14)) * (right ? 1 : -1), tx = x + slide, ty = y + t.y;
			d.fade(base * Math.min(1, age / 140F) * (1 - out));
			card(d, tx, ty, W, H, 8);
			// The badge pops a moment after the card, and its ring runs out with the time.
			float pop = spring(Math.max(0, Math.min(1, (age - 130) / 520F))), cx = tx + 17, cy = ty + H / 2;
			d.circle(cx, cy, 8.6F * pop, Theme.alpha(t.kind.color, 0.18F));
			d.circle(cx, cy, 7 * pop, t.kind.color);
			if (pop > 0.4F) Svg.draw(d, t.kind.icon, cx - 5 * pop, cy - 5 * pop, 10 * pop, 0xFFFFFFFF);
			float left = Math.max(0, 1 - age / life);
			if (left > 0.01F) d.arc(cx, cy, 10, 1.1F, 0, left, (u, v) -> Theme.alpha(t.kind.color, 0.75F));
			d.text(Type.STRONG, Type.STRONG.fit(t.title, W - 40), tx + 32, ty + 7, Palette.TEXT);
			d.text(Type.SMALL, Type.SMALL.fit(t.text, W - 40), tx + 32, ty + 18, Palette.SOFT);
			step += (H + 5) * (1 - out);
		}
		d.fade(base);
	}
}
