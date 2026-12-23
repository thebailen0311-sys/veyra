package dev.halcyon.mixin;

import com.mojang.blaze3d.platform.FramerateLimitTracker;
import dev.halcyon.misc.Speed;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(FramerateLimitTracker.class)
abstract class FramerateLimitTrackerMixin {
	@Inject(method = "getFramerateLimit", at = @At("RETURN"), cancellable = true)
	private void halcyon$background(CallbackInfoReturnable<Integer> cir) {
		int limit = cir.getReturnValueI(), now = Speed.frames(limit);
		if (now != limit) cir.setReturnValue(now);
	}
}
