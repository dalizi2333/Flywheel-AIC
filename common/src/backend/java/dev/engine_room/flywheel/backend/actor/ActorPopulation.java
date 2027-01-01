package dev.engine_room.flywheel.backend.actor;

import java.util.IdentityHashMap;

/**
 * Select the same solver for the shadow and main passes. Only last frame's main
 * pass contributes. No entity, layer token or per-instance pose survives a draw.
 */
final class ActorPopulation {
	// Crossover policy for the small-scene study, not a submission limit.
	static final int GROUP_SIZE = 4;

	private final IdentityHashMap<ActorGeometry, Count> rigs = new IdentityHashMap<>();
	private boolean active;

	void observe(ActorGeometry rig) {
		Count count = rigs.computeIfAbsent(rig, ignored -> new Count());
		if (count.next < GROUP_SIZE) count.next++;
	}

	void advance() {
		active = false;
		for (var it = rigs.entrySet().iterator(); it.hasNext();) {
			var entry = it.next();
			var count = entry.getValue();
			if (count.next == 0 || entry.getKey().retired()) {
				it.remove();
				continue;
			}
			count.selected = count.next >= GROUP_SIZE;
			active |= count.selected;
			count.next = 0;
		}
	}

	boolean active() {
		return active;
	}

	boolean selected(ActorGeometry rig) {
		var count = rigs.get(rig);
		return count != null && count.selected && !rig.retired();
	}

	void clear() {
		active = false;
		rigs.clear();
	}

	private static final class Count {
		int next;
		boolean selected;
	}
}
