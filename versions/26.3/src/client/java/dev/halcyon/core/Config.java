package dev.halcyon.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.halcyon.Halcyon;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import net.fabricmc.loader.api.FabricLoader;

public final class Config {
	private static final java.util.Set<String> BAR = java.util.Set.of("Watermark", "Region", "FPS", "Latency", "Time");
	private static final java.util.Set<String> SLOW = java.util.Set.of("Preset", "Longest wait", "Charge", "Reaction", "Speed", "Smoothing", "Aim speed", "Swap back", "Axe to mace delay"), SLOW_MODULES = java.util.Set.of("Trigger Bot", "Rotations", "Hit Crystal", "Auto Crystal", "Anchor Macro", "Auto Heal", "Shield Breaker", "Attribute Swap", "Auto Mace", "Lunge Macro");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve(Edition.LEGIT ? "halcyon-legit.json" : "halcyon.json");

	private Config() {
	}

	private static final Path PROFILES = FILE.resolveSibling(Edition.LEGIT ? "veyra-profiles-legit" : "veyra-profiles");
	public static String profile = "";

	public static java.util.List<String> profiles() {
		if (!Files.isDirectory(PROFILES)) return java.util.List.of();
		try (var files = Files.list(PROFILES)) {
			return files.map(p -> p.getFileName().toString()).filter(n -> n.endsWith(".json")).map(n -> n.substring(0, n.length() - 5)).sorted().toList();
		} catch (IOException e) {
			return java.util.List.of();
		}
	}

	private static Path file(String name) {
		return PROFILES.resolve(name.replaceAll("[^A-Za-z0-9 _-]", "") + ".json");
	}

	public static void saveProfile(String name) {
		save(file(name));
		profile = name;
	}

	public static void loadProfile(String name) {
		java.util.Map<Module, Boolean> before = new java.util.HashMap<>();
		for (Module m : Modules.all()) before.put(m, m.enabled());
		load(file(name));
		// Loading only sets values; let the modules that changed state know.
		for (Module m : Modules.all()) {
			boolean now = m.enabled();
			if (now == before.get(m)) continue;
			m.restore(!now);
			m.switchQuietly(now);
		}
		profile = name;
	}

	public static void deleteProfile(String name) {
		try {
			Files.deleteIfExists(file(name));
			if (profile.equals(name)) profile = "";
		} catch (IOException e) {
			Halcyon.LOG.warn("Could not delete profile {}", name, e);
		}
	}

	public static void load() {
		load(FILE);
	}

	private static void load(Path file) {
		if (!Files.exists(file)) return;
		try {
			JsonObject root = GSON.fromJson(Files.readString(file), JsonObject.class);
			if (root == null) return;
			if (root.has("custom")) {
				Theme.custom().first = root.getAsJsonArray("custom").get(0).getAsInt();
				Theme.custom().second = root.getAsJsonArray("custom").get(1).getAsInt();
			}
			if (root.has("theme")) Theme.select(root.get("theme").getAsString());
			if (root.has("stars")) for (var e : root.getAsJsonArray("stars")) dev.halcyon.gui.HalcyonScreen.starred().add(e.getAsString());
			if (root.has("panels")) {
				for (var e : root.getAsJsonObject("panels").entrySet()) if (e.getKey().matches("panel")) dev.halcyon.gui.HalcyonScreen.places().put(e.getKey(), GSON.fromJson(e.getValue(), float[].class));
			}
			JsonObject modules = root.has("modules") ? root.getAsJsonObject("modules") : new JsonObject();
			// Its name until 1.5.0.
			if (modules.has("Sprint Reset") && !modules.has("W-Tap / S-Tap")) modules.add("W-Tap / S-Tap", modules.get("Sprint Reset"));
			for (Module m : Modules.all()) {
				if (!modules.has(m.name)) continue;
				JsonObject o = modules.getAsJsonObject(m.name);
				// The bar at the top is new: its pieces start in their new places once.
				if (!root.has("hud") && BAR.contains(m.name)) continue;
				if (o.has("on") && m.remembered()) m.restore(o.get("on").getAsBoolean());
				if (o.has("key")) m.key = o.get("key").getAsInt();
				// The trigger bot waited and the aim floated by default; old files start from the new values once.
				boolean slow = SLOW_MODULES.contains(m.name) && (!root.has("hud") || root.get("hud").getAsInt() < 3);
				for (Setting s : m.settings) if (o.has(s.name) && !(slow && SLOW.contains(s.name))) s.load(o.get(s.name));
			}
			if (root.has("legit") && root.has("paused")) {
				Legit.restore(root.get("legit").getAsBoolean(), root.getAsJsonArray("paused").asList().stream().map(JsonElement::getAsString).toList());
			}
		} catch (IOException | RuntimeException e) {
			Halcyon.LOG.warn("Could not read {}; keeping defaults for what is left", file, e);
		}
	}

	public static void save() {
		save(FILE);
	}

	private static void save(Path file) {
		JsonObject root = new JsonObject();
		root.addProperty("theme", Theme.current().name);
		root.add("custom", GSON.toJsonTree(new int[] {Theme.custom().first, Theme.custom().second}));
		root.addProperty("hud", 3);
		root.add("stars", GSON.toJsonTree(dev.halcyon.gui.HalcyonScreen.starred()));
		root.add("panels", GSON.toJsonTree(dev.halcyon.gui.HalcyonScreen.places()));
		root.addProperty("legit", Legit.on());
		root.add("paused", GSON.toJsonTree(Legit.paused()));
		JsonObject modules = new JsonObject();
		for (Module m : Modules.all()) {
			JsonObject o = new JsonObject();
			o.addProperty("on", m.enabled());
			o.addProperty("key", m.key);
			for (Setting s : m.settings) {
				JsonElement value = s.save();
				if (value != null) o.add(s.name, value);
			}
			modules.add(m.name, o);
		}
		root.add("modules", modules);
		try {
			Files.createDirectories(file.getParent());
			Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
			Files.writeString(tmp, GSON.toJson(root));
			Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			Halcyon.LOG.warn("Could not save {}", file, e);
		}
	}
}
