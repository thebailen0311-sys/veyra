package dev.halcyon.gui;

import dev.halcyon.core.Modules;
import dev.halcyon.core.Theme;
import dev.halcyon.cosmetic.Emotes;
import dev.halcyon.hud.Sounds;
import dev.halcyon.render.Draw;
import dev.halcyon.render.Type;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** The wheel: open while the key is down, plays what you point at when you let go. */
public final class EmoteScreen extends Screen {
	private static final int N = Emotes.Emote.values().length;
	private final Anim anim = new Anim();
	private final int key;
	private int chosen = -1;

	public EmoteScreen(int key) {
		super(Component.literal("Emotes"));
		this.key = key;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
	}

	@Override
	protected void init() {
		Sounds.play("open");
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		anim.frame();
		Draw d = Draw.on(graphics);
		float in = anim.from("in", 0, 1, 16), cx = d.width() / 2, cy = d.height() / 2;
		var w = minecraft.getWindow();
		float mx = (float) (minecraft.mouseHandler.xpos() * w.getGuiScaledWidth() / w.getScreenWidth() / d.scale) - cx, my = (float) (minecraft.mouseHandler.ypos() * w.getGuiScaledHeight() / w.getScreenHeight() / d.scale) - cy;
		int now = Math.hypot(mx, my) < 26 ? -1 : Math.floorMod((int) Math.round((Math.atan2(my, mx) + Math.PI / 2) / (Math.PI * 2) * N), N);
		if (now != chosen) {
			chosen = now;
			if (now >= 0) Sounds.play("hover");
		}
		d.fade(in);
		float r = Math.max(92, N * 10.6F) * (0.86F + 0.14F * in);
		d.circle(cx, cy, r + 34, 0xB80B0B0D);
		d.circle(cx, cy, 30, 0xFF101013);
		for (int i = 0; i < N; i++) {
			double a = Math.PI * 2 * i / N - Math.PI / 2;
			float hot = anim.to("e" + i, i == chosen ? 1 : 0, 18), x = cx + (float) Math.cos(a) * r, y = cy + (float) Math.sin(a) * r, half = 29 + hot * 4;
			String name = Emotes.Emote.values()[i].title;
			d.rect(x - half, y - 14 - hot * 2, half * 2, 28 + hot * 4, 9, Theme.mix(0xFF1A1A1E, 0xFFF4F4F6, hot));
			d.textCenter(hot > 0.5F ? Type.SMALL_STRONG : Type.SMALL, name, x, y - Type.SMALL.cap() / 2, Theme.mix(0xFFD8D8DE, 0xFF0C0C0D, hot));
			// A line from the middle to what you point at.
			if (hot > 0.05F) d.path(1.6F, Theme.alpha(Theme.primary(), hot), cx + (float) Math.cos(a) * 32, cy + (float) Math.sin(a) * 32, cx + (float) Math.cos(a) * (r - 20), cy + (float) Math.sin(a) * (r - 20));
		}
		d.textCenter(Type.SMALL, chosen < 0 ? "Emotes" : "Let go", cx, cy - Type.SMALL.cap() / 2, chosen < 0 ? 0xFF8C8C95 : 0xFFFFFFFF);
		d.fade(1);
		d.flush();
		if (!Modules.held(key)) {
			int pick = chosen;
			minecraft.gui.setScreen(null);
			if (pick >= 0) {
				Emotes.play(Emotes.Emote.values()[pick]);
				Sounds.play("success");
			}
		}
	}
}
