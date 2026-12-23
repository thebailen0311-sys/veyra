package dev.halcyon.hud;

import net.minecraft.client.Minecraft;

/** The server's speed, worked out from how fast its clock moves against ours. */
public final class Tps {
	private static final long[] TIMES = new long[16];
	private static final long[] CLOCK = new long[16];
	private static int count;

	private Tps() {
	}

	/** The server has just sent its time. */
	public static void heard(long gameTime) {
		int last = Math.floorMod(count - 1, TIMES.length);
		if (count > 0 && gameTime <= CLOCK[last]) count = 0;
		TIMES[count % TIMES.length] = System.nanoTime();
		CLOCK[count++ % TIMES.length] = gameTime;
	}

	static String text() {
		int n = Math.min(count, TIMES.length);
		if (n < 3) return Minecraft.getInstance().isLocalServer() ? "20.0 tps" : "- tps";
		int first = Math.floorMod(count - n, TIMES.length), last = Math.floorMod(count - 1, TIMES.length);
		double seconds = (TIMES[last] - TIMES[first]) / 1.0E9;
		return String.format(java.util.Locale.ROOT, "%.1f tps", Math.min(20, (CLOCK[last] - CLOCK[first]) / Math.max(0.01, seconds)));
	}
}
