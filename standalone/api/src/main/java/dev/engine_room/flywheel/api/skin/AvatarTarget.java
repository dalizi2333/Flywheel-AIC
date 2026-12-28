package dev.engine_room.flywheel.api.skin;

import java.util.Objects;
import java.util.UUID;

/** Canonical database targets shared by the server, the client adapter and the offline operator tool. */
public final class AvatarTarget {
	public static final String ADAPTER = "ysm:avatar";
	public static final String ACTIVE = "ysm:active";
	private static final String PREFIX = "ysm:player/";

	private AvatarTarget() {}

	public static String remote(UUID player) {
		return PREFIX + Objects.requireNonNull(player);
	}

	/** Returns null for the local avatar, a non-player target, or any non-canonical spelling. */
	public static UUID player(String target) {
		if (target == null || !target.startsWith(PREFIX) || target.length() != PREFIX.length() + 36) return null;
		try {
			var id = UUID.fromString(target.substring(PREFIX.length()));
			return remote(id).equals(target) ? id : null;
		} catch (IllegalArgumentException invalid) {
			return null;
		}
	}

	/** A remote binding is always relative to the viewer. A viewer's own model uses ACTIVE. */
	public static boolean validFor(UUID viewer, String target) {
		if (ACTIVE.equals(target)) return true;
		var subject = player(target);
		return subject != null && !subject.equals(viewer);
	}
}
