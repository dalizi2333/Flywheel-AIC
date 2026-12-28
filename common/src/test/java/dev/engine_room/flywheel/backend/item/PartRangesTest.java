package dev.engine_room.flywheel.backend.item;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Arrays;

import org.junit.jupiter.api.Test;

class PartRangesTest {
	@Test
	void countsVerticesRatherThanIndices() {
		assertArrayEquals(new int[] { 0, 192, 240, 264 }, PartRanges.offsets(new int[] { 192, 48, 24 }));
		assertArrayEquals(new int[] { 0, 49152, 61440, 67584 }, PartRanges.offsets(new int[] { 49152, 12288, 6144 }));
	}

	@Test
	void rejectsPartialAndOversizedGroups() {
		for (var sizes : new int[][] { {}, { -4 }, { 0 }, { 4, 3 }, { 3, 5 } }) {
			assertThrows(IllegalArgumentException.class, () -> PartRanges.offsets(sizes));
		}
		int[] tooMany = new int[PartRanges.MAX_PARTS + 1];
		Arrays.fill(tooMany, 4);
		assertThrows(IllegalArgumentException.class, () -> PartRanges.offsets(tooMany));
		assertThrows(ArithmeticException.class, () -> PartRanges.offsets(new int[] { Integer.MAX_VALUE - 3, 4 }));
	}
}
