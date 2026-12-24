package dev.halcyon.gui;

import dev.halcyon.Halcyon;
import dev.halcyon.core.Category;
import dev.halcyon.core.Config;
import dev.halcyon.core.Edition;
import dev.halcyon.core.Legit;
import dev.halcyon.core.Module;
import dev.halcyon.core.Modules;
import dev.halcyon.core.Theme;
import dev.halcyon.hud.Sounds;
import dev.halcyon.render.Draw;
import dev.halcyon.render.Svg;
import dev.halcyon.render.Type;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * One panel: where to look on the left, two columns of modules on the right. Left click switches a module, right
 * click takes its card out of the grid and unfolds it into a pane next to the panel.
 */
public final class PanelScreen extends GlassScreen {
	static final float W = 357, H = 256, SIDE = 76.2F, CARD = 135, TALL = 21, STEP = 25;

	private record Page(String title, String icon, Category category, Category under) {
	}

	private static final List<Page> PAGES = pages();
	private static int page;
	private static Module wanted;
	private static String version;

	private float wx, wy, scroll, most;
	/** When the page was turned, so its cards can come in one row after the other. */
	private long turned;
	private String said = "", was = "";
	private long spoke;

	public PanelScreen() {
		super("Modules");
	}

	private static List<Page> pages() {
		List<Page> all = new ArrayList<>();
		List<Category> filled = List.of(Category.filled());
		for (Category c : new Category[] {Category.COMBAT, Category.VISUALS, Category.AMBIENCE, Category.COSMETICS, Category.SPEED, Category.SPAR, Category.HUD}) {
			String name = c.name().toLowerCase(Locale.ROOT);
			boolean child = (c == Category.AMBIENCE || c == Category.COSMETICS) && filled.contains(Category.VISUALS);
			if (filled.contains(c)) all.add(new Page(c.title, c == Category.SPAR ? name : "g/" + name, c, child ? Category.VISUALS : null));
		}
		all.add(new Page("Configs", "g/configs", null, null));
		all.add(new Page("Hud", "g/hud", null, null));
		all.add(new Page("Friends", "friends", null, null));
		if (!Edition.LEGIT) all.add(new Page("Preview", "g/visuals", null, null));
		return all;
	}

	/** Opens on a category, with the settings of a module when one is given. */
	public static void open(Category to, Module module) {
		for (int i = 0; i < PAGES.size(); i++) if (PAGES.get(i).category == to) page = i;
		wanted = module;
	}

	/** Opens on the saved setups. */
	static void configs() {
		for (int i = 0; i < PAGES.size(); i++) if (PAGES.get(i).title.equals("Configs")) page = i;
	}

	@Override
	float[] middle() {
		var s = Draw.size();
		return new float[] {s.w() / 2, s.h() / 2};
	}

	@Override
	float[] searchSpot(Draw d) {
		return new float[] {wx + W / 2, wy - 6.5F};
	}

	@Override
	void base(Draw d) {
		wx = Math.round((d.width() - W) / 2);
		wy = Math.round((d.height() - H) / 2);
		d.smoke(wx, wy, W, H, ROUND, DARK);
		side(d);
		if (PAGES.get(page).category == null) configs(d);
		else modules(d);
		head(d);
		if (wanted != null && shown > 0.9F) {
			Module m = wanted;
			wanted = null;
			unfold(m);
		}
	}

	private static String version() {
		if (version == null) version = net.fabricmc.loader.api.FabricLoader.getInstance().getModContainer("halcyon").map(m -> m.getMetadata().getVersion().getFriendlyString()).orElse("dev");
		return version;
	}

	// ---- left ----

	private void side(Draw d) {
		d.rect(wx + 5.3F, wy + 5.5F, 19.2F, 19.2F, 4.6F, (u, v) -> v < 0.5F ? 0xFF1A181C : 0xFF08080A);
		Svg.draw(d, "logo", wx + 8.4F, wy + 8.6F, 13, (u, v) -> Theme.at(u));
		d.text(Type.NAME, Halcyon.NAME + " Client", wx + 28.8F, mid(wy + 12.4F, Type.NAME), WHITE);
		d.text(Type.NOTE, Type.NOTE.fit("Version: " + version(), 44), wx + 28.8F, mid(wy + 19.2F, Type.NOTE), DIM);
		d.text(Type.LABEL, "FEATURES", wx + 9.1F, mid(wy + 40.9F, Type.LABEL), FAINT);
		Category here = PAGES.get(page).category, group = PAGES.get(page).under != null ? PAGES.get(page).under : here;
		float cy = wy + 51.4F;
		for (int i = 0; i < PAGES.size(); i++) {
			Page p = PAGES.get(i);
			if (p.title.equals("Configs")) {
				cy += 5.2F;
				d.text(Type.LABEL, "OTHER", wx + 9.1F, mid(cy, Type.LABEL), FAINT);
				cy += 10.5F;
			}
			// Parts of a category only show while you are in it, and slide open below it.
			float open = p.under == null ? 1 : anim.to("open" + i, p.under == group ? 1 : 0, 16);
			if (open > 0.02F) entry(d, p, i, cy, open);
			cy += 15.8F * open;
		}
		float fy = wy + H - 20, hot = anim.to("you", hover("you", wx + 4, fy, 66, 17) ? 1 : 0, 18);
		tile(d, wx + 7.6F, fy + 0.6F, 15);
		d.text(Type.NAME, Type.NAME.fit(minecraft.getUser().getName(), 30), wx + 26.5F, mid(fy + 5, Type.NAME), WHITE);
		d.text(Type.NOTE, count() + " on", wx + 26.5F, mid(fy + 11.6F, Type.NOTE), DIM);
		float ax = wx + 58.5F + hot * 1.2F, ay = fy + 8.2F;
		d.path(1, WHITE, ax - 1.1F, ay - 2.2F, ax + 1.1F, ay, ax - 1.1F, ay + 2.2F);
		if (pressed(wx + 4, fy, 66, 17)) profile(wx + 69.6F, wy + H - 43.5F);
	}

	private void entry(Draw d, Page p, int i, float cy, float open) {
		float in = p.under == null ? 0 : 5.6F, x = wx + 5.5F + in, w = 60.5F - in, base = d.fade();
		boolean here = i == page;
		float on = anim.to("side" + i, here ? 1 : 0, 18), hot = anim.to("sideh" + i, open > 0.9F && hover("side" + i, x, cy - 6, w, 12) ? 1 : 0, 18);
		d.fade(base * open);
		d.rect(x, cy - 6, w, 12, 3, Theme.alpha(0x1BFFFFFF, Math.max(on, hot * 0.35F)));
		int ink = Theme.mix(0xFF98939F, 0xFFFFFFFF, Math.max(on, hot * 0.6F));
		Svg.draw(d, p.icon, wx + 9.4F + in, cy - 2.9F, 5.8F, (u, v) -> Theme.mix(ink, Theme.at(u), on));
		d.text(Type.NAME, p.title, wx + 19 + in * 0.98F, mid(cy, Type.NAME), ink);
		d.fade(base);
		if (open < 0.9F || !pressed(x, cy - 6, w, 12)) return;
		Sounds.play("click");
		if (p.title.equals("Hud")) leave(new LayoutScreen());
		else if (p.title.equals("Preview")) leave(new PreviewScreen());
		else if (p.title.equals("Friends")) leave(new FriendsScreen());
		else turn(i);
	}

	private void turn(int to) {
		if (to == page) return;
		page = to;
		scroll = 0;
		anim.set("grid", 0);
		turned = System.nanoTime();
		for (Pane p : panes) p.closing = true;
	}

	/** How far a row of cards has come in after the page was turned. */
	private float arrived(int row) {
		if (turned == 0) return 1;
		float t = (System.nanoTime() - turned) / 1.0E9F - 0.03F - Math.min(row, 9) * 0.026F;
		return t <= 0 ? 0 : t > 0.6F ? 1 : 1 - (float) Math.exp(-15 * t);
	}

	// ---- right ----

	private void head(Draw d) {
		Page p = PAGES.get(page);
		float x = wx + SIDE, y = wy + 5.5F, w = CARD * 2 + 4.1F;
		d.rect(x, y, w, 20.4F, 4, 0xC41A1A1C);
		float in = arrived(0), base = d.fade(), mid = y + 10.3F;
		d.fade(base * in);
		if (in < 1 && shown > 0.998F) d.blur((1 - in) * 2.4F);
		Svg.draw(d, p.icon, x + 4.6F, mid - 3.4F, 6.8F, WHITE);
		float tx = x + 17.4F + d.text(Type.HEAD, p.title, x + 17.4F, mid(mid, Type.HEAD), WHITE);
		d.circle(tx + 5.6F, mid, 0.85F, DIM);
		// What it says changes with what you point at: the old line fades as the new one comes into focus.
		String text = p.category == null ? "Saved setups of everything" : p.category.blurb;
		for (Pane o : panes) if (o.kind == Kind.MODULE && !o.closing) text = ((Module) o.of).description;
		if (pointed != null) text = pointed.description;
		if (!text.equals(said)) {
			was = said;
			said = text;
			spoke = System.nanoTime();
		}
		float k = 1 - (float) Math.exp(-14 * (System.nanoTime() - spoke) / 1.0E9), room = x + w - 24 - tx - 11;
		if (k > 0.99F || was.isEmpty()) d.text(Type.TEXT, Type.TEXT.fit(said, room), tx + 11.5F, mid(mid, Type.TEXT), DIM);
		else {
			d.fade(base * in * (1 - k));
			d.blur(k * 2.4F);
			d.text(Type.TEXT, Type.TEXT.fit(was, room), tx + 11.5F, mid(mid, Type.TEXT), DIM);
			d.fade(base * in * k);
			d.blur((1 - k) * 2.4F);
			d.text(Type.TEXT, Type.TEXT.fit(said, room), tx + 11.5F, mid(mid, Type.TEXT), DIM);
		}
		d.fade(base);
		if (shown > 0.998F) d.blur(0);
		float hot = anim.to("glass", hover("glass", x + w - 18, y + 3, 14, 14) ? 1 : 0, 18);
		Svg.draw(d, "search", x + w - 16, mid - 4, 8, Theme.mix(PLAIN, 0xFFFFFFFF, hot));
		if (pressed(x + w - 20, y + 2, 17, 17)) search();
	}

	private Module pointed;

	/** Left edge and top of a card. */
	private float[] place(int i, float off) {
		return new float[] {wx + SIDE + i % 2 * (CARD + 4.1F), wy + 32 + i / 2 * STEP - off, CARD, TALL};
	}

	private void modules(Draw d) {
		List<Module> all = Modules.in(PAGES.get(page).category);
		float top = wy + 28, room = H - 29.5F;
		most = Math.max(0, (all.size() + 1) / 2 * STEP + 4 - room);
		scroll = Math.max(0, Math.min(most, scroll));
		float off = anim.to("grid", scroll, 18);
		boolean inside = my >= top && my < top + room;
		pointed = null;
		d.clip(wx, top, W, room);
		for (int i = 0; i < all.size(); i++) {
			float[] at = place(i, off);
			if (at[1] + TALL > top && at[1] < top + room) card(d, all.get(i), at, arrived(i / 2), inside);
		}
		d.unclip();
		if (shown > 0.998F) d.blur(0);
	}

	private void card(Draw d, Module m, float[] at, float in, boolean inside) {
		// Its place stays empty for as long as it is out as a pane.
		Pane out = of(m);
		if (out != null) in = Math.min(in, out.closing ? 1 - Math.min(1, out.in * 1.6F) : 0);
		if (in < 0.02F) return;
		float x = at[0], y = at[1] - (1 - in) * 4, base = d.fade();
		boolean hot = inside && hover(m.name, x, y, CARD, TALL);
		if (hot) pointed = m;
		float glow = anim.to("hot" + m.name, hot ? 1 : 0, 18), on = anim.to("on" + m.name, m.enabled() ? 1 : 0, 16);
		d.fade(base * in * (Legit.on() && !m.calm() ? 0.4F : 1));
		if (shown > 0.998F) d.blur((1 - in) * 2.4F);
		d.rect(x, y, CARD, TALL, 4, Theme.mix(0xC41A1A1C, 0xD8252428, glow));
		d.text(Type.NAME, Type.NAME.fit(m.name, CARD - 10), x + 4.4F, mid(y + 7.4F, Type.NAME), (u, v) -> Theme.mix(Theme.mix(BOLD, 0xFFFFFFFF, glow * 0.6F), Theme.at(u), on));
		d.text(Type.NOTE, Type.NOTE.fit(m.description, CARD - 9), x + 4.4F, mid(y + 13.7F, Type.NOTE), DIM);
		d.fade(base);
		if (!inside) return;
		if (pressed(x, y, CARD, TALL)) flip(m);
		else if (pressed(x, y, CARD, TALL, 1) || pressed(x, y, CARD, TALL, 2)) unfold(m);
	}

	private void unfold(Module m) {
		int i = Modules.in(PAGES.get(page).category).indexOf(m);
		float off = anim.to("grid", scroll, 0);
		settings(m, i < 0 ? null : place(i, off), wx + W + 7.5F, wy, H);
		Sounds.play("click");
	}

	private void configs(Draw d) {
		List<String> names = Config.profiles();
		float top = wy + 28, room = H - 29.5F;
		most = Math.max(0, (names.size() + 2) / 2 * STEP + 4 - room);
		scroll = Math.max(0, Math.min(most, scroll));
		float off = anim.to("grid", scroll, 18), base = d.fade();
		boolean inside = my >= top && my < top + room;
		pointed = null;
		d.clip(wx, top, W, room);
		for (int i = 0; i <= names.size(); i++) {
			boolean fresh = i == names.size();
			String name = fresh ? "New config" : names.get(i), about = fresh ? "Saves everything as it is now" : name.equals(Config.profile) ? "Loaded" : "Click to load, right click for more";
			float[] at = place(i, off);
			float in = arrived(i / 2), x = at[0], y = at[1] - (1 - in) * 4;
			if (in < 0.02F || y + TALL < top || y > top + room) continue;
			float glow = anim.to("cfg" + name, inside && hover("cfg" + name, x, y, CARD, TALL) ? 1 : 0, 18);
			d.fade(base * in);
			if (shown > 0.998F) d.blur((1 - in) * 2.4F);
			d.rect(x, y, CARD, TALL, 4, Theme.mix(0xC41A1A1C, 0xD8252428, glow));
			d.text(Type.NAME, Type.NAME.fit(name, CARD - 10), x + 4.4F, mid(y + 7.4F, Type.NAME), (u, v) -> !fresh && name.equals(Config.profile) ? Theme.at(u) : BOLD);
			d.text(Type.NOTE, about, x + 4.4F, mid(y + 13.7F, Type.NOTE), DIM);
			if (!inside) continue;
			if (pressed(x, y, CARD, TALL)) {
				if (fresh) {
					int n = 1;
					while (names.contains("Profile " + n)) n++;
					Config.saveProfile("Profile " + n);
				} else Config.loadProfile(name);
				Sounds.play("success");
			} else if (!fresh && pressed(x, y, CARD, TALL, 1)) config(name, mx - 2, my - 4);
		}
		d.fade(base);
		d.unclip();
		if (shown > 0.998F) d.blur(0);
	}

	@Override
	void reveal(Module m) {
		int before = page;
		for (int i = 0; i < PAGES.size(); i++) if (PAGES.get(i).category == m.category && i != before) turn(i);
		int row = Modules.in(m.category).indexOf(m) / 2;
		scroll = Math.max(0, row * STEP - 100);
		Pane open = of(m);
		if (open == null || open.closing) unfold(m);
	}

	@Override
	void wheel(float amount) {
		scroll -= amount * STEP * 1.5F;
	}
}
