package dev.halcyon.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.halcyon.combat.Look;
import dev.halcyon.core.Modules;
import dev.halcyon.visual.Esp;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AvatarRenderer.class)
abstract class AvatarRendererMixin {
	/** During a silent turn your own model looks where everyone else sees you look. */
	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V", at = @At("TAIL"))
	private void halcyon$silent(Avatar entity, AvatarRenderState state, float partial, CallbackInfo ci) {
		// Nobody dances with a sword in hand.
		if (dev.halcyon.cosmetic.Emotes.playing(state.id)) {
			state.rightHandItemState.clear();
			state.leftHandItemState.clear();
		}
		if (dev.halcyon.cosmetic.Person.replaces(state.id)) {
			// Block armour does not fit a person.
			state.headEquipment = state.legsEquipment = state.feetEquipment = net.minecraft.world.item.ItemStack.EMPTY;
			if (!state.chestEquipment.has(net.minecraft.core.component.DataComponents.GLIDER)) state.chestEquipment = net.minecraft.world.item.ItemStack.EMPTY;
			state.headItem.clear();
			state.wornHeadType = null;
			state.showCape = false;
			state.parrotOnLeftShoulder = state.parrotOnRightShoulder = null;
		}
		if (entity != Minecraft.getInstance().player || state.isUpsideDown || !Modules.rotations.shows()) return;
		float[] to = Look.shown(partial);
		if (to == null) return;
		// The body follows once the head has turned as far as a neck goes.
		state.bodyRot = to[0] - Mth.clamp(Mth.wrapDegrees(to[0] - state.bodyRot), -50, 50);
		state.yRot = Mth.wrapDegrees(to[0] - state.bodyRot);
		state.xRot = to[1];
	}

	@Inject(method = "renderHand", at = @At("HEAD"), cancellable = true)
	private void halcyon$arm(PoseStack pose, SubmitNodeCollector out, int light, net.minecraft.resources.Identifier skin, net.minecraft.client.model.geom.ModelPart arm, boolean sleeve, CallbackInfo ci) {
		if (dev.halcyon.cosmetic.Person.arm(pose, out, light, arm == ((AvatarRenderer<?>) (Object) this).getModel().leftArm)) ci.cancel();
	}

	/** Our own name tag takes its place. */
	@Inject(method = "submitNameDisplay(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V", at = @At("HEAD"), cancellable = true)
	private void halcyon$tag(AvatarRenderState state, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera, CallbackInfo ci) {
		if (Esp.flat != null && Esp.flat.hidesTag(state.id) || dev.halcyon.visual.Extras.hidesTag(state.id)) ci.cancel();
	}
}
