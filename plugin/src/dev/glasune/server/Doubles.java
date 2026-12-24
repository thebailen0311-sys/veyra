package dev.glasune.server;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.Display;
import org.bukkit.entity.Player;
import org.bukkit.entity.Pose;
import org.bukkit.entity.TextDisplay;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Transformation;

/**
 * Whoever shares their own model walks about as a figure of blocks for players without Glasune. The real player stays where
 * they are and is only unseen, so hits, reach, armour and the held item are the game's own.
 */
final class Doubles {
	private static final int EVERY = 2;
	private static final double FAR = 48;

	private static final class Copy {
		final Rig rig;
		final List<Display> pieces = new ArrayList<>();
		final Set<UUID> watching = new HashSet<>();
		TextDisplay name;
		Location last;
		float speed, phase;

		Copy(Rig.Look look) {
			rig = new Rig(look);
		}
	}

	private final Plugin plugin;
	private final Stage stage;
	private final Map<UUID, Copy> all = new HashMap<>();
	private final Veil veil;
	private int ticks;

	Doubles(Plugin plugin, Stage stage) {
		this.plugin = plugin;
		this.stage = stage;
		Veil v = null;
		try {
			v = new Veil();
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			plugin.getLogger().warning("This server version is new to GlasuneFriends: own models are shown to players without Glasune only during emotes (" + e + ")");
		}
		veil = v;
	}

	/** The look of a shared model, or null when it is no longer shared. */
	void set(UUID id, Rig.Look look) {
		Copy was = all.remove(id);
		if (was != null) close(id, was);
		if (look != null && veil != null) all.put(id, new Copy(look));
	}

	private boolean stands(Player p) {
		return p != null && !p.isDead() && !p.isInvisible() && p.getGameMode() != GameMode.SPECTATOR && !p.isInsideVehicle() && (p.getPose() == Pose.STANDING || p.getPose() == Pose.SNEAKING) && !stage.shows(p.getUniqueId());
	}

	void tick() {
		ticks++;
		for (var e : all.entrySet()) {
			Copy c = e.getValue();
			Player p = plugin.getServer().getPlayer(e.getKey());
			if (!stands(p)) {
				close(e.getKey(), c);
				continue;
			}
			Location now = p.getLocation();
			if (c.last != null && c.last.getWorld() != now.getWorld()) close(e.getKey(), c);
			// The same sums the game does for the legs of a player.
			float went = c.last == null ? 0 : (float) Math.hypot(now.getX() - c.last.getX(), now.getZ() - c.last.getZ());
			c.speed += (Math.min(1, went * 4) - c.speed) * 0.4F;
			c.phase += c.speed;
			c.last = now.clone();
			if (ticks % 10 == 0) watch(p, c, now);
			if (c.watching.isEmpty()) continue;
			// The game says it again whenever you sneak or run, so this is said again too.
			for (UUID id : c.watching) veil.tell(plugin.getServer().getPlayer(id), p, true);
			if (ticks % EVERY != 0) continue;
			pose(p, c);
			Location at = flat(now);
			for (int i = 0; i < c.pieces.size(); i++) {
				Display d = c.pieces.get(i);
				if (!d.isValid()) {
					// Its chunk took it along.
					close(e.getKey(), c);
					break;
				}
				d.teleport(at);
				Transformation want = Stage.how(c.rig.pieces.get(i));
				if (want.equals(d.getTransformation())) continue;
				d.setInterpolationDelay(0);
				d.setTransformation(want);
			}
			if (c.name != null) {
				c.name.teleport(at.clone().add(0, 2.12, 0));
				c.name.setTextOpacity(p.isSneaking() ? (byte) 60 : (byte) -1);
			}
		}
	}

	private static Location flat(Location l) {
		l = l.clone();
		l.setYaw(0);
		l.setPitch(0);
		return l;
	}

	private static void pose(Player p, Copy c) {
		Location l = p.getLocation();
		c.rig.stand(c.phase, c.speed, l.getYaw() - p.getBodyYaw(), l.getPitch(), p.isSneaking(), p.getBodyYaw());
	}

	private void watch(Player p, Copy c, Location now) {
		c.watching.removeIf(id -> plugin.getServer().getPlayer(id) == null);
		for (Player v : plugin.getServer().getOnlinePlayers()) {
			boolean want = v != p && v.canSee(p) && stage.wants(v, now) && v.getLocation().distanceSquared(now) < FAR * FAR, has = c.watching.contains(v.getUniqueId());
			if (want && !has) {
				if (c.pieces.isEmpty()) open(p, c, flat(now));
				c.watching.add(v.getUniqueId());
				for (Display d : c.pieces) v.showEntity(plugin, d);
				v.showEntity(plugin, c.name);
			} else if (!want && has) leave(p, c, v.getUniqueId());
		}
		if (c.watching.isEmpty()) remove(c);
	}

	private void open(Player p, Copy c, Location at) {
		pose(p, c);
		for (Rig.Piece piece : c.rig.pieces) {
			Display d = Stage.hidden(at, org.bukkit.entity.BlockDisplay.class, e -> e.setBlock(Stage.block(piece.what)));
			d.setTransformation(Stage.how(piece));
			d.setInterpolationDuration(EVERY);
			d.setTeleportDuration(EVERY + 1);
			d.setShadowRadius(0);
			c.pieces.add(d);
		}
		// The game shows no name over somebody unseen.
		c.name = Stage.hidden(at.clone().add(0, 2.12, 0), TextDisplay.class, e -> {
			e.text(Component.text(p.getName()));
			e.setBillboard(Display.Billboard.CENTER);
			e.setTeleportDuration(EVERY + 1);
		});
	}

	private void leave(Player p, Copy c, UUID id) {
		c.watching.remove(id);
		Player v = plugin.getServer().getPlayer(id);
		if (v == null) return;
		for (Display d : c.pieces) v.hideEntity(plugin, d);
		if (c.name != null) v.hideEntity(plugin, c.name);
		if (p != null) veil.tell(v, p, false);
	}

	private void close(UUID id, Copy c) {
		Player p = plugin.getServer().getPlayer(id);
		for (UUID v : Set.copyOf(c.watching)) leave(p, c, v);
		c.watching.clear();
		c.last = null;
		remove(c);
	}

	private static void remove(Copy c) {
		c.pieces.forEach(Display::remove);
		c.pieces.clear();
		if (c.name != null) c.name.remove();
		c.name = null;
	}

	void stop() {
		for (var e : all.entrySet()) close(e.getKey(), e.getValue());
		all.clear();
	}

	/** Tells one player that another is unseen. The server's own interface cannot say that to just one. */
	private static final class Veil {
		private final Constructor<?> packet, value;
		private final Object bytes;
		private Method handle, send;
		private Field line;

		Veil() throws ReflectiveOperationException {
			Class<?> v = Class.forName("net.minecraft.network.syncher.SynchedEntityData$DataValue"), kind = Class.forName("net.minecraft.network.syncher.EntityDataSerializer");
			value = v.getDeclaredConstructor(int.class, kind, Object.class);
			bytes = Class.forName("net.minecraft.network.syncher.EntityDataSerializers").getField("BYTE").get(null);
			packet = Class.forName("net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket").getConstructor(int.class, List.class);
			line = Class.forName("net.minecraft.server.level.ServerPlayer").getField("connection");
			send = line.getType().getMethod("send", Class.forName("net.minecraft.network.protocol.Packet"));
		}

		void tell(Player to, Player about, boolean unseen) {
			if (to == null) return;
			int f = (about.getFireTicks() > 0 ? 1 : 0) | (about.isSneaking() ? 2 : 0) | (about.isSprinting() ? 8 : 0) | (about.isSwimming() ? 16 : 0) | (unseen || about.isInvisible() ? 32 : 0) | (about.isGlowing() ? 64 : 0) | (about.isGliding() ? 128 : 0);
			try {
				if (handle == null) handle = to.getClass().getMethod("getHandle");
				Object what = packet.newInstance(about.getEntityId(), List.of(value.newInstance(0, bytes, (byte) f)));
				send.invoke(line.get(handle.invoke(to)), what);
			} catch (ReflectiveOperationException e) {
				throw new IllegalStateException(e);
			}
		}
	}
}
