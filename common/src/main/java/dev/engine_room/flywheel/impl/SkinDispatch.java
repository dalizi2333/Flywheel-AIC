package dev.engine_room.flywheel.impl;

import java.util.List;
import java.util.function.Predicate;

/** One database page in flight, one packet budget per tick, independent of the number of adapters. */
final class SkinDispatch<C> {
	interface Adapter<C> {
		boolean deliverOne();
		boolean resolving();
		boolean startPage(C context);
	}

	private final List<? extends Adapter<C>> adapters;
	private int deliveryCursor;
	private int pageCursor;

	SkinDispatch(List<? extends Adapter<C>> adapters) {
		this.adapters = List.copyOf(adapters);
	}

	void tick(C context) {
		for (int i = 0; i < 4; i++) {
			int next = runOne(deliveryCursor, Adapter::deliverOne);
			if (next < 0) break;
			deliveryCursor = next;
		}
		for (var adapter : adapters) if (adapter.resolving()) return;
		int next = runOne(pageCursor, adapter -> adapter.startPage(context));
		if (next >= 0) pageCursor = next;
	}

	private int runOne(int cursor, Predicate<Adapter<C>> operation) {
		for (int i = 0; i < adapters.size(); i++) {
			var adapter = adapters.get(cursor);
			if (++cursor == adapters.size()) cursor = 0;
			if (operation.test(adapter)) return cursor;
		}
		return -1;
	}
}
