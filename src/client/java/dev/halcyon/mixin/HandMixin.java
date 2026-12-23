package dev.halcyon.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.halcyon.visual.HandShader;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(GameRenderer.class)
abstract class HandMixin {
	/** The hands go onto their own picture, which then comes back through the shader. */
	@WrapOperation(method = "renderItemInHand", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/ItemInHandRenderer;renderHandsWithItems(FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/player/LocalPlayer;I)V"))
	private void halcyon$hands(ItemInHandRenderer renderer, float partial, PoseStack pose, net.minecraft.client.renderer.SubmitNodeCollector out, LocalPlayer player, int light, Operation<Void> draw) {
		if (HandShader.self == null || !HandShader.self.enabled()) {
			draw.call(renderer, partial, pose, out, player, light);
			return;
		}
		HandShader.begin();
		try {
			draw.call(renderer, partial, pose, out, player, light);
			HandShader.flush();
		} finally {
			HandShader.end();
		}
	}
}
