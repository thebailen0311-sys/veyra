package dev.halcyon.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.halcyon.visual.HandShader;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
abstract class HandMixin {
	@Unique
	private boolean halcyon$own;

	/** The hands go onto their own picture, which then comes back through the shader. */
	@ModifyExpressionValue(method = "renderItemInHand", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/pipeline/RenderTarget;getColorTextureView()Lcom/mojang/renderpearl/api/textures/GpuTextureView;"))
	private GpuTextureView halcyon$hands(GpuTextureView main) {
		halcyon$own = HandShader.self != null && HandShader.self.enabled();
		return halcyon$own ? HandShader.begin() : main;
	}

	@Inject(method = "renderItemInHand", at = @At("RETURN"))
	private void halcyon$handsDone(CallbackInfo ci) {
		if (halcyon$own) HandShader.end();
		halcyon$own = false;
	}
}
