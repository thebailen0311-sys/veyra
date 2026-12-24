package dev.halcyon.core;

import java.nio.charset.StandardCharsets;
import java.util.Set;

/**
 * One jar, two editions. {@code -Dglasune.edition=legit}, or a file named glasune-edition.txt inside the jar that says
 * "legit", leaves out everything that acts for you or shows what the game would not.
 */
public final class Edition {
	private static final Set<String> OUT = Set.of("2D ESP", "3D ESP", "Tracers", "Block ESP", "Pearl Preview", "Spar Score");
	public static final boolean LEGIT = legit();

	private Edition() {
	}

	private static boolean legit() {
		String asked = System.getProperty("glasune.edition", System.getenv("GLASUNE_EDITION"));
		if (asked == null) {
			try (var in = Edition.class.getResourceAsStream("/glasune-edition.txt")) {
				asked = in == null ? "" : new String(in.readAllBytes(), StandardCharsets.UTF_8);
			} catch (java.io.IOException e) {
				asked = "";
			}
		}
		return asked.trim().equalsIgnoreCase("legit");
	}

	static boolean leavesOut(Module m) {
		return LEGIT && (m.category == Category.COMBAT || m.category == Category.SPAR || OUT.contains(m.name));
	}
}
