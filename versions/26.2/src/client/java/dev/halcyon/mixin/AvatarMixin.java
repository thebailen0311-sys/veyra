package dev.halcyon.mixin;

import dev.halcyon.misc.Layers;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.player.PlayerModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Avatar.class)
abstract class AvatarMixin {
	/** While the layers carry an emote, nothing of the skin goes missing for those who can read it. */
	@Inject(method = "isModelPartShown", at = @At("RETURN"), cancellable = true)
	private void halcyon$whole(PlayerModelPart part, CallbackInfoReturnable<Boolean> cir) {
		if (!cir.getReturnValueZ() && part != PlayerModelPart.JACKET && part != PlayerModelPart.HAT && Layers.emote(((Avatar) (Object) this).getEntityData().get(AvatarAccessor.halcyon$layers())) >= 0) cir.setReturnValue(true);
	}
}
