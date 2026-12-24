package dev.halcyon.gui;

import dev.halcyon.core.Theme;
import dev.halcyon.cosmetic.Emotes;
import dev.halcyon.hud.HudElement;
import dev.halcyon.hud.Sounds;
import dev.halcyon.misc.Link;
import dev.halcyon.misc.Social;
import dev.halcyon.render.Draw;
import dev.halcyon.render.Type;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import dev.halcyon.core.GLFW;

/** Friends on the left, what you wrote each other on the right. */
public final class FriendsScreen extends UiScreen {
	private static final int GREEN = 0xFF35C46A, RED = 0xFFE5484D;
	private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm");
	private static UUID chosen;
	/** The name to add, and the message. */
	private final String[] text = {"", ""};
	private int field;
	private float scroll, most, back, far;
	private boolean overChat;
	private UUID sure;

	public FriendsScreen() {
		super("Friends", 4);
	}

	/** Before a world is open there is nothing the other tabs could show. */
	@Override
	boolean bare() {
		return minecraft.level == null;
	}

	private static String status(Link.Friend f) {
		if (f.on()) return f.server().isEmpty() ? "Online" : f.server();
		long m = (System.currentTimeMillis() - f.seen()) / 60000;
		return f.seen() == 0 ? "Offline" : m < 2 ? "Just left" : m < 60 ? "Seen " + m + " min ago" : m < 2880 ? "Seen " + m / 60 + " h ago" : "Seen " + m / 1440 + " days ago";
	}

	/** What somebody on this server is doing, or nothing. */
	private static String emote(Link.Other o) {
		var all = Emotes.Emote.values();
		int e = o == null ? -1 : o.emote % Emotes.TAKE;
		return e < 0 || e >= all.length ? "" : all[e].title;
	}

	@Override
	void draw(Draw d) {
		if (minecraft.level == null) d.rect(0, 0, d.width(), d.height(), 0, (u, v) -> Theme.mix(0xFF0B0B0D, Theme.mix(0xFF0B0B0D, Theme.primary(), 0.22F), v * u));
		Link link = Social.link();
		float w = Math.min(460, d.width() - 24), h = Math.min(290, d.height() - 70), x = Math.round((d.width() - w) / 2), y = Math.max(44, Math.round((d.height() - h) / 2)) + (1 - shown) * 10, side = 172;
		HudElement.card(d, x, y, side, h, 11);
		HudElement.card(d, x + side + 8, y, w - side - 8, h, 11);
		if (link == null || link.state != Link.State.ON) {
			String title = !Social.on() ? "Friends are switched off" : !Social.possible() ? Social.home() ? "Friends are not here yet" : "Friends work on Tide MC" : link != null && link.state == Link.State.REFUSED ? "Could not sign in" : "Connecting…";
			String more = !Social.on() ? "Switch the Friends module on" : !Social.possible() ? Social.home() ? "This server has no GlasuneFriends plugin" : "Join it to see and write to them" : link != null && link.state == Link.State.REFUSED ? link.why : "One moment";
			d.textCenter(Type.STRONG, title, x + side + 8 + (w - side - 8) / 2, y + h / 2 - 12, Palette.TEXT);
			d.textCenter(Type.SMALL, more, x + side + 8 + (w - side - 8) / 2, y + h / 2 + 4, Palette.SOFT);
			d.text(Type.STRONG, "Friends", x + 12, y + 14, Palette.TEXT);
			return;
		}
		if (chosen != null && !link.friends.containsKey(chosen)) chosen = null;
		people(d, link, x, y, side, h);
		chat(d, link, x + side + 8, y, w - side - 8, h);
	}

	private void input(Draw d, int which, String hint, float x, float y, float w) {
		boolean here = typing && field == which;
		float on = anim.to("field" + which, here ? 1 : hover("field" + which, x, y, w, 20) ? 0.5F : 0, 18);
		d.rect(x, y, w, 20, 10, 0x1AFFFFFF);
		d.border(x, y, w, 20, 10, 0.75F, Theme.mix(0x18FFFFFF, Theme.alpha(accent(), 0.8F), on));
		String s = text[which];
		// The end of a long message is what you are writing.
		while (Type.BODY.width(s) > w - 24) s = s.substring(s.offsetByCodePoints(0, 1));
		float end = x + 10;
		if (s.isEmpty() && !here) d.text(Type.BODY, hint, end, mid(y + 10, Type.BODY), Palette.FAINT);
		else end += d.text(Type.BODY, s, end, mid(y + 10, Type.BODY), 0xFFFFFFFF);
		if (here && System.currentTimeMillis() / 500 % 2 == 0) d.rect(end + 1, y + 5, 1, 10, 0, accent());
		if (pressed(x, y, w, 20)) {
			typing = true;
			field = which;
		}
	}

	private void people(Draw d, Link link, float x, float y, float w, float h) {
		input(d, 0, "Add by name", x + 8, y + 8, w - 60);
		if (button(d, "add", "Add", x + w - 48, y + 9, 40, 18, true)) add();
		float top = y + 34, tall = h - 40, cy = top - scroll;
		overChat = !over(x, y, w, h);
		d.clip(x + 4, top, w - 8, tall);
		if (!link.asks.isEmpty()) {
			cy = head(d, "Requests", x, cy);
			for (Link.Friend f : List.copyOf(link.asks.values())) {
				d.text(Type.BODY, Type.BODY.fit(f.name(), w - 100), x + 12, mid(cy + 11, Type.BODY), Palette.TEXT);
				boolean seen = my >= top && my < top + tall;
				if (button(d, "yes" + f.id(), "Accept", x + w - 88, cy + 3, 44, 16, true) && seen) link.accept(f.id());
				if (button(d, "no" + f.id(), "No", x + w - 40, cy + 3, 30, 16, false) && seen) link.remove(f.id());
				cy += 24;
			}
		}
		List<Link.Friend> all = new ArrayList<>(link.friends.values());
		all.sort(Comparator.comparing((Link.Friend f) -> !f.on()).thenComparing(f -> f.name().toLowerCase(java.util.Locale.ROOT)));
		cy = head(d, all.isEmpty() ? "No friends yet" : "Friends  " + all.stream().filter(Link.Friend::on).count() + "/" + all.size(), x, cy);
		for (Link.Friend f : all) {
			String id = "f" + f.id(), doing = emote(link.others.get(f.id()));
			boolean seen = my >= top && my < top + tall, here = f.id().equals(chosen);
			float on = anim.to(id, here ? 1 : seen && hover(id, x + 6, cy, w - 12, 26) ? 0.5F : 0, 18);
			d.rect(x + 6, cy, w - 12, 26, 7, Theme.alpha(0x26FFFFFF, on));
			d.circle(x + 15, cy + 9.5F, 2.6F, f.on() ? GREEN : 0xFF55555E);
			d.text(Type.STRONG, Type.STRONG.fit(f.name(), w - 60), x + 23, mid(cy + 9, Type.STRONG), f.on() ? Palette.TEXT : Palette.SOFT);
			d.text(Type.SMALL, Type.SMALL.fit(doing.isEmpty() ? status(f) : "Emote: " + doing, w - 50), x + 23, mid(cy + 19, Type.SMALL), Palette.FAINT);
			int news = link.unread.getOrDefault(f.id(), 0);
			if (news > 0) {
				d.circle(x + w - 18, cy + 13, 6.5F, Theme.primary());
				d.textCenter(Type.SMALL_STRONG, news > 9 ? "9+" : "" + news, x + w - 18, mid(cy + 13, Type.SMALL_STRONG), light(Theme.primary()) ? 0xFF111114 : 0xFFFFFFFF);
			}
			if (seen && pressed(x + 6, cy, w - 12, 26)) {
				Sounds.play("click");
				chosen = f.id();
				back = 0;
				sure = null;
				typing = true;
				field = 1;
				text[1] = "";
			}
			cy += 28;
		}
		var here = link.others.entrySet().stream().filter(e -> !link.friends.containsKey(e.getKey())).sorted(Comparator.comparing(e -> e.getValue().name.toLowerCase(java.util.Locale.ROOT))).toList();
		if (!here.isEmpty()) {
			cy = head(d, "On Glasune here  " + here.size(), x, cy);
			for (var e : here) {
				Link.Other o = e.getValue();
				String doing = emote(o);
				boolean free = !link.asked.containsKey(e.getKey()) && !link.asks.containsKey(e.getKey());
				d.circle(x + 15, cy + 9.5F, 2.6F, GREEN);
				d.text(Type.STRONG, Type.STRONG.fit(o.name, w - 80), x + 23, mid(cy + 9, Type.STRONG), Palette.TEXT);
				d.text(Type.SMALL, Type.SMALL.fit(doing.isEmpty() ? "On this server" : "Emote: " + doing, w - 80), x + 23, mid(cy + 19, Type.SMALL), Palette.FAINT);
				if (free && button(d, "ask" + e.getKey(), "Add", x + w - 50, cy + 5, 40, 16, false) && my >= top && my < top + tall) link.add(o.name);
				cy += 28;
			}
		}
		if (!link.asked.isEmpty()) {
			cy = head(d, "Asked", x, cy);
			for (Link.Friend f : List.copyOf(link.asked.values())) {
				d.text(Type.BODY, Type.BODY.fit(f.name(), w - 80), x + 12, mid(cy + 11, Type.BODY), Palette.SOFT);
				if (button(d, "undo" + f.id(), "Cancel", x + w - 54, cy + 3, 44, 16, false) && my >= top && my < top + tall) link.remove(f.id());
				cy += 24;
			}
		}
		d.unclip();
		most = Math.max(0, cy + scroll - top - tall);
		scroll = Math.max(0, Math.min(most, scroll));
	}

	private static float head(Draw d, String s, float x, float y) {
		d.text(Type.SMALL_STRONG, s, x + 12, y + 5, Palette.FAINT);
		return y + 17;
	}

	private void chat(Draw d, Link link, float x, float y, float w, float h) {
		Link.Friend f = chosen == null ? null : link.friends.get(chosen);
		if (f == null) {
			d.textCenter(Type.STRONG, link.friends.isEmpty() ? "Add a friend by their Minecraft name" : "Pick a friend", x + w / 2, y + h / 2 - 10, Palette.TEXT);
			d.textCenter(Type.SMALL, link.friends.isEmpty() ? "They need Glasune too" : "to write to them or join them", x + w / 2, y + h / 2 + 5, Palette.SOFT);
			return;
		}
		link.unread.remove(f.id());
		d.circle(x + 15, y + 15, 3, f.on() ? GREEN : 0xFF55555E);
		d.text(Type.STRONG, f.name(), x + 24, mid(y + 12, Type.STRONG), Palette.TEXT);
		d.text(Type.SMALL, Type.SMALL.fit(status(f), w - 150), x + 24, mid(y + 23, Type.SMALL), Palette.SOFT);
		float bx = x + w - 10;
		boolean ask = f.id().equals(sure);
		bx -= ask ? 58 : 50;
		if (button(d, "remove", ask ? "Really?" : "Remove", bx, y + 9, ask ? 58 : 50, 17, false)) {
			if (ask) link.remove(f.id());
			sure = ask ? null : f.id();
		}
		if (f.on() && Social.joinable(f.server()) && button(d, "join", "Join", bx - 48, y + 9, 44, 17, true)) {
			Social.join(f.server());
			return;
		}
		d.rect(x + 10, y + 33, w - 20, 0.75F, 0, Palette.LINE);

		List<Link.Line> all = link.chats.get(f.id());
		if (all == null) {
			if (!f.id().equals(fetched)) link.history(f.id());
			fetched = f.id();
			all = List.of();
		}
		float top = y + 36, tall = h - 68, cy = top + tall - 6 + back, wide = w * 0.68F;
		d.clip(x + 4, top, w - 8, tall);
		if (all.isEmpty()) d.textCenter(Type.SMALL, "Say hi", x + w / 2, top + tall / 2, Palette.FAINT);
		float total = 0;
		for (int i = all.size() - 1; i >= 0; i--) {
			Link.Line l = all.get(i);
			List<String> lines = broken(l.text(), wide - 16);
			float bh = lines.size() * 10 + 8, bw = 0;
			for (String s : lines) bw = Math.max(bw, Type.SMALL.width(s));
			bw += 16;
			cy -= bh;
			total += bh + 4;
			if (cy < top + tall && cy + bh > top) {
				float left = l.mine() ? x + w - 10 - bw : x + 10;
				if (l.mine()) d.rect(left, cy, bw, bh, 7, (u, v) -> Theme.at(u * 0.5F));
				else d.rect(left, cy, bw, bh, 7, 0x22FFFFFF);
				int ink = l.mine() && light(Theme.primary()) ? 0xFF111114 : 0xFFFFFFFF;
				for (int k = 0; k < lines.size(); k++) d.text(Type.SMALL, lines.get(k), left + 8, mid(cy + 9 + k * 10, Type.SMALL), ink);
				String time = CLOCK.format(Instant.ofEpochMilli(l.at()).atZone(ZoneId.systemDefault()));
				if (l.mine()) d.textRight(Type.SMALL, time, left - 5, mid(cy + bh / 2, Type.SMALL), Palette.FAINT);
				else d.text(Type.SMALL, time, left + bw + 5, mid(cy + bh / 2, Type.SMALL), Palette.FAINT);
			}
			cy -= 4;
		}
		d.unclip();
		far = Math.max(0, total - tall + 10);
		back = Math.max(0, Math.min(far, back));
		input(d, 1, f.on() ? "Message " + f.name() : "Message, they get it when they are back", x + 8, y + h - 28, w - 66);
		if (button(d, "send", "Send", x + w - 54, y + h - 27, 46, 18, true)) say();
	}

	private UUID fetched;

	/** Lines that fit, also for words longer than one. */
	private static List<String> broken(String s, float w) {
		List<String> out = new ArrayList<>();
		for (String line : wrap(s, w)) {
			while (Type.SMALL.width(line) > w) {
				int n = 1;
				while (n < line.length() && Type.SMALL.width(line.substring(0, n + 1)) <= w) n++;
				if (n < line.length() && Character.isLowSurrogate(line.charAt(n)) && n > 1) n--;
				out.add(line.substring(0, n));
				line = line.substring(n);
			}
			out.add(line);
		}
		return out;
	}

	private void add() {
		String s = text[0].trim();
		if (s.isEmpty()) return;
		Social.link().add(s);
		text[0] = "";
	}

	private void say() {
		String s = text[1].trim();
		if (s.isEmpty() || chosen == null) return;
		Social.link().say(chosen, s);
		text[1] = "";
		back = 0;
		typing = true;
		field = 1;
	}

	/** Chosen from outside, for the tests. */
	public static void choose(UUID friend) {
		chosen = friend;
	}

	@Override
	public boolean mouseScrolled(double x, double y, double across, double by) {
		if (overChat) back += (float) by * 18;
		else scroll = Math.max(0, Math.min(most, scroll - (float) by * 18));
		return true;
	}

	private void put(String s) {
		int room = (field == 0 ? 16 : 200) - text[field].length();
		StringBuilder clean = new StringBuilder();
		s.codePoints().filter(c -> field == 0 ? c == '_' || c < 128 && Character.isLetterOrDigit(c) : c >= 32 && c != 127 && c != 0xA7).forEach(clean::appendCodePoint);
		if (clean.length() <= room) text[field] += clean;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		int key = GLFW.fromGame(event.key());
		if (!typing || awaiting() || Social.link() == null || Social.link().state != Link.State.ON) return super.keyPressed(event);
		if (key == 257 || key == 335) { // both enter keys
			if (field == 0) add();
			else say();
			return true;
		}
		if (key == GLFW.GLFW_KEY_BACKSPACE) {
			String s = text[field];
			if (!s.isEmpty()) text[field] = event.hasControlDown() ? "" : s.substring(0, s.offsetByCodePoints(s.length(), -1));
			return true;
		}
		if (event.isPaste()) {
			put(minecraft.keyboardHandler.getClipboard());
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		if (!typing || !event.isAllowedChatCharacter()) return false;
		put(event.codepointAsString());
		return true;
	}
}
