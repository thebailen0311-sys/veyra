package dev.halcyon.mixin;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import dev.halcyon.visual.Ambience;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import net.minecraft.world.level.dimension.DimensionType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SkyRenderer.class)
abstract class SkyRendererMixin {
	@Inject(method = "render", at = @At("HEAD"), cancellable = true)
	private void halcyon$sky(GpuBufferSlice fog, SkyRenderState state, CallbackInfo ci) {
		if (state.skybox != DimensionType.Skybox.END && Ambience.drawSky()) ci.cancel();
	}
}
