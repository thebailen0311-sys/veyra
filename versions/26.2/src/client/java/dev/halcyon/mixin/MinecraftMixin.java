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

	@org.spongepowered.asm.mixin.Unique
	private net.minecraft.world.item.ItemStack halcyon$main = net.minecraft.world.item.ItemStack.EMPTY, halcyon$off = net.minecraft.world.item.ItemStack.EMPTY;

	/** Water and lava you place yourself is remembered as yours. */
	@Inject(method = "startUseItem", at = @At("HEAD"))
	private void halcyon$beforeUse(CallbackInfo ci) {
		var self = ((net.minecraft.client.Minecraft) (Object) this).player;
		if (self == null) return;
		halcyon$main = self.getMainHandItem().copy();
		halcyon$off = self.getOffhandItem().copy();
	}

	@Inject(method = "startUseItem", at = @At("RETURN"))
	private void halcyon$afterUse(CallbackInfo ci) {
		dev.halcyon.combat.AutoDrain.placed(halcyon$main, halcyon$off);
	}

	/** Runs where vanilla reads the mouse buttons, so our clicks land in the same slot of the tick. */
	@Inject(method = "handleKeybinds", at = @At("HEAD"))
	private void halcyon$beforeKeybinds(CallbackInfo ci) {
		Events.beforeInput();
	}

	@Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
	private void halcyon$beforeClick(CallbackInfoReturnable<Boolean> cir) {
		if (!halcyon$ours && dev.halcyon.core.Modules.hitFix.hold()) {
			cir.setReturnValue(false);
			return;
		}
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

	@Shadow
	protected int missTime;

	@Override
	public boolean halcyon$attack() {
		// Vanilla swallows clicks for ten ticks when you hold the button after a miss; this is a click of its own.
		missTime = 0;
		dev.halcyon.combat.Combat.clicked();
		halcyon$ours = true;
		try {
			return startAttack();
		} finally {
			halcyon$ours = false;
		}
	}

	@org.spongepowered.asm.mixin.Unique
	private boolean halcyon$ours;

	@Override
	public void halcyon$use() {
		dev.halcyon.combat.Combat.clicked();
		startUseItem();
	}
}
