package dev.engine_room.flywheel.api.skin;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;

import org.junit.jupiter.api.Test;

import dev.engine_room.flywheel.api.skin.RevisionQueue.Result;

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
	void lateInstallFailureCannotRejectANewerRevision() {
		var inbox = new RevisionQueue<String, String>(1);
		assertFalse(inbox.current("avatar", 0));
		assertTrue(inbox.offer("avatar", 1, "start"));
		inbox.drain(1, ignored -> {});
		assertTrue(inbox.current("avatar", 1));
		assertTrue(inbox.offer("avatar", 2, "replace"));
		assertFalse(inbox.current("avatar", 1));
		assertTrue(inbox.cancel("avatar", 3));
		assertFalse(inbox.current("avatar", 2));
		inbox.clear();
		assertFalse(inbox.current("avatar", 3));
	}

	@Test
	void drainedTargetsDoNotSpendThePendingBudget() {
		var inbox = new RevisionQueue<Integer, Integer>(16);
		var applied = new ArrayList<Integer>();
		for (int batch = 0; batch < 256; batch++) {
			for (int i = 0; i < 16; i++) {
				int target = batch * 16 + i;
				assertTrue(inbox.offer(target, 2, target), "target " + (target + 1));
			}
			for (int frame = 0; frame < 8; frame++) inbox.drain(2, applied::add);
		}
		assertEquals(4096, applied.size());
		for (int i = 0; i < applied.size(); i++) {
			assertEquals(i, applied.get(i));
			assertFalse(inbox.offer(i, 1, -1));
		}
	}

	@Test
	void saturationCoalescesAndNeverBlocksWithdrawals() {
		var inbox = new RevisionQueue<String, String>(2, 10);
		var applied = new ArrayList<String>();
		assertEquals(Result.ACCEPTED, inbox.offer("a", 1, "a", 6));
		assertEquals(Result.ACCEPTED, inbox.offer("b", 1, "b", 4));
		assertEquals(Result.FULL, inbox.offer("c", 1, "c", 0));
		assertEquals(Result.FULL, inbox.offer("b", 2, "too large", Long.MAX_VALUE));
		assertEquals(Result.STALE, inbox.offer("a", 1, "duplicate", 6));
		assertFalse(inbox.cancel("a", 1));
		assertEquals(Result.ACCEPTED, inbox.offer("a", 2, "smaller", 2));
		assertEquals(Result.ACCEPTED, inbox.offer("b", 2, "bigger", 8));
		inbox.drain(1, applied::add);
		assertEquals(Result.ACCEPTED, inbox.offer("c", 1, "c", 2));
		assertTrue(inbox.cancel("b", 3));
		assertTrue(inbox.cancel("a", 3));
		assertFalse(inbox.offer("a", 2, "late"));
		assertFalse(inbox.offer("b", 3, "late"));
		assertEquals(Result.ACCEPTED, inbox.offer("d", 1, "d", 8));
		inbox.drain(2, applied::add);
		assertEquals(java.util.List.of("smaller", "c", "d"), applied);
		assertEquals(Result.ACCEPTED, inbox.offer("a", 4, "new", 10));
		inbox.clear();
		assertEquals(Result.ACCEPTED, inbox.offer("a", 1, "reconnected", 10));
		assertThrows(IllegalArgumentException.class, () -> inbox.offer("a", 2, "negative", -1));
	}

	@Test
	void pendingBytesFollowSharedPayloadUntilItsLastUserLeaves() {
		var inbox = new RevisionQueue<Integer, Object>(512, 8, value -> value);
		var model = new Object();
		var other = new Object();
		for (int i = 0; i < 512; i++) assertEquals(Result.ACCEPTED, inbox.offer(i, 1, model, 8));
		assertEquals(Result.FULL, inbox.offer(512, 1, model, 8));
		assertEquals(Result.ACCEPTED, inbox.offer(0, 2, model, 8));
		assertEquals(Result.FULL, inbox.offer(0, 3, other, 1));
		assertTrue(inbox.cancel(0, 3));
		inbox.drain(510, value -> assertSame(model, value));
		assertEquals(Result.FULL, inbox.offer(512, 1, other, 1));
		assertEquals(Result.ACCEPTED, inbox.offer(511, 2, other, 7));
		assertEquals(Result.ACCEPTED, inbox.offer(512, 1, other, 7));
		assertEquals(Result.ACCEPTED, inbox.offer(513, 1, model, 1));
		inbox.clear();
		assertEquals(Result.ACCEPTED, inbox.offer(0, 1, model, 8));
		assertEquals(Result.FULL, inbox.offer(1, 1, other, 1));
		inbox.drain(1, value -> assertSame(model, value));
		assertEquals(Result.ACCEPTED, inbox.offer(1, 1, other, 8));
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
