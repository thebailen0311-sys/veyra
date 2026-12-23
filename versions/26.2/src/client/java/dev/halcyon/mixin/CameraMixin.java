package dev.halcyon.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.halcyon.core.Modules;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** With silent aim on, the camera shows your own view while the bot turns the body. */
@Mixin(Camera.class)
abstract class CameraMixin {
	@ModifyExpressionValue(method = "alignWithEntity", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getViewYRot(F)F"))
	private float halcyon$yaw(float yaw) {
		float[] view = Modules.pilot == null ? null : Modules.pilot.view();
		return view == null ? yaw : view[0];
	}

	@ModifyExpressionValue(method = "alignWithEntity", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getViewXRot(F)F"))
	private float halcyon$pitch(float pitch) {
		float[] view = Modules.pilot == null ? null : Modules.pilot.view();
		return view == null ? pitch : view[1];
	}
}
