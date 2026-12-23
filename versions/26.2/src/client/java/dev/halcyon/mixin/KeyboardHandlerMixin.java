package dev.halcyon.mixin;

import dev.halcyon.core.Modules;
import dev.halcyon.gui.HalcyonScreen;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import dev.halcyon.core.GLFW;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardHandler.class)
abstract class KeyboardHandlerMixin {
	@Shadow
	@Final
	private Minecraft minecraft;

	@Inject(method = "keyPress", at = @At("HEAD"), cancellable = true)
	private void halcyon$keys(long window, int action, KeyEvent event, CallbackInfo ci) {
		if (action != 2) Modules.track(GLFW.fromGame(event.key()), action == GLFW.GLFW_PRESS);
		if (action != GLFW.GLFW_PRESS || minecraft.gui.screen() != null || minecraft.player == null || minecraft.gui.overlay() != null) return;
		if (GLFW.fromGame(event.key()) == GLFW.GLFW_KEY_RIGHT_SHIFT) {
			minecraft.gui.setScreen(new HalcyonScreen());
			ci.cancel();
		} else {
			Modules.onKey(GLFW.fromGame(event.key()));
		}
	}
}
