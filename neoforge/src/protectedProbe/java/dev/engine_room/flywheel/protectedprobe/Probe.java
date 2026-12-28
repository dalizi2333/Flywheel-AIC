package dev.engine_room.flywheel.protectedprobe;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

import com.mojang.logging.LogUtils;

/** Only barriers and measurements cross this directory. The game transports the asset. */
final class Probe {
	static final String A = "ViewerA", B = "ViewerB";
	static final Path DIR = Path.of(System.getProperty("flywheel.s2c.dir"));
	static final int REVOKED_LOGIN = 3, GRANTED_LOGIN = 5, LAST = 6;

	static boolean has(String name) {
		return Files.isRegularFile(DIR.resolve(name));
	}

	static void mark(String name) {
		try {
			Files.createFile(DIR.resolve(name));
		} catch (IOException error) {
			throw new UncheckedIOException(error);
		}
	}

	static void fail(String role, Throwable error) {
		LogUtils.getLogger().error("PROTECTED_FAIL " + role, error);
		mark("FAIL-" + role);
	}
}
