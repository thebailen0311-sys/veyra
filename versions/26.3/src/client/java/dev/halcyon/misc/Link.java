package dev.halcyon.misc;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Consumer;

/** The line to the relay: friends, messages, who else has Glasune, emotes and their sounds. Knows nothing of the game. */
public final class Link {
	public enum State {
		OFF, TRYING, ON, REFUSED
	}

	public record Friend(UUID id, String name, boolean real, boolean on, String server, long seen) {
	}

	public record Line(boolean mine, String text, long at) {
	}

	/** Somebody on the same server, by the id they have there. */
	public static final class Other {
		public final String name;
		public int emote;
		/** The cosmetics, as {@link dev.halcyon.cosmetic.Cosmetics#worn} wrote them. */
		public String wear = "";
		/** Their effects, as {@link dev.halcyon.visual.Shared#own} wrote them. */
		public String shine = "";
		/** The name of the model they share, and how tall they are in it. */
		public String model = "";
		public float tall = 170;
		final Map<Integer, String> sounds = new HashMap<>();

		Other(String name) {
			this.name = name;
		}
	}

	/** Asks Mojang to vouch for us; only for real accounts. */
	public interface Proof {
		void give(String nonce) throws Exception;
	}

	/** Something somebody did that has an effect. */
	public record Effect(UUID who, int kind, double x, double y, double z, double feet, double power, int target) {
	}

	public static final int MOST_SOUND = 2 << 20, MOST_MODEL = 4 << 20;
	private static final Gson GSON = new Gson();
	private static final HttpClient HTTP = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).connectTimeout(Duration.ofSeconds(8)).build();

	public final Map<UUID, Friend> friends = new LinkedHashMap<>(), asks = new LinkedHashMap<>(), asked = new LinkedHashMap<>();
	public final Map<UUID, List<Line>> chats = new HashMap<>();
	public final Map<UUID, Integer> unread = new HashMap<>();
	public final Map<UUID, Other> others = new HashMap<>();
	/** A toilet that gave up somewhere: which world, where, and the number its drops come from. */
	public record Mess(String world, double x, double y, double z, int seed, boolean old) {
	}

	/** Told and not yet drawn. */
	public final java.util.ArrayDeque<Mess> messes = new java.util.ArrayDeque<>();
	public final java.util.ArrayDeque<Effect> effects = new java.util.ArrayDeque<>();
	public State state = State.TRYING;
	public String why = "";

	private final URI address;
	private final String name, key;
	private final UUID id;
	private final Proof proof;
	private final Path cache;
	/** What there is to tell the player: title, text. */
	private final java.util.function.BiConsumer<String, String> news;
	private final ConcurrentLinkedQueue<Runnable> heard = new ConcurrentLinkedQueue<>();
	private final Set<String> fetching = ConcurrentHashMap.newKeySet();
	private final Map<String, Path> have = new ConcurrentHashMap<>();
	private Map<Integer, Path> own = Map.of();
	private Map<Integer, String> ownNames = Map.of();
	private volatile WebSocket line;
	private volatile long alive;
	private CompletableFuture<?> sending = CompletableFuture.completedFuture(null);
	private long next, pinged;
	private int tries, turn;
	private boolean over;
	private String server = "", room = "";
	private UUID as;
	private int emote = -1;

	public Link(URI address, String name, UUID id, String key, Proof proof, Path cache, java.util.function.BiConsumer<String, String> news) {
		this.address = address;
		this.name = name;
		this.id = id;
		this.key = key;
		this.proof = proof;
		this.cache = cache;
		this.news = news;
		as = id;
	}

	/** The other way in: a plugin of the server you are on, over the connection you play with. */
	private Consumer<byte[]> wire;
	private byte[] part = new byte[0];

	public static Link through(Consumer<byte[]> wire, String name, UUID id, Path cache, java.util.function.BiConsumer<String, String> news) {
		Link l = new Link(null, name, id, "", null, cache, news);
		l.wire = wire;
		l.write("{\"t\":\"hi\"}");
		return l;
	}

	public boolean wired() {
		return wire != null;
	}

	/** A packet of the plugin. */
	public void receive(byte[] data) {
		if (over || data.length < 1) return;
		if (data[0] == 2) {
			piece(data);
			return;
		}
		if (part.length > 4000000) part = new byte[0];
		byte[] all = java.util.Arrays.copyOf(part, part.length + data.length - 1);
		System.arraycopy(data, 1, all, part.length, data.length - 1);
		part = data[0] == 1 ? new byte[0] : all;
		if (data[0] == 1) hear(new String(all, StandardCharsets.UTF_8));
	}

	public static UUID offline(String name) {
		return UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8));
	}

	public static String sha(byte[] of) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(of));
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	// ---- the line itself ----

	/** Many times a second, always from the same thread. */
	public void pump() {
		if (over) return;
		for (Runnable r; (r = heard.poll()) != null; ) r.run();
		if (state == State.REFUSED) return;
		long now = System.currentTimeMillis();
		if (wire != null) {
			carry(now);
			return;
		}
		if (line == null) {
			if (now >= next) dial(now);
			return;
		}
		if (now - alive > 75000) {
			line.abort();
			lost(turn);
		} else if (now - pinged > 25000) {
			pinged = now;
			write("ping");
		}
	}

	private void dial(long now) {
		state = State.TRYING;
		next = now + 20000;
		int me = ++turn;
		HTTP.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(10)).buildAsync(address, new WebSocket.Listener() {
			private final StringBuilder part = new StringBuilder();

			@Override
			public CompletionStage<?> onText(WebSocket ws, CharSequence data, boolean last) {
				alive = System.currentTimeMillis();
				if (part.length() < 4000000) part.append(data);
				if (last) {
					String s = part.toString();
					part.setLength(0);
					if (!s.equals("pong")) heard.add(() -> {
						if (me == turn) hear(s);
					});
				}
				ws.request(1);
				return null;
			}

			@Override
			public CompletionStage<?> onClose(WebSocket ws, int code, String reason) {
				heard.add(() -> lost(me));
				return null;
			}

			@Override
			public void onError(WebSocket ws, Throwable e) {
				heard.add(() -> lost(me));
			}
		}).whenComplete((ws, e) -> heard.add(() -> {
			if (me != turn || over) {
				if (ws != null) ws.abort();
			} else if (e != null) lost(me);
			else {
				line = ws;
				alive = pinged = System.currentTimeMillis();
				sending = CompletableFuture.completedFuture(null);
				for (JsonObject m : early) hear(m.toString());
				early.clear();
			}
		}));
	}

	/** The greeting can arrive before the line is reported open. */
	private final List<JsonObject> early = new ArrayList<>();

	private void lost(int which) {
		if (which != turn) return;
		line = null;
		turn++;
		early.clear();
		others.clear();
		if (state == State.REFUSED) return;
		state = State.TRYING;
		// Longer and longer pauses, and never everybody at the same moment.
		next = System.currentTimeMillis() + (long) (Math.min(90, 4 << Math.min(5, tries++)) * (600 + Math.random() * 400));
	}

	public void close() {
		over = true;
		turn++;
		WebSocket was = line;
		if (was != null) sending.handle((x, e) -> null).thenCompose(x -> was.sendClose(WebSocket.NORMAL_CLOSURE, "")).orTimeout(2, java.util.concurrent.TimeUnit.SECONDS).whenComplete((x, e) -> was.abort());
		line = null;
		others.clear();
		state = State.OFF;
	}

	private void write(String s) {
		if (wire != null) {
			byte[] all = s.getBytes(StandardCharsets.UTF_8);
			for (int at = 0; at < all.length; at += PIECE) {
				int n = Math.min(PIECE, all.length - at);
				wire.accept(ByteBuffer.allocate(n + 1).put((byte) (at + n == all.length ? 1 : 0)).put(all, at, n).array());
			}
			return;
		}
		WebSocket to = line;
		if (to == null) return;
		// One after the other, as the line demands.
		sending = sending.handle((x, e) -> null).thenCompose(x -> to.sendText(s, true));
	}

	private void send(String t, Object... pairs) {
		JsonObject o = new JsonObject();
		o.addProperty("t", t);
		for (int i = 0; i < pairs.length; i += 2) o.add((String) pairs[i], GSON.toJsonTree(pairs[i + 1]));
		write(o.toString());
	}

	// ---- what comes in ----

	private static String text(JsonObject o, String k) {
		return o.has(k) ? o.get(k).getAsString() : "";
	}

	private static Friend friend(JsonObject p) {
		return new Friend(UUID.fromString(text(p, "id")), text(p, "name"), p.get("ok").getAsBoolean(), p.get("on").getAsBoolean(), text(p, "server"), p.get("seen").getAsLong());
	}

	private static void all(Map<UUID, Friend> into, JsonArray from) {
		into.clear();
		for (JsonElement e : from) {
			Friend f = friend(e.getAsJsonObject());
			into.put(f.id, f);
		}
	}

	private void other(JsonObject p) {
		UUID who = UUID.fromString(text(p, "as"));
		Other o = new Other(text(p, "name"));
		o.emote = p.get("e").getAsInt();
		o.wear = text(p, "w");
		o.shine = text(p, "f");
		o.model = text(p, "m");
		if (p.has("h")) o.tall = Math.max(150, Math.min(210, p.get("h").getAsFloat()));
		for (var s : p.getAsJsonObject("sounds").entrySet()) o.sounds.put(Integer.parseInt(s.getKey()), s.getValue().getAsString());
		others.put(who, o);
	}

	private void hear(String s) {
		try {
			JsonObject o = GSON.fromJson(s, JsonObject.class);
			if (line == null && wire == null) {
				early.add(o);
				return;
			}
			hear(o);
		} catch (RuntimeException e) {
			// A newer relay may say things we do not know yet.
		}
	}

	private void hear(JsonObject o) {
		switch (text(o, "t")) {
			case "nonce" -> {
				String n = text(o, "n");
				int me = turn;
				CompletableFuture.runAsync(() -> {
					if (proof == null) return;
					try {
						proof.give(n);
					} catch (Exception e) {
						// The relay decides what an unproven account is worth.
					}
				}).whenComplete((x, e) -> heard.add(() -> {
					if (me == turn) send("hello", "name", name, "id", id.toString(), "key", key);
				}));
			}
			case "no" -> {
				state = State.REFUSED;
				why = text(o, "why");
			}
			case "you" -> {
				state = State.ON;
				tries = 0;
				all(friends, o.getAsJsonArray("friends"));
				all(asks, o.getAsJsonArray("in"));
				all(asked, o.getAsJsonArray("out"));
				chats.keySet().retainAll(friends.keySet());
				for (UUID f : chats.keySet()) history(f);
				if (!asks.isEmpty()) news.accept("Friends", asks.size() == 1 ? asks.values().iterator().next().name + " wants to be friends" : asks.size() + " friend requests");
				if (!room.isEmpty() || !server.isEmpty()) send("at", "server", server, "room", room, "as", as.toString());
				if (emote >= 0) send("emote", "e", emote);
				if (!wear.isEmpty()) send("wear", "w", wear);
				if (!ownNames.isEmpty()) send("sounds", "list", ownNames);
				if (!shine.isEmpty()) send("shine", "w", shine);
				if (wire != null && model != null) send("model", "m", model, "h", tall);
			}
			case "friend" -> {
				Friend f = friend(o.getAsJsonObject("p")), was = friends.put(f.id, f);
				asks.remove(f.id);
				asked.remove(f.id);
				if (o.has("fresh")) news.accept(f.name, "You are friends now");
				else if (was != null && !was.on && f.on) news.accept(f.name, "is online");
			}
			case "in+" -> {
				Friend f = friend(o.getAsJsonObject("p"));
				asks.put(f.id, f);
				news.accept(f.name, "wants to be friends");
			}
			case "out+" -> {
				Friend f = friend(o.getAsJsonObject("p"));
				asked.put(f.id, f);
				news.accept(f.name, "Friend request sent");
			}
			case "gone" -> {
				UUID f = UUID.fromString(text(o, "id"));
				friends.remove(f);
				asks.remove(f);
				asked.remove(f);
				chats.remove(f);
				unread.remove(f);
			}
			case "error" -> news.accept("Friends", text(o, "why"));
			case "said" -> {
				UUID with = UUID.fromString(text(o, "with"));
				Line l = line(o.getAsJsonObject("m"));
				List<Line> all = chats.get(with);
				if (all == null) history(with);
				else all.add(l);
				if (!l.mine) {
					unread.merge(with, 1, Integer::sum);
					Friend f = friends.get(with);
					news.accept(f == null ? "Message" : f.name, l.text);
				}
			}
			case "history" -> {
				List<Line> all = new ArrayList<>();
				for (JsonElement e : o.getAsJsonArray("all")) all.add(line(e.getAsJsonObject()));
				chats.put(UUID.fromString(text(o, "with")), all);
			}
			case "room" -> {
				others.clear();
				if (text(o, "room").equals(room)) for (JsonElement e : o.getAsJsonArray("all")) other(e.getAsJsonObject());
			}
			case "in" -> other(o.getAsJsonObject("p"));
			case "out" -> others.remove(UUID.fromString(text(o, "as")));
			case "emote" -> {
				Other x = others.get(UUID.fromString(text(o, "as")));
				if (x != null) x.emote = o.get("e").getAsInt();
			}
			case "mess" -> messes.add(mess(o, false));
			case "messes" -> {
				for (JsonElement e : o.getAsJsonArray("all")) messes.add(mess(e.getAsJsonObject(), true));
			}
			case "wear" -> {
				Other x = others.get(UUID.fromString(text(o, "as")));
				if (x != null) x.wear = text(o, "w");
			}
			case "shine" -> {
				Other x = others.get(UUID.fromString(text(o, "as")));
				if (x != null) x.shine = text(o, "w");
			}
			case "fx" -> {
				double x = o.get("x").getAsDouble(), y = o.get("y").getAsDouble(), z = o.get("z").getAsDouble(), feet = o.get("b").getAsDouble(), p = o.get("p").getAsDouble();
				if (effects.size() < 64 && Double.isFinite(x + y + z + feet + p)) effects.add(new Effect(UUID.fromString(text(o, "as")), o.get("k").getAsInt(), x, y, z, feet, p, o.get("on").getAsInt()));
			}
			case "want" -> {
				for (JsonElement e : o.getAsJsonArray("list")) if (wire != null && e.getAsString().equals(model)) bring(model, modelFile);
				for (JsonElement e : o.getAsJsonArray("list")) for (var x : ownNames.entrySet()) if (x.getValue().equals(e.getAsString())) bring(x.getValue(), own.get(x.getKey()));
			}
			default -> {
			}
		}
	}

	private static Mess mess(JsonObject o, boolean old) {
		return new Mess(text(o, "world"), o.get("x").getAsDouble(), o.get("y").getAsDouble(), o.get("z").getAsDouble(), o.get("s").getAsInt(), old);
	}

	private Line line(JsonObject m) {
		return new Line(text(m, "from").equals(id.toString()), text(m, "text"), m.get("at").getAsLong());
	}

	// ---- what goes out ----

	/** Where you are: the address friends may see, a hash of the server, and the id you have on it. */
	public void at(String server, String room, UUID as) {
		if (server.equals(this.server) && room.equals(this.room) && as.equals(this.as)) return;
		if (!room.equals(this.room)) others.clear();
		this.server = server;
		this.room = room;
		this.as = as;
		if (state == State.ON) send("at", "server", server, "room", room, "as", as.toString());
	}

	public void emote(int e) {
		if (e == emote) return;
		emote = e;
		if (state == State.ON) send("emote", "e", e);
	}

	public void mess(String world, double x, double y, double z, int seed) {
		if (state == State.ON) send("mess", "world", world, "x", x, "y", y, "z", z, "s", seed);
	}

	private String wear = "";

	/** What you wear, in words. */
	public void wear(String w) {
		if (w.equals(wear)) return;
		wear = w;
		if (state == State.ON) send("wear", "w", w);
	}

	private String shine = "";

	/** Which effects you have, in words. */
	public void shine(String w) {
		if (w.equals(shine)) return;
		shine = w;
		if (state == State.ON) send("shine", "w", w);
	}

	public void effect(Effect e) {
		if (state == State.ON && wire != null && !shine.isEmpty() && !others.isEmpty()) send("fx", "k", e.kind, "x", e.x, "y", e.y, "z", e.z, "b", e.feet, "p", e.power, "on", e.target);
	}

	/** Not known yet (null), none (empty), or the name of the file. */
	private String model;
	private Path modelFile;
	private float tall = 170;

	/** The model you share; only ever over the connection of the server you play on. Empty takes it back. */
	public void model(String name, Path file, float tall) {
		if (name.equals(model) && tall == this.tall) return;
		model = name;
		modelFile = file;
		this.tall = tall;
		if (state == State.ON && wire != null) send("model", "m", name, "h", tall);
	}

	/** The model somebody shares, once it is here. */
	public Path model(UUID as) {
		Other o = others.get(as);
		Path p = o == null || o.model.isEmpty() ? null : have.get(o.model);
		return p != null && p.toString().endsWith(".model") ? p : null;
	}

	/** Gets the models that are missing. */
	public void collectModels() {
		if (wire == null) return;
		for (Other o : others.values()) if (!o.model.isEmpty() && !have.containsKey(o.model) && fetching.size() < 4 && o.model.matches("[0-9a-f]{40}") && fetching.add(o.model)) fetchNow(o.model);
	}

	public void add(String name) {
		send("add", "name", name);
	}

	public void accept(UUID who) {
		send("accept", "id", who.toString());
	}

	public void remove(UUID who) {
		send("remove", "id", who.toString());
	}

	public void say(UUID to, String text) {
		send("say", "to", to.toString(), "text", text);
	}

	public void history(UUID with) {
		send("history", "with", with.toString());
	}

	/** Whether this id on a server belongs to a friend. */
	public boolean friendly(UUID as) {
		for (Friend f : friends.values()) if (f.id.equals(as) || offline(f.name).equals(as)) return true;
		return false;
	}

	// ---- sounds ----

	/** Your own emote sounds, by the number of the emote. */
	public void sounds(Map<Integer, Path> files, Map<Integer, String> names) {
		if (names.equals(ownNames)) return;
		own = files;
		ownNames = names;
		if (state == State.ON) send("sounds", "list", names);
	}

	private HttpRequest.Builder sound(String name) {
		URI at = URI.create(address.toString().replaceFirst("^ws", "http").replaceFirst("/+$", "") + "/sound/" + name);
		return HttpRequest.newBuilder(at).timeout(Duration.ofSeconds(40)).header("X-Glasune", id + ":" + key);
	}

	private static final int PIECE = 30000;
	/** Sounds the plugin asked for, and the one on its way. */
	private final java.util.ArrayDeque<String> asking = new java.util.ArrayDeque<>();
	private byte[] carried;
	private int sent, beat;
	private String coming;
	private byte[] came;
	private int got;
	private long since;

	/** A piece every other tick, so nothing of the game has to wait. */
	private void carry(long now) {
		if (coming != null && now - since > 20000) {
			fetching.remove(coming);
			coming = null;
		}
		// The first word can be lost while the server is still taking you in.
		if (state == State.TRYING && beat % 60 == 59) write("{\"t\":\"hi\"}");
		if (++beat % 2 != 0 || asking.isEmpty()) return;
		String name = asking.peek();
		if (carried == null) {
			sent = 0;
			if (name.equals(model)) try {
				carried = Files.readAllBytes(modelFile);
			} catch (IOException x) {
				// It has just been taken away.
			}
			for (var e : ownNames.entrySet()) if (e.getValue().equals(name)) try {
				carried = Files.readAllBytes(own.get(e.getKey()));
			} catch (IOException x) {
				// It has just been taken away.
			}
			if (carried == null) {
				asking.poll();
				return;
			}
		}
		int n = Math.min(PIECE, carried.length - sent);
		wire.accept(ByteBuffer.allocate(29 + n).put((byte) 2).put(HexFormat.of().parseHex(name)).putInt(carried.length).putInt(sent).put(carried, sent, n).array());
		sent += n;
		if (sent >= carried.length) {
			carried = null;
			asking.poll();
		}
	}

	private void piece(byte[] data) {
		if (data.length < 30 || coming == null) return;
		ByteBuffer b = ByteBuffer.wrap(data, 1, data.length - 1);
		byte[] n = new byte[20];
		b.get(n);
		int size = b.getInt(), at = b.getInt(), more = b.remaining();
		if (!HexFormat.of().formatHex(n).equals(coming) || size > MOST_MODEL || size < 1 || at + more > size) return;
		if (at == 0) {
			came = new byte[size];
			got = 0;
		}
		if (came == null || came.length != size || at != got) return;
		b.get(came, at, more);
		got += more;
		since = System.currentTimeMillis();
		if (got < size) return;
		String s = coming;
		byte[] all = came;
		coming = null;
		came = null;
		CompletableFuture.runAsync(() -> {
			try {
				if (keep(s, all)) return;
			} catch (IOException e) {
				// Again later.
			}
			later(s);
		});
	}

	private void bring(String name, Path file) {
		if (wire != null) {
			if (!asking.contains(name)) asking.add(name);
			return;
		}
		CompletableFuture.runAsync(() -> {
			try {
				HTTP.send(sound(name).PUT(HttpRequest.BodyPublishers.ofByteArray(Files.readAllBytes(file))).build(), HttpResponse.BodyHandlers.discarding());
			} catch (IOException e) {
				// Asked for again the next time.
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
		});
	}

	/** The sound somebody dances to, or null while there is none or it is still on its way. */
	public Path sound(UUID as, int emote) {
		Other o = others.get(as);
		String s = o == null ? null : o.sounds.get(emote);
		Path p = s == null ? null : have.get(s);
		return p == null || p.toString().endsWith(".model") ? null : p;
	}

	/** Gets what is missing, so it is here before anybody dances. */
	public void collect(java.util.function.Predicate<UUID> from) {
		for (var o : others.entrySet()) if (from.test(o.getKey())) for (String s : o.getValue().sounds.values()) {
			if (have.containsKey(s) || fetching.size() >= 4 || !s.matches("[0-9a-f]{40}") || !fetching.add(s)) continue;
			fetchNow(s);
		}
	}

	private void fetchNow(String s) {
		CompletableFuture.runAsync(() -> fetch(s));
	}

	/** Only what was promised, whole and unchanged. */
	private boolean keep(String s, byte[] all) throws IOException {
		if (all.length <= 64 || all.length > (all[0] == 'V' ? MOST_MODEL : MOST_SOUND) || !sha(all).startsWith(s)) return false;
		Files.createDirectories(cache);
		Path p = cache.resolve(s + (all[0] == 'O' ? ".ogg" : all[0] == 'V' ? ".model" : ".wav")), half = Files.createTempFile(cache, "part", ".tmp");
		Files.write(half, all);
		Files.move(half, p, StandardCopyOption.REPLACE_EXISTING);
		have.put(s, p);
		fetching.remove(s);
		return true;
	}

	/** Not at once again. */
	private void later(String s) {
		CompletableFuture.delayedExecutor(20, java.util.concurrent.TimeUnit.SECONDS).execute(() -> fetching.remove(s));
	}

	private void fetch(String s) {
		try {
			for (String end : new String[] {".ogg", ".wav", ".model"}) {
				Path p = cache.resolve(s + end);
				if (Files.isRegularFile(p)) {
					have.put(s, p);
					fetching.remove(s);
					return;
				}
			}
			if (wire != null) {
				heard.add(() -> {
					// One at a time; the others come round again.
					if (coming != null) {
						fetching.remove(s);
						return;
					}
					coming = s;
					came = null;
					since = System.currentTimeMillis();
					send("get", "s", s);
				});
				return;
			}
			HttpResponse<InputStream> r = HTTP.send(sound(s).GET().build(), HttpResponse.BodyHandlers.ofInputStream());
			byte[] all;
			try (InputStream in = r.body()) {
				all = r.statusCode() == 200 ? in.readNBytes(MOST_SOUND + 1) : new byte[0];
			}
			if (keep(s, all)) return;
		} catch (IOException e) {
			// Again later.
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return;
		}
		later(s);
	}
}
