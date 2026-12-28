package dev.engine_room.flywheel.impl;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;

import org.junit.jupiter.api.Test;

class SkinDispatchTest {
	private static final class Queue implements SkinDispatch.Adapter<String> {
		int pending;
		int sent;
		int pages;
		boolean inFlight;
		boolean available = true;

		@Override
		public boolean deliverOne() {
			if (pending == 0) return false;
			pending--;
			sent++;
			return true;
		}

		@Override
		public boolean resolving() { return inFlight; }

		@Override
		public boolean startPage(String context) {
			assertEquals("server", context);
			assertFalse(inFlight);
			if (!available || pending != 0) return false;
			pages++;
			inFlight = true;
			return true;
		}
	}

	private final Queue items = new Queue();
	private final Queue avatars = new Queue();
	private final SkinDispatch<String> dispatch = new SkinDispatch<>(List.of(items, avatars));

	@Test
	void busyAdaptersShareFourDeliveriesAndNeverStarveEachOther() {
		items.pending = 128;
		avatars.pending = 7;
		for (int i = 1; i <= 4; i++) {
			dispatch.tick("server");
			assertEquals(i * 4, items.sent + avatars.sent);
			assertEquals(Math.min(i * 2, 7), avatars.sent);
		}
		assertEquals(1, avatars.pages);
		assertEquals(0, items.pages);
		dispatch.tick("server");
		assertEquals(13, items.sent);
		assertEquals(1, avatars.pages);
	}

	@Test
	void pageTurnsAreIndependentOfDeliveryTurnsAndOnlyOneQueryMayRun() {
		for (int i = 0; i < 10; i++) {
			dispatch.tick("server");
			assertEquals(i % 2 == 0, items.inFlight);
			assertEquals(i % 2 == 1, avatars.inFlight);
			dispatch.tick("server");
			assertEquals(i + 1, items.pages + avatars.pages);
			items.inFlight = avatars.inFlight = false;
		}
	}

	@Test
	void idleAdapterDoesNotReduceThroughput() {
		items.available = false;
		avatars.pending = 9;
		for (int i = 0; i < 3; i++) dispatch.tick("server");
		assertEquals(9, avatars.sent);
		assertEquals(1, avatars.pages);
		assertEquals(0, items.pages);
	}

	@Test
	void oneAdapterKeepsExistingBudget() {
		items.pending = 5;
		var single = new SkinDispatch<String>(List.of(items));
		single.tick("server");
		assertEquals(4, items.sent);
		assertEquals(0, items.pages);
		single.tick("server");
		assertEquals(5, items.sent);
		assertEquals(1, items.pages);
	}
}
