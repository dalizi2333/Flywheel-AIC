package dev.engine_room.flywheel.api.database;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * One selected local resource and its complete input closure. Never wrap a network payload,
 * session skin or downloaded server resource pack. Suppliers must be repeatable and worker-safe.
 * Names are logical paths, so moving an unchanged pack does not invalidate its products.
 */
public record PackSource(String id, String parser, String format, Map<String, Input> files, Compiler compiler) {
	public static final int MAX_BYTES = 96 << 20;
	private static final int MAX_FILES = 4096;

	@FunctionalInterface
	public interface Input {
		InputStream open() throws IOException;
	}

	@FunctionalInterface
	public interface Compiler {
		byte[] compile() throws IOException;
	}

	public PackSource {
		checkName(id);
		checkName(parser);
		checkName(format);
		if (files.isEmpty() || files.size() > MAX_FILES) throw new IllegalArgumentException("Invalid dependency count");
		files = Map.copyOf(files);
		files.keySet().forEach(PackSource::checkName);
		Objects.requireNonNull(compiler);
	}

	static void checkName(String name) {
		if (name.isBlank() || name.length() > 1024 || name.indexOf('\0') >= 0)
			throw new IllegalArgumentException("Invalid local asset key");
	}

	/** Hash file names and contents with unambiguous framing, including non-primary dependencies. */
	String fingerprint() throws IOException {
		var digest = sha256();
		var part = sha256();
		long size = 0;
		var buffer = new byte[32 << 10];
		for (var file : new TreeMap<>(files).entrySet()) {
			byte[] name = file.getKey().getBytes(StandardCharsets.UTF_8);
			digest.update(ByteBuffer.allocate(4).putInt(name.length).array());
			digest.update(name);
			try (var stream = file.getValue().open()) {
				if (stream == null) throw new IOException("Missing pack input");
				for (int count; (count = stream.read(buffer)) >= 0;) {
					if (Thread.currentThread().isInterrupted()) throw new IOException("Pack scan interrupted");
					if ((size += count) > MAX_BYTES) throw new IOException("Local inputs exceed the per-asset budget");
					part.update(buffer, 0, count);
				}
			}
			digest.update(part.digest());
		}
		return HexFormat.of().formatHex(digest.digest());
	}

	byte[] build(String expected) throws IOException {
		var result = compiler.compile();
		if (result == null || result.length < 1 || result.length > MAX_BYTES)
			throw new IOException("Invalid local compiler output size");
		if (!fingerprint().equals(expected)) throw new IOException("Local resource changed during compilation");
		return result;
	}

	static String hash(byte[] bytes) {
		return HexFormat.of().formatHex(sha256().digest(bytes));
	}

	private static MessageDigest sha256() {
		try {
			return MessageDigest.getInstance("SHA-256");
		} catch (NoSuchAlgorithmException impossible) {
			throw new AssertionError(impossible);
		}
	}
}
