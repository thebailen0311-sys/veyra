package dev.halcyon.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.halcyon.visual.Ambience;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.world.level.MoonPhase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SkyRenderer.class)
abstract class SkyRendererMixin {
	@Inject(method = "renderSkyDisc", at = @At("HEAD"), cancellable = true)
	private void halcyon$sky(int color, CallbackInfo ci) {
		if (Ambience.drawSky()) ci.cancel();
	}

	@Inject(method = "renderSunMoonAndStars", at = @At("HEAD"), cancellable = true)
	private void halcyon$bodies(PoseStack pose, float sun, float moon, float star, MoonPhase phase, float rain, float brightness, CallbackInfo ci) {
		if (Ambience.ownSky()) ci.cancel();
	}

	@Inject(method = "renderSunriseAndSunset", at = @At("HEAD"), cancellable = true)
	private void halcyon$dusk(PoseStack pose, float angle, int color, CallbackInfo ci) {
		if (Ambience.ownSky()) ci.cancel();
	}

	@Inject(method = "renderDarkDisc", at = @At("HEAD"), cancellable = true)
	private void halcyon$dark(CallbackInfo ci) {
		if (Ambience.ownSky()) ci.cancel();
	}
}
