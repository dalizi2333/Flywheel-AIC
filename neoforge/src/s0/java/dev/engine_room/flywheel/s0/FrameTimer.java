package dev.engine_room.flywheel.s0;

import java.util.ArrayDeque;
import java.util.Objects;
import java.util.function.LongConsumer;

import com.mojang.blaze3d.systems.TimerQuery;

/** Render-thread timer. CPU and GPU samples are both in nanoseconds. */
final class FrameTimer implements AutoCloseable {
	private final TimerQuery timer = TimerQuery.getInstance();
	private final ArrayDeque<TimerQuery.FrameProfile> profiles = new ArrayDeque<>();
	private final LongConsumer gpuSink;
	private boolean recording;
	private long startNs;

	FrameTimer(LongConsumer gpuSink) {
		this.gpuSink = Objects.requireNonNull(gpuSink);
	}

	void begin() {
		if (recording || timer.isRecording()) {
			throw new IllegalStateException("GPU timer already in use");
		}
		timer.beginProfile();
		recording = true;
		startNs = System.nanoTime();
	}

	long end() {
		long elapsedNs = System.nanoTime() - startNs;
		if (!recording) {
			throw new IllegalStateException("Frame timer was not started");
		}
		var profile = timer.endProfile();
		recording = false;
		if (elapsedNs <= 0) {
			profile.cancel();
			throw new IllegalStateException("Invalid CPU frame time: " + elapsedNs);
		}
		profiles.addLast(profile);
		return elapsedNs;
	}

	void poll() {
		// Only retire the ready prefix so each result matches the corresponding CPU sample.
		while (!profiles.isEmpty() && profiles.getFirst().isDone()) {
			long elapsedNs = profiles.removeFirst().get();
			if (elapsedNs <= 0) {
				throw new IllegalStateException("Invalid GPU frame time: " + elapsedNs);
			}
			gpuSink.accept(elapsedNs);
		}
	}

	boolean pending() {
		return recording || !profiles.isEmpty();
	}

	@Override
	public void close() {
		if (recording) {
			timer.endProfile().cancel();
			recording = false;
		}
		while (!profiles.isEmpty()) {
			profiles.removeFirst().cancel();
		}
	}
}
