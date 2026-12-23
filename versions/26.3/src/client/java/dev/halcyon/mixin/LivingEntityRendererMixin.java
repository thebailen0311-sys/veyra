package dev.halcyon.mixin;

import dev.halcyon.cosmetic.Person;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntityRenderer.class)
abstract class LivingEntityRendererMixin {
	/** No block body where your own model stands; what you hold is still drawn. */
	@Inject(method = "getRenderType", at = @At("HEAD"), cancellable = true)
	private void halcyon$person(LivingEntityRenderState state, boolean visible, boolean ghost, boolean glowing, CallbackInfoReturnable<RenderType> cir) {
		if (state instanceof AvatarRenderState avatar && Person.replaces(avatar.id)) cir.setReturnValue(null);
	}
}
