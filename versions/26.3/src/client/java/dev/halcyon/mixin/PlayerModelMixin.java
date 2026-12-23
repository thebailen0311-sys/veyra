package dev.halcyon.mixin;

import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerModel.class)
abstract class PlayerModelMixin {
	@Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;)V", at = @At("TAIL"))
	private void halcyon$walk(AvatarRenderState state, CallbackInfo ci) {
		dev.halcyon.cosmetic.Motion.pose((PlayerModel) (Object) this, state);
	}

	@Inject(method = "translateToHand(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lnet/minecraft/world/entity/HumanoidArm;Lcom/mojang/blaze3d/vertex/PoseStack;)V", at = @At("HEAD"), cancellable = true)
	private void halcyon$hand(AvatarRenderState state, net.minecraft.world.entity.HumanoidArm arm, com.mojang.blaze3d.vertex.PoseStack pose, CallbackInfo ci) {
		if (!dev.halcyon.cosmetic.Person.replaces(state.id)) return;
		dev.halcyon.cosmetic.Person.hand((PlayerModel) (Object) this, state, arm == net.minecraft.world.entity.HumanoidArm.LEFT, pose);
		ci.cancel();
	}
}
