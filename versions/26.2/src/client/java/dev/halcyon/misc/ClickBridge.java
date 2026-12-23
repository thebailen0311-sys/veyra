package dev.halcyon.misc;

/** Access to vanilla's own left and right click routines. */
public interface ClickBridge {
	boolean halcyon$attack();

	void halcyon$use();

	/** Keeps a held right button from clicking by itself for this many ticks. */
	void halcyon$rest(int ticks);
}
