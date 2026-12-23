package dev.halcyon.bot;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import dev.halcyon.Halcyon;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;

/**
 * What the bot has found out by playing. After every decision it notes how the exchange went, in health
 * dealt minus health taken, once for everybody and once for this opponent. Moves that pay off are chosen
 * more often, moves that keep failing less, and anything barely tried stays interesting. Old results fade,
 * so it follows an opponent who changes their style.
 */
public final class Learned {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private final Path file;
	private static final String EVERYONE = "everyone";
	private static final int MAX_OPPONENTS = 200;
	/** Weight an old result keeps each time a new one comes in. */
	private static final double FADE = 0.93;

	static final class Result {
		double weight, total;
	}

	private final Map<String, Map<String, Result>> results = new HashMap<>();
	private boolean dirty;

	Learned(String name) {
		file = FabricLoader.getInstance().getConfigDir().resolve(name);
		try {
			String text;
			if (Files.exists(file)) text = Files.readString(file);
			else try (var in = Learned.class.getResourceAsStream("/assets/halcyon/trained.json")) {
				// Nothing learned here yet: start from what it picked up in training.
				if (in == null) return;
				text = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
			}
			Map<String, Map<String, Result>> read = GSON.fromJson(text, new TypeToken<Map<String, Map<String, Result>>>() { }.getType());
			if (read != null) results.putAll(read);
		} catch (IOException | RuntimeException e) {
			Halcyon.LOG.warn("Could not read {}; the bot starts fresh", file, e);
		}
	}

	/** Noted twice: for the move itself, and for the move in this kind of situation. */
	void note(String opponent, String move, String when, double swing) {
		note(opponent, move, swing);
		note(opponent, move + "@" + when, swing);
	}

	private void note(String opponent, String move, double swing) {
		double value = Math.max(-20, Math.min(20, swing));
		add(EVERYONE, move, value);
		if (results.containsKey(opponent) || results.size() < MAX_OPPONENTS) add(opponent, move, value);
		dirty = true;
	}

	private void add(String who, String move, double value) {
		Result r = results.computeIfAbsent(who, w -> new HashMap<>()).computeIfAbsent(move, m -> new Result());
		r.weight = r.weight * FADE + 1;
		r.total = r.total * FADE + value;
	}

	double favour(String opponent, String move, String when) {
		return Math.max(0.25, Math.min(4, favour(opponent, move) * Math.sqrt(favour(opponent, move + "@" + when))));
	}

	/** How much to favour a move against this opponent: 1 is neutral, 0.3 to 3 at the extremes. */
	double favour(String opponent, String move) {
		Result all = get(EVERYONE, move), own = get(opponent, move);
		// Three imaginary neutral tries keep one lucky hit from deciding anything.
		double general = all == null ? 0 : all.total / (all.weight + 3);
		double specific = own == null ? general : (own.total + general * 3) / (own.weight + 3);
		double curious = own == null ? 1.25 : 1 + 0.25 / (1 + own.weight);
		return Math.max(0.3, Math.min(3, Math.exp(specific * 0.16) * curious));
	}

	private Result get(String who, String move) {
		Map<String, Result> moves = results.get(who);
		return moves == null ? null : moves.get(move);
	}

	/** Short description for the tests and the log. */
	String summary() {
		StringBuilder out = new StringBuilder();
		results.getOrDefault(EVERYONE, Map.of()).forEach((move, r) -> {
			if (!move.contains("@")) out.append(String.format(java.util.Locale.ROOT, "%s %+.1f (x%.2f)  ", move, r.total / r.weight, favour(EVERYONE, move)));
		});
		return out.toString();
	}

	void forget() {
		results.clear();
		dirty = true;
		save();
	}

	void save() {
		if (!dirty) return;
		dirty = false;
		try {
			Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
			Files.createDirectories(file.getParent());
			Files.writeString(tmp, GSON.toJson(results));
			Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			Halcyon.LOG.warn("Could not save {}", file, e);
		}
	}
}
