package dev.halcyon.test.mixin;

import dev.halcyon.test.Clock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Our animations go by the test's clock. */
@Mixin(targets = {"dev.halcyon.combat.MaceModules$AutoMace", "dev.halcyon.combat.TriggerBot", "dev.halcyon.core.Events", "dev.halcyon.core.Setting$Tint", "dev.halcyon.core.Theme", "dev.halcyon.cosmetic.Emotes$Playing", "dev.halcyon.cosmetic.Emotes", "dev.halcyon.cosmetic.Glows", "dev.halcyon.gui.Anim", "dev.halcyon.gui.GlassScreen", "dev.halcyon.gui.PanelScreen", "dev.halcyon.gui.UiScreen", "dev.halcyon.hud.HudModules$Table", "dev.halcyon.hud.HudModules", "dev.halcyon.hud.Sounds", "dev.halcyon.hud.Toasts$Toast", "dev.halcyon.hud.Toasts", "dev.halcyon.hud.Tps", "dev.halcyon.render.Post", "dev.halcyon.visual.Ambience$Sky", "dev.halcyon.visual.Ambience", "dev.halcyon.visual.Extras", "dev.halcyon.visual.Guide", "dev.halcyon.visual.HandShader", "dev.halcyon.visual.Swing", "dev.halcyon.visual.VisualModules"}, remap = false)
abstract class TimeMixin {
	@Redirect(method = "*", at = @At(value = "INVOKE", target = "Ljava/lang/System;nanoTime()J"), require = 0, remap = false)
	private static long nanos() {
		return Clock.nanos();
	}

	@Redirect(method = "*", at = @At(value = "INVOKE", target = "Ljava/lang/System;currentTimeMillis()J"), require = 0, remap = false)
	private static long millis() {
		return Clock.millis();
	}
}
