package dev.halcyon;

import dev.halcyon.bot.SparManager;
import dev.halcyon.core.Config;
import dev.halcyon.core.Modules;
import dev.halcyon.render.Draw;
import dev.halcyon.render.World3D;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class Halcyon implements ClientModInitializer {
	public static final String NAME = "Glasune";
	public static final Logger LOG = LoggerFactory.getLogger(NAME);

	@Override
	public void onInitializeClient() {
		dev.halcyon.core.Moved.run();
		Modules.init();
		World3D.init();
		Draw.init();
		dev.halcyon.render.Post.init();
		dev.halcyon.cosmetic.Cosmetics.layers();
		Config.load();
		SparManager.register();
		dev.halcyon.misc.Social.packets();
		// A way in from the title and the pause menu.
		net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
			if (!dev.halcyon.misc.Social.on() || !dev.halcyon.misc.Social.possible() || !(screen instanceof net.minecraft.client.gui.screens.TitleScreen || screen instanceof net.minecraft.client.gui.screens.PauseScreen)) return;
			int news = dev.halcyon.misc.Social.waiting();
			net.fabricmc.fabric.api.client.screen.v1.Screens.getWidgets(screen).add(net.minecraft.client.gui.components.Button.builder(net.minecraft.network.chat.Component.literal(news > 0 ? "Friends (" + news + ")" : "Friends"), b -> mc.gui.setScreen(new dev.halcyon.gui.FriendsScreen())).bounds(w - 86, 6, 80, 20).build());
		});
		ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> Config.save());
		LOG.info("{} ready with {} modules", NAME, Modules.all().size());
	}
}
