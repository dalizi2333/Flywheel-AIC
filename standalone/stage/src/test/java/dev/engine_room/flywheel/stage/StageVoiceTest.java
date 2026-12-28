package dev.engine_room.flywheel.stage;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.SourceDataLine;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

/** Device-free tests. The mock stream and line count bytes without producing audio. */
@Timeout(10)
final class StageVoiceTest {
	private static final AudioFormat PCM = new AudioFormat(24000, 16, 1, true, false);
	@TempDir Path root;

	private static void await(StageVoice voice, String expected) throws InterruptedException {
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(4);
		while (!voice.status().startsWith(expected) && System.nanoTime() < deadline) Thread.sleep(5);
		assertTrue(voice.status().startsWith(expected), () -> "Expected " + expected + ", got " + voice.status());
	}

	private static AudioInputStream counted(long frames) {
		return new AudioInputStream(InputStream.nullInputStream(), PCM, frames) {
			@Override public int read(byte[] bytes, int offset, int length) { return length; }
		};
	}

	private static final class Mixer {
		final CountDownLatch closed = new CountDownLatch(1);
		volatile boolean running;
		volatile int free, capacity, written, largest;

		SourceDataLine line(AudioFormat format) {
			return (SourceDataLine) Proxy.newProxyInstance(getClass().getClassLoader(),
					new Class<?>[]{SourceDataLine.class}, (proxy, method, args) -> {
						switch (method.getName()) {
							case "open" -> capacity = (int)args[1];
							case "start" -> running = true;
							case "stop" -> running = false;
							case "available" -> { return free; }
							case "getLongFramePosition" -> { return (long)written / format.getFrameSize(); }
							case "getBufferSize" -> { return capacity; }
							case "write" -> {
								int length = (int)args[2];
								written += length;
								largest = Math.max(largest, length);
								return length;
							}
							case "flush" -> { }
							case "close" -> closed.countDown();
							default -> throw new AssertionError("Unexpected mixer operation " + method);
						}
						return null;
					});
		}
	}

	@Test
	void disabledAndClosedChannelsAreInert() {
		var voice = new StageVoice(root, false);
		voice.play("voices/missing.wav");
		voice.pause(true);
		voice.stop();
		assertEquals("disabled", voice.status());
		voice.close();
		voice.close();
		voice.play("voices/missing.wav");
		assertEquals("closed", voice.status());
		assertFalse(Files.exists(root.resolve("voices")));
	}

	@Test
	void rejectsTraversalAndInvalidFilesWithoutOpeningAMixer() throws Exception {
		Files.createDirectories(root.resolve("voices/中文"));
		Files.writeString(root.resolve("outside.wav"), "not a voice");
		Files.writeString(root.resolve("voices/中文/invalid.wav"), "not a voice");
		try (var voice = new StageVoice(root, true)) {
			for (String path : List.of("outside.wav", root.resolve("outside.wav").toString(), "voices/../outside.wav",
					"voices/./test.wav", "voices//test.wav", "voices/..\\outside.wav", "voices/C:/test.wav",
					"voices/test.mp3", "voices/voice.wav:stream.wav")) {
				voice.play(path);
				await(voice, "error:");
				assertFalse(voice.status().contains("RIFF"), path);
			}
			voice.play("voices/中文/invalid.wav");
			await(voice, "error: Expected RIFF/WAVE");
			voice.play("voices/missing.wav");
			await(voice, "error: Missing");
			voice.play(null);
			assertEquals("idle", voice.status());
		}
	}

	@Test
	void stalledLoadNeverQueuesAnObsoleteLineOrOverwritesNewState() throws Exception {
		var entered = new CountDownLatch(1);
		var release = new CountDownLatch(1);
		var opens = new AtomicInteger();
		try (var voice = new StageVoice(true, path -> {
			if (opens.incrementAndGet() == 1) {
				entered.countDown();
				try {
					if (!release.await(4, TimeUnit.SECONDS)) throw new IOException("Worker blocked host");
				} catch (InterruptedException e) { throw new IOException(e); }
				return counted(100);
			}
			throw new IOException(path);
		}, format -> fail("Obsolete voice opened a mixer"))) {
			voice.play("one");
			assertTrue(entered.await(2, TimeUnit.SECONDS));
			assertEquals("loading", voice.status());
			for (int i = 0; i < 200; i++) voice.play("skipped-" + i);
			voice.play("last");
			release.countDown();
			await(voice, "error: last");
			assertEquals(2, opens.get());
		} finally {
			release.countDown();
		}
	}

	@Test
	void pendingLineWaitsForResumeBeforeOpening() throws Exception {
		var opens = new AtomicInteger();
		try (var voice = new StageVoice(true, path -> {
			opens.incrementAndGet();
			throw new IOException(path);
		}, format -> fail("No device needed"))) {
			voice.pause(true);
			voice.play("one");
			voice.play("two");
			await(voice, "paused");
			assertEquals(0, opens.get());
			voice.pause(false);
			await(voice, "error: two");
			assertEquals(1, opens.get());
		}
	}

	@Test
	void pausesResumesAndStopsWithoutBlockingOnAFullDevice() throws Exception {
		var mixer = new Mixer();
		try (var voice = new StageVoice(true, path -> counted(24000), mixer::line)) {
			voice.play("one");
			await(voice, "playing");
			assertTrue(mixer.running);
			voice.pause(true);
			await(voice, "paused");
			assertFalse(mixer.running);
			voice.pause(false);
			await(voice, "playing");
			assertTrue(mixer.running);
			voice.stop();
			assertEquals("idle", voice.status());
			assertTrue(mixer.closed.await(2, TimeUnit.SECONDS));
			assertFalse(mixer.running);
			assertEquals(0, mixer.written);
		}
	}

	@Test
	void replayCancelsOldLineAndCloseReleasesPausedDevice() throws Exception {
		var first = new Mixer();
		var second = new Mixer();
		var opens = new AtomicInteger();
		try (var voice = new StageVoice(true, path -> counted(24000),
				format -> (opens.incrementAndGet() == 1 ? first : second).line(format))) {
			voice.play("same");
			await(voice, "playing");
			voice.play("same");
			assertTrue(first.closed.await(2, TimeUnit.SECONDS));
			await(voice, "playing");
			assertTrue(second.running);
			voice.pause(true);
			await(voice, "paused");
			voice.close();
			assertEquals("closed", voice.status());
			assertTrue(second.closed.await(2, TimeUnit.SECONDS));
		}
	}

	@Test
	void streamsInSmallChunksAndRecoversFromMissingAudioDevice() throws Exception {
		var mixer = new Mixer();
		mixer.free = 8192;
		var opens = new AtomicInteger();
		try (var voice = new StageVoice(true, path -> counted(24001), format -> {
			if (opens.incrementAndGet() == 1) throw new LineUnavailableException();
			return mixer.line(format);
		})) {
			voice.play("one");
			await(voice, "error: audio output unavailable");
			voice.play("two");
			await(voice, "ended");
			assertEquals(48002, mixer.written);
			assertEquals(960, mixer.largest);
			assertEquals(3840, mixer.capacity);
			assertEquals(0, mixer.closed.getCount());
		}
	}

	@Test
	void boundsVoiceLengthAndValidatesPcmBeforeDeviceAccess() throws Exception {
		try (var voice = new StageVoice(true, path -> switch (path) {
			case "bad format" -> new AudioInputStream(InputStream.nullInputStream(),
					new AudioFormat(48000, 24, 1, true, false), 48000);
			case "too long" -> counted(24000L * 301);
			case "unknown length" -> counted(-1);
			default -> counted(0);
		}, format -> fail("Invalid voice opened a mixer"))) {
			voice.play("bad format");
			await(voice, "error: Expected");
			for (String name : List.of("too long", "unknown length", "empty")) {
				voice.play(name);
				await(voice, "error: Invalid voice length");
			}
		}
	}
}
