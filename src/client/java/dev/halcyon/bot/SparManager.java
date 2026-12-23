package dev.halcyon.bot;

import com.mojang.authlib.GameProfile;
import dev.halcyon.Halcyon;
import dev.halcyon.core.Modules;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ParticleStatus;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;

/** Runs a sparring session on the singleplayer server: rounds, score, and giving your own items back. */
public final class SparManager {
	/** Snapshot for the HUD, replaced as a whole so the render thread never sees half of one. */
	public record View(boolean active, String name, String plan, int wins, int losses) {
	}

	private static final View NOTHING = new View(false, "", "", 0, 0);
	private static final int HUMAN_TOTEMS = 3;

	private static volatile View view = NOTHING;
	private static volatile boolean stopRequested;

	// Everything below belongs to the server thread.
	private static final List<BotPlayer> bots = new ArrayList<>();
	private static UUID human;
	private static boolean kitted;
	private static boolean humanWasDead;
	private static int wins, losses, nextRound;
	/** What the two highest levels have found out about you. */
	private static Learned memory;

	private static void equip(ServerPlayer player, int totems) {
		Kit.give(player, totems, Modules.spar.gear.index);
	}

	private SparManager() {
	}

	public static View view() {
		return view;
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(SparManager::tick);
		// Give items back before the world writes the player to disk.
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			if (handler.player.getUUID().equals(human)) {
				restore(handler.player);
				finish(server);
			}
		});
		// Covers a crash during a session: the saved items are still next to the world.
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			if (!(handler.player instanceof BotPlayer) && bots.isEmpty()) restore(handler.player);
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			bots.clear();
			human = null;
			kitted = false;
			view = NOTHING;
			Modules.spar.sessionEnded();
		});
	}

	/** Client thread. */
	static boolean start() {
		Minecraft mc = Minecraft.getInstance();
		MinecraftServer server = mc.getSingleplayerServer();
		if (server == null || mc.player == null) {
			if (mc.player != null) {
				mc.player.displayClientMessage(Component.literal("Sparring bots work in your own singleplayer worlds.").withStyle(ChatFormatting.GRAY), true);
			}
			return false;
		}
		UUID id = mc.player.getUUID();
		stopRequested = false;
		server.execute(() -> open(server, id));
		return true;
	}

	static void requestStop() {
		stopRequested = true;
	}

	/** True while the player wears borrowed gear that must not drop or be kept. */
	public static boolean usesKit(ServerPlayer player) {
		return kitted && player.getUUID().equals(human);
	}

	/** How often each technique connected this round; used by the tests. */
	public static Map<String, Integer> tally() {
		Map<String, Integer> all = new java.util.TreeMap<>();
		for (BotPlayer b : List.copyOf(bots)) b.brain.tally.forEach((k, v) -> all.merge(k, v, Integer::sum));
		return all;
	}

	/** Whether the bot's shield is knocked out right now; used by the tests. */
	public static boolean shieldBroken() {
		return !bots.isEmpty() && bots.getFirst().getCooldowns().isOnCooldown(new ItemStack(net.minecraft.world.item.Items.SHIELD));
	}

	/** Makes the bot repeat one plan, or everything again for an empty name. Used by the tests. */
	public static void rehearse(String plan) {
		BotBrain.rehearse = plan.isEmpty() ? null : BotBrain.Plan.valueOf(plan);
	}

	private static void open(MinecraftServer server, UUID id) {
		ServerPlayer player = server.getPlayerList().getPlayer(id);
		if (player == null || !bots.isEmpty()) return;
		human = id;
		wins = losses = 0;
		humanWasDead = false;
		if (Modules.spar.kit.on) {
			if (backup(player)) {
				kitted = true;
				player.setGameMode(GameType.SURVIVAL);
				equip(player, HUMAN_TOTEMS);
			} else {
				player.displayClientMessage(Component.literal("Could not store your items safely, so you keep them on.").withStyle(ChatFormatting.GRAY), false);
			}
		}
		spawnAll(server, player);
	}

	private static final String[] FLOCK = {"", "Swift", "Harrier", "Shrike", "Falcon"};

	private static void spawnAll(MinecraftServer server, ServerPlayer player) {
		for (int i = 0; i < Modules.spar.count.i(); i++) spawn(server, player, i);
	}

	private static void spawn(MinecraftServer server, ServerPlayer player, int index) {
		Skill skill = Modules.spar.skill();
		String called = index == 0 ? skill.bot() : FLOCK[index];
		ServerLevel level = player.level();
		GameProfile profile = new GameProfile(UUIDUtil.createOfflinePlayerUUID("halcyon:" + called), called);
		ClientInformation info = new ClientInformation("en_us", 8, ChatVisiblity.HIDDEN, false, 127, HumanoidArm.RIGHT, false, false, ParticleStatus.MINIMAL);
		BotPlayer next = new BotPlayer(server, level, profile, info, skill);
		Vec3 at = place(level, next, player, index);
		next.snapTo(at.x, at.y, at.z, Mth.wrapDegrees(player.getYRot() + 180), 0);
		FakeConnection line = new FakeConnection();
		server.getPlayerList().placeNewPlayer(line, next, CommonListenerCookie.createInitial(profile, false));
		line.attach(next);
		next.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
		next.setGameMode(GameType.SURVIVAL);
		equip(next, skill.totems());
		if (skill.technique() >= 1 && Modules.spar.study.on) {
			if (memory == null) memory = new Learned("halcyon-learned-practice.json");
			next.brain.learned = memory;
		}
		next.brain.setTarget(player);
		bots.add(next);
	}

	/** Seven blocks in front of the player if there is room, otherwise the nearest free spot around them. */
	private static Vec3 place(ServerLevel level, BotPlayer body, ServerPlayer player, int index) {
		for (int turn = 0; turn < 12; turn++) {
			double yaw = Math.toRadians(player.getYRot() + index * 72 + turn * 30);
			for (double y = 0; y <= 4; y = y > 0 ? -y : -y + 1) {
				Vec3 p = player.position().add(-Math.sin(yaw) * 7, y, Math.cos(yaw) * 7);
				var box = body.getDimensions(net.minecraft.world.entity.Pose.STANDING).makeBoundingBox(p);
				if (level.noCollision(box) && !level.noCollision(box.move(0, -1, 0))) return p;
			}
		}
		return player.position();
	}

	private static void tick(MinecraftServer server) {
		if (human == null) return;
		ServerPlayer player = server.getPlayerList().getPlayer(human);
		if (player == null) return;
		if (stopRequested) {
			// Someone looking at the respawn screen has no inventory to give items back to yet.
			if (kitted && !player.isAlive()) return;
			restore(player);
			finish(server);
			return;
		}

		if (!player.isAlive()) {
			if (!humanWasDead) {
				losses++;
				for (BotPlayer b : bots) b.brain.ended(true);
				if (memory != null) memory.save();
				humanWasDead = true;
			}
		} else if (humanWasDead) {
			humanWasDead = false;
			if (kitted) {
				player.setGameMode(GameType.SURVIVAL);
				equip(player, HUMAN_TOTEMS);
			}
			dismiss(server);
			nextRound = 40;
		}

		boolean fighting = !bots.isEmpty();
		for (BotPlayer b : List.copyOf(bots)) {
			b.brain.setTarget(nearest(b, player));
			if (!b.isAlive() && b.deathTime == 1) b.brain.ended(false);
			if (!b.isAlive() && b.deathTime >= 19 || b.isRemoved()) {
				server.getPlayerList().remove(b);
				bots.remove(b);
			}
		}
		if (fighting && bots.isEmpty() && player.isAlive()) {
			wins++;
			if (memory != null) memory.save();
			nextRound = 50;
		} else if (bots.isEmpty() && player.isAlive() && --nextRound <= 0) {
			if (Modules.spar.rematch.on) {
				if (kitted) equip(player, HUMAN_TOTEMS);
				spawnAll(server, player);
			} else {
				stopRequested = true;
			}
		}
		String who = bots.isEmpty() ? "Next round" : bots.size() == 1 ? bots.getFirst().getGameProfile().name() : bots.size() + " opponents";
		view = new View(true, who, bots.isEmpty() ? "Get ready" : bots.getFirst().brain.status(), wins, losses);
	}

	/** Practice bots go for whoever is closest, or only for you when it is not a free for all. */
	private static ServerPlayer nearest(BotPlayer b, ServerPlayer player) {
		ServerPlayer best = player.isAlive() ? player : null;
		if (!Modules.spar.ffa.on) return best;
		double close = best == null ? Double.MAX_VALUE : b.distanceToSqr(best);
		for (BotPlayer other : bots) {
			// A little loyalty to the current fight comes from the margin.
			if (other != b && other.isAlive() && b.distanceToSqr(other) < close * 0.8) {
				close = b.distanceToSqr(other);
				best = other;
			}
		}
		return best;
	}

	private static void dismiss(MinecraftServer server) {
		for (BotPlayer b : List.copyOf(bots)) server.getPlayerList().remove(b);
		bots.clear();
	}

	private static void finish(MinecraftServer server) {
		dismiss(server);
		human = null;
		kitted = false;
		stopRequested = false;
		view = NOTHING;
		Modules.spar.sessionEnded();
	}

	// ---- your own items ----

	private static Path file(MinecraftServer server, UUID id) {
		return server.getWorldPath(LevelResource.ROOT).resolve("halcyon-items-" + id + ".dat");
	}

	private static boolean backup(ServerPlayer player) {
		RegistryOps<Tag> ops = player.registryAccess().createSerializationContext(NbtOps.INSTANCE);
		Inventory inv = player.getInventory();
		List<ItemStack> items = new ArrayList<>();
		for (int i = 0; i < inv.getContainerSize(); i++) items.add(inv.getItem(i).copy());
		CompoundTag tag = new CompoundTag();
		tag.putInt("mode", player.gameMode.getGameModeForPlayer().getId());
		tag.putInt("slot", inv.getSelectedSlot());
		try {
			tag.put("items", ItemStack.OPTIONAL_CODEC.listOf().encodeStart(ops, items).getOrThrow());
			NbtIo.writeCompressed(tag, file(player.level().getServer(), player.getUUID()));
			return true;
		} catch (IOException | RuntimeException e) {
			Halcyon.LOG.error("Could not back up items before sparring", e);
			return false;
		}
	}

	private static void restore(ServerPlayer player) {
		Path file = file(player.level().getServer(), player.getUUID());
		if (!Files.exists(file)) return;
		RegistryOps<Tag> ops = player.registryAccess().createSerializationContext(NbtOps.INSTANCE);
		try {
			CompoundTag tag = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
			List<ItemStack> items = ItemStack.OPTIONAL_CODEC.listOf().parse(ops, tag.get("items")).getOrThrow();
			Inventory inv = player.getInventory();
			inv.clearContent();
			for (int i = 0; i < Math.min(items.size(), inv.getContainerSize()); i++) inv.setItem(i, items.get(i));
			inv.setSelectedSlot(tag.getIntOr("slot", 0));
			player.setGameMode(GameType.byId(tag.getIntOr("mode", 0)));
			player.inventoryMenu.broadcastChanges();
			Files.delete(file);
		} catch (IOException | RuntimeException e) {
			// The file stays where it is, so nothing is lost.
			Halcyon.LOG.error("Could not give items back; they are still in {}", file, e);
		}
	}
}
