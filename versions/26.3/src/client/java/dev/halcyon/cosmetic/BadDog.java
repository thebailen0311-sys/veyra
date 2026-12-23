package dev.halcyon.cosmetic;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

/** The head of the Bad Dog emote: a brown dog with a red collar that talks, flops its ears and snaps. */
final class BadDog {
	/** Seconds: the length of a round and its two bites. The same as in tools/emotes.py. */
	private static final float ROUND = 12.4F, BITE = 10.75F, AGAIN = 11.35F;
	private static final int COAT = 0xFF9A5A2C, LIGHT = 0xFFE0B07A, EAR = 0xFF5E3216, INK = 0xFF17110E, TONGUE = 0xFFF0707C, WHITE = 0xFFFFFFFF, RED = 0xFFE03434;
	private static final Set<HumanoidModel<?>> HIDDEN = Collections.newSetFromMap(new WeakHashMap<>());

	private BadDog() {
	}

	private static boolean plays(int id) {
		Emotes.Playing p = Emotes.of(id);
		return p != null && p.emote() == Emotes.Emote.BAD_DOG;
	}

	/** The player's own head makes room. One model draws many players, so it is given back for the next one. */
	static void hide(HumanoidModel<?> m, int id) {
		if (plays(id)) {
			m.head.visible = false;
			HIDDEN.add(m);
		} else if (!HIDDEN.isEmpty() && HIDDEN.remove(m)) m.head.visible = true;
	}

	private static float snap(float t, float at) {
		float a = t - at;
		return a < -0.35F || a > 0.12F ? 0 : a < 0 ? Mth.sin((a + 0.35F) / 0.35F * Mth.HALF_PI) : 1 - a / 0.12F;
	}

	/** How far the mouth is open: chatter in short sentences, wide before a bite. */
	private static float mouth(float t) {
		float bite = Math.max(snap(t, BITE), snap(t, AGAIN));
		boolean talks = t < 9.9F && t % 2.48F < 2.0F;
		float chat = talks ? Math.abs(Mth.sin(t * 13)) * (0.55F + 0.45F * Mth.sin(t * 5.3F + 1)) : 0;
		return Math.max(bite, chat * 0.55F);
	}

	static void submit(PlayerModel m, PoseStack pose, AvatarRenderState s, BiConsumer<RenderType, Consumer<Sculpt>> put, RenderType skin, RenderType shiny) {
		if (!plays(s.id)) return;
		float t = Emotes.of(s.id).age() % ROUND, open = mouth(t), flop = Mth.sin(t * 6) * 0.10F + open * 0.25F;
		pose.pushPose();
		m.root().translateAndRotate(pose);
		m.head.translateAndRotate(pose);
		put.accept(skin, b -> {
			b.keep("dog", BadDog::still);
			ear(b, -1, flop);
			ear(b, 1, flop);
			// The lower jaw turns around its hinge under the cheeks.
			float down = open * 0.62F, c = Mth.cos(down), d = Mth.sin(down);
			b.warp = p -> {
				float y = p.y - 0.13F, z = p.z + 0.10F;
				p.y = 0.13F + y * c + z * d;
				p.z = -0.10F - y * d + z * c;
			};
			b.color = LIGHT;
			b.ball(0, 0.105F, -0.30F, 0.105F, 0.038F, 0.20F, 12, 20);
			b.color = TONGUE;
			b.ball(0, 0.135F, -0.32F, 0.062F, 0.018F, 0.17F, 10, 16);
			b.warp = p -> { };
		});
		put.accept(shiny, b -> b.keep("dog shiny", BadDog::shiny));
		pose.popPose();
	}

	private static void still(Sculpt s) {
		s.color = COAT;
		s.ball(0, 0.27F, 0, 0.265F, 0.25F, 0.26F, 20, 32);
		s.ball(0, 0.07F, 0.02F, 0.17F, 0.13F, 0.16F, 12, 24);
		s.color = LIGHT;
		s.ball(0, 0.20F, -0.30F, 0.13F, 0.085F, 0.21F, 16, 24);
		for (int side = -1; side <= 1; side += 2) {
			s.color = LIGHT;
			s.ball(side * 0.055F, 0.165F, -0.40F, 0.075F, 0.055F, 0.10F, 10, 16);
			s.ball(side * 0.095F, 0.425F, -0.185F, 0.040F, 0.022F, 0.030F, 8, 12);
			s.color = WHITE;
			s.ball(side * 0.10F, 0.335F, -0.205F, 0.050F, 0.055F, 0.045F, 12, 16);
			// Two teeth that mean it.
			s.tube(new Vector3f[] {new Vector3f(side * 0.07F, 0.14F, -0.44F), new Vector3f(side * 0.07F, 0.115F, -0.442F), new Vector3f(side * 0.068F, 0.085F, -0.44F)}, 3, 8, k -> 0.016F * (1 - k) + 0.002F, k -> 0.016F * (1 - k) + 0.002F, new Vector3f(1, 0, 0), 1);
		}
		s.color = RED;
		Vector3f[] path = new Vector3f[41];
		for (int i = 0; i <= 40; i++) path[i] = new Vector3f(Mth.sin(i * Mth.TWO_PI / 40) * 0.185F, 0.005F, Mth.cos(i * Mth.TWO_PI / 40) * 0.175F);
		s.tube(path, 41, 10, k -> 0.030F, k -> 0.022F, new Vector3f(0, 1, 0), 4);
	}

	private static void shiny(Sculpt s) {
		s.color = INK;
		s.ball(0, 0.245F, -0.495F, 0.052F, 0.038F, 0.035F, 12, 18);
		for (int side = -1; side <= 1; side += 2) s.ball(side * 0.095F, 0.332F, -0.238F, 0.026F, 0.030F, 0.020F, 10, 14);
		s.color = WHITE;
		for (int side = -1; side <= 1; side += 2) s.ball(side * 0.095F + 0.009F, 0.344F, -0.256F, 0.007F, 0.007F, 0.005F, 6, 8);
	}

	private static void ear(Sculpt s, int side, float flop) {
		int n = 14;
		Vector3f[] path = new Vector3f[n];
		for (int i = 0; i < n; i++) {
			float k = i / (n - 1F);
			path[i] = new Vector3f(side * (0.20F + 0.10F * Mth.sin(k * 2.2F) + flop * k * k * 0.5F), 0.45F - 0.36F * k * k - 0.04F * k, 0.02F - 0.04F * k);
		}
		s.color = EAR;
		s.tube(path, n, 14, k -> 0.020F + 0.085F * Mth.sin(Mth.PI * (0.12F + 0.82F * k)), k -> 0.024F, new Vector3f(0, 0, 1), 1);
	}
}
