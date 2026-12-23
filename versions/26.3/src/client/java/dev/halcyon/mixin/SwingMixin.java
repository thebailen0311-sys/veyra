package dev.halcyon.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.halcyon.visual.Swing;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.world.entity.HumanoidArm;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FirstPersonHandsAndItemsRenderer.class)
abstract class SwingMixin {
	@Inject(method = "swingArm", at = @At("HEAD"), cancellable = true)
	private void halcyon$swing(float progress, PoseStack pose, int side, HumanoidArm arm, CallbackInfo ci) {
		if (Swing.swing(pose, progress, side)) ci.cancel();
	}

	@ModifyVariable(method = "applyItemArmTransform", at = @At("HEAD"), argsOnly = true)
	private float halcyon$steady(float dip) {
		return Swing.dip(dip);
	}

	@Inject(method = "applyItemArmTransform", at = @At("TAIL"))
	private void halcyon$hold(PoseStack pose, HumanoidArm arm, float dip, CallbackInfo ci) {
		Swing.hold(pose, arm == HumanoidArm.RIGHT ? 1 : -1);
	}
}
