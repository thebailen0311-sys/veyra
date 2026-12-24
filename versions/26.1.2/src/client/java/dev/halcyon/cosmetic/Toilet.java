package dev.halcyon.cosmetic;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.HashMap;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

/** The toilet of the Toilet emote. It stands where the emote began, however the player turns. */
final class Toilet {
	/** Seconds: getting up, pulling the handle twice, the moment it all comes back, and the end. The same as in tools/emotes.py. */
	static final float UP = 17.6F, FLUSH = 19.2F, AGAIN = 21.0F, BURST = 23.4F, END = 28;
	private static final int CHINA = 0xFFFFFFFF, SEAT = 0xFFE9E4DA, METAL = 0xFFB9C0C8, WATER = 0xFF9CCBE0, MUCK = 0xFF7A4E22;

	private record Stand(Emotes.Playing of, float yaw) {
	}

	private static final Map<Integer, Stand> STANDS = new HashMap<>();

	private Toilet() {
	}

	private static float bump(float t, float at, float wide) {
		float a = Math.abs(t - at) / wide;
		return a >= 1 ? 0 : 1 - a * a * (3 - 2 * a);
	}

	static void submit(PoseStack pose, AvatarRenderState s, BiConsumer<RenderType, Consumer<Sculpt>> put, RenderType china, RenderType skin) {
		Emotes.Playing p = Emotes.of(s.id);
		if (p == null || p.emote() != Emotes.Emote.TOILET) {
			STANDS.remove(s.id);
			return;
		}
		Stand at = STANDS.get(s.id);
		if (at == null || at.of != p) STANDS.put(s.id, at = new Stand(p, s.bodyRot));
		float t = p.age() % END, in = Math.min(1, t / 0.25F), out = Mth.clamp((END - t) / 0.3F, 0, 1);
		float size = in * (2 - in) * out;
		if (size < 0.02F) return;
		// It trembles before it gives everything back.
		float shake = Mth.clamp((t - 22.2F) / 1.2F, 0, 1) * Mth.clamp((25.2F - t) / 0.4F, 0, 1);
		float pull = Math.max(bump(t, FLUSH, 0.35F), bump(t, AGAIN, 0.35F));
		float level = Mth.lerp(Mth.clamp((t - FLUSH) / 3.6F, 0, 1), 0.20F, 0.375F) + Mth.sin(t * 9) * 0.006F * Mth.clamp((t - FLUSH) * 2, 0, 1);
		if (t > 25) level = 0.30F;
		float water = level;
		boolean dirty = t > 1.5F;
		pose.pushPose();
		pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(at.yaw - s.bodyRot));
		pose.translate(Mth.sin(t * 71) * 0.012F * shake, 1.5F, Mth.sin(t * 83) * 0.010F * shake);
		pose.mulPose(com.mojang.math.Axis.ZP.rotation(Mth.sin(t * 57) * 0.02F * shake));
		pose.scale(size, size * 0.86F, size);
		put.accept(china, b -> {
			b.keep("toilet", Toilet::still);
			// The handle on the side of the tank dips when it is pulled.
			b.color = METAL;
			Vector3f a = new Vector3f(-0.15F, 0.80F, 0.27F), e = new Vector3f(-0.26F, 0.80F - pull * 0.07F, 0.255F);
			b.tube(new Vector3f[] {a, new Vector3f(a).lerp(e, 0.5F), e}, 3, 10, k -> 0.013F, k -> 0.013F, new Vector3f(0, 1, 0), 1);
			b.ball(e.x, e.y, e.z, 0.019F, 0.019F, 0.019F, 8, 12);
			if (!dirty) {
				b.color = WATER;
				b.ball(0, water, -0.02F, 0.15F, 0.004F, 0.19F, 6, 24);
			}
		});
		if (dirty) put.accept(skin, b -> {
			b.color = MUCK;
			b.ball(0, water, -0.02F, 0.16F, 0.012F, 0.20F, 6, 28);
			// The fountain itself; what flies out of it is Splatter's.
			float jet = Mth.clamp((t - BURST) / 0.12F, 0, 1) * Mth.clamp((25.0F - t) / 0.5F, 0, 1);
			if (jet > 0.02F) {
				int n = 12;
				Vector3f[] path = new Vector3f[n];
				for (int i = 0; i < n; i++) {
					float k = i / (n - 1F);
					path[i] = new Vector3f(Mth.sin(t * 31 - k * 6) * 0.05F * k, water + k * 1.5F * jet, -0.02F + Mth.cos(t * 27 - k * 5) * 0.05F * k);
				}
				b.tube(path, n, 14, k -> (0.10F + 0.05F * Mth.sin(t * 40 - k * 9) + 0.06F * k) * (k > 0.98F ? 0.2F : 1), k -> (0.10F + 0.05F * Mth.cos(t * 37 - k * 8) + 0.06F * k) * (k > 0.98F ? 0.2F : 1), new Vector3f(1, 0, 0), 2);
				b.ball(path[n - 1].x, path[n - 1].y, path[n - 1].z, 0.20F * jet, 0.13F * jet, 0.20F * jet, 12, 18);
			}
		});
		pose.popPose();
	}

	/** Radius of the bowl from the floor to the rim. */
	private static float bowl(float k) {
		return k < 0.12F ? 0.145F - k * 0.25F : 0.115F + 0.125F * (float) Math.pow((k - 0.12F) / 0.88F, 1.4);
	}

	private static void round(Sculpt s, float y0, float y1, float cz, float w, float d) {
		// A box with soft corners, closed at the top by a flat lid.
		s.surface(6, 48, 0, 1, 0, 1, (u, v, p) -> edge(p, u, Mth.lerp(v, y0, y1), cz, w, d));
		s.surface(4, 48, 0, 1, 0, 1, (u, v, p) -> edge(p, u, y1 + 0.0001F, cz, w * (1 - v), d * (1 - v)));
	}

	private static void edge(Vector3f p, float u, float y, float cz, float w, float d) {
		float a = -u * Mth.TWO_PI, c = Mth.cos(a), n = Mth.sin(a);
		p.set(Math.signum(c) * (float) Math.pow(Math.abs(c), 0.30) * w, y, cz + Math.signum(n) * (float) Math.pow(Math.abs(n), 0.30) * d);
	}

	private static void still(Sculpt s) {
		s.color = CHINA;
		s.surface(18, 40, 0, 1, 0, 1, (u, v, p) -> {
			float a = -u * Mth.TWO_PI, r = bowl(v);
			p.set(Mth.sin(a) * r * 0.88F, v * 0.41F, 0.03F - 0.05F * v + Mth.cos(a) * r * 1.12F);
		});
		s.surface(10, 40, 0, 1, 0, 1, (u, v, p) -> {
			float a = u * Mth.TWO_PI, r = Mth.lerp(v, 0.205F, 0.09F);
			p.set(Mth.sin(a) * r * 0.88F, 0.41F - v * 0.24F, -0.02F + Mth.cos(a) * r * 1.12F);
		});
		round(s, 0.10F, 0.42F, 0.24F, 0.12F, 0.10F);
		round(s, 0.42F, 0.86F, 0.36F, 0.22F, 0.085F);
		round(s, 0.86F, 0.91F, 0.36F, 0.235F, 0.10F);
		s.color = SEAT;
		Vector3f[] ring = new Vector3f[49];
		for (int i = 0; i <= 48; i++) ring[i] = new Vector3f(Mth.sin(i * Mth.TWO_PI / 48) * 0.198F, 0.425F, -0.02F + Mth.cos(i * Mth.TWO_PI / 48) * 0.248F);
		s.tube(ring, 49, 12, k -> 0.022F, k -> 0.045F, new Vector3f(0, 1, 0), 6);
		// The lid leans against the tank.
		s.ball(0, 0.66F, 0.245F, 0.205F, 0.235F, 0.018F, 14, 32);
	}
}
