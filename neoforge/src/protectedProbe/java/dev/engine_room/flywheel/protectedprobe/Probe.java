package dev.engine_room.flywheel.protectedprobe;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import dev.engine_room.flywheel.api.skin.ItemSkinInstance;
import net.minecraft.resources.Identifier;

import com.mojang.logging.LogUtils;

/** Only test settings, barriers and measurements cross this directory. The game transports the asset. */
final class Probe {
	static final String A = "ViewerA", B = "ViewerB";
	static final Path DIR = Path.of(System.getProperty("flywheel.s2c.dir"));
	static final boolean TRANSFER = has("instance");
	static final boolean OBSERVERS = TRANSFER && has("observers");
	static final boolean TRACKING = OBSERVERS && has("tracking");
	static final UUID ITEM = TRANSFER ? instance() : null;
	static final Identifier TARGET = TRANSFER ? ItemSkinInstance.key(ITEM) : Identifier.parse("fwprobe:gear");
	static final int REVOKED_LOGIN = 3, GRANTED_LOGIN = 5;
	static final int AWAY = 10, RETURN = 11, REJOIN = 12;
	static final int LAST = TRACKING ? REJOIN : OBSERVERS ? 9 : TRANSFER ? 5 : 6;
	// Cumulative server traffic to A. Stow, revoke and untrack clear the session.
	// Disconnect releases locally. A fresh grant, tracking start or login installs once.
	static final int[] MODELS = OBSERVERS ? new int[]{0, 1, 1, 1, 1, 1, 1, 2, 2, 3, 3, 4, 5}
			: TRANSFER ? new int[]{0, 1, 1, 1, 1, 1} : new int[]{0, 1, 1, 1, 2, 3, 3};
	static final int[] CLEARS = OBSERVERS ? new int[]{0, 0, 0, 0, 0, 0, 1, 1, 2, 2, 3, 3, 3}
			: TRANSFER ? new int[]{0, 0, 0, 0, 1, 1} : new int[]{0, 0, 1, 1, 1, 1, 2};

	static boolean restartAt(int next) {
		return TRACKING && next == REJOIN || !TRANSFER && (next == REVOKED_LOGIN || next == GRANTED_LOGIN);
	}

	static boolean active(int phase) {
		return TRANSFER ? MODELS[phase] > CLEARS[phase] : phase == 1 || phase == 4 || phase == GRANTED_LOGIN;
	}

	private static UUID instance() {
		try {
			return UUID.fromString(Files.readString(DIR.resolve("instance")).trim());
		} catch (IOException error) {
			throw new UncheckedIOException(error);
		}
	}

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
