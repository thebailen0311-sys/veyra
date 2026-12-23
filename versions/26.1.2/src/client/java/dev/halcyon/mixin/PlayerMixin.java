package dev.halcyon.mixin;

import dev.halcyon.bot.SparManager;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Player.class)
abstract class PlayerMixin {
	/** A borrowed sparring kit never ends up on the ground. */
	@Inject(method = "dropEquipment", at = @At("HEAD"), cancellable = true)
	private void halcyon$keepKit(ServerLevel level, CallbackInfo ci) {
		if ((Object) this instanceof ServerPlayer player && SparManager.usesKit(player)) {
			player.getInventory().clearContent();
			ci.cancel();
		}
	}
}
