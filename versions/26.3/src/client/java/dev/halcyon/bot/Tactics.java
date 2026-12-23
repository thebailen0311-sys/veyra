package dev.halcyon.bot;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import dev.halcyon.Halcyon;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;

/**
 * The numbers behind every choice the bot makes. They were not picked by hand: {@link Trainer} lets thousands
 * of duels between two bots decide which ones win, once per kit.
 */
final class Tactics {
	enum Knob {
		CATCH(10, 0, 20), LAUNCH(8, 0, 20), LANCE(3, 0, 12), LUNGE(3, 0, 12), GRAPPLE(7, 0, 15), DUEL(0.7, 0.05, 8),
		/** Ticks between two decisions, and how much that varies. */
		THINK(3, 1, 10), SPREAD(5, 1, 14),
		/** How likely the same move comes twice in a row. */
		REPEAT(0.4, 0.05, 1.2),
		HEAL(9, 4, 16), HIGH(0.8, 0, 1),
		/** How long a falling swing is held for more damage. */
		HOLD(0.5, 0, 1.6),
		GUARD(0.6, 0, 1), DODGE(9, 3, 14), COUNTER(0.3, 0, 1),
		GAP(2.6, 1.4, 3.3), JUMP(7, 5, 11), STRAFE(8, 3, 26), PUNISH(16, 4, 34), CRIT(6, 0, 9), ROOM(4.5, 2.5, 10),
		/** Share of ground hits that sprint and knock back instead of waiting for a crit. */
		KNOCK(0.3, 0, 1), NEAR(7.5, 3.5, 13),
		/** Rocket mace: how likely it is chosen, blocks above them before it turns down, when a rocket pushes the dive, ticks before contact the chestplate goes back on. */
		ROCKET(16, 0, 30), HEIGHT(14, 6, 30), PUSH(10, 2, 26), ARMOUR(4, 2, 7);

		final double start, min, max;

		Knob(double start, double min, double max) {
			this.start = start;
			this.min = min;
			this.max = max;
		}
	}

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final String[] FILES = {"spear", "mace", "rocket"};
	private static final Tactics[] LOADED = new Tactics[3];
	final double[] value = new double[Knob.values().length];

	Tactics() {
		for (Knob k : Knob.values()) value[k.ordinal()] = k.start;
	}

	double get(Knob k) {
		return value[k.ordinal()];
	}

	int ticks(Knob k) {
		return (int) Math.round(get(k));
	}

	/** Trained for this kit, or the starting values when there is nothing trained. */
	static synchronized Tactics of(int kit) {
		return LOADED[kit] == null ? LOADED[kit] = load("tactics-" + FILES[kit] + ".json") : LOADED[kit];
	}

	private static Tactics load(String name) {
		Tactics t = new Tactics();
		try (var in = Tactics.class.getResourceAsStream("/assets/halcyon/" + name)) {
			if (in == null) return t;
			JsonObject o = GSON.fromJson(new String(in.readAllBytes(), StandardCharsets.UTF_8), JsonObject.class);
			for (Knob k : Knob.values()) if (o.has(k.name())) t.value[k.ordinal()] = Math.max(k.min, Math.min(k.max, o.get(k.name()).getAsDouble()));
		} catch (IOException | RuntimeException e) {
			Halcyon.LOG.warn("Could not read {}", name, e);
		}
		return t;
	}

	void save(Path file) throws IOException {
		JsonObject o = new JsonObject();
		for (Knob k : Knob.values()) o.addProperty(k.name(), Math.round(get(k) * 1000) / 1000.0);
		Files.createDirectories(file.getParent());
		Files.writeString(file, GSON.toJson(o));
	}

	Tactics copy() {
		Tactics t = new Tactics();
		System.arraycopy(value, 0, t.value, 0, value.length);
		return t;
	}

	/** This one moved along a direction given in shares of each knob's range. */
	Tactics moved(double[] by, double scale) {
		Tactics t = copy();
		for (Knob k : Knob.values()) {
			int i = k.ordinal();
			t.value[i] = Math.max(k.min, Math.min(k.max, t.value[i] + by[i] * scale * (k.max - k.min)));
		}
		return t;
	}

	static double[] noise(Random random) {
		double[] n = new double[Knob.values().length];
		for (int i = 0; i < n.length; i++) n[i] = random.nextGaussian();
		return n;
	}
}
