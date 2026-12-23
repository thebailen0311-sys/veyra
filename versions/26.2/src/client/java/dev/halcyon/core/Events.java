package dev.halcyon.core;

import dev.halcyon.combat.Combat;
import dev.halcyon.hud.HudModules;
import dev.halcyon.render.World3D;
import dev.halcyon.visual.VisualModules;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.joml.Matrix4f;

/** The few moments the mixins report, fanned out to the features that care. */
public final class Events {
	/** Time spent in our own drawing, for the tests. */
	public static long worldNanos, hudNanos, menuNanos, frames;

	private Events() {
	}

	public static void beforeInput() {
		Combat.beforeInput();
	}

	public static void afterTick() {
		dev.halcyon.render.Type.warm();
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null) {
			VisualModules.reset();
			return;
		}
		if (mc.isPaused()) return;
		Combat.afterTick(mc.player);
		VisualModules.tick();
		HudModules.tick();
		dev.halcyon.cosmetic.Emotes.tick();
		dev.halcyon.misc.Presence.tick();
		dev.halcyon.visual.Tones.tick();
		dev.halcyon.visual.Extras.tick();
		dev.halcyon.misc.Speed.tick();
	}

	public static void attack(Player player, Entity target) {
		VisualModules.onAttack(player, target);
		dev.halcyon.visual.Extras.onAttack(target);
		Combat.onAttack(target);
	}

	public static void world(Camera camera, Matrix4f projection, Matrix4f view, float partial) {
		dev.halcyon.visual.Esp.composite();
		long start = System.nanoTime();
		World3D.begin(camera);
		dev.halcyon.visual.WorldLook.apply();
		try {
			VisualModules.render(partial);
		} finally {
			World3D.end(view);
			dev.halcyon.render.Post.frost(dev.halcyon.hud.Frost.wanted());
		}
		worldNanos += System.nanoTime() - start;
	}

	public static void hud(GuiGraphicsExtractor graphics, float partial) {
		long start = System.nanoTime();
		HudModules.render(graphics, partial);
		hudNanos += System.nanoTime() - start;
		frames++;
	}
}
