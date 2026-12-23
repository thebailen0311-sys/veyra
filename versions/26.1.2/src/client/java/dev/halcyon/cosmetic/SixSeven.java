package dev.halcyon.cosmetic;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

/** The golden numbers of the 6 7 emote. They pop up over the hands on their word and go up and down with them. */
final class SixSeven {
	/** Seconds: the two words, the beat after them, and the length of a round. The same as in tools/emotes.py. */
	private static final float SIX = 8.93F, SEVEN = 9.36F, STEP = 0.443F, END = 13.45F, ROUND = 14;

	private SixSeven() {
	}

	/** 1 with the right hand up, -1 with the left. */
	private static float hands(float t) {
		float[] at = {8.75F, 9.12F, 9.52F}, to = {0, 1, -1};
		if (t <= at[0]) return 0;
		for (int i = 0; i < 2; i++) if (t < at[i + 1]) return ease(to[i], to[i + 1], (t - at[i]) / (at[i + 1] - at[i]));
		float k = (t - 9.52F) / STEP;
		int n = (int) k;
		if (n >= 8) return ease(-1, 0, (t - 9.52F - 8 * STEP) / 0.5F);
		return ease(n % 2 == 0 ? -1 : 1, n % 2 == 0 ? 1 : -1, k - n);
	}

	private static float ease(float a, float b, float x) {
		x = Mth.clamp(x, 0, 1);
		return a + (b - a) * x * x * (3 - 2 * x);
	}

	/** Shoots past its size and settles; gone again at the end of the round. */
	private static float pop(float t, float from) {
		if (t < from) return 0;
		float a = t - from, in = 1 - (float) (Math.exp(-9 * a) * Math.cos(17 * a));
		return in * (1 - ease(0, 1, (t - END) / 0.35F));
	}

	static void submit(PlayerModel m, PoseStack pose, AvatarRenderState s, BiConsumer<RenderType, Consumer<Sculpt>> put, RenderType gold) {
		Emotes.Playing p = Emotes.of(s.id);
		if (p == null || p.emote() != Emotes.Emote.SIX_SEVEN) return;
		float t = p.age() % ROUND, w = hands(t);
		for (int side = -1; side <= 1; side += 2) {
			float size = pop(t, side < 0 ? SIX : SEVEN);
			if (size < 0.02F) continue;
			boolean six = side < 0;
			pose.pushPose();
			m.root().translateAndRotate(pose);
			// Over the palms, in front of the chest; y runs down here.
			pose.translate(side * 0.40F, 0.02F + side * w * 0.13F, -0.46F);
			pose.mulPose(com.mojang.math.Axis.YP.rotation(Mth.sin(t * 3 + side) * 0.22F));
			pose.mulPose(com.mojang.math.Axis.ZP.rotation(side * 0.10F + w * 0.08F));
			pose.scale(size, size, size);
			put.accept(gold, b -> b.keep(six ? "six" : "seven", six ? SixSeven::six : SixSeven::seven));
			pose.popPose();
		}
	}

	private static void stroke(Sculpt s, Vector3f[] path) {
		s.tube(path, path.length, 16, k -> 0.050F, k -> 0.062F, new Vector3f(1, 0, 0), 3);
		for (Vector3f end : new Vector3f[] {path[0], path[path.length - 1]}) s.ball(end.x, end.y, end.z, 0.054F, 0.054F, 0.054F, 10, 16);
	}

	private static void six(Sculpt s) {
		int stem = 18, ring = 44;
		Vector3f[] path = new Vector3f[stem + ring + 1];
		for (int i = 0; i < stem; i++) {
			float k = (float) i / stem, j = 1 - k;
			path[i] = new Vector3f(j * j * 0.10F - 2 * j * k * 0.13F - k * k * 0.14F, j * j * 0.50F + 2 * j * k * 0.42F + k * k * 0.14F, 0);
		}
		for (int i = 0; i <= ring; i++) {
			float a = Mth.PI + Mth.TWO_PI * i / ring;
			path[stem + i] = new Vector3f(Mth.cos(a) * 0.14F, 0.14F + Mth.sin(a) * 0.14F, 0);
		}
		stroke(s, path);
	}

	private static void seven(Sculpt s) {
		int bar = 10, bow = 8, leg = 16;
		Vector3f[] path = new Vector3f[bar + bow + leg + 1];
		for (int i = 0; i < bar; i++) path[i] = new Vector3f(Mth.lerp((float) i / bar, -0.15F, 0.09F), 0.48F, 0);
		// A round corner, so the tube has no kink.
		for (int i = 0; i < bow; i++) {
			float k = (float) i / bow, j = 1 - k;
			path[bar + i] = new Vector3f(j * j * 0.09F + 2 * j * k * 0.17F + k * k * 0.135F, j * j * 0.48F + 2 * j * k * 0.48F + k * k * 0.40F, 0);
		}
		for (int i = 0; i <= leg; i++) path[bar + bow + i] = new Vector3f(Mth.lerp((float) i / leg, 0.135F, -0.045F), Mth.lerp((float) i / leg, 0.40F, 0), 0);
		stroke(s, path);
	}
}
