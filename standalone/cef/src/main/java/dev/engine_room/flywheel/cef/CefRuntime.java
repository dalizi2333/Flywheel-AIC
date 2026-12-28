package dev.engine_room.flywheel.cef;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import com.google.gson.Gson;

import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;
import static java.nio.file.StandardOpenOption.*;

/** Resolves one known JCEF build. Never accepts a digest supplied by a download mirror. */
public final class CefRuntime {
	static final String REV = "8ea7ae14ab176a7064134f9e0cc3e0d20e60619e";
	private static final String RELEASE = "https://github.com/Keksuccino/jcef-rinku/releases/download/java-cef-" + REV + "/";
	private static final Map<String,String> PINS = Map.of(
			"windows_amd64", "4dd4d1a88ae98a99a5b03c419d6cfb53d9d714de79786967aa18068eabcee0ba",
			"linux_amd64", "135ad8eba19d02529bcd2032a8ebb3ad013699185c4ea0a2f6e5b9ed9cb48cf7",
			"linux_arm64", "7d6e091a5047232d2a61a08b9d5fe93bf6975027e1596eb7b9040bb3aa2b756b",
			"macos_amd64", "a13308bc0d34185a4f80c8050cc7d7b3fb7f6ba0aedba81111f25082a22ed74a",
			"macos_arm64", "d012e29dd67660c8f34a98924d563104250e4bc19867c082b9ab94b0599ceadf");
	private static final long MAX_BYTES = 512L << 20;

	public enum Phase { IDLE, CHECKING, WAITING, DOWNLOADING, VERIFYING, EXTRACTING, INSTALLED, FALLBACK }
	public record Progress(Phase phase, long received, long total, String detail) {}
	public record Result(Path directory, String diagnostic) {
		public boolean installed() { return directory != null; }
	}

	private record Entry(String path, long size, String sha256) {}
	private record Manifest(String java_cef_commit, String target, List<Entry> runtime_files) {}

	private final Path cache, bundle;
	private final String platform, pin;
	private final List<URI> endpoints;
	private volatile Progress progress = new Progress(Phase.IDLE, 0, 0, "");
	private CompletableFuture<Result> running;

	/** A bundled archive is optional. Mirrors are HTTPS directory URLs, tried before GitHub. */
	public CefRuntime(Path cache, Path bundle, boolean offline, List<URI> mirrors) {
		this.cache = cache.toAbsolutePath().normalize();
		this.bundle = bundle;
		platform = target(System.getProperty("os.name"), System.getProperty("os.arch"));
		pin = PINS.get(platform);
		endpoints = new ArrayList<>();
		if (!offline) {
			for (URI mirror : mirrors) {
				if (!"https".equalsIgnoreCase(mirror.getScheme()) || !mirror.getPath().endsWith("/"))
					throw new IllegalArgumentException("Expected an HTTPS mirror directory");
				endpoints.add(mirror.resolve(platform + ".tar.gz"));
			}
			endpoints.add(URI.create(RELEASE + platform + ".tar.gz"));
		}
	}

	// Package-private fixtures exercise the real installer against a loopback server.
	CefRuntime(Path cache, String platform, String pin, List<URI> endpoints) {
		this.cache = cache;
		this.platform = platform;
		this.pin = pin;
		this.endpoints = List.copyOf(endpoints);
		bundle = null;
	}

	static String target(String os, String cpu) {
		os = os.toLowerCase(Locale.ROOT);
		String family = os.startsWith("windows") ? "windows" : os.equals("linux") ? "linux"
				: os.startsWith("mac") || os.equals("darwin") ? "macos" : "unknown";
		return family + "_" + switch (cpu.toLowerCase(Locale.ROOT)) {
			case "amd64", "x86_64" -> "amd64";
			case "aarch64", "arm64" -> "arm64";
			default -> "unknown";
		};
	}

	public Progress progress() { return progress; }

	/** Coalesce current callers. A later call rechecks the cache and can recover from failure. */
	public synchronized CompletableFuture<Result> prepare() {
		if (running != null && !running.isDone()) return running.copy();
		var future = new CompletableFuture<Result>();
		running = future;
		Thread.ofVirtual().name("aic-cef-installer").start(() -> {
			try {
				if (pin == null) throw new IOException("Unsupported JCEF target " + platform);
				Path path = resolve();
				status(Phase.INSTALLED, platform);
				future.complete(new Result(path, ""));
			} catch (Exception failure) {
				if (failure instanceof InterruptedException) Thread.currentThread().interrupt();
				status(Phase.FALLBACK, failure.toString());
				future.complete(new Result(null, failure.toString()));
			}
		});
		return future.copy();
	}

	private void status(Phase phase, String detail) {
		progress = new Progress(phase, 0, 0, detail);
	}

	private Path resolve() throws IOException, InterruptedException {
		Path parent = Files.createDirectories(cache.resolve(platform));
		Path dest = parent.resolve(REV);
		long deadline = System.nanoTime() + TimeUnit.MINUTES.toNanos(5);
		try (var channel = FileChannel.open(parent.resolve(REV + ".lock"), CREATE, WRITE)) {
			while (true) {
				FileLock lock;
				try { lock = channel.tryLock(); }
				catch (OverlappingFileLockException busy) { lock = null; }
				if (lock != null) {
					try (var acquired = lock) {
						status(Phase.CHECKING, platform);
						if (valid(dest)) return dest;
						return install(parent, dest);
					}
				}
				status(Phase.WAITING, "Another process is installing JCEF");
				if (System.nanoTime() > deadline) throw new IOException("Runtime lock timeout");
				Thread.sleep(150);
			}
		}
	}

	private Path install(Path parent, Path dest) throws IOException, InterruptedException {
		Path stage = Files.createTempDirectory(parent, ".install-");
		try {
			Path archive = stage.resolve("runtime.tar.gz");
			obtain(archive);
			status(Phase.EXTRACTING, platform);
			var tar = new ProcessBuilder("tar", "-xzf", archive.toString(), "-C", stage.toString())
					.redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
			try {
				if (!tar.waitFor(120, TimeUnit.SECONDS) || tar.exitValue() != 0) throw new IOException("tar extraction failed");
			} finally {
				if (tar.isAlive()) tar.destroyForcibly();
			}
			Path root = stage.resolve(platform);
			Path manifest = root.resolve("DISTRIBUTION-MANIFEST.json");
			Files.writeString(root.resolve(".aic-complete"), pin + " " + hash(manifest), CREATE_NEW);
			if (!valid(root)) throw new IOException("Incomplete or mismatched JCEF runtime");
			// Never overwrite a directory that another process might have mapped.
			if (Files.exists(dest)) Files.move(dest, parent.resolve(REV + ".broken-" + UUID.randomUUID()), ATOMIC_MOVE);
			return Files.move(root, dest, ATOMIC_MOVE);
		} finally {
			try (var paths = Files.walk(stage)) {
				for (var path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
			} catch (IOException ignored) {
				// A stale staging directory is never a candidate for a cache hit.
			}
		}
	}

	private void obtain(Path output) throws IOException, InterruptedException {
		String reason = "offline and no matching runtime";
		if (bundle != null) {
			status(Phase.VERIFYING, "bundled runtime");
			try {
				if (Files.size(bundle) <= MAX_BYTES) {
					Files.copy(bundle, output);
					if (pin.equals(hash(output))) return;
				}
				reason = "bundled runtime digest mismatch";
			} catch (IOException e) { reason = e.toString(); }
		}
		for (int round = 0; round < 2 && !endpoints.isEmpty(); round++) {
			if (round > 0) Thread.sleep(500);
			for (URI endpoint : endpoints) {
				try {
					download(endpoint, output);
					status(Phase.VERIFYING, endpoint.getHost());
					if (pin.equals(hash(output))) return;
					reason = "archive digest mismatch";
				} catch (IOException e) { reason = e.toString(); }
			}
		}
		throw new IOException("No usable " + platform + " runtime: " + reason);
	}

	private void download(URI uri, Path output) throws IOException {
		status(Phase.DOWNLOADING, uri.getHost());
		var connection = (HttpURLConnection) uri.toURL().openConnection();
		connection.setConnectTimeout(10000);
		connection.setReadTimeout(20000);
		connection.setUseCaches(false);
		try {
			int code = connection.getResponseCode();
			if (code != 200) throw new IOException("HTTP " + code + " from " + uri.getHost());
			long length = connection.getContentLengthLong();
			if (length > MAX_BYTES) throw new IOException("Archive too large");
			long received = 0;
			long deadline = System.nanoTime() + TimeUnit.MINUTES.toNanos(3);
			try (var input = connection.getInputStream(); var file = Files.newOutputStream(output)) {
				byte[] block = new byte[65536];
				for (int count; (count = input.read(block)) != -1;) {
					received += count;
					if (received > MAX_BYTES || System.nanoTime() > deadline) throw new IOException("Download limit exceeded");
					file.write(block, 0, count);
					progress = new Progress(Phase.DOWNLOADING, received, length, uri.getHost());
				}
			}
			if (length >= 0 && received != length) throw new IOException("Truncated archive");
		} finally {
			connection.disconnect();
		}
	}

	private boolean valid(Path root) {
		try {
			Path manifest = root.resolve("DISTRIBUTION-MANIFEST.json");
			if (!Files.isRegularFile(manifest) || !Files.readString(root.resolve(".aic-complete")).equals(pin + " " + hash(manifest))) return false;
			var metadata = new Gson().fromJson(Files.readString(manifest), Manifest.class);
			if (!REV.equals(metadata.java_cef_commit) || !platform.equals(metadata.target)
					|| metadata.runtime_files.isEmpty()) return false;
			Path realRoot = root.toRealPath();
			for (var entry : metadata.runtime_files) {
				Path file = realRoot.resolve(entry.path).normalize();
				if (!file.startsWith(realRoot) || !file.toRealPath().startsWith(realRoot) || !Files.isRegularFile(file)
						|| Files.size(file) != entry.size || !hash(file).equals(entry.sha256)) return false;
			}
			return true;
		} catch (IOException | RuntimeException broken) {
			return false;
		}
	}

	static String hash(Path file) throws IOException {
		try {
			var digest = MessageDigest.getInstance("SHA-256");
			try (InputStream in = new DigestInputStream(Files.newInputStream(file), digest)) {
				in.transferTo(OutputStream.nullOutputStream());
			}
			return HexFormat.of().formatHex(digest.digest());
		} catch (NoSuchAlgorithmException impossible) {
			throw new AssertionError(impossible);
		}
	}
}
