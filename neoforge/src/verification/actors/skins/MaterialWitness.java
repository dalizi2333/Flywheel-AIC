package dev.engine_room.flywheel.actorcheck;

import java.util.HashSet;
import java.util.Set;

import com.mojang.blaze3d.textures.GpuTexture;

import static dev.engine_room.flywheel.actorcheck.Control.LOG;
import static dev.engine_room.flywheel.actorcheck.Control.check;

/** Render-thread handoff only. Never retain a payload or record a frame to disk. */
public final class MaterialWitness {
	private static final boolean ENABLED = Boolean.getBoolean("actor.sessionPbr");
	public static final Set<GpuTexture> borrowed = new HashSet<>();
	public static boolean requested;
	public static String result;
	public static Throwable error;
	private static int last = -1;

	static boolean ready(int stage) {
		if (!ENABLED || (stage != 1 && stage != 7 && stage != 8 && stage != 10 && stage != 11 && stage != 13)) return true;
		if (stage != last) {
			last = stage;
			requested = true;
			result = null;
		}
		if (error != null) throw new AssertionError("Session G-buffer readback failed", error);
		if (requested) return false;
		if (result != null) {
			LOG.info("ACTOR_MAPS_PASS stage={} {}", stage, result);
			result = null;
		}
		return true;
	}

	static void released() {
		if (!ENABLED || borrowed.isEmpty()) return;
		check(borrowed.stream().allMatch(GpuTexture::isClosed), "Live session maps after all targets were removed");
		LOG.info("ACTOR_MAPS_RELEASE after={} maps={}", last, borrowed.size());
		borrowed.clear();
	}
}
