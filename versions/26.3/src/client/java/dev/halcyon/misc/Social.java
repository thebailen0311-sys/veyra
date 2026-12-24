package dev.halcyon.misc;

import dev.halcyon.Halcyon;
import dev.halcyon.core.Category;
import dev.halcyon.core.Module;
import dev.halcyon.core.Modules;
import dev.halcyon.core.Setting;
import dev.halcyon.core.Theme;
import dev.halcyon.cosmetic.Emotes;
import dev.halcyon.gui.FriendsScreen;
import dev.halcyon.hud.Sounds;
import dev.halcyon.hud.Toasts;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;

/**
 * Friends, and seeing who else has Glasune. On the home servers (home.txt) their GlasuneFriends plugin carries it, and even
 * without that the icon and emotes travel in your skin layers; no other server gets either. Elsewhere it takes the relay
 * in relay/, whose address is in the jar (relay.txt) or in config/glasune-relay.txt. It is told your name and id, the server you are on, your emote and its sound, and what you
 * write to friends.
 */
public final class Social extends Module {
	private static final FontDescription MARK = new FontDescription.Resource(Identifier.fromNamespaceAndPath("halcyon", "mark"));
	private static Social self;
	private static Link link;
	private static String join;
	/** Stands in for a server, in the tests. */
	private static String lab = "";

	private final Setting.Bind open = bind("Friends key", "Opens your friends", 79);
	private final Setting.Toggle share = toggle("Share my server", "Friends see where you play and can join you", true);
	private final Setting.Toggle marks = toggle("Glasune icon", "In the player list and over the heads of others with Glasune", true);
	private final Setting.Choice sounds = choice("Emote sounds from", "Sounds others put in themselves are fetched for you", 0, "Everyone", "Friends", "Nobody");
	private final Setting.Toggle mine = toggle("Share my emote sounds", "Others hear the files in your emote folder", true);
	private final Setting.Toggle dress = toggle("Share my cosmetics", "Others with Glasune see your wings, cape, walk style and the rest", true);
	private final Setting.Toggle looks = toggle("Cosmetics of others", "Their wings, capes, walk styles and the rest", true);
	private final Setting.Toggle glint = toggle("Share my effects", "Others with Glasune see your jump rings, trails, flames and hits", true);
	private final Setting.Toggle glints = toggle("Effects of others", "Their jump rings, trails, flames and hits, in their colours", true);
	private final Setting.Toggle models = toggle("Models of others", "Those who share their own 3D model are drawn as it", true);
	private final Setting.Toggle notes = toggle("Notifications", "Messages, requests and friends coming online", true);
	private final Setting.Toggle quiet = toggle("Emotes on Tide MC", "Hidden in your skin layers. The admins of Tide MC could tell that you use Glasune; other servers get nothing", true);
	/** Seen on this server by their skin layers. */
	private final java.util.Set<UUID> spotted = new java.util.HashSet<>();
	private final java.util.Set<Integer> dancing = new java.util.HashSet<>();
	private java.util.Set<String> homes;
	private Object connection;
	private boolean home, listening;
	private int told = -2, toldAt;
	private URI address;
	private String who = "", files = "";
	private int ticks;
	private volatile boolean reading;

	private Social() {
		super("Friends", "Friends, messages, and the emotes and icons of others with Glasune", Category.HUD, true);
		self = this;
		action("Your friends", "", () -> "Open", () -> later = true);
	}

	private boolean later;

	public static void register() {
		Modules.add(new Social());
	}

	/** Known to the game, but told to a server only when it asked first. */
	public static void packets() {
		net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.serverboundPlay().register(Packet.TYPE, Packet.CODEC);
		net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.clientboundPlay().register(Packet.TYPE, Packet.CODEC);
	}

	/** The line to the relay, or null while there is none. */
	public static Link link() {
		return link;
	}

	/** Whether this Glasune knows a relay at all. */
	public static boolean possible() {
		return self != null && (self.address() != null || link != null);
	}

	/** On one of the home servers. */
	public static boolean home() {
		return self != null && self.home;
	}

	public static boolean on() {
		return self != null && self.enabled();
	}

	@Override
	protected void onDisable() {
		if (link != null) link.close();
		link = null;
		// The next tick takes the sign off your skin layers.
	}

	@Override
	public void pressed(int key) {
		if (key == open.key && mc.gui.screen() == null) mc.gui.setScreen(new FriendsScreen());
	}

	private URI address() {
		if (address != null) return address.toString().isEmpty() ? null : address;
		String s = "";
		Path file = FabricLoader.getInstance().getConfigDir().resolve("glasune-relay.txt");
		try {
			if (Files.exists(file)) s = Files.readString(file).trim();
			if (s.isEmpty()) try (InputStream in = Social.class.getResourceAsStream("/assets/halcyon/relay.txt")) {
				if (in != null) s = new String(in.readAllBytes(), StandardCharsets.UTF_8).trim();
			}
		} catch (IOException e) {
			Halcyon.LOG.warn("Could not read {}", file, e);
		}
		s = s.replaceFirst("^http", "ws");
		// Never in the open, except to this very computer.
		if (!s.isEmpty() && !s.matches("wss://[A-Za-z0-9.:/_-]+|ws://(127\\.0\\.0\\.1|localhost)(:\\d+)?/?")) {
			Halcyon.LOG.warn("The relay needs a wss:// address");
			s = "";
		}
		address = URI.create(s);
		return s.isEmpty() ? null : address;
	}

	private static Path folder() {
		return Path.of(System.getProperty("user.home"), ".glasune");
	}

	/** Proves to the relay that the name is yours. The same for every instance on this computer. */
	private static String key(UUID id) throws IOException {
		Path p = folder().resolve("friends-" + id + ".key");
		if (Files.exists(p)) {
			String s = Files.readString(p).trim();
			if (s.matches("[0-9a-f]{64}")) return s;
		}
		byte[] b = new byte[32];
		new SecureRandom().nextBytes(b);
		Files.createDirectories(folder());
		String s = HexFormat.of().formatHex(b);
		Files.writeString(p, s);
		return s;
	}

	private void connect() {
		var user = mc.getUser();
		String name = user.getName(), token = user.getAccessToken();
		UUID real = user.getProfileId();
		boolean account = real != null && real.version() == 4 && token != null && token.length() > 20;
		UUID id = account ? real : Link.offline(name);
		who = name;
		try {
			link = new Link(address(), name, id, key(id), !account ? null : nonce -> mc.services().sessionService().joinServer(real, token, nonce), folder().resolve("sounds"), this::news);
		} catch (IOException e) {
			Halcyon.LOG.warn("No place for the key of your friends", e);
			address = URI.create("");
		}
	}

	/** Every tick, in the menus as well. */
	public static void tick() {
		if (self != null) self.step();
	}

	private void step() {
		if (later) {
			later = false;
			mc.gui.setScreen(new FriendsScreen());
		}
		if (join != null) {
			String to = join;
			join = null;
			if (mc.level != null) mc.disconnectFromWorld(ClientLevel.DEFAULT_QUIT_MESSAGE);
			ConnectScreen.startConnecting(new TitleScreen(), mc, ServerAddress.parseString(to), new ServerData(to, to, ServerData.Type.OTHER), false, null);
			return;
		}
		around();
		if (!enabled()) return;
		if (link != null && !link.wired() && home && ClientPlayNetworking.canSend(Packet.TYPE)) onDisable();
		if (link == null && home && ClientPlayNetworking.canSend(Packet.TYPE)) plugin();
		if (link == null && address() == null) {
			dances();
			return;
		}
		if (link != null && !who.equals(mc.getUser().getName())) onDisable();
		if (link == null) connect();
		if (link == null) return;
		link.pump();
		for (Link.Mess m; mc.level != null && (m = link.messes.poll()) != null; ) dev.halcyon.cosmetic.Splatter.add(m.world(), m.x(), m.y(), m.z(), m.seed(), m.old());
		for (Link.Effect e; (e = link.effects.poll()) != null; ) if (glints.on) dev.halcyon.visual.Shared.show(e);
		if (++ticks % 10 == 0) where();
		if (ticks % 200 == 1) read();
		if (ticks % 40 == 7 && link.wired()) dev.halcyon.cosmetic.Person.share(link);
		if (mc.level == null || mc.player == null) return;
		link.emote(Emotes.told());
		// Not at every step of a slider.
		if (ticks % 20 == 5) link.wear(dress.on ? dev.halcyon.cosmetic.Cosmetics.worn() : "");
		if (ticks % 20 == 15) link.shine(glint.on ? dev.halcyon.visual.Shared.own() : "");
		if (ticks % 20 == 10 && models.on) link.collectModels();
		dances();
		if (ticks % 10 == 0 && sounds.index < 2) link.collect(id -> sounds.index == 0 || link.friendly(id));
	}

	/** Which server this is, and what your skin layers should say there. */
	private void around() {
		Object now = mc.getConnection();
		if (now != connection) {
			connection = now;
			spotted.clear();
			dancing.clear();
			listening = false;
			told = -2;
			if (link != null && link.wired()) onDisable();
		}
		var server = mc.getCurrentServer();
		home = !lab.isEmpty() || now != null && server != null && !mc.isLocalServer() && homes().contains(server.ip.toLowerCase(Locale.ROOT).replaceFirst(":\\d+$", "").replaceFirst("\\.$", ""));
		if (mc.level == null || mc.player == null || !home && told == -2) return;
		int say = home && enabled() && quiet.on ? Emotes.own() : -2;
		if (toldAt > 0) toldAt--;
		if (say == told || toldAt > 0) return;
		told = say;
		toldAt = 4;
		mc.options.broadcastOptions();
	}

	private java.util.Set<String> homes() {
		if (homes == null) try (InputStream in = Social.class.getResourceAsStream("/assets/halcyon/home.txt")) {
			homes = in == null ? java.util.Set.of() : new java.util.HashSet<>(new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().map(s -> s.trim().toLowerCase(Locale.ROOT)).filter(s -> !s.isEmpty()).toList());
		} catch (IOException e) {
			homes = java.util.Set.of();
		}
		return homes;
	}

	/** The layers of your skin as the server should hear of them. */
	public static int layers(int real) {
		if (self == null || !self.home || !self.enabled() || !self.quiet.on || mc.getConnection() == null || mc.player == null) return real;
		return Layers.write(real, Emotes.own());
	}

	private void plugin() {
		if (!listening) {
			listening = true;
			ClientPlayNetworking.registerReceiver(Packet.TYPE, (p, context) -> {
				if (link != null && link.wired()) link.receive(p.data());
			});
		}
		who = mc.getUser().getName();
		files = "";
		ticks = 0;
		link = Link.through(b -> {
			if (mc.getConnection() != null && ClientPlayNetworking.canSend(Packet.TYPE)) ClientPlayNetworking.send(new Packet(b));
		}, who, mc.player.getUUID(), folder().resolve("sounds"), this::news);
	}

	private void news(String title, String text) {
		if (!notes.on) return;
		Toasts.tell(title, text);
		Sounds.play("success");
	}

	private void dances() {
		if (mc.level == null || mc.player == null) return;
		for (var p : mc.level.players()) {
			if (p == mc.player) continue;
			Link.Other o = link == null ? null : link.others.get(p.getUUID());
			int layers = home ? p.getEntityData().get(dev.halcyon.mixin.AvatarAccessor.halcyon$layers()) : 0;
			if (Layers.glasune(layers)) spotted.add(p.getUUID());
			int e = o != null ? o.emote : Layers.emote(layers);
			if (e >= 0) dancing.add(p.getId());
			else if (!dancing.remove(p.getId())) continue;
			Emotes.show(p.getId(), e);
		}
	}

	private void where() {
		var server = mc.getCurrentServer();
		if (mc.level == null || mc.player == null) link.at("", "", mc.getUser().getProfileId());
		else if (!lab.isEmpty()) link.at(lab, Link.sha(lab.getBytes(StandardCharsets.UTF_8)), mc.player.getUUID());
		else if (server == null || mc.isLocalServer()) link.at(share.on ? "Singleplayer" : "", "", mc.player.getUUID());
		else {
			String ip = server.ip.toLowerCase(Locale.ROOT).replaceFirst(":25565$", "").replaceFirst("\\.$", "");
			link.at(share.on ? ip : "", Link.sha(ip.getBytes(StandardCharsets.UTF_8)), mc.player.getUUID());
		}
	}

	/** Looks through your own emote sounds now and then, away from the game. */
	private void read() {
		if (reading) return;
		if (!mine.on) {
			files = "";
			link.sounds(Map.of(), Map.of());
			return;
		}
		reading = true;
		Link to = link;
		String before = files;
		CompletableFuture.runAsync(() -> {
			try {
				Map<Integer, Path> all = new HashMap<>();
				StringBuilder is = new StringBuilder(to.hashCode() + " ");
				for (int i = 0; i < Emotes.TAKE * Emotes.TAKES; i++) {
					if (i % Emotes.TAKE >= Emotes.Emote.values().length) continue;
					Path p = Emotes.file(Emotes.Emote.values()[i % Emotes.TAKE], i / Emotes.TAKE);
					if (p == null || Files.size(p) > Link.MOST_SOUND || Files.size(p) < 64) continue;
					all.put(i, p);
					is.append(p).append(Files.size(p)).append(Files.getLastModifiedTime(p));
				}
				if (is.toString().equals(before)) return;
				Map<Integer, String> names = new HashMap<>();
				for (var e : all.entrySet()) names.put(e.getKey(), Link.sha(Files.readAllBytes(e.getValue())).substring(0, 40));
				mc.execute(() -> {
					files = is.toString();
					to.sounds(all, names);
				});
			} catch (IOException e) {
				Halcyon.LOG.warn("Could not read your emote sounds: {}", e.toString());
			} finally {
				reading = false;
			}
		});
	}

	// ---- for the rest of the client ----

	/** Whether somebody on this server has Glasune. */
	public static boolean uses(UUID player) {
		return link != null && link.others.containsKey(player) || self != null && self.spotted.contains(player);
	}

	/** Your own toilet, here and for everybody else. */
	public static void mess(String world, double x, double y, double z, int seed) {
		dev.halcyon.cosmetic.Splatter.add(world, x, y, z, seed, false);
		if (link != null) link.mess(world, x, y, z, seed);
	}

	/** What somebody else on this server wears; empty for nothing. */
	public static String wearing(UUID player) {
		Link.Other o = link == null || !self.looks.on ? null : link.others.get(player);
		return o == null ? "" : o.wear;
	}

	/** Which effects somebody else has; empty for none. */
	public static String shining(UUID player) {
		Link.Other o = link == null || !self.glints.on ? null : link.others.get(player);
		return o == null ? "" : o.shine;
	}

	public static void effect(Link.Effect e) {
		if (link != null && self.glint.on) link.effect(e);
	}

	/** The model somebody else shares, or null. */
	public static Path model(UUID player) {
		return link == null || !self.models.on ? null : link.model(player);
	}

	public static float tall(UUID player) {
		Link.Other o = link == null ? null : link.others.get(player);
		return o == null ? 170 : o.tall;
	}

	private static boolean marked(UUID player) {
		if (self == null || !self.marks.on || !self.enabled()) return false;
		return uses(player) || (link != null && link.state == Link.State.ON || self.home && self.quiet.on) && mc.player != null && player.equals(mc.player.getUUID());
	}

	/** The name with the Glasune icon in front, where it belongs. */
	public static Component mark(UUID player, Component name) {
		if (name == null || !marked(player)) return name;
		MutableComponent icon = Component.literal("\uE001").withStyle(s -> s.withFont(MARK).withColor(Theme.mix(Theme.primary(), 0xFFFFFFFF, 0.25F) & 0xFFFFFF).withBold(false).withItalic(false));
		return Component.empty().append(icon).append(" ").append(name);
	}

	/** The sound somebody else dances to, when it is not one of ours. */
	public static Path sound(UUID player, int emote) {
		return link == null || self.sounds.index == 2 || self.sounds.index == 1 && !link.friendly(player) ? null : link.sound(player, emote);
	}

	public static boolean joinable(String server) {
		return server.matches("[A-Za-z0-9._-]+(:\\d{1,5})?") && (server.contains(".") || server.contains(":"));
	}

	/** At the next tick, when nothing is being drawn. */
	public static void join(String server) {
		if (joinable(server)) join = server;
	}

	public static int waiting() {
		return link == null ? 0 : link.asks.size() + link.unread.values().stream().mapToInt(i -> i).sum();
	}
}
