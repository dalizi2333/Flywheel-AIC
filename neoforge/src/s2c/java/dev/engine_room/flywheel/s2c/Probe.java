package dev.engine_room.flywheel.s2c;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import com.mojang.logging.LogUtils;
import net.minecraft.resources.Identifier;

/** Shared files synchronize assertions only. Skin choices travel over the ordinary play channel. */
final class Probe {
	static final Identifier ADAPTER = Identifier.parse("fwprobe:mob");
	static final Identifier GOLD = Identifier.parse("fwprobe:golden_fleece");
	static final Identifier PINK = Identifier.parse("fwprobe:magenta_fleece");
	static final String A = "ViewerA", B = "ViewerB";
	static final int AWAY = 3, BACK = 4, RESTART = 5, REJOINED = 6, CLEAR = 7;
	static final Path DIR = Path.of(System.getProperty("flywheel.s2c.dir")).toAbsolutePath();
	static final long DEADLINE = System.nanoTime() + TimeUnit.MINUTES.toNanos(5);

	static boolean has(String name) {
		return Files.isRegularFile(DIR.resolve(name));
	}

	static boolean both(String suffix) {
		return has(A + suffix) && has(B + suffix);
	}

	static void mark(String name) {
		try {
			Files.createFile(DIR.resolve(name));
		} catch (IOException error) {
			throw new UncheckedIOException(error);
		}
	}

	static void check(String where) {
		if (System.nanoTime() > DEADLINE || has("FAIL-server") || has("FAIL-" + A) || has("FAIL-" + B))
			throw new IllegalStateException("Timeout or peer failure at " + where);
	}

	static void fail(String role, Throwable error) {
		LogUtils.getLogger().error("S2C_FAIL " + role, error);
		if (!has("FAIL-" + role)) mark("FAIL-" + role);
	}
}
