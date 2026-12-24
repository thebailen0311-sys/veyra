package dev.halcyon.mixin;

import dev.halcyon.misc.Social;
import dev.halcyon.visual.Esp;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EntityRenderer.class)
abstract class EntityRendererMixin {
	@Inject(method = "extractRenderState", at = @At("TAIL"))
	private void halcyon$mark(Entity entity, EntityRenderState state, float partial, CallbackInfo ci) {
		if (Esp.marks(entity)) state.outlineColor = 0xFFFFFFFF;
	}

	/** The Glasune icon over the heads of others who have it. */
	@Inject(method = "getNameTag", at = @At("RETURN"), cancellable = true)
	private void halcyon$name(Entity entity, CallbackInfoReturnable<Component> cir) {
		if (!(entity instanceof Player)) return;
		Component name = cir.getReturnValue(), marked = Social.mark(entity.getUUID(), name);
		if (marked != name) cir.setReturnValue(marked);
	}
}
