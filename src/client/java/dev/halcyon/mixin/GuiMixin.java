package dev.halcyon.mixin;

import dev.halcyon.core.Events;
import dev.halcyon.hud.HudModules;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Gui.class)
abstract class GuiMixin {
	@Inject(method = "renderHotbarAndDecorations", at = @At("HEAD"))
	private void halcyon$hud(GuiGraphics graphics, DeltaTracker delta, CallbackInfo ci) {
		Events.hud(graphics, delta.getGameTimeDeltaPartialTick(true));
	}

	@Inject(method = "renderCrosshair", at = @At("HEAD"), cancellable = true)
	private void halcyon$crosshair(GuiGraphics graphics, DeltaTracker delta, CallbackInfo ci) {
		if (HudModules.crosshair.enabled()) ci.cancel();
	}

	/** Our own list shows them already. */
	@Inject(method = "renderEffects", at = @At("HEAD"), cancellable = true)
	private void halcyon$effects(GuiGraphics graphics, DeltaTracker delta, CallbackInfo ci) {
		if (HudModules.effects.enabled()) ci.cancel();
	}
}
