package dev.engine_room.flywheel.protectedprobe;

import java.util.UUID;

import dev.engine_room.flywheel.api.skin.SkinRemoteAvatarUpdate;
import net.minecraft.resources.Identifier;

/** Both observers track the same player. Only A may see X and only B may see Y. */
final class SplitViews {
	static final UUID C_ID = SharedAvatars.C_ID;
	static final Identifier TARGET = SkinRemoteAvatarUpdate.target(C_ID);
	static final int OFFLINE = 6, RECONNECT = 7, END = 9;

	static String digest(String role) {
		if (Probe.A.equals(role)) return Probe.HASH_X;
		if (Probe.B.equals(role)) return Probe.HASH_Y;
		return "none";
	}

	static boolean active(String role, int phase) {
		return switch (phase) {
		case 1, 3, 5, RECONNECT, END -> Probe.A.equals(role) || Probe.B.equals(role);
		case 2 -> Probe.B.equals(role);
		case 4, OFFLINE -> Probe.A.equals(role);
		default -> false;
		};
	}

	record Traffic(int models, int clears) {}

	// The server counts both connections. The new B starts with no residency and no previous receipts.
	static Traffic traffic(String role, int phase, boolean server) {
		boolean b = Probe.B.equals(role);
		int start = b && phase >= RECONNECT && !server ? RECONNECT : 1;
		int models = 0, clears = 0;
		for (int i = start; i <= phase; i++) {
			if (b && i == OFFLINE) continue;
			if (active(role, i) && !active(role, i - 1)) models++;
			if (!active(role, i) && active(role, i - 1)) clears++;
		}
		return new Traffic(models, clears);
	}
}
