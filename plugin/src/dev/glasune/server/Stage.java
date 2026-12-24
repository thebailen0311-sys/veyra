package dev.glasune.server;

import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import java.awt.image.BufferedImage;
import java.net.URI;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import javax.imageio.ImageIO;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Color;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.SoundCategory;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Emotes for players without Glasune: while somebody dances they see a copy made of display entities instead of the
 * player. Glasune players never get these. Whoever hits the copy hits the player.
 */
final class Stage implements Listener {
	static final UUID PACK = UUID.nameUUIDFromBytes("veyra-emote-sounds".getBytes());
	private static final double FAR = 64;
	private static final int EVERY = 2, DROPS = 44, MOST = 260;
	private static final String[] MUCK = {"brown_terracotta", "brown_concrete", "brown_concrete_powder", "packed_mud"};

	private final Plugin plugin;
	private final Predicate<UUID> glasune;
	private final Map<UUID, Show> shows = new HashMap<>();
	private final Map<UUID, Rig.Look> looks = new HashMap<>(), models = new HashMap<>();
	private final Doubles doubles;
	private final Set<UUID> pack = new HashSet<>();
	private final List<Drop> drops = new ArrayList<>();
	private final List<Splat> splats = new ArrayList<>();
	private final Map<UUID, Integer> dirty = new HashMap<>();
	private int ticks;

	private final class Show {
		final Player who;
		final Location at;
		final Rig rig;
		final long since = System.nanoTime();
		final List<Display> pieces = new ArrayList<>();
		final Set<UUID> watching = new HashSet<>();
		Interaction body;
		int round = -1;
		boolean burst;
		final Set<Float> played = new HashSet<>();

		Show(Player who, int emote) {
			this.who = who;
			at = who.getLocation();
			at.setYaw(0);
			at.setPitch(0);
			// These two are not for somebody's own model, as in the client.
			Rig.Look own = emote == Rig.TWERK || emote == Rig.BAD_DOG ? null : models.get(who.getUniqueId());
			rig = new Rig(emote, own != null ? own : looks.getOrDefault(who.getUniqueId(), Rig.Look.plain()));
		}

		float age() {
			return (System.nanoTime() - since) / 1.0E9F;
		}
	}

	private static final class Drop {
		BlockDisplay shown;
		Location at;
		Vector way;
		int wait, age;
		float size;
		String block;
	}

	/** Kept as numbers too: the entities go when their chunk does, and come back with it. */
	private static final class Splat {
		Location at;
		Transformation how;
		String block;
		BlockDisplay shown;
	}

	Stage(Plugin plugin, Predicate<UUID> glasune) {
		this.plugin = plugin;
		this.glasune = glasune;
		doubles = new Doubles(plugin, this);
	}

	boolean shows(UUID id) {
		return shows.containsKey(id);
	}

	/** Somebody shares their own model from now on, or (null) no longer. */
	void model(UUID id, java.nio.file.Path file) {
		sharing.put(id, file == null ? "" : file.getFileName().toString());
		if (file == null) {
			models.remove(id);
			doubles.set(id, null);
			return;
		}
		String name = file.getFileName().toString();
		plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
			try {
				Rig.Look look = Figure.read(java.nio.file.Files.readAllBytes(file));
				plugin.getServer().getScheduler().runTask(plugin, () -> {
					if (!name.equals(sharing.get(id)) || plugin.getServer().getPlayer(id) == null) return;
					models.put(id, look);
					doubles.set(id, look);
				});
			} catch (java.io.IOException | RuntimeException e) {
				plugin.getLogger().warning("The model of " + id + " could not be read: " + e);
			}
		});
	}

	private final Map<UUID, String> sharing = new HashMap<>();

	/** @param told the client's number: emote + 16 * sound, or -1 */
	void emote(UUID id, int told) {
		end(id);
		Player who = plugin.getServer().getPlayer(id);
		int emote = told % 16;
		if (told < 0 || emote >= Rig.EMOTES.length || who == null || who.isDead() || who.isInvisible() || who.isInsideVehicle()) return;
		shows.put(id, new Show(who, emote));
	}

	/** Reads the skin once, away from the main thread. */
	void look(Player p) {
		UUID id = p.getUniqueId();
		if (looks.containsKey(id)) return;
		URL url = p.getPlayerProfile().getTextures().getSkin();
		if (url == null || !"textures.minecraft.net".equals(url.getHost())) return;
		plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
			try {
				var c = URI.create("https://textures.minecraft.net" + url.getPath()).toURL().openConnection();
				c.setConnectTimeout(5000);
				c.setReadTimeout(5000);
				BufferedImage skin;
				try (var in = c.getInputStream()) {
					skin = ImageIO.read(in);
				}
				Rig.Look look = Rig.Look.of(skin);
				plugin.getServer().getScheduler().runTask(plugin, () -> looks.put(id, look));
			} catch (Exception e) {
				plugin.getLogger().fine("No skin for " + id + ": " + e);
			}
		});
	}

	void end(UUID id) {
		Show s = shows.remove(id);
		if (s != null) close(s);
	}

	private void close(Show s) {
		for (UUID v : Set.copyOf(s.watching)) leave(s, v);
		s.pieces.forEach(Entity::remove);
		s.pieces.clear();
		if (s.body != null) s.body.remove();
		s.body = null;
	}

	void stop() {
		for (UUID id : Set.copyOf(shows.keySet())) end(id);
		doubles.stop();
		for (Drop d : drops) if (d.shown != null) d.shown.remove();
		for (Splat s : splats) if (s.shown != null) s.shown.remove();
		drops.clear();
		splats.clear();
	}

	boolean wants(Player v, Location at) {
		return !glasune.test(v.getUniqueId()) && v.getTicksLived() > 60 && v.getWorld() == at.getWorld() && v.getLocation().distanceSquared(at) < FAR * FAR;
	}

	static <T extends Entity> T hidden(Location at, Class<T> type, java.util.function.Consumer<T> how) {
		return at.getWorld().spawn(at, type, e -> {
			e.setVisibleByDefault(false);
			e.setPersistent(false);
			e.setGravity(false);
			how.accept(e);
		});
	}

	static BlockData block(String name) {
		Material m = Material.matchMaterial(name);
		return (m == null ? Material.BROWN_CONCRETE : m).createBlockData();
	}

	static Transformation how(Rig.Piece p) {
		return new Transformation(new Vector3f(p.at), new Quaternionf(p.turn), new Vector3f(p.size), new Quaternionf());
	}

	private void open(Show s) {
		for (Rig.Piece p : s.rig.pieces) {
			Display d = switch (p.kind) {
				case BLOCK -> hidden(s.at, BlockDisplay.class, e -> e.setBlock(block(p.what)));
				case HEAD -> hidden(s.at, ItemDisplay.class, e -> {
					ItemStack head = new ItemStack(Material.PLAYER_HEAD);
					head.editMeta(SkullMeta.class, m -> m.setPlayerProfile(s.who.getPlayerProfile()));
					e.setItemStack(head);
				});
				case TEXT -> hidden(s.at, TextDisplay.class, e -> {
					e.text(Component.text(p.what, TextColor.color(p.color)));
					e.setBackgroundColor(Color.fromARGB(0));
					e.setShadowed(true);
				});
			};
			d.setTransformation(how(p));
			d.setInterpolationDuration(EVERY);
			d.setShadowRadius(0);
			s.pieces.add(d);
		}
		// Something to hit: without it nobody could touch a dancer they only see a copy of.
		s.body = hidden(s.at, Interaction.class, e -> {
			e.setInteractionWidth(0.7F);
			e.setInteractionHeight(1.8F);
			e.setResponsive(true);
		});
	}

	private void join(Show s, Player v) {
		s.watching.add(v.getUniqueId());
		v.hidePlayer(plugin, s.who);
		for (Display d : s.pieces) v.showEntity(plugin, d);
		v.showEntity(plugin, s.body);
		sound(v, s);
	}

	private void leave(Show s, UUID id) {
		s.watching.remove(id);
		Player v = plugin.getServer().getPlayer(id);
		if (v == null) return;
		for (Display d : s.pieces) v.hideEntity(plugin, d);
		if (s.body != null) v.hideEntity(plugin, s.body);
		v.showPlayer(plugin, s.who);
		if (pack.contains(id)) v.stopSound("veyra:emote." + Rig.EMOTES[s.rig.emote], SoundCategory.PLAYERS);
	}

	private void sound(Player v, Show s) {
		if (pack.contains(v.getUniqueId())) v.playSound(s.at, "veyra:emote." + Rig.EMOTES[s.rig.emote], SoundCategory.PLAYERS, 0.7F, 1);
	}

	void tick() {
		ticks++;
		for (Show s : List.copyOf(shows.values())) {
			Location now = s.who.getLocation();
			if (!s.who.isOnline() || s.who.isDead() || now.getWorld() != s.at.getWorld() || now.distanceSquared(s.at) > 0.36) {
				end(s.who.getUniqueId());
				continue;
			}
			float t = s.age();
			if (s.rig.emote == Rig.TOILET && t > Rig.END) {
				end(s.who.getUniqueId());
				continue;
			}
			if (ticks % 10 == 0 || s.pieces.isEmpty()) {
				for (Player v : plugin.getServer().getOnlinePlayers()) {
					boolean want = v != s.who && wants(v, s.at);
					if (want && !s.watching.contains(v.getUniqueId())) {
						if (s.pieces.isEmpty()) {
							s.rig.pose(t, s.who.getBodyYaw());
							open(s);
						}
						join(s, v);
					} else if (!want && s.watching.contains(v.getUniqueId())) leave(s, v.getUniqueId());
				}
				s.watching.removeIf(id -> plugin.getServer().getPlayer(id) == null);
			}
			if (s.rig.emote == Rig.TOILET && t >= Rig.BURST && !s.burst) {
				s.burst = true;
				burst(s.at);
			}
			if (s.watching.isEmpty()) continue;
			int round = (int) (t / s.rig.length);
			if (round != s.round) {
				if (s.round >= 0) for (UUID id : s.watching) sound(plugin.getServer().getPlayer(id), s);
				s.round = round;
			}
			if (s.rig.emote == Rig.TOILET) noises(s, t);
			if (ticks % EVERY != 0) continue;
			s.rig.pose(t, s.who.getBodyYaw());
			for (int i = 0; i < s.pieces.size(); i++) {
				Display d = s.pieces.get(i);
				if (!d.isValid()) continue;
				Transformation want = how(s.rig.pieces.get(i));
				if (want.equals(d.getTransformation())) continue;
				d.setInterpolationDelay(0);
				d.setTransformation(want);
			}
		}
		doubles.tick();
		fly();
		if (ticks % 20 == 0) settle();
		if (ticks % 6 == 0) drip();
	}

	/** Sounds every client has, for those who took no sound pack. */
	private void noises(Show s, float t) {
		Object[][] all = {{1.0F, "entity.player.burp", 0.6F}, {3.4F, "entity.slime.squish", 0.5F}, {6.2F, "block.bubble_column.upwards_inside", 0.6F}, {8.0F, "entity.player.burp", 0.5F}, {11.0F, "entity.slime.squish", 0.6F}, {14.0F, "entity.player.burp", 0.55F},
			{19.2F, "item.bucket.empty", 0.8F}, {19.6F, "block.bubble_column.whirlpool_inside", 0.7F}, {21.0F, "item.bucket.empty", 0.7F}, {21.4F, "block.bubble_column.whirlpool_inside", 0.5F}, {22.4F, "entity.warden.heartbeat", 0.6F}, {23.4F, "entity.generic.explode", 1.4F}, {23.5F, "entity.slime.squish", 0.5F}};
		for (Object[] n : all) if (t >= (float) n[0] && t < (float) n[0] + 0.5F && s.played.add((float) n[0]))
			for (UUID id : s.watching) if (!pack.contains(id)) plugin.getServer().getPlayer(id).playSound(s.at, (String) n[1], SoundCategory.PLAYERS, 0.8F, (float) n[2]);
	}

	// ---- the mess ----

	private void burst(Location at) {
		if (drops.size() > 200) return;
		Random r = new Random();
		for (int i = 0; i < DROPS; i++) {
			Drop d = new Drop();
			double a = r.nextDouble() * Math.PI * 2, out = Math.pow(r.nextDouble(), 0.7) * 0.34;
			d.at = at.clone().add(Math.cos(a) * 0.12, 0.8, Math.sin(a) * 0.12);
			d.way = new Vector(Math.cos(a) * out, 0.38 + r.nextDouble() * 0.42, Math.sin(a) * out);
			d.wait = (int) (r.nextDouble() * 24);
			d.size = 0.08F + (float) Math.pow(r.nextDouble(), 2) * 0.14F;
			d.block = MUCK[r.nextInt(MUCK.length)];
			drops.add(d);
		}
	}

	private void show(Entity e, Location at) {
		for (Player v : plugin.getServer().getOnlinePlayers()) if (wants(v, at)) v.showEntity(plugin, e);
	}

	private void fly() {
		for (Iterator<Drop> all = drops.iterator(); all.hasNext(); ) {
			Drop d = all.next();
			if (d.wait-- > 0) continue;
			if (d.shown == null) {
				d.shown = hidden(d.at, BlockDisplay.class, e -> {
					e.setBlock(block(d.block));
					e.setTeleportDuration(1);
					e.setTransformation(new Transformation(new Vector3f(-d.size / 2), new Quaternionf(), new Vector3f(d.size), new Quaternionf()));
				});
				show(d.shown, d.at);
			}
			double far = d.way.length();
			boolean over = ++d.age > 160 || !d.at.isChunkLoaded() || !d.shown.isValid();
			var hit = over ? null : d.at.getWorld().rayTraceBlocks(d.at, d.way, far, FluidCollisionMode.NEVER, true);
			if (!over && d.age > 3) for (Player p : d.at.getWorld().getPlayers()) if (p.getBoundingBox().expand(0.1).contains(d.at.toVector())) {
				dirty.put(p.getUniqueId(), ticks + 1200);
				over = true;
				break;
			}
			if (hit != null && !over) {
				land(d, hit.getHitPosition().toLocation(d.at.getWorld()), hit.getHitBlockFace().getDirection());
				over = true;
			}
			if (over) {
				d.shown.remove();
				all.remove();
				continue;
			}
			d.at.add(d.way);
			d.shown.teleport(d.at);
			d.way.multiply(0.985).setY(d.way.getY() - 0.05);
		}
	}

	private void land(Drop d, Location at, Vector side) {
		Random r = new Random();
		Vector3f up = side.toVector3f();
		for (int i = 0; i < 2; i++) {
			float wide = d.size * (i == 0 ? 2.6F : 1.7F), thin = 0.012F + r.nextFloat() * 0.014F;
			Quaternionf turn = new Quaternionf().rotateTo(new Vector3f(0, 1, 0), up).rotateY(r.nextFloat() * 6.28F);
			Splat s = new Splat();
			s.at = at.clone().add(side.clone().multiply(0.003));
			s.at.setYaw(0);
			s.at.setPitch(0);
			s.block = i == 0 ? d.block : MUCK[r.nextInt(MUCK.length)];
			s.how = new Transformation(turn.transform(new Vector3f(-wide / 2 + (i == 0 ? 0 : wide * 0.5F), 0, -wide / 2)), turn, new Vector3f(wide, thin, wide * (0.7F + r.nextFloat() * 0.5F)), new Quaternionf());
			place(s);
			splats.add(s);
			if (splats.size() > MOST) {
				Splat old = splats.removeFirst();
				if (old.shown != null) old.shown.remove();
			}
		}
		for (Player v : plugin.getServer().getOnlinePlayers()) if (wants(v, at)) v.playSound(at, "block.slime_block.place", SoundCategory.PLAYERS, 0.3F, 0.7F);
	}

	private void place(Splat s) {
		s.shown = hidden(s.at, BlockDisplay.class, e -> {
			e.setBlock(block(s.block));
			e.setTransformation(s.how);
		});
		show(s.shown, s.at);
	}

	/** Once a second: brings back what its chunk took along and shows it to whoever has come near. */
	private void settle() {
		for (Splat s : splats) {
			if (!s.at.isWorldLoaded() || !s.at.isChunkLoaded()) continue;
			if (s.shown == null || !s.shown.isValid()) place(s);
			else for (Player v : s.at.getWorld().getPlayers()) {
				boolean sees = v.canSee(s.shown), may = !glasune.test(v.getUniqueId());
				if (may && !sees && wants(v, s.at)) v.showEntity(plugin, s.shown);
				else if (!may && sees) v.hideEntity(plugin, s.shown);
			}
		}
	}

	/** Whoever was hit drips for a minute, or until they get wet. */
	private void drip() {
		for (Iterator<Map.Entry<UUID, Integer>> i = dirty.entrySet().iterator(); i.hasNext(); ) {
			var e = i.next();
			Player p = plugin.getServer().getPlayer(e.getKey());
			if (p == null || e.getValue() < ticks || p.isInWaterOrRain()) {
				i.remove();
				continue;
			}
			Location at = p.getLocation().add(0, 1.2, 0);
			BlockData mud = block("brown_concrete_powder");
			for (Player v : p.getWorld().getPlayers()) if (v != p && wants(v, at)) v.spawnParticle(Particle.BLOCK, at, 3, 0.2, 0.4, 0.2, 0, mud);
		}
	}

	// ---- what players do ----

	@EventHandler(priority = EventPriority.LOWEST)
	public void onHit(PrePlayerAttackEntityEvent event) {
		for (Show s : List.copyOf(shows.values())) if (event.getAttacked().equals(s.body)) {
			event.setCancelled(true);
			Player from = event.getPlayer(), who = s.who;
			end(who.getUniqueId());
			// The hit goes where it was meant to.
			plugin.getServer().getScheduler().runTask(plugin, () -> {
				if (from.isOnline() && who.isOnline() && !who.isDead() && from.getWorld() == who.getWorld() && from.getEyeLocation().distanceSquared(who.getLocation().add(0, 1, 0)) < 25) from.attack(who);
			});
			return;
		}
	}

	@EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
	public void onHurt(EntityDamageEvent event) {
		if (event.getEntity() instanceof Player p) end(p.getUniqueId());
	}

	@EventHandler
	public void onPack(PlayerResourcePackStatusEvent event) {
		if (!PACK.equals(event.getID())) return;
		if (event.getStatus() == PlayerResourcePackStatusEvent.Status.SUCCESSFULLY_LOADED) pack.add(event.getPlayer().getUniqueId());
	}

	@EventHandler
	public void onQuit(PlayerQuitEvent event) {
		UUID id = event.getPlayer().getUniqueId();
		end(id);
		models.remove(id);
		sharing.remove(id);
		doubles.set(id, null);
		looks.remove(id);
		pack.remove(id);
		dirty.remove(id);
		for (Show s : shows.values()) s.watching.remove(id);
	}
}
