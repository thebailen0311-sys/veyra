package dev.halcyon.mixin;

import dev.halcyon.core.Events;
import dev.halcyon.hud.HudModules;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Gui.class)
abstract class GuiMixin {
	@Inject(method = "extractHotbarAndDecorations", at = @At("HEAD"))
	private void halcyon$hud(GuiGraphicsExtractor graphics, DeltaTracker delta, CallbackInfo ci) {
		Events.hud(graphics, delta.getGameTimeDeltaPartialTick(true));
	}

	@Inject(method = "extractCrosshair", at = @At("HEAD"), cancellable = true)
	private void halcyon$crosshair(GuiGraphicsExtractor graphics, DeltaTracker delta, CallbackInfo ci) {
		if (HudModules.crosshair.enabled()) ci.cancel();
	}

	/** Our own list shows them already. */
	@Inject(method = "extractEffects", at = @At("HEAD"), cancellable = true)
	private void halcyon$effects(GuiGraphicsExtractor graphics, DeltaTracker delta, CallbackInfo ci) {
		if (HudModules.effects.enabled()) ci.cancel();
	}
}
