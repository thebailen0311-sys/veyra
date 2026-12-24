package dev.halcyon.cosmetic;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

/** The GG EZ emote: pink cheeks, little hearts, and four pastel letters that pop up one by one with the last notes. */
final class Kawaii {
	/** Seconds: a round, its beat, the note of each letter, and when they go. The same as in tools/emotes.py. */
	private static final float ROUND = 9, BEAT = 9 / 19F, GONE = 8.55F;
	private static final float[] NOTES = {6.18F, 6.45F, 6.66F, 7.13F}, PLACES = {-0.60F, -0.24F, 0.25F, 0.60F};
	private static final int[] PASTEL = {0xFFFF9CCB, 0xFFC7A2FF, 0xFF94DCFF, 0xFFFFDC7D};
	private static final int BLUSH = 0xFFFF86B4, SHINE = 0xFFFFE3EE, WHITE = 0xFFFFFFFF, HEART = 0xFFFF6FA8;

	private Kawaii() {
	}

	private static float pop(float t, float from) {
		if (t < from) return 0;
		float a = t - from, out = Mth.clamp((t - GONE) / 0.3F, 0, 1);
		return (1 - (float) (Math.exp(-8 * a) * Math.cos(16 * a))) * (1 - out * out);
	}

	static void submit(PlayerModel m, PoseStack pose, AvatarRenderState s, BiConsumer<RenderType, Consumer<Sculpt>> put, RenderType skin, RenderType shiny, boolean cheeks) {
		Emotes.Playing p = Emotes.of(s.id);
		if (p == null || p.emote() != Emotes.Emote.GG_EZ) return;
		float t = p.age() % ROUND, beat = 1 - t / BEAT % 1, in = Mth.clamp(p.age() / 0.4F, 0, 1);
		pose.pushPose();
		m.root().translateAndRotate(pose);
		if (cheeks) {
			pose.pushPose();
			m.head.translateAndRotate(pose);
			float puff = in * (1 + 0.10F * beat * beat);
			put.accept(shiny, b -> {
				for (int side = -1; side <= 1; side += 2) {
					float x = side * 0.168F, y = 0.112F;
					b.color = BLUSH;
					b.ball(x, y, -0.250F, 0.066F * puff, 0.044F * puff, 0.016F, 8, 20);
					// Two little strokes of shine, as they are drawn in cartoons.
					b.color = SHINE;
					for (int i = 0; i < 2; i++) {
						float at = x - 0.020F + i * 0.034F;
						b.tube(new Vector3f[] {new Vector3f(at - 0.008F, y - 0.016F, -0.267F), new Vector3f(at, y, -0.269F), new Vector3f(at + 0.008F, y + 0.016F, -0.267F)}, 3, 6, k -> 0.0055F * puff, k -> 0.004F, new Vector3f(1, 0, 0), 1);
					}
				}
			});
			pose.popPose();
		}
		for (int i = 0; i < 4; i++) {
			float size = pop(t, NOTES[i]);
			if (size < 0.02F) continue;
			int n = i;
			pose.pushPose();
			// y runs down here: this is over the head, in a gentle arch.
			pose.translate(PLACES[i], -0.93F + PLACES[i] * PLACES[i] * 0.22F - Math.abs(Mth.sin((t / BEAT + i * 0.25F) * Mth.PI)) * 0.045F, -0.10F);
			pose.mulPose(com.mojang.math.Axis.ZP.rotation(PLACES[i] * 0.22F + Mth.sin(t * 5 + i * 1.3F) * 0.07F));
			pose.mulPose(com.mojang.math.Axis.YP.rotation(Mth.sin(t * 2.6F + i) * 0.16F));
			pose.scale(size, size, size);
			put.accept(shiny, b -> b.keep("kawaii " + n, k -> letter(k, n)));
			pose.popPose();
		}
		float mid = pop(t, 7.0F);
		if (mid > 0.02F) heart(pose, put, shiny, 0.005F, -0.93F, -0.10F, mid * 0.075F * (1 + 0.2F * beat), t);
		// The one between the hands.
		float hands = pop(t, 7.18F);
		if (hands > 0.02F) heart(pose, put, shiny, 0, 0.13F, -0.62F, hands * 0.105F * (1 + 0.18F * beat), 0);
		for (int i = 0; i < 7; i++) {
			float k = (p.age() / 2.4F + i * 0.381F) % 1;
			if (p.age() / 2.4F + i * 0.381F % 1 < 0.05F) continue;
			float side = i % 2 == 0 ? -1 : 1;
			heart(pose, put, shiny, side * (0.52F + 0.10F * (i % 3) + 0.05F * Mth.sin(k * 9 + i)), 0.55F - k * 1.25F, 0.05F - 0.12F * (i % 3), Mth.sin(k * Mth.PI) * (0.040F + 0.010F * (i % 3)) * in, k * 4 + i);
		}
		pose.popPose();
	}

	private static void heart(PoseStack pose, BiConsumer<RenderType, Consumer<Sculpt>> put, RenderType shiny, float x, float y, float z, float size, float turn) {
		if (size < 0.002F) return;
		pose.pushPose();
		pose.translate(x, y, z);
		pose.mulPose(com.mojang.math.Axis.YP.rotation(Mth.sin(turn) * 0.5F));
		pose.scale(size, size, size);
		put.accept(shiny, b -> b.keep("kawaii heart", Kawaii::heart));
		pose.popPose();
	}

	private static void heart(Sculpt s) {
		s.color = HEART;
		s.surface(14, 36, 0, 1, 0, 1, (u, v, p) -> {
			float a = u * Mth.TWO_PI, b = (v - 0.5F) * Mth.PI * 0.99F, k = Mth.cos(b), n = Mth.sin(a);
			p.set(n * n * n * k, (13 * Mth.cos(a) - 5 * Mth.cos(2 * a) - 2 * Mth.cos(3 * a) - Mth.cos(4 * a) + 2) / 16 * k, Mth.sin(b) * 0.42F);
		});
	}

	private static Vector3f[] line(float... at) {
		// Straight strokes with enough points that their ends stay round.
		Vector3f[] path = new Vector3f[(at.length / 2 - 1) * 6 + 1];
		for (int i = 0; i < path.length; i++) {
			int k = Math.min(i / 6, at.length / 2 - 2);
			float f = (i - k * 6) / 6F;
			path[i] = new Vector3f(Mth.lerp(f, at[k * 2], at[k * 2 + 2]), Mth.lerp(f, at[k * 2 + 1], at[k * 2 + 3]), 0);
		}
		return path;
	}

	private static void letter(Sculpt s, int n) {
		Vector3f[][] strokes;
		if (n < 2) {
			Vector3f[] bow = new Vector3f[33];
			for (int i = 0; i <= 32; i++) {
				float a = Mth.lerp(i / 32F, 0.85F, Mth.TWO_PI - 0.12F);
				bow[i] = new Vector3f(Mth.cos(a) * 0.135F, 0.16F + Mth.sin(a) * 0.16F, 0);
			}
			strokes = new Vector3f[][] {bow, line(0.134F, 0.142F, 0.03F, 0.142F)};
		} else if (n == 2) strokes = new Vector3f[][] {line(-0.095F, 0, -0.095F, 0.32F), line(-0.095F, 0.32F, 0.10F, 0.32F), line(-0.095F, 0.165F, 0.07F, 0.165F), line(-0.095F, 0, 0.10F, 0)};
		else strokes = new Vector3f[][] {line(-0.11F, 0.32F, 0.11F, 0.32F), line(0.11F, 0.32F, -0.11F, 0), line(-0.11F, 0, 0.11F, 0)};
		// First a white rim behind, then the letter.
		for (int layer = 0; layer < 2; layer++) {
			float r = layer == 0 ? 0.062F : 0.040F, deep = layer == 0 ? 0.026F : 0.040F, z = layer == 0 ? 0.030F : 0;
			s.color = layer == 0 ? WHITE : PASTEL[n];
			for (Vector3f[] stroke : strokes) {
				Vector3f[] path = new Vector3f[stroke.length];
				for (int i = 0; i < path.length; i++) path[i] = new Vector3f(stroke[i]).add(0, 0, z);
				s.tube(path, path.length, 14, k -> deep, k -> r, new Vector3f(0, 0, 1), 1);
				for (Vector3f end : new Vector3f[] {path[0], path[path.length - 1]}) s.ball(end.x, end.y, end.z, r, r, deep, 8, 16);
			}
		}
	}
}
