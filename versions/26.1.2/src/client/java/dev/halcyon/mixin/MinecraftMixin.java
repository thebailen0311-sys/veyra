package dev.halcyon.mixin;

import dev.halcyon.combat.HitSwap;
import dev.halcyon.core.Events;
import dev.halcyon.misc.ClickBridge;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Minecraft.class)
abstract class MinecraftMixin implements ClickBridge {
	@Shadow
	private boolean startAttack() {
		throw new AssertionError();
	}

	@Shadow
	private void startUseItem() {
		throw new AssertionError();
	}

	/** Runs where vanilla reads the mouse buttons, so our clicks land in the same slot of the tick. */
	@Inject(method = "handleKeybinds", at = @At("HEAD"))
	private void halcyon$beforeKeybinds(CallbackInfo ci) {
		Events.beforeInput();
	}

	@Inject(method = "startAttack", at = @At("HEAD"))
	private void halcyon$beforeClick(CallbackInfoReturnable<Boolean> cir) {
		HitSwap.beforeClick();
	}

	@Inject(method = "startAttack", at = @At("RETURN"))
	private void halcyon$afterClick(CallbackInfoReturnable<Boolean> cir) {
		HitSwap.afterClick();
	}

	@Inject(method = "tick", at = @At("TAIL"))
	private void halcyon$afterTick(CallbackInfo ci) {
		Events.afterTick();
	}

	@Override
	public boolean halcyon$attack() {
		dev.halcyon.combat.Combat.clicked();
		return startAttack();
	}

	@Shadow
	private int rightClickDelay;

	@Override
	public void halcyon$rest(int ticks) {
		rightClickDelay = Math.max(rightClickDelay, ticks);
	}

	@Override
	public void halcyon$use() {
		dev.halcyon.combat.Combat.clicked();
		startUseItem();
	}
}
