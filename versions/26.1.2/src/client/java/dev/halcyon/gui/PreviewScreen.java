package dev.halcyon.gui;

import dev.halcyon.core.Setting;
import dev.halcyon.core.Theme;
import dev.halcyon.hud.HudElement;
import dev.halcyon.hud.Sounds;
import dev.halcyon.render.Draw;
import dev.halcyon.render.Svg;
import dev.halcyon.render.Type;
import dev.halcyon.visual.Esp;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;

/** A player you can hang things on: drag a part to any side of the box, or off it to take it away. */
public final class PreviewScreen extends UiScreen {
	private final Esp.Flat esp = Esp.flat;
	private Esp.Flat.Part held;
	private float grabX, grabY;
	private Picker picker;

	public PreviewScreen() {
		super("ESP Preview", 2);
	}

	@Override
	void draw(Draw d) {
		float w = 330, h = 330, x = Math.round((d.width() - w - 170) / 2), y = 54 + (1 - shown) * 10;
		HudElement.card(d, x, y, w, h, 12);
		for (int i = 1; i < 12; i++) d.rect(x + i * w / 12, y + 14, 0.5F, h - 28, 0, 0x07FFFFFF);
		for (int i = 1; i < 12; i++) d.rect(x + 14, y + i * h / 12, w - 28, 0.5F, 0, 0x07FFFFFF);
		float bw = 96, bh = 200, x0 = x + (w - bw) / 2, y0 = y + 68, x1 = x0 + bw, y1 = y0 + bh;
		if (minecraft.player != null && shown > 0.6F) {
			float s = d.scale;
			InventoryScreen.extractEntityInInventoryFollowsMouse(d.graphics(), Math.round((x0 - 80) * s), Math.round((y0 - 30) * s), Math.round((x1 + 80) * s), Math.round((y1 + 30) * s),
				Math.round(bh / 1.95F * s), 0, mx * s, my * s, minecraft.player);
		}
		if (minecraft.player != null) {
			for (Esp.Flat.Part p : esp.parts) java.util.Arrays.fill(p.at, 0);
			boolean was = held != null && held.on.on;
			if (held != null) held.on.on = false;
			esp.draw(d, x0, y0, x1, y1, minecraft.player, true);
			if (esp.skeleton.on) figure(d, x0, y0, bw, bh);
			if (held != null) held.on.on = was;
		}
		if (held != null) carry(d, x0, y0, x1, y1, x, y, w, h);
		else {
			for (Esp.Flat.Part p : esp.parts) {
				if (!p.on.on || p.at[2] == 0) continue;
				float hot = anim.to("p" + p.name, hover("p" + p.name, p.at[0] - 2, p.at[1] - 2, p.at[2] + 4, p.at[3] + 4) ? 1 : 0, 18);
				if (hot > 0.02F) d.border(p.at[0] - 2, p.at[1] - 2, p.at[2] + 4, p.at[3] + 4, 3, 0.8F, Theme.alpha(accent(), hot));
				if (pressed(p.at[0] - 2, p.at[1] - 2, p.at[2] + 4, p.at[3] + 4)) take(p, mx - p.at[0], my - p.at[1]);
			}
		}
		d.textCenter(Type.SMALL, "Drag parts around the player. Drop one outside to remove it.", x + w / 2, y + h - 14, Palette.FAINT);

		float px = x + w + 10, pw = 160, cy = y + 30;
		HudElement.card(d, px, y, pw, h, 12);
		d.text(Type.STRONG, "Parts", px + 12, y + 12, 0xFFFFFFFF);
		for (Esp.Flat.Part p : esp.parts) {
			float on = anim.to("on" + p.name, p.on.on ? 1 : 0, 18), hot = anim.to("l" + p.name, hover("l" + p.name, px + 6, cy, pw - 12, 18) ? 1 : 0, 18);
			d.rect(px + 6, cy, pw - 12, 18, 8, Theme.mix(Theme.mix(0x10FFFFFF, 0x26FFFFFF, hot), 0x24FFFFFF, on));
			d.text(Type.BODY, p.name, px + 14, mid(cy + 9, Type.BODY), Theme.mix(0xFF7A7A85, 0xFFFFFFFF, on));
			Svg.draw(d, on > 0.5F ? "tick" : "plus", px + pw - 22, cy + 4.5F, 9, Theme.mix(0xFF62626C, accent(), on));
			if (pressed(px + 6, cy, pw - 12, 18)) take(p, 30, 6);
			cy += 19;
		}
		cy += 5;
		for (Setting s : esp.settings) {
			if (!s.visible() || s instanceof Setting.Action || esp.parts.stream().anyMatch(p -> p.on == s)) continue;
			cy += setting(d, "esp", s, px + 12, cy, pw - 24, () -> { });
		}
		if (button(d, "power", esp.enabled() ? "2D ESP is on" : "Turn on 2D ESP", px + 10, y + h - 26, pw - 20, 17, esp.enabled())) esp.toggle();
		if (picker != null && !picker.draw(d)) picker = null;
	}

	private void take(Esp.Flat.Part p, float gx, float gy) {
		held = p;
		grabX = gx;
		grabY = gy;
		Sounds.play("click");
	}

	private void carry(Draw d, float x0, float y0, float x1, float y1, float x, float y, float w, float h) {
		boolean inside = mx >= x && mx < x + w && my >= y && my < y + h;
		float cx = (x0 + x1) / 2, cy = (y0 + y1) / 2, dx = (mx - cx) / (x1 - x0), dy = (my - cy) / (y1 - y0);
		int side = Math.abs(dx) > Math.abs(dy) ? dx < 0 ? 0 : 1 : dy < 0 ? 2 : 3;
		// Place in the row: count the parts between the box and the pointer.
		int place = 0;
		for (Esp.Flat.Part p : esp.parts) {
			if (p == held || !p.on.on || p.side() != side || p.at[2] == 0) continue;
			float px = p.at[0] + p.at[2] / 2, py = p.at[1] + p.at[3] / 2;
			if (side == 0 && (p.at[2] < 9 ? px > mx : py < my) || side == 1 && (p.at[2] < 9 ? px < mx : py < my) || side == 2 && py > my || side == 3 && py < my) place++;
		}
		if (inside) {
			float t = 3;
			d.rect(side == 0 ? x0 - 8 : side == 1 ? x1 + 5 : x0, side == 2 ? y0 - 8 : side == 3 ? y1 + 5 : y0, side < 2 ? t : x1 - x0, side < 2 ? y1 - y0 : t, 1.5F, Theme.alpha(accent(), 0.75F));
		}
		float tw = Type.STRONG.width(held.name) + 14, gx = anim.to("gx", mx - Math.min(grabX, tw), 26), gy = anim.to("gy", my - grabY, 26);
		HudElement.card(d, gx, gy, tw, 16, 5);
		d.text(Type.STRONG, held.name, gx + 7, mid(gy + 8, Type.STRONG), inside ? 0xFFFFFFFF : 0xFFE5484D);
		if (down) return;
		if (inside) {
			esp.drop(held, side, place);
			Sounds.play("on");
		} else {
			held.on.on = !held.on.on && my > y && mx > x + w;
			Sounds.play(held.on.on ? "on" : "off");
		}
		held = null;
		anim.forget("gx");
		anim.forget("gy");
	}

	/** The skeleton as it will look on a standing player. */
	private void figure(Draw d, float x, float y, float w, float h) {
		float cx = x + w / 2, u = h / 34;
		float[][] lines = {{0, 5, 0, 9}, {0, 9, 0, 20}, {-5.5F, 9, 5.5F, 9}, {-5.5F, 9, -6, 14}, {-6, 14, -6, 19.5F}, {5.5F, 9, 6, 14}, {6, 14, 6, 19.5F}, {-2, 20, 2, 20}, {-2, 20, -2, 32}, {2, 20, 2, 32}};
		for (int pass = 0; pass < 2; pass++) {
			for (float[] l : lines) d.path(pass == 0 ? 2.4F : 1.1F, pass == 0 ? 0x80000000 : Theme.mix(esp.tint.at(l[1] / 64), 0xFFFFFFFF, 0.35F), cx + l[0] * u, y + l[1] * u, cx + l[2] * u, y + l[3] * u);
		}
	}

	@Override
	protected void pick(Setting.Tint tint) {
		picker = new Picker(this, tint);
		picker.x = mx - Picker.W - 60;
		picker.y = my - 60;
	}
}
