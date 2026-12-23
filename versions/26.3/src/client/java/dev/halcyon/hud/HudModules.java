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
		element(new Watermark());
		element(new Pill("Time", "The clock on your wall", "clock", 0.0735, 0, () -> java.time.LocalTime.now().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss"))));
		element(new Pill("FPS", "Frames per second", "fps", 0, 0.05, () -> mc.getFps() + " fps"));
		element(new Pill("Latency", "How long the server takes to answer", "ping", 0.0745, 0.05, () -> ping() + " ms"));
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
	}

	public static void render(GuiGraphicsExtractor graphics, float partial) {
		Draw d = Draw.on(graphics);
		if (crosshair.enabled() && mc.options.getCameraType().isFirstPerson() && mc.gui.screen() == null) crosshair.draw(d);
		VisualModules.overlay(d, partial);
		if (mc.gui.screen() instanceof dev.halcyon.gui.UiScreen || mc.debugEntries.isOverlayVisible()) return;
		for (HudElement e : ELEMENTS) {
			if (!e.enabled()) continue;
			e.frame();
			e.draw(d, e.x(d.width()), e.y(d.height()), false);
		}
	}

	// ---- pieces ----

	private static int ping() {
		PlayerInfo self = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(mc.player.getUUID());
		return mc.isLocalServer() || self == null ? 0 : self.getLatency();
	}

	private static float mid(float center, Type type) {
		return center - type.cap() / 2;
	}

	static final class Watermark extends HudElement {
		Watermark() {
			super("Watermark", "The name and mark", true, 0, 0);
			height = 20;
		}

		@Override
		public void draw(Draw d, float x, float y, boolean preview) {
			width = 34 + Type.LOGO_SMALL.width(Halcyon.NAME);
			card(d, x, y, width, height, 6);
			Svg.draw(d, "logo", x + 7, y + 4, 12, (u, v) -> Theme.at(u));
			d.text(Type.LOGO_SMALL, Halcyon.NAME, x + 25, mid(y + 10, Type.LOGO_SMALL), 0xFFFFFFFF);
		}
	}

	/** One icon, one value. */
	static final class Pill extends HudElement {
		private final String icon;
		private final java.util.function.Supplier<String> value;

		Pill(String name, String about, String icon, double x, double y, java.util.function.Supplier<String> value) {
			super(name, about, true, x, y);
			this.icon = icon;
			this.value = value;
			height = 20;
		}

		@Override
		public void draw(Draw d, float x, float y, boolean preview) {
			String s = value.get();
			// The width eases so changing digits do not make it twitch.
			width = anim.to("w", 30 + Type.BODY.width(s), 14);
			card(d, x, y, width, height, 6);
			Svg.draw(d, icon, x + 7, y + 5, 10, accent());
			d.text(Type.BODY, s, x + 22, mid(y + 10, Type.BODY), Palette.TEXT);
		}
	}

	private static int accent() {
		return Theme.mix(Theme.primary(), 0xFFFFFFFF, 0.15F);
	}

	/** Where the server says it is, read from its address, and how far away that feels. */
	static final class Region extends HudElement {
		Region() {
			super("Region", "Flag, region and ping of the server", true, 0.5, 0.02);
			height = 20;
		}

		private static String[] where() {
			if (mc.isLocalServer() || mc.getCurrentServer() == null) return new String[] {"", "Singleplayer", ""};
			String host = mc.getCurrentServer().ip.toLowerCase(java.util.Locale.ROOT).split(":")[0];
			for (String part : host.split("[.\\-_0-9]+")) {
				String[] hit = switch (part) {
					case "eu", "europe" -> new String[] {"eu", "Europe", ""};
					case "de", "fra", "frankfurt" -> new String[] {"de", "EU Central", ""};
					case "fr", "par", "paris" -> new String[] {"fr", "EU West", ""};
					case "nl", "ams" -> new String[] {"nl", "EU West", ""};
					case "pl", "waw" -> new String[] {"pl", "EU East", ""};
					case "na", "us", "usa", "east", "west", "nyc", "dallas", "chicago" -> new String[] {"us", part.equals("east") ? "US East" : part.equals("west") ? "US West" : "North America", ""};
					case "as", "asia", "sg", "jp", "tokyo" -> new String[] {"as", "Asia", ""};
					case "au", "oce", "syd" -> new String[] {"au", "Oceania", ""};
					default -> null;
				};
				if (hit != null) return hit;
			}
			return new String[] {"", host, ""};
		}

		@Override
		public void draw(Draw d, float x, float y, boolean preview) {
			String[] at = where();
			String name = Type.STRONG.fit(at[1], 110), ms = ping() + " ms";
			width = 40 + Type.STRONG.width(name) + Type.SMALL.width(ms) + 6;
			card(d, x, y, width, height, 6);
			if (at[0].isEmpty()) Svg.draw(d, "server", x + 7, y + 5, 10, accent());
			else flag(d, at[0], x + 7, y + 6);
			d.text(Type.STRONG, name, x + 25, mid(y + 10, Type.STRONG), Palette.TEXT);
			d.textRight(Type.SMALL, ms, x + width - 8, mid(y + 10, Type.SMALL), ping() < 60 ? 0xFF6FD698 : ping() < 130 ? 0xFFF0C368 : 0xFFF08A8A);
		}

		private static void flag(Draw d, String code, float x, float y) {
			int[] rows = switch (code) {
				case "de" -> new int[] {0xFF1A1A1A, 0xFFD9202B, 0xFFF5C400};
				case "nl" -> new int[] {0xFFB02231, 0xFFFFFFFF, 0xFF24468E};
				case "pl" -> new int[] {0xFFFFFFFF, 0xFFD5213D};
				case "us" -> new int[] {0xFFB5283B, 0xFFFFFFFF, 0xFFB5283B, 0xFFFFFFFF, 0xFFB5283B};
				default -> new int[] {code.equals("as") ? 0xFFD8343A : 0xFF1F3F94};
			};
			if (code.equals("fr")) {
				d.rect(x, y, 4, 8, 1, 0xFF24409A);
				d.rect(x + 4, y, 4, 8, 0, 0xFFFFFFFF);
				d.rect(x + 8, y, 4, 8, 1, 0xFFD42A3A);
				return;
			}
			float h = 8F / rows.length;
			for (int i = 0; i < rows.length; i++) d.rect(x, y + i * h, 12, h, i == 0 || i == rows.length - 1 ? 0.8F : 0, rows[i]);
			if (code.equals("us")) d.rect(x, y, 5.5F, 4.8F, 0.8F, 0xFF2B3A78);
			if (code.equals("eu")) for (int i = 0; i < 8; i++) d.circle(x + 6 + (float) Math.sin(i * Math.PI / 4) * 2.6F, y + 4 + (float) Math.cos(i * Math.PI / 4) * 2.6F, 0.55F, 0xFFFFD83D);
			if (code.equals("as")) d.circle(x + 6, y + 4, 2, 0xFFFFE08A);
			if (code.equals("au")) {
				d.circle(x + 3.4F, y + 5.4F, 0.9F, 0xFFFFFFFF);
				d.circle(x + 9, y + 2.2F, 0.6F, 0xFFFFFFFF);
				d.circle(x + 9, y + 5.8F, 0.6F, 0xFFFFFFFF);
			}
		}
	}

	/** Card with a title row and lines that glide in and out. */
	private abstract static class Table extends HudElement {
		private final String title, icon;
		private final java.util.LinkedHashMap<String, String[]> rows = new java.util.LinkedHashMap<>();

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
			java.util.Map<String, String[]> now = new java.util.LinkedHashMap<>();
			fill(now, preview);
			rows.putAll(now);
			float base = d.fade(), all = anim.to("all", now.isEmpty() && !preview ? 0 : 1, 14), h = 22, wide = 104;
			for (var r : rows.entrySet()) {
				h += 15 * anim.from("r" + r.getKey(), 0, now.containsKey(r.getKey()) ? 1 : 0, 15);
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
				float k = anim.from("r" + r.getKey(), 0, now.containsKey(r.getKey()) ? 1 : 0, 0);
				if (k < 0.02F && !now.containsKey(r.getKey())) {
					anim.forget("r" + r.getKey());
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
				String time = e.isInfiniteDuration() ? "∞" : String.format("%02d:%02d", s / 60, s % 60);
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
		private final Setting.Choice letters = choice("Font", "", 0, "Inter", "Veyra");
		private final Setting.Choice size = choice("Size", "", 1, "Small", "Medium", "Large");

		Active() {
			super("Array List", "Everything that is switched on, in a moving gradient", true, 1, 0);
		}

		private Type type() {
			boolean own = letters.is("Veyra");
			return switch (size.index) {
				case 0 -> own ? Type.LOGO_SMALL : Type.STRONG;
				case 1 -> own ? Type.LOGO_LIST : Type.LIST;
				default -> own ? Type.LOGO : Type.TITLE;
			};
		}

		@Override
		public void draw(Draw d, float x, float y, boolean preview) {
			Type type = type();
			List<Module> shown = new ArrayList<>();
			for (Module m : Modules.all()) {
				if (m.category == Category.HUD || m == Modules.spar || !looks.on && (m.category == Category.VISUALS || m.category == Category.AMBIENCE || m.category == Category.SPEED || m.category == Category.COSMETICS)) continue;
				if (m.enabled() && m.remembered() || anim.from(m.name, 0, 0, 11) > 0.01F || preview && shown.size() < 5) shown.add(m);
			}
			shown.sort(Comparator.comparingDouble(m -> -span(m, type)));
			boolean right = onRight();
			int n = shown.size();
			float row = type.cap() + 6.5F, pad = 6, edge = right ? x + width : x, top = y, widest = 60, base = d.fade();
			float[] ends = new float[n + 1], wide = new float[n], show = new float[n];
			ends[0] = y;
			for (int i = 0; i < n; i++) {
				Module m = shown.get(i);
				float k = anim.from(m.name, 0, m.enabled() && m.remembered() || preview ? 1 : 0, 11), room = k * k * (3 - 2 * k);
				show[i] = k;
				// A row grows out of the edge while it opens, so the outline flows instead of jumping.
				wide[i] = (span(m, type) + pad * 2) * (0.55F + 0.45F * room);
				ends[i + 1] = ends[i] + row * room;
				widest = Math.max(widest, wide[i]);
			}
			float end = ends[n];
			if (n > 0 && end - top > 1) {
				float r = Math.min(round.f(), (end - top) / 2);
				Draw.Side near = v -> corner(v, top, end, r), far = v -> outline(v, ends, wide, r) - corner(v, top, end, r);
				if (back.on) {
										if (right) d.silhouette(top, end, v -> edge - far.at(v), v -> edge - near.at(v), 0xF80C0C0D);
					else d.silhouette(top, end, v -> edge + near.at(v), v -> edge + far.at(v), 0xF80C0C0D);
				}
			}
			for (int i = 0; i < n; i++) {
				Module m = shown.get(i);
				float in = Math.max(0, show[i] * 1.6F - 0.6F), mid = (ends[i] + ends[i + 1]) / 2, at = (mid - top) / 130 * spread.f(), side = pad;
				in = in * in * (3 - 2 * in);
				float left = (right ? edge - side - span(m, type) : edge + side) + (1 - in) * 12 * (right ? 1 : -1);
				d.fade(base * in);
				if (!back.on) d.text(type, m.name, left + 0.6F, mid(mid, type) + 0.8F, 0x80000000);
				d.text(type, m.name, left, mid(mid, type), (u, v) -> tint.at(at + u * 0.20F * spread.f()));
				if (!m.status().isEmpty()) d.text(plain(), m.status(), left + type.width(m.name) + 4, mid(mid, plain()), 0xFFFFFFFF);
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
			return new Type[] {Type.BODY, Type.LIST_PLAIN, Type.LIST_LARGE}[size.index];
		}

		private float span(Module m, Type type) {
			return type.width(m.name) + (m.status().isEmpty() ? 0 : plain().width(m.status()) + 4);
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
			String hp = String.format(java.util.Locale.ROOT, "%.1f", health);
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
				d.graphics().item(new ItemStack(ITEMS[i]), 0, 0);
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
