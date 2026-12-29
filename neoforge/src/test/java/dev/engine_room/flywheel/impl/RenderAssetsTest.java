package dev.engine_room.flywheel.impl;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

import org.junit.jupiter.api.Test;

import dev.engine_room.flywheel.api.asset.RenderAssets;

class RenderAssetsTest {
	private final List<String> released = new ArrayList<>();
	private final RenderAssets<String, String> pool = new RenderAssets<>(128, released::add);

	@Test
	void independentInstancesAndOneUploadShareABudget() {
		var first = pool.acquire("body", 80, () -> "mesh", 20, gpu -> new int[]{1}, state -> released.add("pose1"));
		assertTrue(first.uploaded());
		var second = pool.share("body", 20, gpu -> new int[]{2}, state -> released.add("pose2"));
		assertFalse(second.uploaded());
		assertSame(first.gpu(), second.gpu());
		assertSame(first.asset(), second.asset());
		assertEquals(2, first.asset().references());
		assertNotSame(first.state(), second.state());
		first.state()[0] = 42;
		assertEquals(2, second.state()[0]);
		assertEquals(120, pool.bytes());
		assertNull(pool.acquire("waiting", 10, () -> fail("over budget")));
		assertNull(pool.share("body", 20, gpu -> fail("over budget"), ignored -> {}));
		first.close();
		first.close();
		assertEquals(1, second.asset().references());
		assertEquals(100, pool.bytes());
		assertEquals(List.of("pose1"), released);
		var retry = pool.acquire("waiting", 10, () -> "other");
		var asset = second.asset();
		second.close();
		assertEquals(0, asset.references());
		assertThrows(IllegalStateException.class, asset::gpu);
		assertThrows(IllegalStateException.class, second::state);
		assertEquals(1, pool.uploads());
		retry.close();
		assertEquals(List.of("pose1", "pose2", "mesh", "other"), released);
		assertEquals(0, pool.bytes());
		assertEquals(0, pool.instances());
	}

	@Test
	void rejectedOrFailedUploadsLeavePreviousDrawsUsable() {
		var old = pool.acquire("version1", 12, () -> "old");
		assertNull(pool.acquire("wrong-layout", 1, () -> null));
		assertThrows(IllegalArgumentException.class, () -> pool.acquire("version2", 12, () -> "failed", 1,
				gpu -> { throw new IllegalArgumentException(); }, ignored -> {}));
		assertThrows(IllegalArgumentException.class, () -> pool.share("version1", 1,
				gpu -> { throw new IllegalArgumentException(); }, ignored -> {}));
		assertEquals(List.of("failed"), released);
		assertEquals("old", old.gpu());
		assertThrows(IllegalArgumentException.class, () -> pool.acquire("version1", 17, () -> "different"));
		assertEquals(12, pool.bytes());
		assertEquals(1, old.asset().references());
		var replacement = pool.acquire("version2", 12, () -> "new");
		old.close();
		assertEquals("new", replacement.gpu());
		assertNull(pool.find("version1"));
		pool.invalidate(false);
		assertEquals(List.of("failed", "old", "new"), released);
		assertEquals(0, pool.bytes());
	}

	@Test
	void invalidationDiscardsDeadNamesAndRebuildsAtFirstUse() {
		var lost = pool.acquire("layout", 128, () -> "dead-id");
		var before = lost.asset();
		pool.invalidate(true);
		assertFalse(lost.live());
		assertThrows(IllegalStateException.class, lost::gpu);
		assertEquals(0, before.references());
		assertEquals(1, pool.epoch());
		assertEquals(0, pool.bytes());
		assertTrue(released.isEmpty());
		var current = pool.acquire("layout", 128, () -> "recreated");
		lost.close();
		assertNotSame(before, current.asset());
		assertEquals("recreated", current.gpu());
		pool.invalidate(false);
		assertEquals(List.of("recreated"), released);
	}

	@Test
	void invalidationContinuesAfterOneDriverFailureAndRejectsOffThreadWork() {
		var first = pool.acquire("first", 10, () -> "first", 5, gpu -> gpu,
				state -> { throw new IllegalStateException("driver"); });
		var second = pool.acquire("second", 10, () -> "second");
		assertInstanceOf(IllegalStateException.class, assertThrows(CompletionException.class,
				() -> CompletableFuture.runAsync(first::close).join()).getCause());
		assertTrue(first.live());
		assertThrows(IllegalStateException.class, () -> pool.invalidate(false));
		assertFalse(second.live());
		assertEquals(List.of("first", "second"), released);
		assertEquals(0, pool.instances());
		assertEquals(0, pool.uploads());
		assertEquals(0, pool.bytes());
	}
}
