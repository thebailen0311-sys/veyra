package dev.halcyon.test.mixin;

import dev.halcyon.test.Trailer;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
abstract class FrameMixin {
	@Inject(method = "runTick", at = @At("HEAD"))
	private void filmed(boolean tick, CallbackInfo ci) {
		Trailer.frame((Minecraft) (Object) this);
	}
}
