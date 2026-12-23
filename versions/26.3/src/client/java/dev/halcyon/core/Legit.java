package dev.halcyon.core;

import java.util.ArrayList;
import java.util.List;

/**
 * A calmer way to play: gentle help for your own aim and timing, no silent aim, no macros, plain visuals.
 * What it switches off comes back when you leave it.
 */
public final class Legit {
	private static boolean on;
	private static final List<Module> paused = new ArrayList<>();

	private Legit() {
	}

	public static boolean on() {
		return on;
	}

	public static void set(boolean value) {
		if (on == value) return;
		if (value) {
			paused.clear();
			for (Module m : Modules.all()) {
				if (m.calm() || !m.enabled()) continue;
				paused.add(m);
				m.setEnabled(false);
			}
			on = true;
		} else {
			on = false;
			paused.forEach(m -> m.setEnabled(true));
			paused.clear();
		}
	}

	/** While loading: modules are already in the state they were saved in. */
	static void restore(boolean value, List<String> names) {
		on = value;
		for (Module m : Modules.all()) if (names.contains(m.name)) paused.add(m);
	}

	static List<String> paused() {
		return paused.stream().map(m -> m.name).toList();
	}

	public static double atMost(double value, double calm) {
		return on ? Math.min(value, calm) : value;
	}

	public static double atLeast(double value, double calm) {
		return on ? Math.max(value, calm) : value;
	}
}
