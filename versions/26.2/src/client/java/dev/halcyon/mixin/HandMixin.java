package dev.halcyon.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.halcyon.visual.HandShader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(GameRenderer.class)
abstract class HandMixin {
	/** The hands go to a picture of their own first. */
	@WrapOperation(method = "renderItemInHand", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher;renderAllFeatures(Lnet/minecraft/client/renderer/SubmitNodeStorage;)V"))
	private void halcyon$hands(FeatureRenderDispatcher dispatcher, SubmitNodeStorage nodes, Operation<Void> draw) {
		if (HandShader.self == null || !HandShader.self.enabled()) {
			draw.call(dispatcher, nodes);
			return;
		}
		RenderSystem.outputColorTextureOverride = HandShader.begin();
		RenderSystem.outputDepthTextureOverride = Minecraft.getInstance().gameRenderer.mainRenderTarget().getDepthTextureView();
		try {
			draw.call(dispatcher, nodes);
		} finally {
			RenderSystem.outputColorTextureOverride = null;
			RenderSystem.outputDepthTextureOverride = null;
			HandShader.end();
		}
	}
}
