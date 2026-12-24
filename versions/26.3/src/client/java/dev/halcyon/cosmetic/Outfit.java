package dev.halcyon.cosmetic;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import dev.halcyon.core.Module;
import dev.halcyon.core.Setting;
import dev.halcyon.misc.Social;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;

/** What one player wears and how they walk: yours are the modules themselves, others tell theirs through {@link Social}. */
final class Outfit {
	static final int MOST = 3000;
	private static final Gson GSON = new Gson();
	private static final Map<UUID, Outfit> OTHERS = new HashMap<>();
	static final Outfit MINE = new Outfit("");

	Cosmetics.Wings wings;
	Cosmetics.Headwear head;
	Cosmetics.Tail tail;
	Cosmetics.Walk walk;
	Glows.Halo halo;
	Glows.Aura aura;
	Glows.Cape cape;
	/** How the wings are moving at the moment. */
	float open = 0.5F, last, beat, power, flapAt = 60;
	private final String from;

	private Outfit(String from) {
		this.from = from;
	}

	/** Whether this part is worn; somebody else's outfit has only the parts that are. */
	boolean wears(Module part) {
		return part != null && (this != MINE || part.enabled());
	}

	/** What this player wears, or null. */
	static Outfit of(Entity e) {
		if (e == null) return null;
		if (e == Minecraft.getInstance().player) return MINE;
		String now = Social.wearing(e.getUUID());
		if (now.isEmpty()) return null;
		Outfit o = OTHERS.get(e.getUUID());
		if (o == null || !o.from.equals(now)) OTHERS.put(e.getUUID(), o = read(now));
		return o;
	}

	static Outfit of(int id) {
		var level = Minecraft.getInstance().level;
		return level == null ? null : of(level.getEntity(id));
	}

	static void tidy() {
		OTHERS.keySet().removeIf(id -> Social.wearing(id).isEmpty());
	}

	// ---- for the way there and back ----

	static String write() {
		JsonObject all = new JsonObject();
		put(all, "wings", MINE.wings);
		put(all, "head", MINE.head);
		put(all, "tail", MINE.tail);
		put(all, "walk", MINE.walk);
		put(all, "halo", MINE.halo);
		put(all, "aura", MINE.aura);
		put(all, "cape", MINE.cape);
		return all.isEmpty() ? "" : all.toString();
	}

	private static void put(JsonObject all, String name, Module part) {
		if (!MINE.wears(part)) return;
		JsonObject o = words(part, false);
		// Your own picture stays with you.
		if (part == MINE.cape && MINE.cape.custom()) o.addProperty("Picture", "Glasune");
		all.add(name, o);
	}

	static JsonObject words(Module part, boolean switches) {
		JsonObject o = new JsonObject();
		for (Setting s : part.settings) {
			if (s instanceof Setting.Tint t) {
				// Your theme's colours, not those of whoever looks.
				JsonObject c = t.save().getAsJsonObject();
				c.addProperty("theme", false);
				c.addProperty("first", t.a());
				c.addProperty("second", t.b());
				o.add(s.name, c);
			} else if (s instanceof Setting.Choice || s instanceof Setting.Range || switches && s instanceof Setting.Toggle) o.add(s.name, s.save());
		}
		return o;
	}

	private static Outfit read(String from) {
		Outfit o = new Outfit(from);
		try {
			JsonObject all = from.length() > MOST ? null : GSON.fromJson(from, JsonObject.class);
			if (all == null) return o;
			o.wings = part(all, "wings", Cosmetics.Wings::new);
			o.head = part(all, "head", Cosmetics.Headwear::new);
			o.tail = part(all, "tail", Cosmetics.Tail::new);
			o.walk = part(all, "walk", Cosmetics.Walk::new);
			o.halo = part(all, "halo", Glows.Halo::new);
			o.aura = part(all, "aura", Glows.Aura::new);
			o.cape = part(all, "cape", Glows.Cape::new);
			if (o.cape != null && o.cape.custom()) o.cape = null;
		} catch (RuntimeException e) {
			// From a newer Glasune or no Glasune at all; what was read so far is worn.
		}
		return o;
	}

	private static <T extends Module> T part(JsonObject all, String name, Supplier<T> fresh) {
		return part(all, name, fresh, false);
	}

	static <T extends Module> T part(JsonObject all, String name, Supplier<T> fresh, boolean switches) {
		if (!all.has(name) || !all.get(name).isJsonObject()) return null;
		JsonObject o = all.getAsJsonObject(name);
		T part = fresh.get();
		for (Setting s : part.settings) {
			if (!o.has(s.name)) continue;
			// Not a number is no number for a renderer either.
			if (s instanceof Setting.Range && !Double.isFinite(o.get(s.name).getAsDouble())) continue;
			if (s instanceof Setting.Tint && o.getAsJsonObject(s.name).has("speed") && !(Math.abs(o.getAsJsonObject(s.name).get("speed").getAsFloat()) <= 10)) continue;
			if (s instanceof Setting.Tint || s instanceof Setting.Choice || s instanceof Setting.Range || switches && s instanceof Setting.Toggle) s.load(o.get(s.name));
		}
		return part;
	}
}
