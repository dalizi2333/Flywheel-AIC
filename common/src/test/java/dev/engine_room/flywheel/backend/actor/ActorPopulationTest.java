package dev.engine_room.flywheel.backend.actor;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ActorPopulationTest {
	private static ActorGeometry rig() {
		return new ActorGeometry(new int[]{4}, (slot, out) -> {
			for (int i = 0; i < 4; i++) out.vertex(i, 0, 0, -1, 0, 0, 0, 0, 1);
		});
	}

	@Test
	void onlySelectsRepeatedGeometryOnNextFrame() {
		var population = new ActorPopulation();
		var a = rig();
		var b = rig();
		for (int i = 0; i < 3; i++) population.observe(a);
		population.observe(b);
		population.advance();
		assertFalse(population.active());
		for (int i = 0; i < 4; i++) population.observe(a);
		population.observe(b);
		assertFalse(population.selected(a));
		population.advance();
		assertTrue(population.selected(a));
		assertFalse(population.selected(b));
		population.observe(a);
		assertTrue(population.selected(a));
		population.advance();
		assertFalse(population.active());
		assertFalse(population.selected(a));
	}

	@Test
	void forgetsAbsentRetiredAndClosedRigs() {
		var p = new ActorPopulation();
		var a = rig();
		var b = rig();
		for (int i = 0; i < 8; i++) {
			p.observe(a);
			p.observe(b);
		}
		p.advance();
		assertTrue(p.active());
		assertTrue(p.selected(a));
		assertTrue(p.selected(b));
		a.retire();
		assertFalse(p.selected(a));
		p.advance();
		assertFalse(p.active());
		assertFalse(p.selected(b));
		for (int i = 0; i < 4; i++) p.observe(b);
		p.clear();
		p.advance();
		assertFalse(p.selected(b));
	}
}
