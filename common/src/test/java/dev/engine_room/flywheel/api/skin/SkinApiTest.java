package dev.engine_room.flywheel.api.skin;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;

import org.junit.jupiter.api.Test;

class SkinApiTest {
	@Test
	void snapshotsBoundedImages() {
		int[] pixel = { 0x12345678 };
		var image = new SkinPixels(1, 1, pixel);
		pixel[0] = 0;
		assertEquals(0x12345678, image.argb(0, 0));
		assertThrows(IllegalArgumentException.class, () -> new SkinPixels(0, 1, pixel));
		assertThrows(IllegalArgumentException.class, () -> new SkinPixels(1, 2, pixel));
		assertThrows(IllegalArgumentException.class, () -> SkinPixels.pixelCount(Integer.MAX_VALUE, 2));
	}

	@Test
	void disconnectAndRemovalKeepDifferentOrderingRules() {
		var inbox = new RevisionQueue<String, String>(2);
		var applied = new ArrayList<String>();
		assertTrue(inbox.offer("a", 1, "old"));
		assertTrue(inbox.offer("a", 2, "remove"));
		assertTrue(inbox.offer("b", 1, "second"));
		assertFalse(inbox.offer("c", 1, "over budget"));
		inbox.drain(1, applied::add);
		assertEquals(java.util.List.of("remove"), applied);
		assertFalse(inbox.offer("a", 2, "duplicate"));
		assertFalse(inbox.offer("a", 1, "old"));
		inbox.clear();
		assertTrue(inbox.offer("a", 1, "new connection"));
		inbox.drain(2, applied::add);
		assertEquals(java.util.List.of("remove", "new connection"), applied);
	}

	@Test
	void independentCardsReuseIntermediateFrames() {
		var first = new PreviewTimeline();
		var second = new PreviewTimeline();
		assertEquals(0f, first.advance(0, false, false).entrance());
		assertNull(first.advance(1_000_000, true, true));
		PreviewTimeline.Sample s = null;
		for (long i = 1; i <= 6; i++) s = first.advance(100_000_000 * i, true, true);
		assertEquals(1f, s.entrance());
		assertEquals(1f, s.hover());
		assertEquals(1f, s.focus());
		assertEquals(0f, second.advance(600_000_000L, false, false).entrance());
		assertTrue(first.advance(700_000_000L, false, false).hover() < 1);
	}
}
