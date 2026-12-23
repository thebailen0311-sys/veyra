package dev.halcyon.mixin;

import dev.halcyon.combat.Look;
import dev.halcyon.core.Events;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MultiPlayerGameMode.class)
abstract class MultiPlayerGameModeMixin {
	/** Attack packets must carry the silent aim rotation so the server sees us facing the target. */
	@Inject(method = "attack", at = @At("HEAD"))
	private void halcyon$attack(Player player, Entity target, CallbackInfo ci) {
		if (player instanceof LocalPlayer self) Look.push(self, false);
		Events.attack(player, target);
	}

	@Inject(method = "attack", at = @At("RETURN"))
	private void halcyon$attackDone(Player player, Entity target, CallbackInfo ci) {
		if (player instanceof LocalPlayer self) Look.pop(self);
	}

	/** Lowering the spear reports a direction too; it has to be the same one the movement packets carry. */
	@Inject(method = "useItem", at = @At("HEAD"))
	private void halcyon$useDirection(Player player, InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
		if (player instanceof LocalPlayer self) Look.push(self, false);
	}

	@Inject(method = "useItem", at = @At("RETURN"))
	private void halcyon$useDirectionDone(Player player, InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
		if (player instanceof LocalPlayer self) Look.pop(self);
	}
}
