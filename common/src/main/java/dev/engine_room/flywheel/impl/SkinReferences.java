package dev.engine_room.flywheel.impl;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;

/** Server thread, one index per adapter. A sent model is a reuse hint, never a grant. */
final class SkinReferences {
	private final Map<Object, Map<String, Integer>> connections = new IdentityHashMap<>();

	/** One independently authorized target on one connection. */
	final class Binding {
		private final Object connection;
		private String digest = "";
		private String rejectedDigest = "";

		Binding(Object connection) {
			this.connection = connection;
		}

		String digest() {
			return digest;
		}

		boolean canReference(String next) {
			var counts = connections.get(connection);
			return !rejectedDigest.equals(next) && !digest.equals(next) && counts != null && counts.containsKey(next);
		}

		/** Commit only after sending either the full payload or a reference. */
		void sent(String next) {
			if (digest.equals(next)) return;
			release();
			connections.computeIfAbsent(connection, ignored -> new HashMap<>()).merge(next, 1, Integer::sum);
			digest = next;
			rejectedDigest = "";
		}

		void rejected() {
			rejectedDigest = digest;
			release();
		}

		void release() {
			if (digest.isEmpty()) return;
			var counts = connections.get(connection);
			counts.compute(digest, (key, count) -> count == 1 ? null : count - 1);
			if (counts.isEmpty()) connections.remove(connection);
			digest = "";
		}
	}

	void clear() {
		connections.clear();
	}
}
