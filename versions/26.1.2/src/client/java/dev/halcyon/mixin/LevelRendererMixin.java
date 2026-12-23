package dev.halcyon.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.halcyon.visual.Esp;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.PostChain;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
abstract class LevelRendererMixin {
	/** With the shader ESP on, the silhouettes stay raw for our own passes instead of getting the vanilla outline. */
	@ModifyExpressionValue(method = "renderLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/ShaderManager;getPostChain(Lnet/minecraft/resources/Identifier;Ljava/util/Set;)Lnet/minecraft/client/renderer/PostChain;", ordinal = 0))
	private PostChain halcyon$raw(PostChain chain) {
		return Esp.shading() ? null : chain;
	}

	@Inject(method = "doEntityOutline", at = @At("HEAD"), cancellable = true)
	private void halcyon$ownOutline(CallbackInfo ci) {
		if (Esp.shading()) ci.cancel();
	}
}
