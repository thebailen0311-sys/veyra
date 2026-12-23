package dev.halcyon.mixin;

import dev.halcyon.core.Modules;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
abstract class MouseHandlerMixin {
	@Shadow
	private double accumulatedDX;
	@Shadow
	private double accumulatedDY;

	/** Mouse buttons can switch modules too; the click still reaches the game. */
	@Inject(method = "onButton", at = @At("HEAD"))
	private void halcyon$bind(long window, net.minecraft.client.input.MouseButtonInfo info, int action, CallbackInfo ci) {
		var mc = net.minecraft.client.Minecraft.getInstance();
		Modules.track(Modules.MOUSE + dev.halcyon.core.GLFW.button(info.button()), action != 0);
		if (action == dev.halcyon.core.GLFW.GLFW_PRESS && mc.gui.screen() == null && mc.player != null && mc.gui.overlay() == null) Modules.onKey(Modules.MOUSE + dev.halcyon.core.GLFW.button(info.button()));
	}

	/** Adds whole mouse counts before vanilla turns them into rotation. */
	@Inject(method = "turnPlayer", at = @At("HEAD"))
	private void halcyon$assist(double seconds, CallbackInfo ci) {
		double[] extra = Modules.aim.mouseCounts(accumulatedDX, accumulatedDY, seconds);
		accumulatedDX += extra[0];
		accumulatedDY += extra[1];
	}
}
