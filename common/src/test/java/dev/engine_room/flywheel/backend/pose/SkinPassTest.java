package dev.engine_room.flywheel.backend.pose;

import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class SkinPassTest {
	private static final SkinPass.Material BASE = new SkinPass.Material(1, 2, 3, 4, 0, 0);
	private static final SkinPass.Target DIRECT = new SkinPass.Target(5, 128, 128, 0, 0, 0);
	private static final SkinPass.Programs UNREACHABLE = new SkinPass.Programs() {
		@Override public void bind(int slot, boolean translucent) { throw new AssertionError(); }
		@Override public void resolve() { throw new AssertionError(); }
	};

	@Test
	void rejectsMissingOrAliasedTransparencyTargetsBeforeDrawing() {
		reject(DIRECT, BASE, 3, 1);
		reject(new SkinPass.Target(5, 128, 128, 5, 7, 8), BASE, 3, 1);
		reject(new SkinPass.Target(5, 128, 128, 6, 7, 7), BASE, 3, 1);
		reject(new SkinPass.Target(5, 128, 128, 6, 7, 8), BASE, 6, 1);
	}

	@Test
	void rejectsPartialPalettesInvalidTrianglesAndIncompleteMaterialsBeforeDrawing() {
		reject(DIRECT, BASE, 6);
		reject(DIRECT, BASE, 6, 1, 0);
		reject(new SkinPass.Target(5, 128, 128, 6, 7, 8), BASE, 4, 1);
		reject(DIRECT, new SkinPass.Material(1, 0, 3, 4, 0, 0), 6, 1);
		reject(DIRECT, new SkinPass.Material(1, 2, 3, 4, 5, 0), 6, 1);
	}

	private static void reject(SkinPass.Target target, SkinPass.Material material, int first, int... palettes) {
		assertThrows(IllegalArgumentException.class, () ->
				SkinPass.draw(target, material, 9, 6, first, palettes, UNREACHABLE));
	}
}
