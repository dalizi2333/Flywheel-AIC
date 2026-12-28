package dev.engine_room.flywheel.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SkinReferencesTest {
	private record Connection(String player) {}

	private final SkinReferences index = new SkinReferences();
	private final Connection viewer = new Connection("A");
	private final SkinReferences.Binding first = index.new Binding(viewer);
	private final SkinReferences.Binding second = index.new Binding(viewer);
	private final SkinReferences.Binding third = index.new Binding(viewer);

	@Test
	void referencesSurviveOnlyWhileAnotherTargetHoldsTheModel() {
		assertFalse(second.canReference("x"));
		first.sent("x");
		assertTrue(second.canReference("x"));
		second.sent("x");
		first.release();
		first.release();
		assertTrue(third.canReference("x"));
		second.sent("y");
		second.sent("y");
		assertFalse(third.canReference("x"));
		assertTrue(third.canReference("y"));
		second.release();
		assertFalse(third.canReference("y"));
	}

	@Test
	void rejectionForcesAFullRetryForOnlyThatTarget() {
		first.sent("x");
		second.sent("x");
		second.rejected();
		assertEquals("", second.digest());
		assertFalse(second.canReference("x"));
		assertTrue(third.canReference("x"));
		first.release();
		assertFalse(third.canReference("x"));
		first.sent("x");
		assertFalse(second.canReference("x"));
		second.sent("x");
		assertEquals("x", second.digest());
		second.release();
		assertTrue(second.canReference("x"));
	}

	@Test
	void rejectionDoesNotBlockADifferentModel() {
		first.sent("x");
		second.sent("x");
		third.sent("y");
		second.rejected();
		assertFalse(second.canReference("x"));
		assertTrue(second.canReference("y"));
		second.sent("y");
		third.release();
		assertTrue(third.canReference("y"));
		assertTrue(second.canReference("x"));
	}

	@Test
	void connectionIdentityAndAdapterIsolateReferences() {
		first.sent("x");
		var reconnect = index.new Binding(new Connection("A"));
		assertFalse(reconnect.canReference("x"));
		assertFalse(index.new Binding(new Connection("B")).canReference("x"));
		var otherAdapter = new SkinReferences();
		assertFalse(otherAdapter.new Binding(viewer).canReference("x"));
		reconnect.sent("x");
		first.release();
		assertFalse(second.canReference("x"));
		first.sent("x");
		index.clear();
		assertFalse(index.new Binding(viewer).canReference("x"));
	}
}
