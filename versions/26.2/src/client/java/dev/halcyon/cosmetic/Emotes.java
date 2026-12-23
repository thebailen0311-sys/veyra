package dev.halcyon.cosmetic;

import dev.halcyon.core.Category;
import dev.halcyon.core.Module;
import dev.halcyon.core.Modules;
import dev.halcyon.core.Setting;
import dev.halcyon.gui.EmoteScreen;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.util.Mth;

/** Dances and gestures. They only move the model on your screen; nothing about them reaches the server. */
public final class Emotes {
	private static final Minecraft mc = Minecraft.getInstance();
	private static final Map<Integer, Playing> NOW = new HashMap<>();
	private static Wheel wheel;
	private static CameraType before;

	public interface Pose {
		void at(HumanoidModel<?> m, float t);
	}

	public record Playing(Emote emote, long since) {
		float age() {
			return (System.nanoTime() - since) / 5.0E7F;
		}
	}

	public enum Emote {
		/** Hand to the forehead, legs kicking out in turns. */
		TAKE_THE_L("Take the L", (m, t) -> {
			float k = Mth.sin(t * 0.42F), kick = Math.signum(k) * (float) Math.pow(Math.abs(k), 0.7);
			m.rightArm.xRot = -2.55F;
			m.rightArm.yRot = -0.42F;
			m.rightArm.zRot = 0;
			m.leftArm.xRot = 0.15F + 0.25F * Math.abs(k);
			m.leftArm.zRot = -0.35F - 0.25F * Math.abs(k);
			m.rightLeg.zRot = Math.max(0, kick) * 0.95F;
			m.leftLeg.zRot = Math.min(0, kick) * 0.95F;
			m.rightLeg.xRot = m.leftLeg.xRot = -0.08F;
			m.root().y += -Math.abs(kick) * 2.2F;
			m.root().zRot = -kick * 0.16F;
			m.root().x += -kick * 1.4F;
			m.head.zRot = kick * 0.12F;
		}),
		/** Heels tap in front one after the other while the arms swing; now and then the hands go to the eyes. */
		GRIDDY("Get Griddy", (m, t) -> {
			float s = t * 0.46F, tap = Mth.sin(s), arms = Mth.sin(s * 2), round = t % 96, eyes = Mth.clamp((round - 66) / 4, 0, 1) * Mth.clamp((96 - round) / 4, 0, 1);
			m.rightLeg.xRot = -0.62F * Math.max(0, tap) + 0.18F * Math.max(0, -tap);
			m.leftLeg.xRot = -0.62F * Math.max(0, -tap) + 0.18F * Math.max(0, tap);
			m.rightArm.xRot = Mth.lerp(eyes, arms * 0.85F - 0.15F, -2.05F);
			m.leftArm.xRot = Mth.lerp(eyes, arms * 0.85F - 0.15F, -2.05F);
			m.rightArm.yRot = Mth.lerp(eyes, -0.12F, -0.55F);
			m.leftArm.yRot = Mth.lerp(eyes, 0.12F, 0.55F);
			m.rightArm.zRot = 0.10F;
			m.leftArm.zRot = -0.10F;
			m.root().y += -Math.abs(Mth.cos(s)) * 1.5F;
			m.root().zRot = tap * 0.08F;
			m.root().xRot = 0.10F + 0.05F * arms;
			m.head.xRot = 0.10F * arms;
			m.head.zRot = tap * 0.10F;
		}),
		/** What everyone does with the sneak key, only quicker. */
		TWERK("Twerk", (m, t) -> {
			float c = 0.5F + 0.5F * Mth.sin(t * 1.15F);
			m.body.xRot = 0.5F * c;
			m.body.y += 3.2F * c;
			m.head.y += 4.2F * c;
			m.rightArm.y += 3.2F * c;
			m.leftArm.y += 3.2F * c;
			m.rightArm.xRot = m.leftArm.xRot = 0.4F * c;
			m.rightLeg.z += 4 * c;
			m.leftLeg.z += 4 * c;
			m.rightLeg.xRot = m.leftLeg.xRot = 0;
		}),
		/** Nose held shut, the other arm up, going under. */
		SCUBA("Scuba", (m, t) -> {
			float dive = 0.5F - 0.5F * Mth.cos(t * 0.075F), w = Mth.sin(t * 0.5F);
			m.rightArm.xRot = -1.95F;
			m.rightArm.yRot = -0.62F;
			m.rightArm.zRot = 0;
			m.leftArm.xRot = -2.95F;
			m.leftArm.zRot = 0.18F + w * 0.28F;
			m.root().y += dive * 6.5F;
			m.root().zRot = w * 0.10F;
			m.root().yRot = Mth.sin(t * 0.15F) * 0.25F;
			m.rightLeg.xRot = -0.9F * dive + 0.22F * w;
			m.leftLeg.xRot = -0.9F * dive - 0.22F * w;
			m.rightLeg.z += -2.5F * dive;
			m.leftLeg.z += -2.5F * dive;
			m.head.zRot = -w * 0.12F;
		}),
		FLOSS("Floss", (m, t) -> {
			float s = Mth.sin(t * 0.62F), f = Mth.cos(t * 0.31F) > 0 ? 1 : -1;
			m.rightArm.zRot = m.leftArm.zRot = s * 0.75F;
			m.rightArm.xRot = 0.38F * f;
			m.leftArm.xRot = -0.38F * f;
			m.root().x += s * 1.5F;
			m.body.zRot = -s * 0.10F;
			m.rightLeg.zRot = m.leftLeg.zRot = -s * 0.16F;
			m.rightLeg.xRot = m.leftLeg.xRot = 0;
			m.head.zRot = 0;
		}),
		DAB("Dab", (m, t) -> {
			float k = Mth.clamp(Mth.sin(t * 0.16F) * 3 + 0.9F, 0, 1);
			m.rightArm.xRot = -1.75F * k;
			m.rightArm.yRot = -0.95F * k;
			m.rightArm.zRot = 0.1F;
			m.leftArm.xRot = -0.35F * k;
			m.leftArm.zRot = -2.0F * k - 0.05F;
			m.head.xRot = 0.55F * k;
			m.head.yRot = 0.65F * k;
			m.root().zRot = 0.08F * k;
			m.rightLeg.zRot = 0.10F * k;
			m.leftLeg.zRot = -0.10F * k;
		}),
		WAVE("Wave", (m, t) -> {
			m.rightArm.xRot = -2.9F;
			m.rightArm.zRot = 0.25F + Mth.sin(t * 0.45F) * 0.35F;
			m.rightArm.yRot = 0;
			m.leftArm.zRot = -0.08F;
			m.head.zRot = Mth.sin(t * 0.22F) * 0.08F;
			m.root().zRot = Mth.sin(t * 0.22F) * 0.03F;
		}),
		SIT("Sit", (m, t) -> {
			float b = Mth.sin(t * 0.07F);
			m.root().y += 9.6F;
			m.rightLeg.xRot = m.leftLeg.xRot = -1.45F;
			m.rightLeg.yRot = 0.24F;
			m.leftLeg.yRot = -0.24F;
			m.rightLeg.zRot = m.leftLeg.zRot = 0;
			m.rightArm.xRot = 0.55F + b * 0.02F;
			m.leftArm.xRot = 0.55F - b * 0.02F;
			m.rightArm.zRot = 0.28F;
			m.leftArm.zRot = -0.28F;
			m.root().xRot = -0.10F + b * 0.015F;
		});

		public final String title;
		final Pose pose;

		Emote(String title, Pose pose) {
			this.title = title;
			this.pose = pose;
		}
	}

	/** The key that opens the wheel. */
	static final class Wheel extends Module {
		final Setting.Bind open = bind("Wheel key", "Hold it, point at an emote, let go");
		final Setting.Toggle turn = toggle("Show yourself", "Third person while an emote plays", true);

		Wheel() {
			super("Emotes", "Hold a key for the wheel, let go on an emote to play it", Category.COSMETICS, true);
			open.key = 66;
		}

		@Override
		public void pressed(int key) {
			if (key == open.key && mc.gui.screen() == null) mc.gui.setScreen(new EmoteScreen(key));
		}
	}

	private Emotes() {
	}

	static void register() {
		wheel = Modules.add(new Wheel());
	}

	static Playing of(int id) {
		return NOW.get(id);
	}

	/** Number of the emote you are playing and how long, for other Veyra players; -1 for none. */
	public static int own() {
		Playing p = mc.player == null ? null : NOW.get(mc.player.getId());
		return p == null ? -1 : p.emote.ordinal();
	}

	public static void play(Emote e) {
		if (mc.player == null) return;
		NOW.put(mc.player.getId(), new Playing(e, System.nanoTime()));
		if (wheel.turn.on && before == null) {
			before = mc.options.getCameraType();
			mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
		}
	}

	/** Somebody else, as their client told us. */
	public static void show(int entity, int emote) {
		if (emote < 0 || emote >= Emote.values().length) {
			NOW.remove(entity);
			return;
		}
		Playing p = NOW.get(entity);
		if (p == null || p.emote.ordinal() != emote) NOW.put(entity, new Playing(Emote.values()[emote], System.nanoTime()));
	}

	public static void stop() {
		if (mc.player != null) NOW.remove(mc.player.getId());
		if (before != null) mc.options.setCameraType(before);
		before = null;
	}

	public static void tick() {
		Motion.tidy();
		NOW.keySet().removeIf(id -> mc.level.getEntity(id) == null);
		if (own() < 0) {
			if (before != null) stop();
			return;
		}
		// Moving, jumping, hitting or being hit ends it.
		var o = mc.options;
		boolean busy = mc.gui.screen() == null && (o.keyUp.isDown() || o.keyDown.isDown() || o.keyLeft.isDown() || o.keyRight.isDown() || o.keyJump.isDown() || o.keyAttack.isDown() || o.keyUse.isDown());
		if (busy || mc.player.hurtTime > 0 || mc.player.isDeadOrDying()) stop();
	}
}
