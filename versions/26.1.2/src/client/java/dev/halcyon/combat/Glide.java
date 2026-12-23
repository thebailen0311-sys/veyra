package dev.halcyon.combat;

/**
 * Critically damped easing. It carries its own speed from step to step, so motion starts from rest,
 * never jumps when the goal changes, and slows into the goal without swinging past it.
 */
final class Glide {
	private double velocity;

	void stop() {
		velocity = 0;
	}

	/**
	 * @param error   what is left to cover, in degrees
	 * @param smooth  roughly the seconds it takes to get there
	 * @param limit   top speed in degrees per second
	 * @return how far to move this step
	 */
	double step(double error, double smooth, double limit, double seconds) {
		if (seconds <= 0) return 0;
		double reach = limit * smooth, goal = Math.max(-reach, Math.min(reach, error));
		double omega = 2 / smooth, x = omega * seconds;
		double decay = 1 / (1 + x + 0.48 * x * x + 0.235 * x * x * x);
		double change = -goal;
		double temp = (velocity + omega * change) * seconds;
		velocity = (velocity - omega * temp) * decay;
		double moved = goal + (change + temp) * decay;
		if (error * moved > 0 && Math.abs(moved) > Math.abs(error)) {
			moved = error;
			velocity = 0;
		}
		return moved;
	}
}
