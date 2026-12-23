package dev.halcyon.mixin;

import dev.halcyon.visual.Ambience;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The clock your own screen goes by. */
@Mixin(targets = "net.minecraft.client.ClientClockManager$ClientClockInstance")
abstract class ClientLevelDataMixin {
	@Inject(method = "totalTicks", at = @At("RETURN"), cancellable = true)
	private void halcyon$time(CallbackInfoReturnable<Long> cir) {
		cir.setReturnValue(Ambience.dayTime(cir.getReturnValueJ()));
	}
}
