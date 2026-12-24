package dev.halcyon.core;

import dev.halcyon.Halcyon;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;

/** The client was called Veyra up to 1.5.9. What it kept under that name comes along; nothing that is there already is touched. */
public final class Moved {
	private Moved() {
	}

	public static void run() {
		run(FabricLoader.getInstance().getConfigDir(), Path.of(System.getProperty("user.home")));
	}

	public static void run(Path config, Path home) {
		for (String s : List.of("profiles", "profiles-legit", "emotes", "person", "cape.png", "relay.txt")) {
			Path from = config.resolve("veyra-" + s), to = config.resolve("glasune-" + s);
			try {
				if (Files.exists(from) && !Files.exists(to)) Files.move(from, to);
			} catch (IOException e) {
				Halcyon.LOG.warn("Could not bring {} along", from, e);
			}
		}
		// Copied, not moved: another instance may still run an older version, and the key in here proves who you are.
		Path from = home.resolve(".veyra"), to = home.resolve(".glasune");
		if (!Files.isDirectory(from) || Files.exists(to)) return;
		Path half = home.resolve(".glasune.tmp");
		try (var files = Files.list(from)) {
			Files.createDirectories(half);
			for (Path f : files.filter(Files::isRegularFile).toList()) Files.copy(f, half.resolve(f.getFileName()), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
			Files.move(half, to);
		} catch (IOException e) {
			Halcyon.LOG.warn("Could not bring {} along", from, e);
		}
	}
}
