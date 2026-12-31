package dev.flywheelui.web;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.Locale;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;

import org.graalvm.polyglot.Value;
import org.graalvm.polyglot.proxy.ProxyArray;

/**
 * Page-local pixels. The guest receives an opaque, read-only pair of natural dimensions.
 * Atlas keys retain only the identity token, never the decoded image or the source URL.
 */
final class Bitmap implements ProxyArray {
	private static final int MAX_ENCODED = 24 * 1024 * 1024;
	private static final int MAX_BYTES = 16 * 1024 * 1024;
	final BufferedImage pixels;
	final Object identity = new Object();

	Bitmap(BufferedImage pixels) {
		this.pixels = pixels;
	}

	static boolean allowed(int width, int height) {
		return width > 0 && height > 0 && width <= 8192 && height <= 8192 && (long) width * height <= 16L * 1024 * 1024;
	}

	static Bitmap decode(Value... args) {
		String source = args[0].asString();
		int comma = source.indexOf(',');
		if (comma < 0 || comma > 256 || source.length() > MAX_ENCODED) return null;
		String header = source.substring(0, comma).toLowerCase(Locale.ROOT);
		boolean base64 = header.endsWith(";base64");
		String format = switch (base64 ? header.substring(0, header.length() - 7) : header) {
			case "data:image/png" -> "png";
			case "data:image/jpeg", "data:image/jpg" -> "jpeg";
			default -> null;
		};
		if (format == null) return null;

		try {
			byte[] bytes = unpack(source, comma + 1, base64);
			if (bytes.length == 0 || bytes.length > MAX_BYTES) return null;
			// Never hand the source to a URL resolver or ImageIO's disk-backed cache.
			// Select the decoder by the allowed MIME type and check dimensions before allocation.
			try (var stream = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
				var candidates = ImageIO.getImageReadersByFormatName(format);
				if (!candidates.hasNext()) return null;
				var reader = candidates.next();
				try {
					reader.setInput(stream, true, true);
					int w = reader.getWidth(0), h = reader.getHeight(0);
					if (!allowed(w, h)) return null;
					return new Bitmap(reader.read(0));
				} finally {
					reader.dispose();
				}
			}
		} catch (IOException | RuntimeException malformed) {
			// ImageIO plug-ins can reject truncated or inconsistent streams with either kind of exception.
			return null;
		}
	}

	private static byte[] unpack(String source, int start, boolean base64) {
		byte[] data = new byte[source.length() - start];
		int n = 0;
		for (int i = start; i < source.length(); i++) {
			char c = source.charAt(i);
			if (c == '%') {
				c = (char) Integer.parseInt(source, i + 1, i + 3, 16);
				i += 2;
			} else if (c > 127) throw new IllegalArgumentException();
			if (!base64 || c != ' ' && c != '\n' && c != '\r' && c != '\t' && c != '\f') data[n++] = (byte) c;
		}
		if (n < data.length) data = java.util.Arrays.copyOf(data, n);
		return base64 ? Base64.getDecoder().decode(data) : data;
	}

	@Override
	public Object get(long index) {
		return switch ((int) index) {
			case 0 -> pixels.getWidth();
			case 1 -> pixels.getHeight();
			default -> throw new ArrayIndexOutOfBoundsException();
		};
	}

	@Override
	public void set(long index, Value value) {
		throw new UnsupportedOperationException();
	}

	@Override
	public long getSize() {
		return 2;
	}
}
