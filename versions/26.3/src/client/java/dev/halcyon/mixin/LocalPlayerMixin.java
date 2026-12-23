package dev.halcyon.mixin;

import dev.halcyon.combat.Look;
import dev.halcyon.core.Modules;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LocalPlayer.class)
abstract class LocalPlayerMixin {
	/** Same as letting go of the sprint key for the moment a crit needs. */
	@Inject(method = "canStartSprinting", at = @At("HEAD"), cancellable = true)
	private void halcyon$releaseSprint(CallbackInfoReturnable<Boolean> cir) {
		if (Modules.trigger.releasingSprint()) cir.setReturnValue(false);
	}

	@Inject(method = "sendPosition", at = @At("HEAD"))
	private void halcyon$spearDirection(CallbackInfo ci) {
		Look.push((LocalPlayer) (Object) this, true);
	}

	@Inject(method = "sendPosition", at = @At("RETURN"))
	private void halcyon$cameraDirection(CallbackInfo ci) {
		Look.pop((LocalPlayer) (Object) this);
	}
}
