package dev.halcyon.mixin;

import dev.halcyon.visual.Tones;
import net.minecraft.client.renderer.BiomeColors;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BiomeColors.class)
abstract class BiomeColorsMixin {
	@Inject(method = "getAverageGrassColor", at = @At("RETURN"), cancellable = true)
	private static void halcyon$grass(CallbackInfoReturnable<Integer> cir) {
		cir.setReturnValue(Tones.grass(cir.getReturnValueI()));
	}

	@Inject(method = "getAverageFoliageColor", at = @At("RETURN"), cancellable = true)
	private static void halcyon$leaves(CallbackInfoReturnable<Integer> cir) {
		cir.setReturnValue(Tones.leaves(cir.getReturnValueI()));
	}

	@Inject(method = "getAverageWaterColor", at = @At("RETURN"), cancellable = true)
	private static void halcyon$water(CallbackInfoReturnable<Integer> cir) {
		cir.setReturnValue(Tones.water(cir.getReturnValueI()));
	}
}
