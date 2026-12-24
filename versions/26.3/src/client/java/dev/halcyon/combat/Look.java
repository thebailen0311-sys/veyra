package dev.halcyon.combat;

import dev.halcyon.core.Modules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * One shared way to point somewhere, either with the camera or silently. Both glide, both move in whole
 * mouse counts, and a silent turn glides back to the camera before it lets go.
 * Only one feature steers at a time; the latest call to {@link #toward} in a tick wins.
 */
public final class Look {
	private static final Minecraft mc = Minecraft.getInstance();
	private static final Glide YAW = new Glide(), PITCH = new Glide();

	private static boolean wanted, silent, active;
	private static float goalYaw, goalPitch;
	private static double speed = 5, smoothing = 3;
	/** Silent direction: what goes out next, and what the server already has. */
	private static float yaw, pitch, sentYaw, sentPitch, lastYaw, lastPitch;
	private static float cameraYaw, cameraPitch;
	private static int depth, age;
	private static double restX, restY;

	/** MoveFix: saved key states for aiStep override. */
	private static boolean savedForward, savedBack, savedLeft, savedRight;
	/** Pre-computed MoveFix result from preAiStep. */
	private static boolean moveFixDone;
	private static int moveFixIdx;
	private static float moveFixYaw;

	/**
	 * The 8 input combos that produce a non-zero movement, as (forward, strafe) pairs.
	 * The yaw offset for each is: 0°, 45°, 90°, 135°, 180°, -135°, -90°, -45°
	 * meaning the world-space movement direction = sentYaw + offset.
	 */
	private static final int[][] INPUTS = {
		{ 1,  0}, // forward           → offset 0°
		{ 1,  1}, // forward + left    → offset 45°
		{ 0,  1}, // left              → offset 90°
		{-1,  1}, // back + left       → offset 135°
		{-1,  0}, // back              → offset 180°
		{-1, -1}, // back + right      → offset -135°
		{ 0, -1}, // right             → offset -90°
		{ 1, -1}, // forward + right   → offset -45°
	};
	private static final float[] OFFSETS = {0, 45, 90, 135, 180, -135, -90, -45};

	private Look() {
	}

	/**
	 * Asks for a direction this tick.
	 *
	 * @param pace top turning speed, 1 to 10
	 * @param ease 1 is firm, 10 starts and stops very softly
	 */
	public static void toward(Vec3 point, boolean silently, double pace, double ease) {
		toward(point, silently, pace, ease, false);
	}

	/** The same, but always with this speed and softness, whatever is set for all modules together. */
	static void gently(Vec3 point, boolean silently, double pace, double ease) {
		toward(point, silently, pace, ease, true);
	}

	private static void toward(Vec3 point, boolean silently, double pace, double ease, boolean own) {
		Rotations all = Modules.rotations;
		if (all.paused()) return;
		if (all.enabled()) {
			silently = all.silent(silently);
			if (!own && !Rotations.own()) {
				pace = Math.max(all.speed(), pace > 10 ? pace : 0);
				ease = all.soft();
			}
		}
		held = all.after();
		Vec3 d = point.subtract(mc.player.getEyePosition());
		goalYaw = (float) Math.toDegrees(Math.atan2(d.z, d.x)) - 90;
		goalPitch = (float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance()));
		if (!wanted && !active) {
			YAW.stop();
			PITCH.stop();
		}
		wanted = true;
		silent = silently;
		speed = pace;
		smoothing = ease;
		if (silently && !active) {
			active = true;
			age = 0;
			yaw = sentYaw = lastYaw = mc.player.getYRot();
			pitch = sentPitch = lastPitch = mc.player.getXRot();
		}
	}

	/** End of input handling: moves the silent direction one step. */
	public static void tick() {
		LocalPlayer self = mc.player;
		if (active) {
			if (!wanted && held > 0 && silent && !Modules.rotations.paused()) {
				held--;
				wanted = true;
			}
			boolean leaving = !wanted || !silent;
			double near = Modules.rotations.threshold();
			double toYaw = leaving ? self.getYRot() : goalYaw, toPitch = leaving ? self.getXRot() : goalPitch;
			// Only the very first step is held back a little; after that a turn runs at full speed.
			double smooth = smooth(), cap = cap() * Math.min(1, 0.4 + 0.3 * age++);
			yaw += grain(step(YAW, Mth.wrapDegrees(toYaw - yaw), smooth, cap, 0.05));
			pitch = Mth.clamp(pitch + grain(step(PITCH, toPitch - pitch, smooth, cap, 0.05)), -90, 90);
			if (leaving && Math.abs(Mth.wrapDegrees(self.getYRot() - yaw)) < near && Math.abs(self.getXRot() - pitch) < near) active = false;
		}
		visible = wanted && !silent;
		wanted = false;
	}

	/** A pace above 10 is the quick setting of the cart macros: same soft curve, a fraction of the time. */
	private static double smooth() {
		return speed > 10 ? 0.010 + smoothing * 0.012 : 0.018 + smoothing * 0.016;
	}

	private static double cap() {
		return speed > 10 ? 2400 + (speed - 10) * 340 : 300 + speed * 210;
	}

	private static int held;

	/** The three ways to cover the distance that is left. */
	private static double step(Glide glide, double error, double smooth, double cap, double seconds) {
		Rotations all = Modules.rotations;
		if (!all.enabled() || all.smooth.is("Smooth")) return glide.step(error, smooth, cap, seconds);
		double most = cap * seconds, move = all.smooth.is("Linear") ? error : error * (1 - Math.exp(-seconds * 2.2 / smooth));
		return Math.max(-most, Math.min(most, move));
	}

	private static boolean visible;

	/** Whole mouse counts to add to this frame when the camera itself is being turned. */
	static double[] frame(double seconds) {
		if (!visible || mc.gui.screen() != null) {
			restX = restY = 0;
			return null;
		}
		double smooth = smooth(), cap = cap(), step = degreesPerCount();
		restX += step(YAW, Mth.wrapDegrees(goalYaw - mc.player.getYRot()), smooth, cap, seconds) / step * (mc.options.invertMouseX().get() ? -1 : 1);
		restY += step(PITCH, goalPitch - mc.player.getXRot(), smooth, cap, seconds) / step * (mc.options.invertMouseY().get() ? -1 : 1);
		double x = Math.rint(restX), y = Math.rint(restY);
		restX -= x;
		restY -= y;
		return new double[] {x, y};
	}

	static double degreesPerCount() {
		double sens = mc.options.sensitivity().get() * 0.6 + 0.2;
		return sens * sens * sens * 8 * 0.15;
	}

	private static float grain(double degrees) {
		double step = degreesPerCount();
		return (float) (Math.rint(degrees / step) * step);
	}

	/** Direction the server has right now, which is what the next click will act along. */
	public static Vec3 sent() {
		return active ? Vec3.directionFromRotation(sentPitch, sentYaw) : mc.player.getLookAngle();
	}

	/** Whether the server's direction is within this many degrees of the point. */
	public static boolean settled(Vec3 point, double degrees) {
		return sent().dot(point.subtract(mc.player.getEyePosition()).normalize()) > Math.cos(Math.toRadians(degrees));
	}

	public static boolean silentNow() {
		return active;
	}

	/** The server's direction between two ticks as {yaw, pitch}, or null while it is simply the camera's. */
	public static float[] shown(float partial) {
		return active ? new float[] {Mth.rotLerp(partial, lastYaw, sentYaw), Mth.lerp(partial, lastPitch, sentPitch)} : null;
	}

	/** What vanilla's crosshair would find along the direction the server has. */
	public static HitResult pick() {
		LocalPlayer self = mc.player;
		if (!active) return self.raycastHitResult(1, self);
		float[] keep = {self.getYRot(), self.getXRot(), self.yRotO, self.xRotO, self.yHeadRot, self.yHeadRotO};
		self.setYRot(sentYaw);
		self.setXRot(sentPitch);
		self.yHeadRot = sentYaw;
		try {
			return self.raycastHitResult(1, self);
		} finally {
			self.setYRot(keep[0]);
			self.setXRot(keep[1]);
			self.yRotO = keep[2];
			self.xRotO = keep[3];
			self.yHeadRot = keep[4];
			self.yHeadRotO = keep[5];
		}
	}

	// ---- MoveFix: override yaw + keys BEFORE aiStep for correct prediction ----

	/** Saved camera state from before the override. */
	private static float preCamYaw, preCamPitch;
	private static boolean preOverridden;

	/**
	 * Called BEFORE super.tick() in LocalPlayer.tick().
	 * Overrides self.yRot and mc.options keys so that aiStep (KeyboardInput.tick(),
	 * moveRelative, jumpFromGround sprint-boost) all use the MoveFix yaw.
	 * This way input.keyPresses is set correctly by KeyboardInput.tick() itself,
	 * and the input packet naturally carries the right keys.
	 */
	public static void preAiStep(LocalPlayer self) {
		moveFixDone = false;
		preOverridden = false;
		if (!active) return;
		boolean w = mc.options.keyUp.isDown(), s = mc.options.keyDown.isDown();
		boolean a = mc.options.keyLeft.isDown(), d = mc.options.keyRight.isDown();
		int forward = (w ? 1 : 0) - (s ? 1 : 0);
		int strafe = (a ? 1 : 0) - (d ? 1 : 0);

		preCamYaw = self.getYRot();
		preCamPitch = self.getXRot();

		if (forward == 0 && strafe == 0) return;

		float actualDir = preCamYaw + (float) Math.toDegrees(Math.atan2(strafe, forward));
		float bestYaw = preCamYaw;
		int bestIdx = 0;
		float bestDelta = Float.MAX_VALUE;
		for (int i = 0; i < 8; i++) {
			float candidate = actualDir - OFFSETS[i];
			float delta = Math.abs(Mth.wrapDegrees(candidate - yaw));
			if (delta < bestDelta) {
				bestDelta = delta;
				bestYaw = candidate;
				bestIdx = i;
			}
		}
		if (self.isSprinting() && INPUTS[bestIdx][0] <= 0) {
			bestYaw = preCamYaw;
			bestIdx = 0;
			bestDelta = Float.MAX_VALUE;
			for (int i = 0; i < 8; i++) {
				if (INPUTS[i][0] <= 0) continue;
				float candidate = actualDir - OFFSETS[i];
				float delta = Math.abs(Mth.wrapDegrees(candidate - yaw));
				if (delta < bestDelta) {
					bestDelta = delta;
					bestYaw = candidate;
					bestIdx = i;
				}
			}
		}
		moveFixYaw = bestYaw;
		moveFixIdx = bestIdx;
		moveFixDone = true;
		int[] keys = INPUTS[bestIdx];

		self.setYRot(moveFixYaw);
		savedForward = w; savedBack = s; savedLeft = a; savedRight = d;
		mc.options.keyUp.setDown(keys[0] > 0);
		mc.options.keyDown.setDown(keys[0] < 0);
		mc.options.keyLeft.setDown(keys[1] > 0);
		mc.options.keyRight.setDown(keys[1] < 0);
		preOverridden = true;
	}

	/**
	 * Called AFTER super.tick() in LocalPlayer.tick().
	 * Restores camera yaw and real mc.options keys.  input.keyPresses already has
	 * the corrected values (set by KeyboardInput.tick() during aiStep).
	 */
	public static void postAiStep(LocalPlayer self) {
		if (!preOverridden) return;
		self.setYRot(preCamYaw);
		self.setXRot(preCamPitch);
		mc.options.keyUp.setDown(savedForward);
		mc.options.keyDown.setDown(savedBack);
		mc.options.keyLeft.setDown(savedLeft);
		mc.options.keyRight.setDown(savedRight);
		preOverridden = false;
	}

	// ---- wrapped around the vanilla methods that tell the server where you look ----

	/** Movement packet: the silent direction moves on by one step. */
	public static void push(LocalPlayer self, boolean movement) {
		if (!active && depth == 0) return;
		if (depth++ > 0) return;
		cameraYaw = self.getYRot();
		cameraPitch = self.getXRot();
		yaw = cameraYaw + Mth.wrapDegrees(yaw - cameraYaw);
		if (movement) {
			lastYaw = sentYaw;
			lastPitch = sentPitch;
		}
		sentPitch = pitch;
		if (movement) {
			moveFix(self);
		} else {
			sentYaw = yaw;
		}
		self.setYRot(sentYaw);
		self.setXRot(sentPitch);
	}

	/**
	 * Pick the sentYaw closest to the aim that, together with transformed input keys, produces
	 * the exact same world-space velocity as cameraYaw + original keys.  Zero simulation error.
	 * Uses the precomputed result from preAiStep() when available; falls back to full computation.
	 */
	private static void moveFix(LocalPlayer self) {
		if (moveFixDone) {
			sentYaw = moveFixYaw;
			return;
		}
		boolean w = mc.options.keyUp.isDown(), s = mc.options.keyDown.isDown();
		boolean a = mc.options.keyLeft.isDown(), d = mc.options.keyRight.isDown();
		int forward = (w ? 1 : 0) - (s ? 1 : 0);
		int strafe = (a ? 1 : 0) - (d ? 1 : 0);
		if (forward == 0 && strafe == 0) {
			sentYaw = yaw;
			return;
		}
		float actualDir = cameraYaw + (float) Math.toDegrees(Math.atan2(strafe, forward));
		float bestYaw = cameraYaw;
		int bestIdx = 0;
		float bestDelta = Float.MAX_VALUE;
		for (int i = 0; i < 8; i++) {
			float candidate = actualDir - OFFSETS[i];
			float delta = Math.abs(Mth.wrapDegrees(candidate - yaw));
			if (delta < bestDelta) {
				bestDelta = delta;
				bestYaw = candidate;
				bestIdx = i;
			}
		}
		if (self.isSprinting() && INPUTS[bestIdx][0] <= 0) {
			bestYaw = cameraYaw;
			bestIdx = 0;
			bestDelta = Float.MAX_VALUE;
			for (int i = 0; i < 8; i++) {
				if (INPUTS[i][0] <= 0) continue;
				float candidate = actualDir - OFFSETS[i];
				float delta = Math.abs(Mth.wrapDegrees(candidate - yaw));
				if (delta < bestDelta) {
					bestDelta = delta;
					bestYaw = candidate;
					bestIdx = i;
				}
			}
		}
		sentYaw = bestYaw;
	}

	public static void pop(LocalPlayer self) {
		if (depth == 0 || --depth > 0) return;
		self.setYRot(cameraYaw);
		self.setXRot(cameraPitch);
	}

	public static void reset() {
		wanted = active = visible = false;
		depth = held = 0;
		moveFixDone = false;
		preOverridden = false;
		YAW.stop();
		PITCH.stop();
	}
}
