package dev.halcyon.mixin;

import dev.halcyon.misc.Social;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PlayerTabOverlay.class)
abstract class PlayerTabOverlayMixin {
	/** The Glasune icon in front of everybody who has it. */
	@Inject(method = "getNameForDisplay", at = @At("RETURN"), cancellable = true)
	private void halcyon$mark(PlayerInfo info, CallbackInfoReturnable<Component> cir) {
		Component name = cir.getReturnValue(), marked = Social.mark(info.getProfile().id(), name);
		if (marked != name) cir.setReturnValue(marked);
	}
}
