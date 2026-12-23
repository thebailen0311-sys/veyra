package dev.halcyon.test;

import java.util.function.LongSupplier;
import net.minecraft.util.Util;

/** The time everything in the test game goes by. While filming it moves one sixtieth of a second a frame, however long that frame took. */
public final class Clock {
	private static volatile long offset, held;
	private static volatile boolean filming;

	private Clock() {
	}

	public static long nanos() {
		return filming ? held : System.nanoTime() + offset;
	}

	public static long millis() {
		return nanos() / 1_000_000;
	}

	static void install() {
		LongSupplier now = Clock::nanos;
		Util.timeSource = now::getAsLong;
	}

	static void hold() {
		held = nanos();
		filming = true;
	}

	static void step(int fps) {
		held += 1_000_000_000L / fps;
	}

	static void release() {
		offset = held - System.nanoTime();
		filming = false;
	}
}
