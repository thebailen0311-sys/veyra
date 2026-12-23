package dev.halcyon.mixin;

import dev.halcyon.visual.Ambience;
import net.minecraft.world.attribute.EnvironmentAttribute;
import net.minecraft.world.attribute.EnvironmentAttributeProbe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EnvironmentAttributeProbe.class)
abstract class EnvironmentAttributeProbeMixin {
	@SuppressWarnings({"unchecked", "rawtypes"})
	@Inject(method = "getValue", at = @At("RETURN"), cancellable = true)
	private void halcyon$ambience(EnvironmentAttribute<?> attribute, float partial, CallbackInfoReturnable cir) {
		Object value = cir.getReturnValue(), ours = Ambience.adjust(attribute, value);
		if (ours != value) cir.setReturnValue(ours);
	}
}
