package dev.halcyon.visual;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import dev.halcyon.cosmetic.Cosmetics;
import dev.halcyon.core.Module;
import dev.halcyon.misc.Link;
import dev.halcyon.misc.Social;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/** The effects of others with Glasune, in their own colours. Rings, trails and steps come from how they move; hits are told. */
public final class Shared {
	private static final Minecraft mc = Minecraft.getInstance();
	private static final Gson GSON = new Gson();
	private static final int MOST = 5000, AT_ONCE = 16;
	private static final double FAR = 64;
	private static final Map<UUID, Kit> KITS = new HashMap<>();
	private static long said;

	private static final class Kit {
		final String from;
		VisualModules.Trail trail;
		VisualModules.JumpRings jumps;
		VisualModules.Flames flames;
		VisualModules.SlamWave slam;
		VisualModules.HitBurst burst;
		VisualModules.Finisher finisher;
		VisualModules.ProjectileTrails shots;

		Kit(String from) {
			this.from = from;
			try {
				JsonObject all = from.length() > MOST ? null : GSON.fromJson(from, JsonObject.class);
				if (all == null) return;
				trail = Cosmetics.hear(all, "trail", VisualModules.Trail::new);
				jumps = Cosmetics.hear(all, "jumps", VisualModules.JumpRings::new);
				flames = Cosmetics.hear(all, "flames", VisualModules.Flames::new);
				slam = Cosmetics.hear(all, "slam", VisualModules.SlamWave::new);
				burst = Cosmetics.hear(all, "burst", VisualModules.HitBurst::new);
				finisher = Cosmetics.hear(all, "finisher", VisualModules.Finisher::new);
				shots = Cosmetics.hear(all, "shots", VisualModules.ProjectileTrails::new);
			} catch (RuntimeException e) {
				// From a newer Glasune; what was read so far is shown.
			}
		}
	}

	private Shared() {
	}

	/** Your own effects in words; empty when all are off. */
	public static String own() {
		JsonObject all = new JsonObject();
		Map<String, Module> parts = VisualModules.shown();
		for (var e : parts.entrySet()) if (e.getValue().enabled()) all.add(e.getKey(), Cosmetics.words(e.getValue()));
		return all.isEmpty() ? "" : all.toString();
	}

	/** What you just did: 0 a hit, 1 a strong one, 2 a smash, 3 somebody fell. */
	static void tell(int kind, Vec3 at, Vec3 feet, double power, int target) {
		long now = System.currentTimeMillis();
		if (kind < 2 && now - said < 250) return;
		said = now;
		Social.effect(new Link.Effect(null, kind, at.x, at.y, at.z, feet.y, power, target));
	}

	/** What somebody else did. */
	public static void show(Link.Effect e) {
		if (mc.level == null || mc.player == null || !(mc.level.getPlayerByUUID(e.who()) instanceof Player p) || p == mc.player) return;
		Kit k = KITS.get(e.who());
		Vec3 at = new Vec3(e.x(), e.y(), e.z()), feet = new Vec3(e.x(), e.feet(), e.z());
		if (k == null || p.distanceToSqr(at) > 24 * 24 || Math.abs(e.y() - e.feet()) > 6 || p.distanceToSqr(mc.player) > FAR * FAR) return;
		if (e.kind() == 3) {
			if (k.finisher != null) k.finisher.add(feet);
			return;
		}
		if (k.burst != null) k.burst.fire(at, e.kind() > 0);
		if (e.kind() == 2 && k.slam != null) k.slam.add(feet, Math.max(0.9, Math.min(1.9, e.power())));
		if (k.flames != null && mc.level.getEntity(e.target()) instanceof LivingEntity hit && hit.distanceToSqr(at) < 36) k.flames.hit(hit, e.kind() == 2);
	}

	static boolean trails(Entity e) {
		Kit k = e == null ? null : KITS.get(e.getUUID());
		return k != null && k.trail != null;
	}

	static boolean shoots(Entity owner) {
		Kit k = owner == null ? null : KITS.get(owner.getUUID());
		return k != null && k.shots != null;
	}

	static void tick() {
		KITS.keySet().removeIf(id -> Social.shining(id).isEmpty() || mc.level.getPlayerByUUID(id) == null);
		for (Player p : mc.level.players()) {
			if (p == mc.player) continue;
			String now = Social.shining(p.getUUID());
			if (now.isEmpty()) continue;
			Kit k = KITS.get(p.getUUID());
			if (k == null && KITS.size() >= AT_ONCE) continue;
			if (k == null || !k.from.equals(now)) KITS.put(p.getUUID(), k = new Kit(now));
			boolean near = p.distanceToSqr(mc.player) < FAR * FAR && !p.isInvisible() && !p.isSpectator();
			if (k.trail != null) k.trail.follow(p, near);
			if (k.jumps != null) k.jumps.follow(p, near);
			if (k.flames != null && near) k.flames.step(p);
			if (k.shots != null) k.shots.follow(o -> near && o == p);
		}
	}

	static void render(float partial) {
		for (Kit k : KITS.values()) {
			if (k.burst != null) k.burst.render();
			if (k.slam != null) k.slam.render();
			if (k.finisher != null) k.finisher.render();
			if (k.trail != null) k.trail.render(partial);
			if (k.jumps != null) k.jumps.render();
			if (k.shots != null) k.shots.render(partial);
			if (k.flames != null) k.flames.render();
		}
	}

	static void clear() {
		KITS.clear();
	}

	/** For the tests. */
	public static int kits() {
		return KITS.size();
	}

	/** Rings of others on the ground at the moment, for the tests. */
	public static int rings() {
		return KITS.values().stream().mapToInt(k -> k.jumps == null ? 0 : k.jumps.rings.size()).sum();
	}
}
