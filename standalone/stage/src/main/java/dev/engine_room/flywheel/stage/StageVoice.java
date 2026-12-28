package dev.engine_room.flywheel.stage;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static java.nio.file.StandardOpenOption.READ;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.Channels;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.SourceDataLine;
import javax.sound.sampled.UnsupportedAudioFileException;

/** One voice channel. Only its daemon worker touches files or the mixer. New requests replace pending ones. */
final class StageVoice implements AutoCloseable {
	@FunctionalInterface interface Source {
		AudioInputStream open(String path) throws IOException, UnsupportedAudioFileException;
	}
	@FunctionalInterface interface Output {
		SourceDataLine line(AudioFormat format) throws LineUnavailableException;
	}

	private static final long MAX_FILE = 32L * 1024 * 1024;
	private record Request(String path) {}
	private final Source source;
	private final Output output;
	private final boolean enabled;
	private volatile String status;
	private Request current;
	private boolean paused, closed;

	StageVoice(Path root, boolean enabled) {
		this(enabled, path -> open(root, path), AudioSystem::getSourceDataLine);
	}

	// Injectable stream and mixer for headless playback tests.
	StageVoice(boolean enabled, Source source, Output output) {
		this.source = source;
		this.output = output;
		this.enabled = enabled;
		status = enabled ? "idle" : "disabled";
		if (enabled) Thread.ofPlatform().daemon(true).name("stage-voice").start(this::run);
	}

	synchronized void play(String relativePath) {
		if (closed || !enabled) return;
		if (relativePath == null || relativePath.isBlank()) {
			stop();
			return;
		}
		current = new Request(relativePath);
		status = paused ? "paused" : "loading";
		notifyAll();
	}

	synchronized void stop() {
		if (closed || !enabled) return;
		current = null;
		status = "idle";
		notifyAll();
	}

	synchronized void pause(boolean paused) {
		if (closed || !enabled || this.paused == paused) return;
		this.paused = paused;
		notifyAll();
	}

	String status() { return status; }

	@Override
	public synchronized void close() {
		closed = true;
		current = null;
		status = "closed";
		notifyAll();
	}

	private static AudioInputStream open(Path root, String name) throws IOException, UnsupportedAudioFileException {
		if (name.length() > 512 || !name.startsWith("voices/") || !name.toLowerCase(Locale.ROOT).endsWith(".wav")
				|| name.indexOf('\\') >= 0 || name.indexOf(':') >= 0)
			throw new IOException("Expected voices/*.wav");
		var base = root.toRealPath();
		var file = base;
		String[] parts = name.split("/");
		for (int i = 0; i < parts.length; i++) {
			String part = parts[i];
			if (part.isBlank() || part.endsWith(".") || part.endsWith(" ")) throw new IOException("Invalid voice path");
			file = file.resolve(part);
			if (Files.isSymbolicLink(file)) throw new IOException("Voice links are not allowed");
			boolean valid = i == parts.length - 1 ? Files.isRegularFile(file, NOFOLLOW_LINKS) : Files.isDirectory(file, NOFOLLOW_LINKS);
			if (!valid || !file.toRealPath().equals(file)) throw new IOException("Missing or non-local voice file");
		}
		var channel = Files.newByteChannel(file, READ, NOFOLLOW_LINKS);
		var in = new BufferedInputStream(Channels.newInputStream(channel));
		try {
			if (channel.size() > MAX_FILE) throw new IOException("Voice exceeds 32 MiB");
			in.mark(12);
			var header = ByteBuffer.wrap(in.readNBytes(12));
			if (header.remaining() != 12 || header.getInt(0) != 0x52494646 || header.getInt(8) != 0x57415645)
				throw new IOException("Expected RIFF/WAVE");
			in.reset();
			return AudioSystem.getAudioInputStream(in);
		} catch (IOException | UnsupportedAudioFileException | RuntimeException | Error failure) {
			in.close();
			throw failure;
		}
	}

	private synchronized Request next() throws InterruptedException {
		while (!closed && (current == null || paused)) {
			if (current != null) status = "paused";
			wait();
		}
		if (current != null) status = "loading";
		return current;
	}

	private void run() {
		try {
			for (Request request; (request = next()) != null;) {
				String result = "ended";
				try (var input = source.open(request.path)) {
					stream(request, input);
				} catch (LineUnavailableException | IllegalArgumentException | LinkageError e) {
					result = "error: audio output unavailable";
				} catch (UnsupportedAudioFileException e) {
					result = "error: unsupported WAV";
				} catch (IOException | RuntimeException e) {
					result = "error: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
				}
				synchronized (this) {
					// Identity also distinguishes a replay of the same pathname.
					if (current == request) {
						current = null;
						status = result;
					}
				}
			}
		} catch (InterruptedException interrupted) {
			close();
			Thread.currentThread().interrupt();
		}
	}

	private void stream(Request request, AudioInputStream input) throws IOException, LineUnavailableException, InterruptedException {
		var format = input.getFormat();
		int frame = format.getFrameSize(), bits = format.getSampleSizeInBits(), channels = format.getChannels();
		float rate = format.getSampleRate();
		boolean pcm = bits == 16 && !format.isBigEndian() && format.getEncoding().equals(AudioFormat.Encoding.PCM_SIGNED)
				|| bits == 8 && format.getEncoding().equals(AudioFormat.Encoding.PCM_UNSIGNED);
		if (!pcm || channels < 1 || channels > 2 || frame != channels * bits / 8
				|| !Float.isFinite(rate) || rate < 8000 || rate > 96000 || rate != format.getFrameRate())
			throw new IOException("Expected 8/16-bit mono or stereo PCM at 8–96 kHz");
		long frames = input.getFrameLength();
		if (frames <= 0 || frames > rate * 300 || frames > MAX_FILE / frame)
			throw new IOException("Invalid voice length or over five minutes");
		synchronized (this) {
			if (current != request) return;
		}
		// A 20 ms transfer and an 80 ms device buffer bound memory independently of clip length.
		byte[] buffer = new byte[(int)(rate / 50) * frame];
		try (var line = output.line(format)) {
			line.open(format, buffer.length * 4);
			try {
				pump(request, input, line, buffer, frame, frames);
			} finally {
				line.stop();
				line.flush();
			}
		}
	}

	private void pump(Request request, AudioInputStream input, SourceDataLine line, byte[] buffer, int frame, long frames)
			throws IOException, InterruptedException {
		boolean started = false;
		long sent = 0;
		int stalls = 0;
		while (true) {
			boolean hold;
			synchronized (this) {
				if (current != request) return;
				hold = paused;
			}
			if (hold) {
				if (started) line.stop();
				started = false;
				stalls = 0;
				synchronized (this) {
					while (current == request && paused) {
						status = "paused";
						wait();
					}
				}
				continue;
			}
			if (!started) {
				line.start();
				started = true;
				synchronized (this) {
					if (current != request) return;
					status = "playing";
				}
			}
			// Never call drain(), which can block cancellation or hang on a disconnected device.
			int free = line.available();
			if (sent == frames) {
				if (line.getLongFramePosition() >= sent || free >= line.getBufferSize()) return;
			} else if (free >= frame) {
				int count = (int)Math.min(frames - sent, Math.min(buffer.length, free) / frame);
				int n = input.read(buffer, 0, count * frame);
				if (n <= 0) throw new IOException("Truncated WAV data");
				synchronized (this) {
					if (current != request) return;
				}
				if (line.write(buffer, 0, n) != n) throw new IOException("Audio device stopped");
				sent += n / frame;
				stalls = 0;
				continue;
			}
			if (++stalls > 400) throw new IOException("Audio device stalled");
			synchronized (this) {
				if (current == request && !paused) wait(5);
			}
		}
	}
}
