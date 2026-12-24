package dev.glasune.server;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Friends, messages, emotes and emote sounds between the Glasune players of one server. Knows nothing of the server itself,
 * and is only ever used from its main thread. Says the same things as relay/src/core.js; the server vouches for who is who.
 *
 * A packet starts with its kind: 0 text that goes on, 1 the last of a text, 2 a piece of a sound (name 20 bytes, size, offset, data).
 */
public final class Hub {
	private static final int PIECE = 30000, MOST = 2 << 20, MODEL = 4 << 20, KEPT = 60, FRIENDS = 200, SOUNDS = 16;
	private static final long STORE = 512L << 20;
	private static final Gson GSON = new Gson();

	private static final class Ties {
		Set<UUID> friends = new LinkedHashSet<>(), in = new LinkedHashSet<>(), out = new LinkedHashSet<>();
	}

	private static final class Said {
		UUID from;
		String text;
		long at;
	}

	/** What is kept between restarts. */
	private static final class Book {
		Map<UUID, String> names = new HashMap<>();
		Map<UUID, Long> seen = new HashMap<>();
		Map<UUID, Ties> ties = new HashMap<>();
		Map<String, List<Said>> talks = new HashMap<>();
		/** Whose own model lies here, by its name. */
		Map<UUID, String> models = new HashMap<>();
	}

	private static final class Here {
		final UUID id;
		final String name;
		final Consumer<byte[]> out;
		final StringBuilder part = new StringBuilder();
		final Map<Integer, String> sounds = new HashMap<>();
		/** Sounds on their way to this player, one after the other. */
		final Deque<String> wants = new ArrayDeque<>();
		byte[] sending;
		int sent;
		/** The sound this player brings at the moment. */
		String bringing;
		byte[] brought;
		int got;
		String room = "", wear = "", shine = "", model = "";
		float tall = 170;
		boolean known;
		int emote = -1, pace;
		long since, messed, sparked;
		int sparks;

		Here(UUID id, String name, Consumer<byte[]> out) {
			this.id = id;
			this.name = name;
			this.out = out;
		}
	}

	private final Path folder;
	private final Map<UUID, Here> here = new HashMap<>();
	private final Set<String> have = new HashSet<>();
	/** Where a toilet gave up, until the server stops. */
	private final Deque<JsonObject> messes = new ArrayDeque<>();
	private Book book = new Book();
	private boolean changed;
	private long stored;

	public Hub(Path folder) throws IOException {
		this.folder = folder;
		Files.createDirectories(folder.resolve("sounds"));
		Path file = folder.resolve("friends.json");
		if (Files.exists(file)) {
			Book b = GSON.fromJson(Files.readString(file), Book.class);
			if (b != null) book = b;
		}
		try (var all = Files.list(folder.resolve("sounds"))) {
			for (Path p : (Iterable<Path>) all::iterator) if (p.getFileName().toString().matches("[0-9a-f]{40}")) {
				have.add(p.getFileName().toString());
				stored += Files.size(p);
			}
		}
	}

	/** Written beside the old one first, so a crash never leaves half a file. */
	public void save() throws IOException {
		if (!changed) return;
		changed = false;
		Path half = folder.resolve("friends.json.new");
		Files.writeString(half, GSON.toJson(book));
		Files.move(half, folder.resolve("friends.json"), StandardCopyOption.REPLACE_EXISTING);
	}

	/** Told of every emote that begins (its number) or ends (-1). */
	public java.util.function.ObjIntConsumer<UUID> emotes = (who, emote) -> { };

	/** Told which file holds the model somebody shares, or null when they share none any more. */
	public java.util.function.BiConsumer<UUID, Path> models = (who, file) -> { };

	/** Whether this player's client is Glasune. */
	public boolean glasune(UUID id) {
		Here h = here.get(id);
		return h != null && h.known;
	}

	// ---- coming and going ----

	public void open(UUID id, String name, Consumer<byte[]> out) {
		if (!here.containsKey(id)) here.put(id, new Here(id, name, out));
	}

	public void close(UUID id) {
		Here h = here.remove(id);
		if (h == null || !h.known) return;
		book.seen.put(id, System.currentTimeMillis());
		changed = true;
		models.accept(id, null);
		JsonObject o = say("out");
		o.addProperty("as", id.toString());
		others(h, o);
		friends(id);
	}

	/** Every tick: one piece of a sound for everybody who waits for one. */
	public void tick() {
		for (Here h : here.values()) {
			if (h.sending == null) {
				String next = h.wants.peek();
				if (next == null) continue;
				try {
					h.sending = Files.readAllBytes(folder.resolve("sounds").resolve(next));
					h.sent = 0;
				} catch (IOException e) {
					h.wants.poll();
					continue;
				}
			}
			String name = h.wants.peek();
			int n = Math.min(PIECE, h.sending.length - h.sent);
			h.out.accept(ByteBuffer.allocate(29 + n).put((byte) 2).put(HexFormat.of().parseHex(name)).putInt(h.sending.length).putInt(h.sent).put(h.sending, h.sent, n).array());
			h.sent += n;
			if (h.sent >= h.sending.length) {
				h.sending = null;
				h.wants.poll();
			}
		}
	}

	public void receive(UUID id, byte[] data) {
		Here h = here.get(id);
		if (h == null || data.length < 1) return;
		try {
			if (data[0] == 2) {
				piece(h, data);
				return;
			}
			if (h.part.length() + data.length > 12000) {
				h.part.setLength(0);
				return;
			}
			// Bytes, not letters: a letter may be cut in two between packets.
			for (int i = 1; i < data.length; i++) h.part.append((char) (data[i] & 255));
			if (data[0] != 1) return;
			String s = new String(h.part.toString().getBytes(StandardCharsets.ISO_8859_1), StandardCharsets.UTF_8);
			h.part.setLength(0);
			long now = System.currentTimeMillis();
			if (now - h.since > 10000) {
				h.since = now;
				h.pace = 0;
			}
			if (++h.pace > 60) {
				if (h.pace == 61) error(h, "Too fast");
				return;
			}
			JsonObject o = GSON.fromJson(s, JsonObject.class);
			if (o != null) hear(h, o);
		} catch (RuntimeException e) {
			// Not one of ours, or a newer one; nothing of it is kept.
		}
	}

	// ---- talking ----

	private static long now() {
		return System.currentTimeMillis();
	}

	private static JsonObject say(String t) {
		JsonObject o = new JsonObject();
		o.addProperty("t", t);
		return o;
	}

	private static void tell(Here h, JsonObject o) {
		byte[] all = o.toString().getBytes(StandardCharsets.UTF_8);
		for (int at = 0; at < all.length; at += PIECE) {
			int n = Math.min(PIECE, all.length - at);
			h.out.accept(ByteBuffer.allocate(n + 1).put((byte) (at + n == all.length ? 1 : 0)).put(all, at, n).array());
		}
	}

	private static void error(Here h, String why) {
		JsonObject o = say("error");
		o.addProperty("why", why);
		tell(h, o);
	}

	private void others(Here but, JsonObject o) {
		for (Here h : here.values()) if (h != but && h.known) tell(h, o);
	}

	private void to(UUID id, JsonObject o) {
		Here h = here.get(id);
		if (h != null && h.known) tell(h, o);
	}

	private Ties ties(UUID id) {
		return book.ties.computeIfAbsent(id, x -> new Ties());
	}

	private JsonObject about(UUID id, boolean plain) {
		Here h = here.get(id);
		boolean on = !plain && h != null && h.known;
		JsonObject o = new JsonObject();
		o.addProperty("id", id.toString());
		o.addProperty("name", book.names.getOrDefault(id, "?"));
		o.addProperty("ok", true);
		o.addProperty("on", on);
		o.addProperty("server", "");
		o.addProperty("seen", plain ? 0 : book.seen.getOrDefault(id, 0L));
		return o;
	}

	private JsonArray all(Set<UUID> ids, boolean plain) {
		JsonArray a = new JsonArray();
		for (UUID id : ids) a.add(about(id, plain));
		return a;
	}

	private void friends(UUID id) {
		JsonObject o = say("friend");
		o.add("p", about(id, false));
		for (UUID f : ties(id).friends) to(f, o);
	}

	private JsonObject seen(Here h) {
		JsonObject o = new JsonObject();
		o.addProperty("as", h.id.toString());
		o.addProperty("name", h.name);
		o.addProperty("e", h.emote);
		o.addProperty("w", h.wear);
		o.addProperty("f", h.shine);
		o.addProperty("m", have.contains(h.model) ? h.model : "");
		o.addProperty("h", h.tall);
		// Only what is here already; the rest is told when it has come.
		Map<Integer, String> ready = new HashMap<>(h.sounds);
		ready.values().retainAll(have);
		o.add("sounds", GSON.toJsonTree(ready));
		return o;
	}

	private static String text(JsonObject o, String k) {
		return o.has(k) ? o.get(k).getAsString() : "";
	}

	private void hear(Here h, JsonObject o) {
		String t = text(o, "t");
		if (t.equals("hi")) {
			boolean first = !h.known;
			h.known = true;
			book.names.put(h.id, h.name);
			book.seen.put(h.id, System.currentTimeMillis());
			changed = true;
			Ties f = ties(h.id);
			JsonObject you = say("you");
			you.add("friends", all(f.friends, false));
			you.add("in", all(f.in, true));
			you.add("out", all(f.out, true));
			tell(h, you);
			if (first) friends(h.id);
			return;
		}
		if (!h.known) return;
		switch (t) {
			case "at" -> {
				h.room = text(o, "room");
				JsonObject r = say("room"), in = say("in");
				JsonArray a = new JsonArray();
				for (Here x : here.values()) if (x != h && x.known) a.add(seen(x));
				r.addProperty("room", h.room);
				r.add("all", a);
				tell(h, r);
				in.add("p", seen(h));
				others(h, in);
				if (!messes.isEmpty()) {
					JsonObject m = say("messes");
					JsonArray old = new JsonArray();
					messes.forEach(old::add);
					m.add("all", old);
					tell(h, m);
				}
			}
			case "emote" -> {
				int e = o.get("e").getAsInt();
				if (e < -1 || e > 63) return;
				if (h.emote != e) emotes.accept(h.id, e);
				h.emote = e;
				JsonObject x = say("emote");
				x.addProperty("as", h.id.toString());
				x.addProperty("e", e);
				others(h, x);
			}
			case "mess" -> {
				String world = text(o, "world");
				double x = o.get("x").getAsDouble(), y = o.get("y").getAsDouble(), z = o.get("z").getAsDouble();
				// The emote takes longer than this, so only nonsense is faster.
				if (world.length() > 120 || !Double.isFinite(x + y + z) || Math.abs(x) > 3.1E7 || Math.abs(z) > 3.1E7 || Math.abs(y) > 1.0E5 || now() - h.messed < 15000) return;
				h.messed = now();
				JsonObject m = say("mess");
				m.addProperty("world", world);
				m.addProperty("x", x);
				m.addProperty("y", y);
				m.addProperty("z", z);
				m.addProperty("s", o.get("s").getAsInt());
				messes.add(m);
				if (messes.size() > 40) messes.poll();
				others(h, m);
			}
			case "wear" -> {
				String w = text(o, "w");
				if (w.length() > 3000) return;
				h.wear = w;
				JsonObject x = say("wear");
				x.addProperty("as", h.id.toString());
				x.addProperty("w", w);
				others(h, x);
			}
			case "shine" -> {
				String w = text(o, "w");
				if (w.length() > 5000) return;
				h.shine = w;
				JsonObject x = say("shine");
				x.addProperty("as", h.id.toString());
				x.addProperty("w", w);
				others(h, x);
			}
			case "fx" -> {
				int k = o.get("k").getAsInt();
				JsonObject x = say("fx");
				x.addProperty("as", h.id.toString());
				x.addProperty("k", k);
				x.addProperty("on", o.get("on").getAsInt());
				double sum = 0;
				for (String n : new String[] {"x", "y", "z", "b", "p"}) {
					double d = o.get(n).getAsDouble();
					sum += Math.abs(d);
					x.addProperty(n, d);
				}
				if (now() - h.sparked > 1000) {
					h.sparked = now();
					h.sparks = 0;
				}
				if (k < 0 || k > 3 || !(sum < 1.0E8) || ++h.sparks > 8) return;
				others(h, x);
			}
			case "model" -> {
				String m = text(o, "m");
				float tall = o.has("h") ? o.get("h").getAsFloat() : 170;
				if (!m.isEmpty() && !m.matches("[0-9a-f]{40}") || !(tall >= 100 && tall <= 250)) return;
				h.model = m;
				h.tall = tall;
				String was = m.isEmpty() ? book.models.remove(h.id) : book.models.put(h.id, m);
				changed = true;
				if (was != null && !was.equals(m)) forget(was);
				if (!m.isEmpty() && !have.contains(m)) {
					JsonObject w = say("want");
					JsonArray one = new JsonArray();
					one.add(m);
					w.add("list", one);
					tell(h, w);
				}
				JsonObject in = say("in");
				in.add("p", seen(h));
				others(h, in);
				models.accept(h.id, have.contains(m) ? folder.resolve("sounds").resolve(m) : null);
			}
			case "sounds" -> {
				h.sounds.clear();
				JsonArray want = new JsonArray();
				for (var e : o.getAsJsonObject("list").entrySet()) {
					String name = e.getValue().getAsString();
					if (h.sounds.size() >= SOUNDS || !e.getKey().matches("\\d{1,2}") || !name.matches("[0-9a-f]{40}")) continue;
					h.sounds.put(Integer.parseInt(e.getKey()), name);
					if (!have.contains(name)) want.add(name);
				}
				JsonObject w = say("want"), in = say("in");
				w.add("list", want);
				tell(h, w);
				in.add("p", seen(h));
				others(h, in);
			}
			case "get" -> {
				String name = text(o, "s");
				if (have.contains(name) && !h.wants.contains(name) && h.wants.size() < 32) h.wants.add(name);
			}
			case "add" -> add(h, text(o, "name"));
			case "accept" -> accept(h.id, UUID.fromString(text(o, "id")));
			case "remove" -> remove(h.id, UUID.fromString(text(o, "id")));
			case "say" -> say(h, UUID.fromString(text(o, "to")), text(o, "text"));
			case "history" -> {
				UUID with = UUID.fromString(text(o, "with"));
				if (!ties(h.id).friends.contains(with)) return;
				JsonObject x = say("history");
				x.addProperty("with", with.toString());
				x.add("all", GSON.toJsonTree(book.talks.getOrDefault(pair(h.id, with), List.of())));
				tell(h, x);
			}
			default -> {
			}
		}
	}

	// ---- sounds ----

	/** Nobody shares it any more, so it does not stay here either. */
	private void forget(String model) {
		if (book.models.containsValue(model) || !have.contains(model)) return;
		for (Here h : here.values()) if (h.sounds.containsValue(model)) return;
		Path p = folder.resolve("sounds").resolve(model);
		try {
			long size = Files.size(p);
			Files.delete(p);
			stored -= size;
			have.remove(model);
		} catch (IOException e) {
			// Tried again when the next one goes.
		}
	}

	private void piece(Here h, byte[] data) throws RuntimeException {
		if (!h.known || data.length < 30) return;
		ByteBuffer b = ByteBuffer.wrap(data, 1, data.length - 1);
		byte[] n = new byte[20];
		b.get(n);
		String name = HexFormat.of().formatHex(n);
		int size = b.getInt(), at = b.getInt(), more = b.remaining();
		boolean model = name.equals(h.model);
		if (size < 64 || size > (model ? MODEL : MOST) || !model && !h.sounds.containsValue(name) || have.contains(name)) return;
		if (at == 0) {
			h.bringing = name;
			h.brought = new byte[size];
			h.got = 0;
		}
		// In order and without gaps, or not at all.
		if (!name.equals(h.bringing) || at != h.got || h.brought.length != size || at + more > size) return;
		b.get(h.brought, at, more);
		h.got += more;
		if (h.got < size) return;
		byte[] all = h.brought;
		h.brought = null;
		h.bringing = null;
		String start = new String(all, 0, 4, StandardCharsets.ISO_8859_1);
		if (!(model ? start.equals("VMD1") : start.equals("OggS") || start.equals("RIFF")) || !sha(all).startsWith(name) || stored + size > STORE) return;
		try {
			Files.write(folder.resolve("sounds").resolve(name), all);
		} catch (IOException e) {
			return;
		}
		have.add(name);
		stored += size;
		JsonObject in = say("in");
		in.add("p", seen(h));
		others(h, in);
		if (model) models.accept(h.id, folder.resolve("sounds").resolve(name));
	}

	private static String sha(byte[] of) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(of));
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	// ---- friends ----

	private void add(Here h, String name) {
		UUID to = null;
		// Whoever used the name last has it.
		for (var e : book.names.entrySet()) if (e.getValue().toLowerCase(Locale.ROOT).equals(name.toLowerCase(Locale.ROOT)) && (to == null || book.seen.getOrDefault(e.getKey(), 0L) > book.seen.getOrDefault(to, 0L))) to = e.getKey();
		if (to == null) {
			error(h, "Nobody with Glasune is called that");
			return;
		}
		Ties a = ties(h.id), b = ties(to);
		if (to.equals(h.id)) error(h, "That is you");
		else if (a.friends.contains(to)) error(h, "You are friends already");
		else if (a.in.contains(to)) accept(h.id, to);
		else if (a.out.contains(to)) error(h, "You asked already");
		else if (a.friends.size() + a.out.size() >= FRIENDS || b.in.size() >= FRIENDS) error(h, "Too many friends");
		else {
			a.out.add(to);
			b.in.add(h.id);
			changed = true;
			JsonObject out = say("out+"), in = say("in+");
			out.add("p", about(to, true));
			in.add("p", about(h.id, true));
			tell(h, out);
			to(to, in);
		}
	}

	private void accept(UUID id, UUID who) {
		Ties a = ties(id), b = ties(who);
		if (!a.in.remove(who)) return;
		a.out.remove(who);
		b.out.remove(id);
		b.in.remove(id);
		a.friends.add(who);
		b.friends.add(id);
		changed = true;
		JsonObject x = say("friend"), y = say("friend");
		x.add("p", about(who, false));
		x.addProperty("fresh", true);
		y.add("p", about(id, false));
		y.addProperty("fresh", true);
		to(id, x);
		to(who, y);
	}

	private void remove(UUID id, UUID who) {
		for (UUID[] p : new UUID[][] {{id, who}, {who, id}}) {
			Ties t = book.ties.get(p[0]);
			if (t != null) {
				t.friends.remove(p[1]);
				t.in.remove(p[1]);
				t.out.remove(p[1]);
			}
			JsonObject o = say("gone");
			o.addProperty("id", p[1].toString());
			to(p[0], o);
		}
		book.talks.remove(pair(id, who));
		changed = true;
	}

	private static String pair(UUID a, UUID b) {
		return a.compareTo(b) < 0 ? a + ":" + b : b + ":" + a;
	}

	private void say(Here h, UUID to, String text) {
		text = text.replaceAll("[\\x00-\\x1f\\x7f\u00a7\u202a-\u202e\u2066-\u2069]", "").strip();
		if (text.length() > 200) text = text.substring(0, 200);
		if (text.isEmpty() || !ties(h.id).friends.contains(to)) return;
		Said s = new Said();
		s.from = h.id;
		s.text = text;
		s.at = System.currentTimeMillis();
		List<Said> all = book.talks.computeIfAbsent(pair(h.id, to), x -> new ArrayList<>());
		all.add(s);
		if (all.size() > KEPT) all.removeFirst();
		changed = true;
		for (UUID[] p : new UUID[][] {{h.id, to}, {to, h.id}}) {
			JsonObject o = say("said");
			o.addProperty("with", p[1].toString());
			o.add("m", GSON.toJsonTree(s));
			to(p[0], o);
		}
	}
}
