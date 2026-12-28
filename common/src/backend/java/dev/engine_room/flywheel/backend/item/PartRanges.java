package dev.engine_room.flywheel.backend.item;

/** Validate rigid quad ranges before allocating GPU resources. */
final class PartRanges {
	static final int MAX_PARTS = 128;

	private PartRanges() {
	}

	static int[] offsets(int[] counts) {
		if (counts.length == 0 || counts.length > MAX_PARTS) {
			throw new IllegalArgumentException("Invalid part count");
		}
		int[] starts = new int[counts.length + 1];
		for (int i = 0; i < counts.length; i++) {
			if (counts[i] <= 0 || counts[i] % 4 != 0) {
				throw new IllegalArgumentException("Expected complete quads in part " + i);
			}
			starts[i + 1] = Math.addExact(starts[i], counts[i]);
		}
		return starts;
	}
}
