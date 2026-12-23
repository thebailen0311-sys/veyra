package dev.veyra.server;

import java.io.IOException;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

/** Lets Veyra players on this server see each other's icon and emotes, hear their sounds, be friends and write. */
public final class VeyraFriends extends JavaPlugin implements Listener {
	private static final String CHANNEL = "veyra:link";
	private Hub hub;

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
	public void onQuit(PlayerQuitEvent event) {
		hub.close(event.getPlayer().getUniqueId());
	}

	@Override
	public void onDisable() {
		if (hub != null) save();
	}
}
