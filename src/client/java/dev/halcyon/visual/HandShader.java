package dev.halcyon.visual;

import dev.halcyon.core.Category;
import dev.halcyon.core.Module;
import dev.halcyon.core.Setting;
import dev.halcyon.render.Draw;
import dev.halcyon.render.Post;

/** Your hands and what they hold, filled with moving light. */
public final class HandShader extends Module {
	public static HandShader self;

	private final Setting.Tint tint = tint("Gradient", "", 2);
	private final Setting.Choice inside = choice("Fill", "", 3, FILLS);
	private final Setting.Toggle cycle = toggle("Colour cycle", "Runs through all colours", false);
	private final Setting.Range hue = when(range("Cycle speed", "", 1, 0.1, 5, 0.1, "×"), () -> cycle.on);
	private final Setting.Range sat = when(range("Saturation", "", 80, 0, 100, 5, "%"), () -> cycle.on);
	private final Setting.Range lit = when(range("Lightness", "", 60, 10, 90, 5, "%"), () -> cycle.on);
	private final Setting.Range fill = range("Fill strength", "", 55, 0, 100, 5, "%");
	private final Setting.Range keep = range("Keep texture", "How much of the real item stays visible", 60, 0, 100, 5, "%");
	private final Setting.Range width = range("Outline", "", 2, 0, 6, 0.5, "");
	private final Setting.Range glow = range("Glow", "", 60, 0, 150, 5, "%");
	private final Setting.Range wild = range("Electric edges", "Ragged sparks along the outline", 40, 0, 100, 5, "%");

	static final String[] FILLS = {"Flat", "Rim light", "Scan lines", "Smoke", "Liquid metal", "Plasma", "Crystal"};

	/** The picked colour, or the one the cycle has reached. */
	static int colour(int picked, Setting.Toggle on, Setting.Range pace, Setting.Range saturation, Setting.Range light, double shift) {
		if (!on.on) return picked;
		double h = (System.nanoTime() / 1.0E9 * 0.12 * pace.get() + shift) % 1, s = saturation.get() / 100, l = light.get() / 100, a = s * Math.min(l, 1 - l);
		int rgb = 0;
		for (int n : new int[] {0, 8, 4}) {
			double k = (n + h * 12) % 12;
			rgb = rgb << 8 | (int) Math.round(255 * (l - a * Math.max(-1, Math.min(1, Math.min(k - 3, 9 - k)))));
		}
		return picked & 0xFF000000 | rgb;
	}

	HandShader() {
		super("Hand Shader", "Light, metal, plasma or crystal over your hands and items", Category.VISUALS, true);
		bold();
		self = this;
	}

	public static void begin() {
		Post.beginHands();
	}

	public static void flush() {
		mc.gameRenderer.getFeatureRenderDispatcher().renderAllFeatures();
		mc.renderBuffers().bufferSource().endBatch();
	}

	public static void end() {
		HandShader s = self;
		Post.endHands(colour(s.tint.a(), s.cycle, s.hue, s.sat, s.lit, 0), colour(s.tint.b(), s.cycle, s.hue, s.sat, s.lit, 0.12), s.width.f() * Draw.unitPixels() / 2, s.glow.f() / 45, s.fill.f() / 100, s.inside.index, s.tint.animate ? s.tint.speed * 2.4F : 0, s.keep.f() / 100, s.wild.f() / 100);
	}
}
