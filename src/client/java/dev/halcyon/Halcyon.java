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
	public static final String NAME = "Veyra";
	public static final Logger LOG = LoggerFactory.getLogger(NAME);

	@Override
	public void onInitializeClient() {
		Modules.init();
		World3D.init();
		Draw.init();
		dev.halcyon.render.Post.init();
		dev.halcyon.cosmetic.Cosmetics.layers();
		Config.load();
		SparManager.register();
		ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> Config.save());
		LOG.info("{} ready with {} modules", NAME, Modules.all().size());
	}
}
