package dev.halcyon.gui;

import dev.halcyon.core.Setting;
import dev.halcyon.core.Theme;
import dev.halcyon.hud.HudElement;
import dev.halcyon.hud.Sounds;
import dev.halcyon.render.Draw;
import dev.halcyon.render.Svg;
import dev.halcyon.render.Type;
import java.awt.Color;
import java.util.function.IntConsumer;

/**
 * Colour square, hue and opacity bars, gradient ends and presets. The ring trails behind the pointer on a
 * spring, so it feels like it has weight; the colour itself follows at once.
 */
final class Picker {
	static final float W = 150;
	private final UiScreen ui;
	private final String title;
	/** Null when picking a single colour. */
	private final Setting.Tint tint;
	private final IntConsumer single;
	private boolean second;
	private float hue, sat, val, alpha;
	private float ringX, ringY, speedX, speedY, height = 190;
	private boolean placed;
	float x, y;

	Picker(UiScreen ui, Setting.Tint tint) {
		this.ui = ui;
		this.tint = tint;
		this.title = tint.name;
		this.single = null;
		read(tint.a());
	}

	Picker(UiScreen ui, String title, int start, IntConsumer single) {
		this.ui = ui;
		this.tint = null;
		this.title = title;
		this.single = single;
		read(start);
	}

	boolean of(Object o) {
		return tint == o;
	}

	private void read(int c) {
		float[] hsb = Color.RGBtoHSB(c >> 16 & 255, c >> 8 & 255, c & 255, null);
		if (hsb[1] > 0.01F && hsb[2] > 0.01F) hue = hsb[0];
		sat = hsb[1];
		val = hsb[2];
		alpha = (c >>> 24) / 255F;
	}

	private int color() {
		return Color.HSBtoRGB(hue, sat, val) & 0xFFFFFF | Math.round(alpha * 255) << 24;
	}

	private void write() {
		if (tint == null) {
			single.accept(color() | 0xFF000000);
			return;
		}
		if (tint.theme) {
			tint.first = tint.a();
			tint.second = tint.b();
			tint.theme = false;
		}
		if (second) tint.second = color();
		else tint.first = color();
	}

	/** Returns false when it was closed. */
	boolean draw(Draw d) {
		x = Math.max(4, Math.min(d.width() - W - 4, x));
		y = Math.max(40, Math.min(d.height() - height - 4, y));
		HudElement.card(d, x, y, W, height, 9);
		d.text(Type.STRONG, title, x + 10, y + 9, Palette.TEXT);
		boolean hot = ui.hover("pickx", x + W - 22, y + 3, 18, 18);
		Svg.draw(d, "close", x + W - 18, y + 8, 9, hot ? 0xFFFFFFFF : Palette.FAINT);
		if (ui.pressed(x + W - 22, y + 3, 18, 18)) return false;

		float sx = x + 10, sy = y + 23, sw = W - 20, sh = 84;
		int pure = Color.HSBtoRGB(hue, 1, 1);
		// White to colour across, then black over it from the bottom.
		d.rect(sx, sy, sw, sh, 9, (u, v) -> u < 0.5F ? 0xFFFFFFFF : pure);
		d.rect(sx - 0.25F, sy - 0.25F, sw + 0.5F, sh + 0.5F, 9, (u, v) -> v < 0.5F ? 0x00000000 : 0xFF000000);
		float to = ui.drag(this, sx, sy, sw, sh, sx, sw);
		if (!Float.isNaN(to)) {
			sat = to;
			val = 1 - Math.max(0, Math.min(1, (ui.my - sy) / sh));
			write();
			ui.notch(sat * 0.5 + val * 0.5);
		}
		float gx = sx + sat * sw, gy = sy + (1 - val) * sh, dt = Math.min(0.033F, ui.anim.dt());
		if (!placed) {
			ringX = gx - x;
			ringY = gy - y;
			placed = true;
		}
		for (int i = 0; i < 2; i++) {
			speedX += ((gx - x - ringX) * 190 - speedX * 17) * dt / 2;
			speedY += ((gy - y - ringY) * 190 - speedY * 17) * dt / 2;
			ringX += speedX * dt / 2;
			ringY += speedY * dt / 2;
		}
		float rx = Math.max(sx, Math.min(sx + sw, x + ringX)), ry = Math.max(sy, Math.min(sy + sh, y + ringY)), big = ui.anim.to("ring", ui.dragging(this) ? 6.5F : 4.8F, 14);
		d.circle(rx, ry, big + 0.8F, 0x70000000);
		d.circle(rx, ry, big, 0xFFFFFFFF);
		d.circle(rx, ry, big - 1.5F, color() | 0xFF000000);

		float hy = sy + sh + 7;
		for (int i = 0; i < 6; i++) {
			int part = i;
			d.rect(sx + sw * i / 6 - (i > 0 ? 0.3F : 0), hy, sw / 6 + 0.6F, 6, i == 0 || i == 5 ? 1.5F : 0, (u, v) -> Color.HSBtoRGB((part + u) / 6, 1, 1));
		}
		to = ui.drag("hue" + title, sx, hy - 3, sw, 12, sx, sw);
		if (!Float.isNaN(to)) {
			hue = Math.min(0.9999F, to);
			write();
			ui.notch(to);
		}
		knob(d, "huek", sx + hue * sw, hy + 3, pure);
		float ay = hy + 12, cy = ay;
		if (tint != null) {
			int solid = color() | 0xFF000000;
			for (int i = 0; i < 20; i++) d.rect(sx + i * sw / 20, ay + (i % 2) * 3, sw / 20, 3, 0, 0x40FFFFFF);
			d.rect(sx, ay, sw, 6, 2, (u, v) -> u < 0.5F ? solid & 0xFFFFFF : solid);
			to = ui.drag("alpha" + title, sx, ay - 3, sw, 12, sx, sw);
			if (!Float.isNaN(to)) {
				alpha = to;
				write();
				ui.notch(to);
			}
			knob(d, "alphak", sx + alpha * sw, ay + 3, solid);
			cy = ay + 14;
			// The two ends of the gradient.
			d.rect(sx, cy, sw, 14, 7, (u, v) -> u < 0.5F ? tint.a() : tint.b());
			for (int i = 0; i < 2; i++) {
				float ex = sx + 7 + i * (sw - 14);
				boolean on = second == (i == 1);
				d.circle(ex, cy + 7, on ? 5.2F : 4, 0xFFFFFFFF);
				d.circle(ex, cy + 7, on ? 3.6F : 3, (i == 0 ? tint.a() : tint.b()) | 0xFF000000);
				if (ui.pressed(sx + i * sw / 2, cy, sw / 2, 14)) {
					second = i == 1;
					read(second ? tint.b() : tint.a());
					Sounds.play("click");
				}
			}
			cy += 20;
			for (int i = 0; i < Setting.Tint.PRESETS.length; i++) {
				float px = sx + 6 + (i % 7) * (sw - 12) / 6, py = cy + 6 + i / 7 * 17;
				int[] p = i == 0 ? new int[] {Theme.primary(), Theme.secondary()} : Setting.Tint.PRESETS[i];
				boolean on = i == 0 ? tint.theme : !tint.theme && tint.first == p[0] && tint.second == p[1];
				float grow = ui.anim.to("pre" + i, on ? 1 : ui.hover("pre" + i, px - 8, py - 8, 16, 16) ? 0.5F : 0, 18);
				d.border(px - 7.5F, py - 7.5F, 15, 15, 7.5F, 1, Theme.alpha(0xFFFFFFFF, grow));
				d.rect(px - 5.5F, py - 5.5F, 11, 11, 5.5F, (u, v) -> u + v < 1 ? p[0] : u + v > 1 ? p[1] : Theme.mix(p[0], p[1], 0.5F));
				if (ui.pressed(px - 8, py - 8, 16, 16)) {
					tint.use(i);
					read(second ? tint.b() : tint.a());
					Sounds.play("click");
				}
			}
			cy += 36;
			d.text(Type.BODY, "Animate", sx, UiScreen.mid(cy + 7, Type.BODY), Palette.TEXT);
			UiScreen.pill(d, sx + sw - 17, cy + 2.5F, ui.anim.to("anim", tint.animate ? 1 : 0, 18));
			if (ui.pressed(sx, cy, sw, 14)) {
				tint.animate = !tint.animate;
				Sounds.play("click");
			}
			cy += 17;
			d.rect(sx, cy + 3, sw, 2, 1, Palette.CONTROL);
			float share = (tint.speed - 0.1F) / 3.9F;
			to = ui.drag("speed" + title, sx, cy - 2, sw, 12, sx, sw);
			if (!Float.isNaN(to)) {
				tint.speed = 0.1F + to * 3.9F;
				ui.notch(to);
			}
			d.rect(sx, cy + 3, Math.max(2, sw * share), 2, 1, tint.animate ? 0xFFF4F4F6 : 0xFF55555E);
			d.circle(sx + sw * share, cy + 4, 3, 0xFFFFFFFF);
			cy += 14;
		} else cy = ay + 2;
		height = cy - y;
		// Swallow clicks that hit the panel but no control.
		ui.pressed(x, y, W, height);
		ui.pressed(x, y, W, height, 1);
		return true;
	}

	private void knob(Draw d, String id, float to, float cy, int color) {
		float at = x + ui.anim.to(id, to - x, 17);
		d.circle(at, cy, 5, 0x60000000);
		d.circle(at, cy, 4.4F, 0xFFFFFFFF);
		d.circle(at, cy, 3, color);
	}
}
