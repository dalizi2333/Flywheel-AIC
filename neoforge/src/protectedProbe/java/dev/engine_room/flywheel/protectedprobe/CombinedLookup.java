package dev.engine_room.flywheel.protectedprobe;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

import com.mojang.logging.LogUtils;

import dev.engine_room.flywheel.api.skin.SkinAvatarUpdate;
import dev.engine_room.flywheel.api.skin.SkinRegistry.Resolved;
import dev.engine_room.flywheel.api.skin.SkinRegistry.Target;
import dev.engine_room.flywheel.api.skin.SkinRemoteAvatarUpdate;

/** Item and avatar pages complete independently. Keep the latest result per subject and target in each phase. */
final class CombinedLookup {
	private static final Target A_GUN = new Target(Combined.VIEWER, Probe.TARGET.toString());
	private static final Target B_GUN = new Target(Combined.HOLDER, Probe.TARGET.toString());
	private static final Target A_SELF = new Target(Combined.VIEWER, SkinAvatarUpdate.TARGET.toString());
	private static final Target B_SELF = new Target(Combined.HOLDER, SkinAvatarUpdate.TARGET.toString());
	private static final Target A_VIEW = new Target(Combined.VIEWER, Combined.BODY.key().toString());
	private static final Target B_VIEW = new Target(Combined.HOLDER, SkinRemoteAvatarUpdate.target(Combined.VIEWER).toString());
	private static final Map<Target, Resolved> latest = new HashMap<>();
	private static boolean invalid;

	static synchronized void reset() {
		latest.clear();
	}

	static synchronized void resolved(Map<Target, Resolved> rows) {
		rows.forEach((key, row) -> {
			boolean local = key.equals(A_SELF) || key.equals(B_SELF);
			boolean denied = key.equals(B_GUN) || key.equals(B_VIEW);
			invalid |= !key.subject().equals(row.subject()) || row.revision() != (local ? 0 : 1)
					|| !(local || denied || key.equals(A_GUN) || key.equals(A_VIEW))
					|| (local || denied) && (row.digest() != null || row.asset() != null);
			latest.put(key, row);
		});
	}

	static void verify(int phase) {
		verify(phase, Combined.GUN.active(phase), Combined.BODY.active(phase), phase == Combined.AWAY);
	}

	static synchronized void verify(int phase, boolean gun, boolean avatar, boolean away) {
		if (invalid || !latest.containsKey(A_SELF) || !latest.containsKey(B_SELF) || !latest.containsKey(B_GUN))
			throw new AssertionError("Invalid combined lookup or missing local / holder checks at " + phase);
		if (!away) {
			if (!latest.containsKey(B_VIEW)) throw new AssertionError("Missing denied view of A at " + phase);
			check(A_VIEW, Combined.BODY, avatar, phase);
			check(A_GUN, Combined.GUN, gun, phase);
		}
		LogUtils.getLogger().info("COMBINED_LOOKUP phase={} gun={} avatar={} deniedHolder=true", phase,
				gun, avatar);
	}

	private static void check(Target key, Combined.Channel channel, boolean allowed, int phase) {
		var row = latest.get(key);
		if (row == null || !Objects.equals(row.digest(), allowed ? Probe.hash(channel.key()) : null)
				|| !allowed && row.asset() != null)
			throw new AssertionError("Unexpected result for " + key + " at " + phase);
	}
}
