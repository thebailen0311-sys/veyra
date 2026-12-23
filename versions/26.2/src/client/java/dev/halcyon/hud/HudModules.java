package dev.halcyon.hud;

import dev.halcyon.Halcyon;
import dev.halcyon.bot.SparManager;
import dev.halcyon.core.Category;
import dev.halcyon.core.Module;
import dev.halcyon.core.Modules;
import dev.halcyon.core.Setting;
import dev.halcyon.core.Theme;
import dev.halcyon.gui.LayoutScreen;
import dev.halcyon.gui.Palette;
import dev.halcyon.render.Draw;
import dev.halcyon.render.Svg;
import dev.halcyon.render.Type;
import dev.halcyon.visual.VisualModules;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public final class HudModules {
	private static final Minecraft mc = Minecraft.getInstance();
	private static final List<HudElement> ELEMENTS = new ArrayList<>();
	public static Crosshair crosshair;
	public static HudElement effects;

	private HudModules() {
	}

	public static void register() {
		Modules.add(new dev.halcyon.gui.Menu());
		Modules.add(new Frost());
		element(new Watermark());
		element(new Pill("Time", "The clock on your wall", "clock", 0.0735, 0, HudModules::clock));
		element(new Pill("FPS", "Frames per second", "fps", 0, 0.05, () -> mc.getFps() + " fps"));
		element(new Pill("Latency", "How long the server takes to answer", "ping", 0.0745, 0.05, () -> ping() + " ms"));
		element(new Pill("TPS", "How fast the server runs; 20 is full speed", "server", 0.5, 0.05, () -> Tps.text()));
		element(new Region());
		element(new Hotkeys());
		element(effects = new Effects());
		element(new Active());
		element(new Toasts());
		element(new TargetCard());
		element(new dev.halcyon.visual.Extras.Combo());
		element(new Supplies());
		element(new Keys());
		element(new Score());
		crosshair = Modules.add(new Crosshair());
	}

	private static void element(HudElement e) {
		ELEMENTS.add(Modules.add(e));
	}

	public static List<HudElement> elements() {
		return ELEMENTS;
	}

	public static void tick() {
		Where.tick();
	}

	public static void render(GuiGraphicsExtractor graphics, float partial) {
		Draw d = Draw.on(graphics);
		if (crosshair.enabled() && mc.options.getCameraType().isFirstPerson() && mc.gui.screen() == null) crosshair.draw(d);
		VisualModules.overlay(d, partial);
		if (!dev.halcyon.gui.Menu.hides(mc.gui.screen()) && !mc.debugEntries.isOverlayVisible()) {
			for (HudElement e : ELEMENTS) {
				if (!e.enabled()) continue;
				e.frame();
				e.draw(d, e.x(d.width()), e.y(d.height()), false);
			}
		}
		d.flush();
	}

	// ---- pieces ----

	private static int ping() {
		PlayerInfo self = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(mc.player.getUUID());
		return mc.isLocalServer() || self == null ? 0 : self.getLatency();
	}

	private static final java.time.format.DateTimeFormatter CLOCK = java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss");
	private static long second;
	private static String clock = "";

	/** Written out once a second, not once a frame. */
	private static String clock() {
		long now = System.currentTimeMillis() / 1000;
		if (now != second) clock = java.time.LocalTime.now().format(CLOCK);
		second = now;
		return clock;
	}

	/** One digit after the point. */
	private static String tenth(float v) {
		int t = Math.round(v * 10);
		return t / 10 + "." + t % 10;
	}

	private static String two(int n) {
		return n < 10 ? "0" + n : Integer.toString(n);
	}

	private static float mid(float center, Type type) {
		return center - type.cap() / 2;
	}

	static final class Watermark extends HudElement {
		private final Setting.Toggle you = toggle("Your name", "", true);
		private final Setting.Toggle frames = toggle("Frames", "", true);

		Watermark() {
			super("Watermark", "Name, player and frame rate in one bar", true, 0.5, 0);
			height = 20;
		}

		@Override
		public void draw(Draw d, float x, float y, boolean preview) {
			String who = mc.getUser().getName(), fps = Integer.toString(mc.getFps());
			float logo = 25 + Type.STRONG.width(Halcyon.NAME), name = you.on ? 26 + Type.BODY.width(who) : 0, rate = frames.on ? 27 + anim.to("fps", Type.BODY.width(fps), 14) + Type.SMALL.width("fps") : 0;
			width = logo + 6 + name + rate + (name + rate > 0 ? 5 : 0);
			card(d, x, y, width, height, 8);
			d.rect(x + 3, y + 3, logo, 14, 5, 0xFFF6F6F8);
			Svg.draw(d, "logo", x + 7, y + 5, 10, 0xFF0C0C0D);
			d.text(Type.STRONG, Halcyon.NAME, x + 20, mid(y + 10, Type.STRONG), 0xFF0C0C0D);
			float cx = x + logo + 13;
			if (you.on) {
				d.circle(cx + 3.5F, y + 7.6F, 2.1F, 0xFFE8E8EC);
				d.rect(cx, y + 10.6F, 7, 4, 2, 0xFFE8E8EC);
				d.text(Type.BODY, who, cx + 11, mid(y + 10, Type.BODY), 0xFFFFFFFF);
				cx += name;
			}
			if (frames.on) {
				Svg.draw(d, "fps", cx, y + 5.5F, 9, 0xFFE8E8EC);
				d.text(Type.BODY, fps, cx + 13, mid(y + 10, Type.BODY), 0xFFFFFFFF);
				d.text(Type.SMALL, "fps", cx + 14 + Type.BODY.width(fps), mid(y + 10.4F, Type.SMALL), Palette.FAINT);
			}
		}
	}

	/** One icon, one value. */
	static final class Pill extends HudElement {
		private final String icon;
		private final java.util.function.Supplier<String> value;

		Pill(String name, String about, String icon, double x, double y, java.util.function.Supplier<String> value) {
			super(name, about, name.equals("TPS"), x, y);
			this.icon = icon;
			this.value = value;
			height = 20;
		}

		@Override
		public void draw(Draw d, float x, float y, boolean preview) {
			String all = value.get(), s = all.split(" ")[0], unit = all.length() > s.length() ? all.substring(s.length() + 1) : "";
			// The width eases so changing digits do not make it twitch.
			width = anim.to("w", 31 + Type.BODY.width(s) + (unit.isEmpty() ? 0 : 1 + Type.SMALL.width(unit)), 14);
			card(d, x, y, width, height, 8);
			Svg.draw(d, icon, x + 8, y + 5.5F, 9, 0xFFE8E8EC);
			d.text(Type.BODY, s, x + 22, mid(y + 10, Type.BODY), 0xFFFFFFFF);
			if (!unit.isEmpty()) d.text(Type.SMALL, unit, x + 23 + Type.BODY.width(s), mid(y + 10.4F, Type.SMALL), Palette.FAINT);
		}
	}

	private static int accent() {
		return Theme.mix(Theme.primary(), 0xFFFFFFFF, 0.15F);
	}

	/** The region you play in with its flag, and how far away it feels. */
	static final class Region extends HudElement {
		private static final String[] CODES = {"", "de", "nl", "gb", "pl", "fi", "us", "us", "us", "sg", "jp", "au", "br"};
		private final Setting.Choice pick = choice("Region", "Auto reads the tab list, the sidebar and the address. Pick it yourself when a server hides it", 0,
			"Auto", "EU Central", "EU West", "UK", "EU East", "EU North", "US East", "US Central", "US West", "Asia", "Japan", "Oceania", "South America");

		Region() {
			super("Region", "Region and flag of where you play, with your ping", true, 0.5, 0.1);
			height = 20;
		}

		@Override
		public void draw(Draw d, float x, float y, boolean preview) {
			Where.Place at = pick.index == 0 ? Where.get() : new Where.Place(CODES[pick.index], pick.get(), "");
			if (preview && at == Where.HOME) at = new Where.Place("de", "EU Central", "#53");
			String ms = Integer.toString(ping());
			float name = Type.STRONG.width(at.name()), shard = at.shard().isEmpty() ? 0 : 3 + Type.BODY.width(at.shard()), num = Type.STRONG.width(ms), unit = Type.SMALL.width("ms");
			boolean away = at != Where.HOME;
			width = 27 + name + shard + (away ? 16 + num + 1 + unit : 0) + 9;
			card(d, x, y, width, height, 8);
			if (at.flag().isEmpty()) Svg.draw(d, "server", x + 8, y + 5, 10, 0xFFE8E8EC);
			else flag(d, at.flag(), x + 8, y + 5.5F);
			float mid = mid(y + 10, Type.STRONG);
			d.text(Type.STRONG, at.name(), x + 27, mid, 0xFFFFFFFF);
			if (shard > 0) d.text(Type.BODY, at.shard(), x + 30 + name, mid, Palette.FAINT);
			if (!away) return;
			d.text(Type.STRONG, ms, x + width - 10 - unit - num, mid, 0xFFFFFFFF);
			d.text(Type.SMALL, "ms", x + width - 9 - unit, mid(y + 10.4F, Type.SMALL), Palette.FAINT);
		}

		/** Thirteen by nine, with soft corners. */
		private static void flag(Draw d, String code, float x, float y) {
			float w = 13, h = 9;
			int[] rows = switch (code) {
				case "de" -> new int[] {0xFF17171A, 0xFFDD1F2B, 0xFFFFCB10};
				case "nl" -> new int[] {0xFFB3202F, 0xFFF6F6F8, 0xFF25478F};
				case "pl" -> new int[] {0xFFF6F6F8, 0xFFD6203C};
				case "us" -> new int[] {0xFFB8273B, 0xFFF6F6F8, 0xFFB8273B, 0xFFF6F6F8, 0xFFB8273B};
				case "sg" -> new int[] {0xFFE12B3C, 0xFFF6F6F8};
				case "fi", "jp" -> new int[] {0xFFF6F6F8};
				case "br" -> new int[] {0xFF179A48};
				default -> new int[] {0xFF1D3C92};
			};
			if (code.equals("fr")) {
				d.rect(x, y, w, h, 2, 0xFFF6F6F8);
				d.rect(x, y, 6, h, 2, 0xFF24409A);
				d.rect(x + 4.4F, y, 4.2F, h, 0, 0xFFF6F6F8);
				d.rect(x + 8.6F, y, 4.4F, h, 2, 0xFFDA2B3B);
				return;
			}
			// First and last row round the corners, the ones between hide the seam.
			int n = rows.length;
			float each = h / n;
			d.rect(x, y, w, n == 1 ? h : each + 2, 2, rows[0]);
			if (n > 1) d.rect(x, y + h - each - 2, w, each + 2, 2, rows[n - 1]);
			for (int i = 1; i < n - 1; i++) d.rect(x, y + i * each, w, each, 0, rows[i]);
			if (n == 2) d.rect(x, y + each, w, 2, 0, rows[1]);
			switch (code) {
				case "us" -> d.rect(x, y, 6, 5, 1.8F, 0xFF2A3A7C);
				case "fi" -> {
					d.rect(x, y + 3.4F, w, 2.2F, 0, 0xFF1F4C9A);
					d.rect(x + 3.6F, y, 2.2F, h, 0, 0xFF1F4C9A);
				}
				case "jp" -> d.circle(x + w / 2, y + h / 2, 2.5F, 0xFFD0203A);
				case "sg" -> d.circle(x + 3.2F, y + 2.4F, 1.3F, 0xFFF6F6F8);
				case "br" -> {
					d.circle(x + w / 2, y + h / 2, 3.4F, 0xFFFFD61E);
					d.circle(x + w / 2, y + h / 2, 2, 0xFF1F3F94);
				}
				case "gb" -> {
					d.rect(x, y + 3, w, 3, 0, 0xFFF6F6F8);
					d.rect(x + 5, y, 3, h, 0, 0xFFF6F6F8);
					d.rect(x, y + 3.7F, w, 1.6F, 0, 0xFFD0203A);
					d.rect(x + 5.7F, y, 1.6F, h, 0, 0xFFD0203A);
				}
				case "eu" -> {
					for (int i = 0; i < 8; i++) d.circle(x + w / 2 + (float) Math.sin(i * Math.PI / 4) * 2.8F, y + h / 2 + (float) Math.cos(i * Math.PI / 4) * 2.8F, 0.6F, 0xFFFFD83D);
				}
				case "au" -> {
					d.circle(x + 3.6F, y + 6, 1, 0xFFFFFFFF);
					d.circle(x + 9.6F, y + 2.4F, 0.7F, 0xFFFFFFFF);
					d.circle(x + 9.6F, y + 6.4F, 0.7F, 0xFFFFFFFF);
				}
				default -> {
				}
			}
		}
	}

	/** Card with a title row and lines that glide in and out. */
	private abstract static class Table extends HudElement {
		private final String title, icon;
		private final java.util.LinkedHashMap<String, String[]> rows = new java.util.LinkedHashMap<>();
		private final java.util.Map<String, String[]> now = new java.util.LinkedHashMap<>();
		private final dev.halcyon.gui.Anim lines = new dev.halcyon.gui.Anim();
		private long filled;

		Table(String name, String about, String title, String icon, double x, double y) {
			super(name, about, true, x, y);
			this.title = title;
			this.icon = icon;
			width = 104;
		}

		abstract void fill(java.util.Map<String, String[]> into, boolean preview);

		/** Room for a small picture before the text. */
		float picture(Draw d, String key, float x, float y) {
			return 0;
		}

		@Override
		public void draw(Draw d, float x, float y, boolean preview) {
			// What it lists changes with the game's ticks, so asking more often than that is wasted.
			long time = System.nanoTime();
			if (preview || time - filled > 25_000_000L) {
				filled = time;
				now.clear();
				fill(now, preview);
				rows.putAll(now);
			}
			lines.frame();
			float base = d.fade(), all = anim.to("all", now.isEmpty() && !preview ? 0 : 1, 14), h = 22, wide = 104;
			for (var r : rows.entrySet()) {
				h += 15 * lines.from(r.getKey(), 0, now.containsKey(r.getKey()) ? 1 : 0, 15);
				wide = Math.max(wide, Type.STRONG.width(r.getValue()[0]) + Type.SMALL.width(r.getValue()[1]) + 40);
			}
			width = anim.to("w", wide, 14);
			height = h + 2;
			if (all < 0.02F) return;
			d.fade(base * all);
			card(d, x, y, width, height, 8);
			Svg.draw(d, icon, x + 8, y + 6, 10, accent());
			d.text(Type.STRONG, title, x + 23, mid(y + 11, Type.STRONG), Palette.TEXT);
			d.clip(x, y, width, height);
			float cy = y + 21;
			for (var it = rows.entrySet().iterator(); it.hasNext();) {
				var r = it.next();
				float k = lines.now(r.getKey());
				if (k < 0.02F && !now.containsKey(r.getKey())) {
					lines.forget(r.getKey());
					it.remove();
					continue;
				}
				d.fade(base * all * k);
				float at = x + 9 + (1 - k) * -8, pic = picture(d, r.getKey(), at, cy + 1.5F);
				d.text(Type.BODY, r.getValue()[0], at + pic, mid(cy + 7, Type.BODY), Palette.TEXT);
				d.textRight(Type.SMALL, r.getValue()[1], x + width - 9, mid(cy + 7, Type.SMALL), Palette.SOFT);
				cy += 15 * k;
			}
			d.unclip();
			d.fade(base);
		}
	}

	static final class Hotkeys extends Table {
		private final Setting.Toggle all = toggle("Show inactive", "", false);

		Hotkeys() {
			super("Hotkeys", "Bound modules that are switched on", "Hotkeys", "keys", 0, 0.118);
		}

		@Override
		void fill(java.util.Map<String, String[]> into, boolean preview) {
			for (Module m : Modules.all()) if (m.key >= 0 && (all.on || m.enabled() && m.remembered())) into.put(m.name, new String[] {m.name, Modules.keyName(m.key)});
			if (into.isEmpty() && preview) into.put("x", new String[] {"Crossbow Cart", "Z"});
		}
	}

	static final class Effects extends Table {
		Effects() {
			super("Effects", "Potion effects and how long they last", "Effects", "potion", 0, 0.29);
		}

		@Override
		void fill(java.util.Map<String, String[]> into, boolean preview) {
			for (var e : mc.player.getActiveEffects()) {
				int s = e.getDuration() / 20;
				String time = e.isInfiniteDuration() ? "∞" : two(s / 60) + ":" + two(s % 60);
				into.put(e.getEffect().getRegisteredName(), new String[] {e.getEffect().value().getDisplayName().getString() + (e.getAmplifier() > 0 ? " " + (e.getAmplifier() + 1) : ""), time});
			}
			if (into.isEmpty() && preview) into.put("x", new String[] {"Strength 2", "01:09"});
		}

		@Override
		float picture(Draw d, String key, float x, float y) {
			var id = net.minecraft.resources.Identifier.tryParse(key);
			var pose = d.graphics().pose();
			if (id == null || key.equals("x")) return 0;
			pose.pushMatrix();
			pose.scale(d.scale);
			pose.translate(x, y);
			pose.scale(11 / 18F);
			d.graphics().blitSprite(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, id.withPrefix("mob_effect/"), 0, 0, 18, 18);
			pose.popMatrix();
			return 15;
		}
	}

	/** All rows form one shape: where a name is shorter than the one above, the outline curves in and out again. */
	static final class Active extends HudElement {
		private final Setting.Toggle looks = toggle("Visuals too", "", false);
		private final Setting.Tint tint = tint("Gradient", "", 0);
		private final Setting.Range spread = range("Spread", "How much gradient fits on the list", 1, 0.2, 3, 0.1, "×");
		private final Setting.Toggle back = toggle("Background", "", true);
		private final Setting.Range round = range("Roundness", "", 7, 2, 9, 0.5, "");
		private final Setting.Choice size = choice("Size", "", 1, "Small", "Medium", "Large");

		Active() {
			super("Array List", "Everything that is switched on, in a moving gradient", true, 1, 0);
		}

		/** One line, measured once a frame. */
		private record Row(Module module, String status, float span) {
		}

		private static final Comparator<Row> WIDEST = (a, b) -> Float.compare(b.span, a.span);
		private final List<Row> shown = new ArrayList<>();
		private final dev.halcyon.gui.Anim edges = new dev.halcyon.gui.Anim();

		private Type type() {
			return switch (size.index) {
				case 0 -> Type.STRONG;
				case 1 -> Type.LIST;
				default -> Type.TITLE;
			};
		}

		@Override
		public void draw(Draw d, float x, float y, boolean preview) {
			Type type = type(), plain = plain();
			shown.clear();
			for (Module m : Modules.all()) {
				if (m.category == Category.HUD || m == Modules.spar || !looks.on && (m.category == Category.VISUALS || m.category == Category.AMBIENCE || m.category == Category.SPEED || m.category == Category.COSMETICS)) continue;
				boolean on = m.enabled() && m.remembered();
				// Twice as fast on the way out.
				if (!on && anim.now(m.name) != 0) anim.from(m.name, 0, 0, 11);
				if (!on && anim.now(m.name) <= 0.01F && !(preview && shown.size() < 5)) continue;
				String status = m.status();
				shown.add(new Row(m, status, type.width(m.name) + (status.isEmpty() ? 0 : plain.width(status) + 4)));
			}
			shown.sort(WIDEST);
			boolean right = onRight();
			int n = shown.size();
			float row = type.cap() + 6.5F, pad = 6, edge = right ? x + width : x, top = y, widest = 60, base = d.fade();
			float[] ends = new float[n + 1], wide = new float[n], show = new float[n];
			ends[0] = y;
			edges.frame();
			float shared = 0;
			for (int i = 0; i < n; i++) {
				Row at = shown.get(i);
				Module m = at.module;
				float k = anim.from(m.name, 0, m.enabled() && m.remembered() || preview ? 1 : 0, 11), room = k * k * (3 - 2 * k);
				show[i] = k;
				// A row grows out of the edge while it opens, so the outline flows instead of jumping.
				// Names of almost the same length share one edge: a step is a whole one or none, never a ridge.
				if (i == 0 || shared - at.span > row * 0.7F) shared = at.span;
				wide[i] = (edges.to(m.name, shared, 14) + pad * 2) * (0.55F + 0.45F * room);
				ends[i + 1] = ends[i] + row * room;
				widest = Math.max(widest, wide[i]);
			}
			float end = ends[n];
			if (n > 0 && end - top > 1) {
				float r = Math.min(round.f(), (end - top) / 2);
				Draw.Side near = v -> corner(v, top, end, r), far = v -> outline(v, ends, wide, r) - corner(v, top, end, r);
				if (back.on) {
					boolean glass = Frost.here();
					if (right) d.silhouette(top, end, v -> edge - far.at(v), v -> edge - near.at(v), glass ? 0xFF08080A : 0xF80C0C0D, glass ? Frost.dark() : -1);
					else d.silhouette(top, end, v -> edge + near.at(v), v -> edge + far.at(v), glass ? 0xFF08080A : 0xF80C0C0D, glass ? Frost.dark() : -1);
				}
			}
			for (int i = 0; i < n; i++) {
				Row line = shown.get(i);
				Module m = line.module;
				float in = Math.max(0, show[i] * 1.6F - 0.6F), mid = (ends[i] + ends[i + 1]) / 2, at = (mid - top) / 130 * spread.f(), side = pad;
				in = in * in * (3 - 2 * in);
				float left = (right ? edge - side - line.span : edge + side) + (1 - in) * 12 * (right ? 1 : -1);
				d.fade(base * in);
				if (!back.on) d.text(type, m.name, left + 0.6F, mid(mid, type) + 0.8F, 0x80000000);
				d.text(type, m.name, left, mid(mid, type), (u, v) -> tint.at(at + u * 0.20F * spread.f()));
				if (!line.status.isEmpty()) d.text(plain, line.status, left + type.width(m.name) + 4, mid(mid, plain), 0xFFFFFFFF);
			}
			d.fade(base);
			width = widest;
			height = Math.max(row, end - top);
		}

		/** How far the round corners at the very top and bottom pull the outline in. */
		private static float corner(float y, float top, float end, float r) {
			float d = Math.max(top + r - y, y - (end - r));
			return d <= 0 ? 0 : r - (float) Math.sqrt(Math.max(0, r * r - d * d));
		}

		/** Width of the shape at a height, with every step between two rows turned into a double curve. */
		private static float outline(float y, float[] ends, float[] wide, float round) {
			int i = 0;
			while (i < wide.length - 1 && y >= ends[i + 1]) i++;
			float w = wide[i];
			if (i + 1 < wide.length) w = step(y, ends[i + 1], wide[i], wide[i + 1], round, ends[i + 1] - ends[i], ends[i + 2] - ends[i + 1], w);
			if (i > 0) w = step(y, ends[i], wide[i - 1], wide[i], round, ends[i] - ends[i - 1], ends[i + 1] - ends[i], w);
			return w;
		}

		private static float step(float y, float at, float above, float below, float round, float highAbove, float highBelow, float w) {
			float gap = above - below, r = Math.min(Math.min(round, Math.abs(gap) / 2), Math.min(highAbove, highBelow) / 2), off = Math.abs(y - at);
			if (r < 0.05F || off >= r) return w;
			float bend = r - (float) Math.sqrt(Math.max(0, r * r - (r - off) * (r - off)));
			return w + (y < at ? -1 : 1) * Math.signum(gap) * bend;
		}

		private Type plain() {
			return size.index == 0 ? Type.BODY : size.index == 1 ? Type.LIST_PLAIN : Type.LIST_LARGE;
		}

	}

	static final class TargetCard extends HudElement {
		private LivingEntity last;

		TargetCard() {
			super("Target", "Face, armour and health of your opponent", true, 0.5, 0.74);
			width = 142;
			height = 40;
		}

		@Override
		public void draw(Draw d, float x, float y, boolean preview) {
			LivingEntity target = VisualModules.opponent();
			if (target == null && preview) target = mc.player;
			if (target != null) {
				if (target != last) {
					anim.forget("health");
					anim.forget("trail");
				}
				last = target;
			}
			float in = anim.from("in", 0, target != null ? 1 : 0, 14), before = d.fade();
			if (last == null || in < 0.02F) return;
			LivingEntity t = last;
			d.fade(before * in);
			y += (1 - in) * 7;
			card(d, x, y, width, height, 7);
			float health = t.getHealth() + t.getAbsorptionAmount(), full = Math.max(t.getMaxHealth(), health), share = Mth.clamp(health / full, 0, 1);
			float now = anim.from("health", share, share, 14), trail = anim.from("trail", share, share, 3.5F), hurt = t.hurtTime / 10F;
			var pose = d.graphics().pose();
			if (t instanceof AbstractClientPlayer player && in > 0.5F) {
				pose.pushMatrix();
				pose.scale(d.scale);
				PlayerFaceExtractor.extractRenderState(d.graphics(), player.getSkin(), Math.round(x + 6), Math.round(y + 6), 28, Theme.mix(0xFFFFFFFF, 0xFFFF7070, hurt));
				pose.popMatrix();
			} else {
				d.rect(x + 6, y + 6, 28, 28, 4, Palette.CONTROL);
				d.textCenter(Type.TITLE, t.getName().getString().substring(0, 1), x + 20, mid(y + 20, Type.TITLE), 0xFFFFFFFF);
			}
			d.text(Type.STRONG, Type.STRONG.fit(t.getName().getString(), width - 48), x + 40, y + 6.5F, Palette.TEXT);
			float ix = x + 39;
			for (var slot : new net.minecraft.world.entity.EquipmentSlot[] {net.minecraft.world.entity.EquipmentSlot.HEAD, net.minecraft.world.entity.EquipmentSlot.CHEST, net.minecraft.world.entity.EquipmentSlot.LEGS,
				net.minecraft.world.entity.EquipmentSlot.FEET, net.minecraft.world.entity.EquipmentSlot.MAINHAND, net.minecraft.world.entity.EquipmentSlot.OFFHAND}) {
				ItemStack stack = t.getItemBySlot(slot);
				if (stack.isEmpty()) d.rect(ix + 2, y + 17, 9, 9, 2.5F, 0x14FFFFFF);
				else if (in > 0.5F) {
					pose.pushMatrix();
					pose.scale(d.scale);
					pose.translate(ix, y + 15);
					pose.scale(0.8F);
					d.graphics().item(stack, 0, 0);
					pose.popMatrix();
				}
				ix += 14;
			}
			String hp = tenth(health);
			float bw = width - 52 - Type.SMALL_STRONG.width("20.0");
			d.rect(x + 40, y + 30.5F, bw, 3.5F, 1.75F, Palette.CONTROL);
			if (trail > now + 0.004F) d.rect(x + 40, y + 30.5F, bw * trail, 3.5F, 1.75F, 0x80FFFFFF);
			d.rect(x + 40, y + 30.5F, Math.max(3.5F, bw * now), 3.5F, 1.75F, (u, v) -> Theme.at(u));
			d.textRight(Type.SMALL_STRONG, hp, x + width - 7, mid(y + 32.2F, Type.SMALL_STRONG), Palette.TEXT);
			d.fade(before);
		}
	}

	static final class Supplies extends HudElement {
		private static final Item[] ITEMS = {Items.TOTEM_OF_UNDYING, Items.ENDER_PEARL, Items.WIND_CHARGE, Items.GOLDEN_APPLE};
		private final ItemStack[] stacks = new ItemStack[ITEMS.length];

		Supplies() {
			super("Supplies", "Totems, pearls, wind charges and apples", true, 0.79, 1);
		}

		@Override
		public void draw(Draw d, float x, float y, boolean preview) {
			int shown = 0;
			int[] counts = new int[ITEMS.length];
			for (int i = 0; i < ITEMS.length; i++) {
				counts[i] = mc.player.getInventory().countItem(ITEMS[i]);
				if (counts[i] > 0 || preview) shown++;
			}
			width = Math.max(1, shown) * 38 + 6;
			height = 24;
			if (shown == 0) return;
			card(d, x, y, width, height, 8);
			float cx = x + 6;
			for (int i = 0; i < ITEMS.length; i++) {
				if (counts[i] == 0 && !preview) continue;
				var pose = d.graphics().pose();
				pose.pushMatrix();
				pose.scale(d.scale);
				pose.translate(cx, y + 4);
				if (stacks[i] == null) stacks[i] = new ItemStack(ITEMS[i]);
				d.graphics().item(stacks[i], 0, 0);
				pose.popMatrix();
				d.text(Type.STRONG, Integer.toString(counts[i]), cx + 18, y + 12 - Type.STRONG.cap() / 2, Palette.TEXT);
				cx += 38;
			}
		}
	}

	static final class Keys extends HudElement {
		Keys() {
			super("Keystrokes", "Movement keys and mouse buttons", false, 0, 0.6);
			width = 76;
			height = 76;
		}

		@Override
		public void draw(Draw d, float x, float y, boolean preview) {
			key(d, mc.options.keyUp, "W", x + 26, y, 24, 24);
			key(d, mc.options.keyLeft, "A", x, y + 26, 24, 24);
			key(d, mc.options.keyDown, "S", x + 26, y + 26, 24, 24);
			key(d, mc.options.keyRight, "D", x + 52, y + 26, 24, 24);
			key(d, mc.options.keyAttack, "LMB", x, y + 52, 37, 24);
			key(d, mc.options.keyUse, "RMB", x + 39, y + 52, 37, 24);
		}

		private void key(Draw d, KeyMapping key, String label, float x, float y, float w, float h) {
			float on = anim.to(label, key.isDown() ? 1 : 0, 26);
			card(d, x, y, w, h, 6);
			d.rect(x, y, w, h, 7, Theme.alpha(0xFFF4F4F6, on));
			d.textCenter(Type.SMALL_STRONG, label, x + w / 2, y + h / 2 - Type.SMALL.cap() / 2, Theme.mix(Palette.SOFT, 0xFF0C0C0D, on));
		}
	}

	static final class Score extends HudElement {
		Score() {
			super("Spar Score", "Rounds won and what the bot is doing", true, 0.5, 0);
		}

		@Override
		public void draw(Draw d, float x, float y, boolean preview) {
			SparManager.View view = SparManager.view();
			float in = anim.from("in", 0, view.active() || preview ? 1 : 0, 12);
			if (in < 0.02F) return;
			String left = Integer.toString(view.wins()), right = Integer.toString(view.losses());
			String plan = view.plan().isEmpty() ? "Waiting" : view.plan();
			width = Math.max(118, Type.SMALL.width(plan) + 84);
			height = 30;
			float before = d.fade();
			d.fade(before * in);
			card(d, x, y, width, height, 9);
			d.text(Type.TITLE, left, x + 12, y + 15 - Type.TITLE.cap() / 2, Theme.primary());
			d.textRight(Type.TITLE, right, x + width - 12, y + 15 - Type.TITLE.cap() / 2, Theme.secondary());
			d.textCenter(Type.SMALL_STRONG, view.name().isEmpty() ? "Sparring" : view.name(), x + width / 2, y + 7, Palette.TEXT);
			d.textCenter(Type.SMALL, plan, x + width / 2, y + 18, Palette.SOFT);
			d.fade(before);
		}
	}

	public static final class Crosshair extends Module {
		private final Setting.Range size = range("Size", "", 4, 2, 10, 0.5, "");
		private final Setting.Range gap = range("Gap", "", 2.5, 0, 8, 0.5, "");
		private final Setting.Range thick = range("Thickness", "", 1.5, 1, 4, 0.5, "");
		private final Setting.Toggle meter = toggle("Attack meter", "Ring that closes as your hit charges", true);
		private final Setting.Toggle color = toggle("Colour on target", "Turns to the accent when a hit would connect", true);
		private final dev.halcyon.gui.Anim anim = new dev.halcyon.gui.Anim();

		Crosshair() {
			super("Crosshair", "Clean lines with an attack meter", Category.HUD, true);
			action("Move HUD", "Drag every piece where you want it", () -> "Open HUD editor", () -> mc.gui.setScreen(new LayoutScreen()));
		}

		void draw(Draw d) {
			anim.frame();
			// Whole pixels at the centre, otherwise thin lines look soft.
			float px = 1 / Draw.unitPixels();
			float cx = Math.round(d.width() / 2 / px) * px, cy = Math.round(d.height() / 2 / px) * px;
			boolean on = mc.hitResult instanceof net.minecraft.world.phys.EntityHitResult hit && hit.getEntity() instanceof LivingEntity;
			float hot = anim.to("hot", on && color.on ? 1 : 0, 24);
			int c = Theme.mix(0xF2FFFFFF, Theme.primary(), hot);
			float charge = mc.player.getAttackStrengthScale(0);
			float open = gap.f() + anim.to("open", (1 - charge) * 2, 26), s = size.f(), t = thick.f();
			float[][] arms = {{cx - open - s, cy - t / 2, s, t}, {cx + open, cy - t / 2, s, t}, {cx - t / 2, cy - open - s, t, s}, {cx - t / 2, cy + open, t, s}};
			for (float[] a : arms) d.rect(a[0] - 0.75F, a[1] - 0.75F, a[2] + 1.5F, a[3] + 1.5F, 0.75F, 0x70000000);
			for (float[] a : arms) d.rect(a[0], a[1], a[2], a[3], 0, c);
			float ring = anim.to("ring", meter.on && charge < 1 ? 1 : 0, 20);
			if (ring > 0.02F) {
				float r = gap.f() + s + 6;
				d.arc(cx, cy, r, 1.6F, 0, 1, (u, v) -> Theme.alpha(0x40FFFFFF, ring));
				d.arc(cx, cy, r, 1.6F, 0, Math.max(0.01F, charge), (u, v) -> Theme.alpha(Theme.at(u), ring));
			}
		}
	}
}
