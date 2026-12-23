package dev.halcyon.cosmetic;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;

/**
 * Walk styles and emotes. The body follows real movement through springs, so it leans, overshoots a little and
 * settles instead of snapping, and every pose fades in and out over the game's own one.
 */
public final class Motion {
	private static final Minecraft mc = Minecraft.getInstance();
	private static final Map<Integer, Body> BODIES = new HashMap<>();

	private Motion() {
	}

	private static final class Spring {
		float at, speed;

		/** Stiffness k and damping c; time in ticks. */
		float to(float goal, float k, float c, float dt) {
			for (float left = dt; left > 0; left -= 0.25F) {
				float h = Math.min(0.25F, left);
				speed += ((goal - at) * k - speed * c) * h;
				at += speed * h;
			}
			return at;
		}
	}

	private static final class Body {
		final Spring forward = new Spring(), side = new Spring(), rise = new Spring(), bob = new Spring();
		float last = -1, walk, arms, emote, at;
		boolean ground = true;
		Emotes.Emote shown;
	}

	private static final float[] KEEP = new float[7 * 6];

	private static ModelPart[] parts(HumanoidModel<?> m) {
		return new ModelPart[] {m.head, m.body, m.rightArm, m.leftArm, m.rightLeg, m.leftLeg, m.root()};
	}

	private static void keep(ModelPart[] parts) {
		for (int i = 0; i < parts.length; i++) {
			ModelPart p = parts[i];
			int k = i * 6;
			KEEP[k] = p.xRot;
			KEEP[k + 1] = p.yRot;
			KEEP[k + 2] = p.zRot;
			KEEP[k + 3] = p.x;
			KEEP[k + 4] = p.y;
			KEEP[k + 5] = p.z;
		}
	}

	private static void blend(ModelPart[] parts, float all, float arms) {
		for (int i = 0; i < parts.length; i++) {
			ModelPart p = parts[i];
			int k = i * 6;
			float w = i == 2 || i == 3 ? all * arms : all;
			p.xRot = Mth.lerp(w, KEEP[k], p.xRot);
			p.yRot = Mth.lerp(w, KEEP[k + 1], p.yRot);
			p.zRot = Mth.lerp(w, KEEP[k + 2], p.zRot);
			p.x = Mth.lerp(w, KEEP[k + 3], p.x);
			p.y = Mth.lerp(w, KEEP[k + 4], p.y);
			p.z = Mth.lerp(w, KEEP[k + 5], p.z);
		}
	}

	/** After the game has posed a player model, or the armour on it. */
	public static void pose(HumanoidModel<?> m, AvatarRenderState s) {
		Dance.straighten(m);
		Emotes.Playing playing = Emotes.of(s.id);
		boolean own = mc.player != null && s.id == mc.player.getId();
		int style = own ? Cosmetics.walkStyle() : -1;
		Body b = BODIES.get(s.id);
		if (playing == null && style < 0 && b == null) return;
		if (b == null) BODIES.put(s.id, b = new Body());
		float t = s.ageInTicks, dt = b.last < 0 || t < b.last ? 0 : Math.min(4, t - b.last);
		b.last = t;
		boolean plain = s.isFallFlying || s.isVisuallySwimming || s.isPassenger;
		if (dt > 0) follow(b, s, dt, style >= 0 && !plain, playing);
		ModelPart[] parts = parts(m);
		if (b.walk > 0.01F && style >= 0) {
			keep(parts);
			walk(m, s, b, style);
			blend(parts, b.walk, b.arms);
		}
		if (b.emote > 0.01F && b.shown != null) {
			// Fading out it dances on from where it was.
			if (playing != null) b.at = playing.age();
			b.shown.dance().pose(m, b.at, b.emote > 0.99F ? 1 : b.emote);
		}
		if (playing == null && style < 0 && b.emote < 0.01F) BODIES.remove(s.id);
	}

	private static void follow(Body b, AvatarRenderState s, float dt, boolean walks, Emotes.Playing playing) {
		Entity e = mc.level == null ? null : mc.level.getEntity(s.id);
		float ahead = 0, left = 0, up = 0;
		boolean ground = true;
		if (e != null) {
			double yaw = Math.toRadians(s.bodyRot), vx = e.getX() - e.xo, vz = e.getZ() - e.zo;
			ahead = (float) (-Math.sin(yaw) * vx + Math.cos(yaw) * vz);
			left = (float) (Math.cos(yaw) * vx + Math.sin(yaw) * vz);
			ground = e.onGround();
			up = ground ? 0 : (float) (e.getY() - e.yo);
		}
		b.forward.to(Mth.clamp(ahead, -0.5F, 0.6F), 0.10F, 0.42F, dt);
		b.side.to(Mth.clamp(left, -0.5F, 0.5F), 0.10F, 0.40F, dt);
		b.rise.to(Mth.clamp(up, -0.8F, 0.6F), 0.16F, 0.42F, dt);
		// Touching down pushes the body into its knees; it comes back up by itself.
		if (ground && !b.ground) b.bob.speed += 0.9F;
		if (!ground && b.ground) b.bob.speed -= 0.5F;
		b.ground = ground;
		b.bob.to(0, 0.13F, 0.30F, dt);
		float ease = 1 - (float) Math.exp(-0.22F * dt);
		b.walk += ((walks ? 1 : 0) - b.walk) * ease;
		b.arms += ((s.currentSwing != null && s.swingAnimation > 0 || s.isUsingItem ? 0 : 1) - b.arms) * (1 - (float) Math.exp(-0.45F * dt));
		if (playing != null) b.shown = playing.emote();
		b.emote += ((playing != null ? 1 : 0) - b.emote) * (1 - (float) Math.exp(-0.35F * dt));
	}

	private static void walk(HumanoidModel<?> m, AvatarRenderState s, Body b, int style) {
		float t = s.ageInTicks, p = s.walkAnimationPos * 0.6662F, v = Math.min(1, s.walkAnimationSpeed);
		float ahead = b.forward.at, side = b.side.at, rise = b.rise.at, up = Math.max(0, rise), down = Math.max(0, -rise), bob = b.bob.at;
		switch (style) {
			case 0 -> {
				// Zombie: arms out, one leg drags, the whole weight falls from side to side.
				float limp = Mth.sin(p), heavy = limp * Math.abs(limp);
				m.rightArm.xRot = -1.48F + Mth.sin(t * 0.09F) * 0.07F + limp * 0.14F * v - rise * 0.6F;
				m.leftArm.xRot = -1.38F + Mth.sin(t * 0.08F + 1.4F) * 0.08F - limp * 0.14F * v - rise * 0.5F;
				m.rightArm.yRot = -0.06F + side * 0.5F;
				m.leftArm.yRot = 0.06F + side * 0.5F;
				m.rightArm.zRot = m.leftArm.zRot = Mth.sin(t * 0.05F) * 0.04F;
				m.rightLeg.xRot = Mth.cos(p) * 0.8F * v;
				m.leftLeg.xRot = Math.max(-0.22F, Mth.cos(p + Mth.PI) * 0.6F) * v + down * 0.5F;
				m.leftLeg.zRot -= 0.07F * v;
				// Only the good leg is lifted, the other one scrapes along.
				m.rightLeg.y -= Math.max(0, limp) * 1.0F * v;
				lean(m, 0.05F + ahead * 0.25F, heavy * 0.09F * v - side * 0.3F, 24);
				twist(m, -Mth.cos(p - 0.5F) * 0.10F * v);
				m.root().x -= heavy * 0.5F * v;
				m.root().y += Math.abs(limp) * 0.7F * v + bob * 1.6F;
				m.head.zRot = 0.12F + Mth.sin(t * 0.06F) * 0.06F + heavy * 0.10F * v;
			}
			case 1 -> {
				// Ninja run: low and fast, arms streaming behind.
				float k = Mth.clamp((Math.abs(ahead) - 0.10F) * 7, 0, 1);
				float tip = 0.42F * k + ahead * 0.25F;
				lean(m, tip, -side * 0.7F, 12);
				twist(m, -Mth.cos(p - 0.3F) * 0.10F * k);
				lift(m, p, v, 0.9F + 0.5F * k);
				m.root().y += bob * 1.8F - Math.abs(Mth.sin(p)) * 0.9F * k;
				m.head.xRot -= 0.40F * k;
				float flap = Mth.sin(t * 0.9F) * 0.06F * k;
				m.rightArm.xRot = Mth.lerp(k, m.rightArm.xRot, 1.15F + flap - rise);
				m.leftArm.xRot = Mth.lerp(k, m.leftArm.xRot, 1.15F - flap - rise);
				m.rightArm.zRot = (0.22F + down * 0.8F) * k - side * 0.6F;
				m.leftArm.zRot = -(0.22F + down * 0.8F) * k - side * 0.6F;
				// The feet stay under the hips however far the chest leans.
				m.rightLeg.xRot = Mth.cos(p) * (1.0F + 0.25F * k) * v - up * 0.8F - tip * 0.75F;
				m.leftLeg.xRot = Mth.cos(p + Mth.PI) * (1.0F + 0.25F * k) * v + up * 0.6F - tip * 0.75F;
			}
			case 2 -> {
				// Robot: quick moves that brake hard, with a tremble at the end of each.
				float c = Mth.cos(p), step = Math.signum(c) * (float) Math.pow(Math.abs(c), 0.35), shake = Mth.sin(t * 2.4F) * 0.02F;
				float idle = (float) Math.tanh(Mth.sin(t * 0.07F) * 6) * 0.22F;
				m.rightLeg.xRot = step * 0.6F * v + shake;
				m.leftLeg.xRot = -step * 0.6F * v - shake;
				m.rightArm.xRot = -1.5708F * (0.5F + 0.5F * -step * v) - idle * (1 - v) + shake;
				m.leftArm.xRot = -1.5708F * (0.5F + 0.5F * step * v) + idle * (1 - v) - shake;
				m.rightArm.zRot = down * 0.5F;
				m.leftArm.zRot = -down * 0.5F;
				lean(m, 0, -(float) Math.tanh(side * 12) * 0.10F, 24);
				twist(m, step * 0.09F * v);
				lift(m, p, v, 0.9F);
				m.root().y += bob * 1.2F;
				m.head.yRot += idle * 0.8F * (1 - v);
			}
			case 3 -> {
				// Cartoon: rubber legs, big arms, squash and stretch.
				float q = p * 1.25F, bounce = Math.abs(Mth.sin(q));
				m.rightLeg.xRot = Mth.cos(q) * 1.7F * v - up * 1.2F;
				m.leftLeg.xRot = Mth.cos(q + Mth.PI) * 1.7F * v + up * 0.9F;
				m.rightLeg.zRot = 0.06F + down * 0.5F;
				m.leftLeg.zRot = -0.06F - down * 0.5F;
				m.rightArm.xRot = Mth.cos(q + Mth.PI) * 2.1F * v - down * 2.2F;
				m.leftArm.xRot = Mth.cos(q) * 2.1F * v - down * 2.2F;
				m.rightArm.zRot = 0.35F * v + 0.06F + down * 1.1F + Mth.sin(t * 0.8F) * down * 0.6F;
				m.leftArm.zRot = -0.35F * v - 0.06F - down * 1.1F + Mth.sin(t * 0.8F) * down * 0.6F;
				m.root().y += bounce * -2.4F * v + bob * 3;
				lean(m, ahead * 0.5F, Mth.sin(q) * 0.10F * v - side * 0.5F, 24);
				twist(m, -Mth.cos(q - 0.6F) * 0.22F * v);
				lift(m, q, v, 1.6F);
				m.head.zRot = -Mth.sin(q) * 0.12F * v;
			}
			case 4 -> hover(m, t, p, v, ahead, side, rise, up, down, bob);
			default -> natural(m, t, p, v, ahead, side, up, down, bob);
		}
	}

	/** Leans the whole body around a point this far below the neck: 24 are the soles, 12 the hips. What is there stays there. */
	private static void lean(HumanoidModel<?> m, float forward, float over, float below) {
		m.root().xRot = forward;
		m.root().zRot = over;
		m.root().x += below * Mth.cos(forward) * Mth.sin(over);
		m.root().y += below * (1 - Mth.cos(forward) * Mth.cos(over));
		m.root().z -= below * Mth.sin(forward);
	}

	/** Turns the shoulders against the hips and takes the arms along. */
	private static void twist(HumanoidModel<?> m, float by) {
		m.body.yRot += by;
		float out = 5 * Mth.sin(by), in = 5 * (1 - Mth.cos(by));
		m.rightArm.z += out;
		m.leftArm.z -= out;
		m.rightArm.x += in;
		m.leftArm.x -= in;
		m.rightArm.yRot += by * 0.6F;
		m.leftArm.yRot += by * 0.6F;
	}

	/** The foot on its way forward leaves the ground, the other one carries. */
	private static void lift(HumanoidModel<?> m, float p, float v, float high) {
		float s = Mth.sin(p) * v;
		m.rightLeg.y -= Math.max(0, s) * high;
		m.leftLeg.y -= Math.max(0, -s) * high;
	}

	/**
	 * Natural: how people really walk. The weight goes over the standing leg, the hips sink when the legs are apart,
	 * the shoulders turn against them and the arms follow a moment later. Faster means longer steps and more lean.
	 */
	private static void natural(HumanoidModel<?> m, float t, float p, float v, float ahead, float side, float up, float down, float bob) {
		float run = Mth.clamp((Math.abs(ahead) - 0.20F) * 11, 0, 1), still = 1 - v, breath = Mth.sin(t * 0.08F);
		float air = Math.min(1, (up + down) * 3), walk = v * (1 - air * 0.75F), reach = (0.62F + 0.30F * run) * walk, c = Mth.cos(p), s = Mth.sin(p);
		float right = c * reach, left = -c * reach;
		m.rightLeg.xRot = right - up * 1.1F - down * 0.25F;
		m.leftLeg.xRot = left + up * 0.7F + down * 0.45F;
		m.rightLeg.zRot += 0.02F + side * 0.35F + down * 0.12F;
		m.leftLeg.zRot += -0.02F + side * 0.35F - down * 0.12F;
		lift(m, p, walk, 0.9F + 0.8F * run);
		lean(m, ahead * (0.28F + 0.30F * run), s * 0.022F * walk - side * 0.28F + Mth.sin(t * 0.035F) * 0.012F * still, 24);
		m.root().x += s * 0.45F * walk;
		m.root().y += 12 * (1 - Mth.cos(right)) * 0.55F - Math.abs(s) * 0.9F * run * walk + bob * 1.8F;
		twist(m, -Mth.cos(p - 0.35F) * (0.10F + 0.07F * run) * walk);
		float swing = Mth.cos(p - 0.32F) * (0.50F + 0.42F * run) * walk;
		m.rightArm.xRot = -swing - 0.10F * run * v - down * 0.5F + breath * 0.02F;
		m.leftArm.xRot = swing - 0.10F * run * v - down * 0.5F - breath * 0.02F;
		m.rightArm.zRot = 0.05F + breath * 0.012F * still + 0.06F * run * v + down * 0.9F + Math.max(0, side) * 0.4F;
		m.leftArm.zRot = -0.05F - breath * 0.012F * still - 0.06F * run * v - down * 0.9F + Math.min(0, side) * 0.4F;
		// The eyes stay level.
		m.head.xRot -= m.root().xRot * 0.8F;
		m.head.zRot = -m.root().zRot * 0.7F;
	}

	/**
	 * Hover: nothing touches the ground, so everything hangs from the chest. The body tips into where it goes, the
	 * legs lag behind and keep paddling, a jump pulls them long, a fall draws the knees up and lifts the arms.
	 */
	private static void hover(HumanoidModel<?> m, float t, float p, float v, float ahead, float side, float rise, float up, float down, float bob) {
		float breath = Mth.sin(t * 0.09F), drift = Mth.sin(t * 0.053F + 0.7F), kick = Mth.sin(t * 0.21F + p * 0.5F);
		float lean = ahead * 1.75F, roll = side * 1.55F, busy = Math.min(1, Math.abs(ahead) * 3 + Math.abs(side) * 3);
		m.root().y += -3.4F + breath * 0.9F + bob * 3.2F - up * 2;
		m.root().x += drift * 0.5F;
		m.root().xRot = lean * 0.75F - rise * 0.25F + breath * 0.02F;
		m.root().zRot = roll * 0.7F + drift * 0.03F;
		// Eyes stay on where you look.
		m.head.xRot -= lean * 0.55F - rise * 0.2F;
		m.head.zRot = -roll * 0.35F;
		float trail = 0.12F + lean * 0.75F + up * 1.0F;
		m.rightLeg.xRot = trail + kick * (0.10F + 0.26F * busy) + breath * 0.05F - down * 1.25F;
		m.leftLeg.xRot = trail + 0.20F - kick * (0.10F + 0.26F * busy) + drift * 0.06F - down * 0.55F;
		m.rightLeg.zRot = 0.05F + down * 0.28F + roll * 0.55F + drift * 0.03F;
		m.leftLeg.zRot = -0.05F - down * 0.28F + roll * 0.55F + drift * 0.03F;
		m.rightLeg.yRot = 0.08F;
		m.leftLeg.yRot = -0.08F;
		float row = Mth.sin(t * 0.13F + 0.5F);
		m.rightArm.xRot = lean * 0.95F + row * 0.09F + up * 0.9F - down * 0.35F;
		m.leftArm.xRot = lean * 0.95F - row * 0.09F + up * 0.9F - down * 0.35F;
		m.rightArm.zRot = 0.24F + breath * 0.05F + down * 1.5F + Math.max(0, roll) * 0.7F - up * 0.1F;
		m.leftArm.zRot = -0.24F - breath * 0.05F - down * 1.5F + Math.min(0, roll) * 0.7F + up * 0.1F;
		m.rightArm.yRot = m.leftArm.yRot = 0;
	}

	/** People who left keep no body. */
	static void tidy() {
		if (mc.level == null) BODIES.clear();
		else BODIES.keySet().removeIf(id -> mc.level.getEntity(id) == null);
	}
}
