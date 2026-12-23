package dev.halcyon.mixin;

import dev.halcyon.bot.BotPlayer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerList.class)
abstract class PlayerListMixin {
	/** Bots leave no player files behind in the world folder. */
	@Inject(method = "save", at = @At("HEAD"), cancellable = true)
	private void halcyon$skipBots(ServerPlayer player, CallbackInfo ci) {
		if (player instanceof BotPlayer) ci.cancel();
	}
}
