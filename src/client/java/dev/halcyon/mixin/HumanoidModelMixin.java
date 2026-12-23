package dev.halcyon.mixin;

import dev.halcyon.cosmetic.Motion;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Armour is a model of its own; without this it would keep walking while the body dances. */
@Mixin(HumanoidModel.class)
abstract class HumanoidModelMixin {
	@Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V", at = @At("TAIL"))
	private void halcyon$armour(HumanoidRenderState state, CallbackInfo ci) {
		if (!((Object) this instanceof PlayerModel) && state instanceof AvatarRenderState avatar) Motion.pose((HumanoidModel<?>) (Object) this, avatar);
	}
}
