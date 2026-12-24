package dev.halcyon.gui;

import dev.halcyon.Halcyon;
import dev.halcyon.core.Config;
import dev.halcyon.core.Modules;
import dev.halcyon.core.Setting;
import dev.halcyon.core.Theme;
import dev.halcyon.hud.HudElement;
import dev.halcyon.hud.Sounds;
import dev.halcyon.render.Draw;
import dev.halcyon.render.Svg;
import dev.halcyon.render.Type;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import dev.halcyon.core.GLFW;

/** What all our screens share: the tab bar, mouse handling, controls, and one look. */
public abstract class UiScreen extends Screen {
	private static final String[] TABS = {"Modules", "Keybinds", "ESP Preview", "HUD Editor", "Friends"};
	private static final String[] TAB_ICONS = {"combat", "keys", "visuals", "hud", "friends"};

	protected final Anim anim = new Anim();
	protected float mx, my, shown;
	/** Mouse button waiting to be claimed by whatever is drawn under it, or -1. */
	protected int click = -1;
	protected boolean down, closing;
	protected String query = "";
	protected boolean typing;
	private final int tab;
	private Screen next;
	/** The key setting that takes the next key or button. */
	private Setting.Bind waiting;
	private String hot = "", hotNow = "";
	private Object dragging;
	private float dragX, dragW;
	private int lastTick;
	/** What the pointer rests on, since when, and what there is to say about it. */
	private String tipFor = "", tipNow = "", tipText = "";
	private long tipSince;

	UiScreen(String title, int tab) {
		super(Component.literal(title));
		this.tab = tab;
	}

	abstract void draw(Draw d);

	@Override
	public final boolean isPauseScreen() {
		return false;
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
	}

	@Override
	protected void init() {
		if (shown == 0) Sounds.play("open");
	}

	@Override
	public void onClose() {
		leave(null);
	}

	protected final void leave(Screen to) {
		if (closing) return;
		closing = true;
		next = to;
		if (to == null) Sounds.play("close");
	}

	private boolean writing;

	/** Newer versions send letters only to a screen that asked for them. */
	private void write(boolean on) {
		if (on == writing) return;
		writing = on;
		minecraft.onTextInputFocusChange(this, on);
	}

	@Override
	public void removed() {
		write(false);
		Config.save();
	}

	@Override
	public final void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		anim.frame();
		shown = anim.from("open", 0, closing ? 0 : 1, closing ? 26 : 14);
		if (closing && shown < 0.05F) {
			minecraft.gui.setScreen(next);
			return;
		}
		Draw.size(size());
		try {
			frame(Draw.on(graphics));
		} finally {
			Draw.size(1);
		}
	}

	/** How much larger than usual this screen is drawn. */
	float size() {
		return 1;
	}

	/** Screens with a look of their own leave out the tab bar. */
	boolean bare() {
		return false;
	}

	private void frame(Draw d) {
		var window = minecraft.getWindow();
		mx = (float) (minecraft.mouseHandler.xpos() * window.getGuiScaledWidth() / window.getScreenWidth() / d.scale);
		my = (float) (minecraft.mouseHandler.ypos() * window.getGuiScaledHeight() / window.getScreenHeight() / d.scale);
		d.fade(shown);
		hotNow = tipNow = "";
		if (!closing) d.light(mx, my);
		draw(d);
		d.fade(shown);
		if (!bare()) tabs(d);
		tip(d);
		d.flush();
		if (click >= 0) typing = false;
		write(typing && !closing);
		click = -1;
		if (!hotNow.equals(hot) && !hotNow.isEmpty() && shown > 0.9F) Sounds.play("hover", 0.98F + (hotNow.hashCode() & 7) * 0.006F);
		hot = hotNow;
	}

	/** The ESP preview has nothing to show in the Legit edition. */
	private static boolean offered(int tab) {
		return tab != 2 || !dev.halcyon.core.Edition.LEGIT;
	}

	private void tabs(Draw d) {
		float name = Type.LOGO.width(Halcyon.NAME), w = 38 + name + 12;
		for (int i = 0; i < TABS.length; i++) if (offered(i)) w += Type.BODY.width(TABS[i]) + 31;
		float x = Math.round((d.width() - w) / 2), y = tab == 3 ? d.height() - 74 + (1 - shown) * 16 : 8 - (1 - shown) * 16;
		HudElement.card(d, x, y, w, 26, 13);
		Svg.draw(d, "logo", x + 10, y + 5, 16, (u, v) -> Theme.at(u));
		d.text(Type.LOGO, Halcyon.NAME, x + 32, mid(y + 13, Type.LOGO), 0xFFFFFFFF);
		float cx = x + 38 + name;
		for (int i = 0; i < TABS.length; i++) {
			if (!offered(i)) continue;
			float tw = Type.BODY.width(TABS[i]) + 28;
			float on = anim.to("tab" + i, i == tab ? 1 : hover("tab" + i, cx, y + 4, tw, 18) ? 0.45F : 0, 18);
			int back = Theme.alpha(0xFFF4F4F6, (i == tab ? 1 : 0.16F) * on);
			if (i == tab) d.flow(cx, y + 4, tw, 18, 9, (u, v) -> back);
			else d.rect(cx, y + 4, tw, 18, 9, back);
			Svg.draw(d, TAB_ICONS[i], cx + 7, y + 8, 10, Theme.mix(Palette.SOFT, i == tab ? 0xFF0C0C0D : 0xFFFFFFFF, on));
			d.text(Type.BODY, TABS[i], cx + 21, mid(y + 13, Type.BODY), Theme.mix(Palette.SOFT, i == tab ? 0xFF0C0C0D : 0xFFFFFFFF, on));
			if (pressed(cx, y + 4, tw, 18) && i != tab) {
				Sounds.play("click");
				leave(switch (i) {
					case 0 -> Menu.create();
					case 1 -> new KeysScreen();
					case 2 -> new PreviewScreen();
					case 4 -> new FriendsScreen();
					default -> new LayoutScreen();
				});
			}
			cx += tw + 3;
		}
	}

	// ---- mouse ----

	protected final boolean over(float x, float y, float w, float h) {
		return dragging == null && mx >= x && mx < x + w && my >= y && my < y + h;
	}

	/** Like over, and lets a soft tick sound when the pointer arrives. */
	protected final boolean hover(String id, float x, float y, float w, float h) {
		if (!over(x, y, w, h)) return false;
		hotNow = id;
		return true;
	}

	/** Explains the box after the pointer has rested on it for a moment. */
	protected final void explain(String id, String text, float x, float y, float w, float h) {
		if (text.isEmpty() || !over(x, y, w, h)) return;
		tipNow = id;
		tipText = text;
	}

	private void tip(Draw d) {
		if (!tipNow.equals(tipFor) || down) {
			tipFor = tipNow;
			tipSince = System.currentTimeMillis();
		}
		float in = anim.to("tip", !tipNow.isEmpty() && System.currentTimeMillis() - tipSince > 450 ? 1 : 0, 20);
		if (in < 0.02F || tipNow.isEmpty()) return;
		Type face = bare() ? Type.TEXT : Type.SMALL;
		java.util.List<String> lines = wrap(tipText, 170);
		float w = 0, h = lines.size() * 10 + 9;
		for (String l : lines) w = Math.max(w, face.width(l) + 16);
		float x = Math.max(4, Math.min(d.width() - w - 4, mx + 9)), y = my + 14 + h > d.height() - 4 ? my - h - 6 : my + 14, base = d.fade();
		d.fade(base * in);
		d.rect(x, y, w, h, 6, 0xFF1E1E22);
		d.border(x, y, w, h, 6, 0.75F, 0x28FFFFFF);
		for (int i = 0; i < lines.size(); i++) d.text(face, lines.get(i), x + 8, mid(y + 9.5F + i * 10, face), 0xFFD6D6DC);
		d.fade(base);
	}

	/** True once when the button was pressed inside the box this frame. */
	protected final boolean pressed(float x, float y, float w, float h, int button) {
		if (click != button || !over(x, y, w, h)) return false;
		click = -1;
		return true;
	}

	protected final boolean pressed(float x, float y, float w, float h) {
		return pressed(x, y, w, h, 0);
	}

	/** Share along a track while the mouse holds it, or NaN. */
	protected final float drag(Object id, float x, float y, float w, float h, float trackX, float trackW) {
		if (pressed(x, y, w, h)) {
			dragging = id;
			dragX = trackX;
			dragW = trackW;
		}
		return id.equals(dragging) ? Math.max(0, Math.min(1, (mx - dragX) / dragW)) : Float.NaN;
	}

	/** Which dot of a delay the mouse has, or would take. */
	protected final Object grip(dev.halcyon.core.Setting.Range r, float x, float w) {
		if (dragging(r) || !r.random) return r;
		if (dragging(r.upper)) return r.upper;
		double at = (mx - x) / w, low = r.fraction(), high = r.fraction(true);
		return Math.abs(at - high) < Math.abs(at - low) || low == high && at > low ? r.upper : r;
	}

	protected final boolean dragging() {
		return dragging != null;
	}

	protected final void listen(Setting.Bind to) {
		waiting = to;
	}

	protected final boolean listening(Setting.Bind to) {
		return waiting == to;
	}

	/** Whether a key setting is listening. */
	protected final boolean awaiting() {
		return waiting != null;
	}

	protected static java.util.List<String> wrap(String text, float w) {
		java.util.List<String> lines = new java.util.ArrayList<>();
		String line = "";
		for (String word : text.split(" ")) {
			String next = line.isEmpty() ? word : line + " " + word;
			if (!line.isEmpty() && Type.SMALL.width(next) > w) {
				lines.add(line);
				next = word;
			}
			line = next;
		}
		lines.add(line);
		return lines;
	}

	protected final boolean dragging(Object id) {
		return id.equals(dragging);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
		if (waiting != null) {
			waiting.key = Modules.MOUSE + GLFW.button(event.button());
			waiting = null;
			Sounds.play("on");
			return true;
		}
		if (!closing) click = GLFW.button(event.button());
		down = true;
		return true;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		dragging = null;
		down = false;
		return true;
	}

	// ---- typing ----

	@Override
	public boolean keyPressed(KeyEvent event) {
		int key = GLFW.fromGame(event.key());
		if (waiting != null) {
			boolean clear = key == GLFW.GLFW_KEY_ESCAPE || key == GLFW.GLFW_KEY_DELETE || key == GLFW.GLFW_KEY_BACKSPACE;
			waiting.key = clear ? -1 : key;
			waiting = null;
			Sounds.play(clear ? "off" : "on");
			return true;
		}
		if (typing && key == GLFW.GLFW_KEY_BACKSPACE) {
			if (!query.isEmpty()) query = query.substring(0, query.offsetByCodePoints(query.length(), -1));
			return true;
		}
		if (key == GLFW.GLFW_KEY_ESCAPE && (typing || !query.isEmpty())) {
			typing = false;
			query = "";
			return true;
		}
		if (key == GLFW.GLFW_KEY_ESCAPE || key == GLFW.GLFW_KEY_RIGHT_SHIFT) {
			onClose();
			return true;
		}
		return false;
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		if (!typing || !event.isAllowedChatCharacter() || query.length() > 24) return false;
		query += event.codepointAsString();
		return true;
	}

	protected final boolean matches(String text) {
		return query.isEmpty() || text.toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT));
	}

	// ---- controls ----

	protected static float mid(float center, Type type) {
		return center - type.cap() / 2;
	}

	protected static int accent() {
		return Theme.mix(Theme.primary(), 0xFFFFFFFF, 0.12F);
	}

	protected final void search(Draw d, float x, float y, float w, String hint) {
		float on = anim.to("search", typing ? 1 : hover("search", x, y, w, 20) ? 0.5F : 0, 18);
		d.rect(x, y, w, 20, 10, 0x1AFFFFFF);
		d.border(x, y, w, 20, 10, 0.75F, Theme.mix(0x18FFFFFF, Theme.alpha(accent(), 0.8F), on));
		Svg.draw(d, "search", x + 8, y + 5.5F, 9, Theme.mix(Palette.FAINT, 0xFFFFFFFF, on));
		float end = x + 23;
		if (query.isEmpty() && !typing) d.text(Type.BODY, hint, end, mid(y + 10, Type.BODY), Palette.FAINT);
		else end += d.text(Type.BODY, query, end, mid(y + 10, Type.BODY), 0xFFFFFFFF);
		if (typing && System.currentTimeMillis() / 500 % 2 == 0) d.rect(end + 1, y + 5, 1, 10, 0, accent());
		if (pressed(x, y, w, 20)) {
			click = -1;
			typing = true;
		}
	}

	protected static void pill(Draw d, float x, float y, float on) {
		if (on < 0.02F) d.rect(x, y, 17, 9, 4.5F, Palette.CONTROL);
		else d.flow(x, y, 17, 9, 4.5F, (u, v) -> Theme.mix(Palette.CONTROL, Theme.at(u * 0.5F), on));
		d.circle(x + 4.5F + 8 * on, y + 4.5F, 3, Theme.mix(0xFF75757F, light(Theme.primary()) ? 0xFF0C0C0D : 0xFFFFFFFF, on));
	}

	protected final boolean button(Draw d, String id, String label, float x, float y, float w, float h, boolean strong) {
		float on = anim.to(id, hover(id, x, y, w, h) ? 1 : 0, 18);
		if (strong) d.flow(x, y, w, h, h / 2, (u, v) -> Theme.mix(Theme.at(u * 0.6F), 0xFFFFFFFF, 0.25F * on));
		else d.rect(x, y, w, h, h / 2, Theme.mix(0x1AFFFFFF, 0x34FFFFFF, on));
		int ink = !strong ? Theme.mix(Palette.SOFT, 0xFFFFFFFF, on) : light(Theme.primary()) ? 0xFF111114 : 0xFFFFFFFF;
		d.textCenter(Type.SMALL_STRONG, Type.SMALL_STRONG.fit(label, w - 6), x + w / 2, mid(y + h / 2, Type.SMALL_STRONG), ink);
		if (!pressed(x, y, w, h)) return false;
		Sounds.play("click");
		return true;
	}

	protected static boolean light(int c) {
		return (0.3F * (c >> 16 & 255) + 0.59F * (c >> 8 & 255) + 0.11F * (c & 255)) > 165;
	}

	/** One tick of sound per step, so a drag feels notched. */
	protected final void notch(double value) {
		int now = (int) Math.round(value * 24);
		if (now != lastTick) Sounds.play("slide", 0.9F + (float) value * 0.3F);
		lastTick = now;
	}

	/** Toggles, sliders, choices, colours and buttons. Returns the height of the row. */
	protected final float setting(Draw d, String owner, Setting s, float x, float y, float w, Runnable changed) {
		String id = owner + "/" + s.name;
		if (!(s instanceof Setting.Action)) explain(id, s.hint.isEmpty() && Type.BODY.width(s.name) > w - 40 ? s.name : s.hint, x, y, w, 15);
		switch (s) {
			case Setting.Toggle t -> {
				boolean hot = hover(id, x, y, w, 17);
				d.text(Type.BODY, Type.BODY.fit(t.name, w - 22), x, mid(y + 8.5F, Type.BODY), Theme.mix(Palette.SOFT, 0xFFFFFFFF, anim.to(id + "h", hot || t.on ? 1 : 0, 18)));
				pill(d, x + w - 17, y + 4, anim.to(id, t.on ? 1 : 0, 18));
				if (pressed(x, y, w, 17)) {
					t.on = !t.on;
					Sounds.play("click", t.on ? 1.1F : 0.92F);
					changed.run();
				}
				return 17;
			}
			case Setting.Range r -> {
				d.text(Type.BODY, Type.BODY.fit(r.name, w - 5 - Type.BODY.width(r.text())), x, mid(y + 7, Type.BODY), Palette.TEXT);
				d.textRight(Type.BODY, r.text(), x + w, mid(y + 7, Type.BODY), Palette.TEXT);
				if (r.delay > 0 && pressed(x + w - Type.BODY.width(r.text()), y, Type.BODY.width(r.text()), 11)) {
					r.random = !r.random;
					if (r.random && r.high() <= r.get()) r.dot(true, r.get() + 50);
					Sounds.play("click", r.random ? 1.1F : 0.92F);
					changed.run();
				}
				Object which = r.delay > 0 ? grip(r, x, w) : r;
				float ty = y + 16, to = drag(which, x - 3, y + 11, w + 6, 12, x, w);
				if (!Float.isNaN(to)) {
					if (r.delay > 0) r.dot(which == r.upper, r.min + to * (r.max - r.min));
					else r.set(r.min + to * (r.max - r.min));
					notch(r.fraction(which == r.upper));
					changed.run();
				}
				float part = anim.to(id, (float) r.fraction(), 22), grow = anim.to(id + "!", dragging(r) || hover(id, x - 3, y + 11, w + 6, 12) ? 1 : 0, 18);
				d.rect(x, ty - 0.5F, w, 3, 1.5F, Palette.CONTROL);
				d.flow(x, ty - 0.5F, Math.max(3, w * part), 3, 1.5F, (u, v) -> Theme.at(u * part));
				if (grow > 0.02F) d.glow(x + w * part - 3, ty - 2, 6, 6, 3, 5, Theme.alpha(Theme.at(part), 0.45F * grow));
				if (r.delay > 0 && r.random) d.circle(x + w * anim.to(id + "2", (float) r.fraction(true), 22), ty + 1, dragging(r.upper) ? 4 : 3, 0xFFFFFFFF);
				d.circle(x + w * part, ty + 1, 3 + grow, 0xFFFFFFFF);
				return 24;
			}
			case Setting.Choice c -> {
				d.text(Type.BODY, Type.BODY.fit(c.name, w), x, mid(y + 7, Type.BODY), Palette.TEXT);
				float cx = x, cy = y + 14;
				for (int i = 0; i < c.options.length; i++) {
					float cw = Type.SMALL.width(c.options[i]) + 10;
					if (cx + cw > x + w && cx > x) {
						cx = x;
						cy += 15;
					}
					float on = anim.to(id + i, i == c.index ? 1 : 0, 18), hot = anim.to(id + i + "h", hover(id + i, cx, cy, cw, 13) ? 1 : 0, 18);
					int plain = Theme.mix(0x1AFFFFFF, 0x34FFFFFF, hot);
					if (on < 0.02F) d.rect(cx, cy, cw, 13, 6.5F, plain);
					else d.flow(cx, cy, cw, 13, 6.5F, (u, v) -> Theme.mix(plain, Theme.at(u), on));
					d.text(Type.SMALL, c.options[i], cx + 5, mid(cy + 6.5F, Type.SMALL), Theme.mix(Palette.SOFT, light(Theme.primary()) ? 0xFF111114 : 0xFFFFFFFF, on));
					if (pressed(cx, cy, cw, 13)) {
						c.index = i;
						Sounds.play("click");
						changed.run();
					}
					cx += cw + 3;
				}
				return cy - y + 19;
			}
			case Setting.Tint t -> {
				d.text(Type.BODY, Type.BODY.fit(t.name, w - 39), x, mid(y + 8.5F, Type.BODY), Palette.TEXT);
				float grow = anim.to(id, hover(id, x, y, w, 17) ? 1 : 0, 18);
				d.rect(x + w - 34, y + 3, 34, 11, 5.5F, (u, v) -> t.at(u * 0.5F));
				d.border(x + w - 34, y + 3, 34, 11, 5.5F, 1, Theme.alpha(0xFFFFFFFF, 0.15F + 0.5F * grow));
				if (pressed(x, y, w, 17)) {
					Sounds.play("click");
					pick(t);
				}
				return 18;
			}
			case Setting.Bind b -> {
				boolean on = waiting == b;
				String key = on ? "Press a key" : Modules.keyName(b.key);
				float kw = Type.SMALL.width(key) + 14;
				d.text(Type.BODY, Type.BODY.fit(b.name, w - kw - 5), x, mid(y + 8.5F, Type.BODY), Palette.TEXT);
				d.rect(x + w - kw, y + 1.5F, kw, 14, 7, on ? Theme.primary() : hover(id, x, y, w, 17) ? 0x34FFFFFF : 0x1AFFFFFF);
				d.text(Type.SMALL, key, x + w - kw + 7, mid(y + 8.5F, Type.SMALL), on && light(Theme.primary()) ? 0xFF111114 : 0xFFFFFFFF);
				if (!on && pressed(x, y, w, 17)) {
					waiting = b;
					Sounds.play("click");
				}
				return 18;
			}
			case Setting.Blocks b -> {
				d.text(Type.BODY, Type.BODY.fit(b.name, w - 5 - Type.BODY.width(b.ids.size() + " chosen")), x, mid(y + 8.5F, Type.BODY), Palette.TEXT);
				d.textRight(Type.BODY, b.ids.size() + " chosen", x + w, mid(y + 8.5F, Type.BODY), Palette.SOFT);
				return 17;
			}
			case Setting.Action a -> {
				if (button(d, id, a.label.get(), x, y + 2, w, 16, true)) a.run.run();
				return 22;
			}
			default -> {
				return 0;
			}
		}
	}

	/** A colour setting was clicked. */
	protected void pick(Setting.Tint tint) {
	}
}
