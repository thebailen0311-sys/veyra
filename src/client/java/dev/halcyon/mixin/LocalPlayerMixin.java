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

	/** Override yaw + keys BEFORE aiStep so sprint-jump boost and moveRelative use MoveFix yaw. */
	@Inject(method = "tick", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/player/AbstractClientPlayer;tick()V"))
	private void halcyon$preAiStep(CallbackInfo ci) {
		Look.preAiStep((LocalPlayer) (Object) this);
	}

	/** Restore camera yaw + real keys after aiStep; input.keyPresses already has corrected keys. */
	@Inject(method = "tick", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/player/AbstractClientPlayer;tick()V",
		shift = At.Shift.AFTER))
	private void halcyon$postAiStep(CallbackInfo ci) {
		Look.postAiStep((LocalPlayer) (Object) this);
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
