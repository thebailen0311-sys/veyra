package dev.halcyon.bot;

import net.minecraft.world.phys.Vec3;

/** Flight maths for pearls and wind charges, stepping exactly like the vanilla entities do. */
final class Ballistics {
	static final double THROW = 1.5;
	private static final double GRAVITY = 0.03, DRAG = 0.99;

	private Ballistics() {
	}

	static final class Pearl {
		Vec3 pos, vel;

		Pearl(Vec3 pos, Vec3 vel) {
			this.pos = pos;
			this.vel = vel;
		}

		Vec3 step() {
			vel = vel.add(0, -GRAVITY, 0).scale(DRAG);
			pos = pos.add(vel);
			return pos;
		}
	}

	static Vec3 direction(double yaw, double pitch) {
		return Vec3.directionFromRotation((float) pitch, (float) yaw);
	}

	/** Pitch that drops a pearl on the target, or NaN when it cannot get there. */
	static double pitchTo(Vec3 from, Vec3 carried, Vec3 target, double yaw, int[] flight) {
		double want = target.subtract(from).horizontalDistance(), best = Double.NaN, bestScore = 1.6;
		for (double pitch = -62; pitch <= 60; pitch += 1) {
			Pearl p = new Pearl(from, direction(yaw, pitch).scale(THROW).add(carried));
			for (int t = 1; t <= 70; t++) {
				Vec3 before = p.pos;
				p.step();
				double far = p.pos.subtract(from).horizontalDistance();
				if (far >= want) {
					double near = before.subtract(from).horizontalDistance();
					double k = far - near < 1.0E-6 ? 0 : (want - near) / (far - near);
					double miss = Math.abs(before.y + (p.pos.y - before.y) * k - target.y);
					// A flat fast throw beats a slow lob of the same accuracy.
					double score = miss + t * 0.012;
					if (score < bestScore) {
						bestScore = score;
						best = pitch;
						flight[0] = t;
					}
					break;
				}
			}
		}
		return best;
	}

	/** A pearl thrown at this pitch, a wind charge sent after it {@code wait} ticks later, and where they touch. */
	record Catch(double pitch, int delay, double height, double away, int ticks) {
	}

	/** Which way to throw a charge right now so that it meets a pearl in flight, and where. */
	record Meeting(Vec3 aim, Vec3 at, int ticks) {
	}

	/**
	 * The pearl does the hitting: it moves first each tick and sweeps up whatever sits on its path, so the
	 * charge is one move behind. The charge keeps its speed while the pearl slows down, which is why it
	 * always catches up; the longer it waits, the higher they meet.
	 */
	static Meeting meet(Pearl pearl, Vec3 eye, Vec3 carried) {
		Pearl p = new Pearl(pearl.pos, pearl.vel);
		for (int i = 1; i <= 34; i++) {
			Vec3 before = p.pos, now = p.step();
			if (i < 3) continue;
			double a = excess(before, eye, carried, i - 1), b = excess(now, eye, carried, i - 1);
			if (a * b > 0) continue;
			Vec3 at = before.lerp(now, Math.abs(a - b) < 1.0E-9 ? 0 : a / (a - b));
			return new Meeting(at.subtract(eye).scale(1.0 / (i - 1)).subtract(carried).normalize(), before, i);
		}
		return null;
	}

	private static double excess(Vec3 at, Vec3 eye, Vec3 carried, int moves) {
		return at.subtract(eye).scale(1.0 / moves).subtract(carried).length() - THROW;
	}

	/** The highest catch between floor and ceiling that still comes down near someone this far away. */
	static Catch catchToward(Vec3 eye, Vec3 carried, double yaw, double distance, double floor, double ceiling) {
		Catch best = null;
		double bestScore = -Double.MAX_VALUE;
		for (double pitch = -90; pitch <= -62; pitch += 1) {
			Pearl p = new Pearl(eye.add(0, -0.1, 0), direction(yaw, pitch).scale(THROW).add(carried));
			for (int wait = 0; wait <= 4; wait++) {
				if (wait > 0) p.step();
				if (wait > 0 && pitch < -86.5) continue;
				Meeting m = meet(p, eye, carried);
				if (m == null) continue;
				// Without a pause both leave along the same line; there is no time to turn in between.
				if (wait == 0 && m.aim.dot(direction(yaw, pitch)) < 0.99985) continue;
				double height = m.at.y - eye.y, away = m.at.subtract(eye).horizontalDistance();
				if (height < floor || height > ceiling) continue;
				// A few blocks can be steered on the way down, more the longer the fall.
				double off = Math.max(0, Math.abs(away - distance) - height * 0.15);
				double score = Math.min(height, 21) * 0.6 - off * 1.5;
				if (score > bestScore) {
					bestScore = score;
					best = new Catch(pitch, wait, height, away, wait + m.ticks);
				}
			}
		}
		return best;
	}

	/** Ticks a player needs to fall by {@code drop} blocks from vertical speed {@code vy}. */
	static int fallTicks(double vy, double drop) {
		double y = 0;
		for (int t = 1; t <= 80; t++) {
			y += vy;
			vy = (vy - 0.08) * 0.98;
			if (y <= -drop) return t;
		}
		return 80;
	}
}
