package dev.halcyon.misc;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.halcyon.Halcyon;
import dev.halcyon.cosmetic.Emotes;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;

/**
 * Tells other Veyra players on the same server that you use Veyra and which emote you play, through a small relay
 * you run yourself (relay/relay.py). Off until its address stands in config/veyra-relay.txt. It is told your
 * player id, a hash of the server's address and the emote; nothing else.
 */
public final class Presence {
	private static final Minecraft mc = Minecraft.getInstance();
	private static final Gson GSON = new Gson();
	/** Others with Veyra: what they play, -1 for nothing. */
	private static final Map<UUID, Integer> OTHERS = new ConcurrentHashMap<>();
	private static String relay;
	private static HttpClient http;
	private static int wait, played = -1;
	private static volatile boolean asking;

	private Presence() {
	}

	private static String address() {
		if (relay == null) {
			relay = "";
			Path file = FabricLoader.getInstance().getConfigDir().resolve("veyra-relay.txt");
			try {
				String s = Files.exists(file) ? Files.readString(file).trim() : "";
				if (s.startsWith("https://") || s.startsWith("http://127.0.0.1") || s.startsWith("http://localhost")) relay = s;
				else if (!s.isEmpty()) Halcyon.LOG.warn("veyra-relay.txt needs an https:// address");
			} catch (java.io.IOException e) {
				Halcyon.LOG.warn("Could not read {}", file, e);
			}
		}
		return relay;
	}

	public static boolean uses(UUID player) {
		return OTHERS.containsKey(player);
	}

	public static void tick() {
		if (address().isEmpty()) return;
		if (mc.isLocalServer() || mc.getCurrentServer() == null) {
			OTHERS.clear();
			return;
		}
		for (var p : mc.level.players()) {
			Integer emote = OTHERS.get(p.getUUID());
			if (emote != null && p != mc.player) Emotes.show(p.getId(), emote);
		}
		int now = Emotes.own();
		// A new emote goes out at once, everything else every two seconds.
		if (--wait > 0 && now == played || asking) return;
		wait = 40;
		played = now;
		send(now);
	}

	private static void send(int emote) {
		try {
			if (http == null) http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build();
			JsonObject o = new JsonObject();
			o.addProperty("id", mc.player.getUUID().toString());
			o.addProperty("server", HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(mc.getCurrentServer().ip.toLowerCase(java.util.Locale.ROOT).getBytes(StandardCharsets.UTF_8))));
			o.addProperty("emote", emote);
			asking = true;
			http.sendAsync(HttpRequest.newBuilder(URI.create(relay)).timeout(Duration.ofSeconds(5)).header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(GSON.toJson(o))).build(), HttpResponse.BodyHandlers.ofString())
				.whenComplete((r, e) -> {
					asking = false;
					if (e == null && r.statusCode() == 200) mc.execute(() -> heard(r.body()));
				});
		} catch (java.security.NoSuchAlgorithmException | IllegalArgumentException e) {
			asking = false;
			relay = "";
		}
	}

	private static void heard(String body) {
		try {
			Map<UUID, Integer> next = new java.util.HashMap<>();
			JsonArray list = GSON.fromJson(body, JsonObject.class).getAsJsonArray("players");
			for (var x : list) {
				JsonObject o = x.getAsJsonObject();
				next.put(UUID.fromString(o.get("id").getAsString()), o.get("emote").getAsInt());
			}
			OTHERS.keySet().retainAll(next.keySet());
			OTHERS.putAll(next);
		} catch (RuntimeException e) {
			// Something else than our relay answered; try again later.
		}
	}
}
