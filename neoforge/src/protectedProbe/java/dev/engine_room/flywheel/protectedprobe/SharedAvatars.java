package dev.engine_room.flywheel.protectedprobe;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import dev.engine_room.flywheel.api.skin.SkinRemoteAvatarUpdate;
import net.minecraft.resources.Identifier;

/** A single observer and two players. The first full delivery can go to either player in a joint grant. */
final class SharedAvatars {
	static final int NETHER = 8, OFFLINE = 10, RECONNECT = 11, END = 13;
	static final UUID A_ID = id(Probe.A), B_ID = id(Probe.B), C_ID = id(Probe.C);
	static final List<Identifier> KEYS = List.of(SkinRemoteAvatarUpdate.target(B_ID), SkinRemoteAvatarUpdate.target(C_ID));
	// Bit 0 is B, bit 1 is C. The bindings stay intact during the dimension change and reconnect.
	private static final int[] MASK = {0, 1, 3, 2, 3, 1, 0, 3, 2, 3, 2, 3, 0, 3};

	private static UUID id(String name) {
		return UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8));
	}

	static int mask(int phase) {
		return MASK[phase];
	}

	record Traffic(int full, int refs, int clears) {}

	static Traffic traffic(int phase) {
		int models = 0, installs = 0, clears = 0;
		for (int i = 1; i <= phase; i++) {
			if (mask(i - 1) == 0 && mask(i) != 0) models++;
			installs += Integer.bitCount(mask(i) & ~mask(i - 1));
			clears += Integer.bitCount(mask(i - 1) & ~mask(i));
		}
		return new Traffic(models, installs - models, clears);
	}

	static void checkTargets(int phase, boolean server) {
		for (int i = 0; i < KEYS.size(); i++) {
			var key = KEYS.get(i);
			int bit = 1 << i;
			int installs = 0, clears = 0;
			for (int j = 1; j <= phase; j++) {
				if ((mask(j) & ~mask(j-1) & bit) != 0) installs++;
				if ((mask(j-1) & ~mask(j) & bit) != 0) clears++;
			}
			int received = server ? Receipt.sentModels(Probe.A, key) + Receipt.sentReferences(Probe.A, key)
					: Receipt.models(key) + Receipt.references(key);
			if (installs != received || clears != (server ? Receipt.sentClears(Probe.A, key) : Receipt.clears(key)))
				throw new AssertionError("Unexpected target traffic " + key + " at " + phase);
		}
	}
}
