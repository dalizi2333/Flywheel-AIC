package dev.engine_room.flywheel.actorcheck;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

/** Test-only rendezvous. Each run has a fresh loopback world and isolated game processes. */
public final class Control {
	static final Logger LOG = LogUtils.getLogger();
	static final String ROLE = System.getProperty("actor.role");
	static final boolean PAIRED = Boolean.getBoolean("actor.paired");
	static final String MODE = System.getProperty("actor.mode", "baseline");
	private static final Path RUN = Path.of("..").toAbsolutePath().normalize();
	private Control() {}

	static void signal(String name) {
		try {
			Files.createFile(RUN.resolve(name));
		} catch (IOException error) {
			throw new UncheckedIOException(error);
		}
	}

	static boolean has(String name) {
		return Files.exists(RUN.resolve(name));
	}

	static void check(boolean expected, String message) {
		if (!expected) throw new AssertionError(message);
	}
}
