package dev.engine_room.flywheel.actorcheck;

import static dev.engine_room.flywheel.actorcheck.Control.LOG;
import static dev.engine_room.flywheel.actorcheck.Control.check;

/** Hold one public scene, alternating direct and automatic submissions in the same shader pipeline. */
final class WorldTiming implements ActorViewer.Timing {
	private static final int WARMUP = 64;
	private static final int PRIME = 384;
	// Warm both implementations, then alternate ABBA and BAAB to balance timing drift.
	private static final String ORDER = "ABBA" + "BAAB";
	private final boolean reverse = Boolean.getBoolean("actor.timing.reverse");
	private int block = -2, frame;
	private boolean active, pending, completed;
	private long[] previous, previousBaseline;

	private boolean world() {
		return reverse ^ (block < 0 ? block == -1 : ORDER.charAt(block) == 'B');
	}

	private boolean measuring() {
		return block >= 0 && frame >= WARMUP;
	}

	@Override
	public void begin() {
		if (!active) return;
		check(!pending, "Timing scene was interrupted");
		pending = true;
		ActorStudy.begin(world() ? 2 : 0, measuring());
	}

	@Override
	public void end() {
		if (pending && measuring()) ActorStudy.endTiming();
	}

	@Override
	public boolean hold(int actors, long[] baseline, long... submissions) {
		if (!active) {
			check(!completed && baseline.length > 0 && submissions.length > 0, "Invalid timing scene");
			active = true;
			previous = submissions;
			previousBaseline = baseline;
			return true;
		}
		check(pending && submissions.length == previous.length && baseline.length == previousBaseline.length,
				"Changed timing scene");
		pending = false;
		if (measuring()) {
			// Some effects are always handled by the host. Only require them in the direct control.
			if (!world()) {
				for (int i = 0; i < baseline.length; i++) {
					check(baseline[i] > previousBaseline[i], "Missing baseline draw for counter " + i);
				}
			}
			for (int i = 0; i < previous.length; i++) {
				long delta = submissions[i] - previous[i];
				check(world() ? delta > 0 : delta == 0, "Wrong route for counter " + i + ", delta " + delta);
			}
		}
		previous = submissions;
		previousBaseline = baseline;
		if (++frame < (block < 0 ? PRIME : WARMUP + ActorStudy.SAMPLES)) return true;
		if (block >= 0) ActorStudy.report(actors, block);
		frame = 0;
		if (++block < ORDER.length()) return true;
		ActorStudy.begin(2, false);
		ActorStudy.close();
		active = false;
		completed = true;
		LOG.info("ACTOR_TIMING_PASS reverse={} baseline={} world={} prime={} warmup={} samples={}",
				reverse, baseline.length, previous.length, PRIME, WARMUP, ActorStudy.SAMPLES);
		return false;
	}
}
