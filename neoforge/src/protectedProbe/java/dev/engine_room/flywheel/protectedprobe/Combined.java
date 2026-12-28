package dev.engine_room.flywheel.protectedprobe;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import dev.engine_room.flywheel.api.skin.SkinRemoteAvatarUpdate;
import net.minecraft.resources.Identifier;

/** The same observer, holder and marked gun throughout. Tracking loss clears both without changing either grant. */
final class Combined {
	static final int AWAY = 6, RETURN = 7;
	static final UUID VIEWER = id(Probe.A), HOLDER = id(Probe.B);
	static final Channel GUN = new Channel(Probe.TARGET, new int[]{0,1,1,2,2,2,2,3}, new int[]{0,0,1,1,1,1,2,2});
	static final Channel BODY = new Channel(SkinRemoteAvatarUpdate.target(HOLDER),
			new int[]{0,1,1,1,1,2,2,3}, new int[]{0,0,0,0,1,1,2,2});

	private static UUID id(String name) {
		return UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8));
	}

	record Channel(Identifier key, int[] models, int[] clears) {
		boolean active(int phase) {
			return models[phase] > clears[phase];
		}

		void received(int phase) {
			if (Receipt.models(key) != models[phase] || Receipt.clears(key) != clears[phase])
				throw new AssertionError("Unexpected deliveries for " + key + " in phase " + phase);
		}

		String receipt() {
			return Receipt.bytes(key) + " " + Receipt.digest(key);
		}

		void sent(int phase, int size) {
			if (Receipt.sentModels(Probe.A, key) != models[phase] || Receipt.sentClears(Probe.A, key) != clears[phase]
					|| Receipt.sentBytes(Probe.A, key) != (long) size * models[phase]
					|| !Receipt.sentDigest(Probe.A, key).equals(phase == 0 ? "none" : Probe.hash(key)))
				throw new AssertionError("Unexpected sends for " + key + " in phase " + phase
						+ " models=" + Receipt.sentModels(Probe.A, key) + " clears=" + Receipt.sentClears(Probe.A, key)
						+ " bytes=" + Receipt.sentBytes(Probe.A, key));
		}
	}
}
