package dev.engine_room.flywheel.stage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import org.junit.jupiter.api.Test;

final class StageBenchTest {
	@Test void reportsMillisecondsWithMedianAndNearestRankTails() {
		long[] samples = new long[100];
		for (int i = 0; i < samples.length; i++) samples[i] = (samples.length - i) * 1_000_000L;
		var result = StageBench.stats(samples);
		assertEquals(50.5, result.get("p50").getAsDouble());
		assertEquals(95, result.get("p95").getAsDouble());
		assertEquals(99, result.get("p99").getAsDouble());
		assertFalse(result.has("max"));
	}

	@Test void reportsP95OnlyWhenThereAreAtLeastTwentyObservations() {
		assertFalse(StageBench.stats(new long[19]).has("p95"));
		long[] samples = new long[20];
		for (int i = 0; i < samples.length; i++) samples[i] = i * 1_000_000L;
		var result = StageBench.stats(samples);
		assertEquals(18, result.get("p95").getAsDouble());
		assertEquals(19, result.get("max").getAsDouble());
		assertFalse(result.has("p99"));
	}

	@Test void doesNotInterpolateAnUnobservedLongTailForFewRepaints() {
		var result = StageBench.stats(new long[]{75_000, 33_000, 600_000});
		assertEquals(.075, result.get("p50").getAsDouble());
		assertFalse(result.has("p95"));
		assertEquals(.6, result.get("max").getAsDouble());
		assertFalse(result.has("p99"));
	}
}
