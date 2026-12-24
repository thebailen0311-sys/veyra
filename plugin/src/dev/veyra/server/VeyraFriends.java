package dev.veyra.server;

import java.io.IOException;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

/** Lets Veyra players on this server see each other's icon and emotes, hear their sounds, be friends and write; and everybody else see the emotes. */
public final class VeyraFriends extends JavaPlugin implements Listener {
	private static final String CHANNEL = "veyra:link";
	private Hub hub;
	private Stage stage;

	@Override
	public void onEnable() {
		try {
			hub = new Hub(getDataFolder().toPath());
		} catch (IOException | RuntimeException e) {
			getLogger().log(java.util.logging.Level.SEVERE, "Could not read what was saved; nothing was changed", e);
			getServer().getPluginManager().disablePlugin(this);
			return;
		}
		getServer().getMessenger().registerOutgoingPluginChannel(this, CHANNEL);
		getServer().getMessenger().registerIncomingPluginChannel(this, CHANNEL, (channel, player, data) -> {
			hub.open(player.getUniqueId(), player.getName(), out -> send(player, out));
			hub.receive(player.getUniqueId(), data);
		});
		getServer().getPluginManager().registerEvents(this, this);
		saveDefaultConfig();
		if (getConfig().getBoolean("emotes-for-everyone", true)) {
			stage = new Stage(this, hub::veyra);
			hub.emotes = stage::emote;
			if (getConfig().getBoolean("models-for-everyone", true)) hub.models = stage::model;
			getServer().getPluginManager().registerEvents(stage, this);
			getServer().getScheduler().runTaskTimer(this, stage::tick, 1, 1);
			for (Player p : getServer().getOnlinePlayers()) stage.look(p);
		}
		getServer().getScheduler().runTaskTimer(this, () -> hub.tick(), 1, 1);
		getServer().getScheduler().runTaskTimer(this, this::save, 1200, 1200);
	}

	private void send(Player to, byte[] data) {
		if (to.isOnline()) to.sendPluginMessage(this, CHANNEL, data);
	}

	private void save() {
		try {
			hub.save();
		} catch (IOException e) {
			getLogger().log(java.util.logging.Level.WARNING, "Could not save", e);
		}
	}

	@EventHandler
	public void onJoin(PlayerJoinEvent event) {
		if (stage == null) return;
		Player p = event.getPlayer();
		stage.look(p);
		String pack = getConfig().getString("sound-pack", "").trim();
		// By then a Veyra client has said so; it brings the sounds itself.
		if (!pack.isEmpty()) getServer().getScheduler().runTaskLater(this, () -> {
			if (p.isOnline() && !hub.veyra(p.getUniqueId())) p.addResourcePack(Stage.PACK, pack, null, "Sounds for the emotes on this server", false);
		}, 160);
	}

	@EventHandler
	public void onQuit(PlayerQuitEvent event) {
		hub.close(event.getPlayer().getUniqueId());
	}

	@Override
	public void onDisable() {
		if (stage != null) stage.stop();
		if (hub != null) save();
	}
}
