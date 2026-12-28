package dev.engine_room.flywheel.protectedprobe;

/** One observer changes C's avatar while a second observer keeps an independent installation. */
final class HotSwap {
	static final int REJOIN = 10, END = 13;

	// The selected avatar may still be in the background mailbox.
	static char selected(String role, int phase) {
		if (phase == 0 || Probe.C.equals(role)) return '-';
		if (Probe.B.equals(role)) return 'Y';
		return switch (phase) {
		case 1, 3, 5, 9, 11 -> 'X';
		case 2, 4, 6, 8, REJOIN, END -> 'Y';
		default -> '-';
		};
	}

	static boolean held(int phase) {
		return phase == 4 || phase == 6 || phase == 9;
	}

	static char visible(String role, int phase) {
		return Probe.A.equals(role) && held(phase) ? '-' : selected(role, phase);
	}

	static String digest(char model) {
		return switch (model) {
		case 'X' -> Probe.HASH_X;
		case 'Y' -> Probe.HASH_Y;
		default -> null;
		};
	}

	record Traffic(int x, int y, int clears) {
		int models() { return x + y; }
		long bytes(int xBytes, int yBytes) { return (long) x * xBytes + (long) y * yBytes; }
	}

	static Traffic traffic(String role, int phase) {
		if (!Probe.A.equals(role)) return new Traffic(0, Probe.B.equals(role) && phase > 0 ? 1 : 0, 0);
		int x = 0, y = 0, clears = 0;
		for (int i = 1; i <= phase; i++) {
			switch (selected(role, i)) {
			case 'X' -> x++;
			case 'Y' -> y++;
			default -> clears++;
			}
		}
		return new Traffic(x, y, clears);
	}
}
