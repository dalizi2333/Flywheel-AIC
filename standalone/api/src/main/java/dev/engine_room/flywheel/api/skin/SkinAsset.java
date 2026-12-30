package dev.engine_room.flywheel.api.skin;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collections;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Bounded immutable FWS1/FWS2 display mesh or FWY1/FWY2 avatar. No format accepts executable
 * data, external paths, custom shaders or arbitrary JSON.
 */
public final class SkinAsset {
	public static final int MAX_BYTES = 180224;
	private static final int MAX_QUADS = 4096;
	private final byte[] bytes;
	private final String digest;
	private final SkinPixels palette;
	private final SkinPixels icon;
	private final ItemMaterial material;
	private final int avatarOffset;
	private final AvatarEffects effects;
	private final Map<String, Part> parts = new LinkedHashMap<>();
	private int vertices;

	public static SkinAsset verified(byte[] bytes, String digest) {
		return decode(bytes, Objects.requireNonNull(digest));
	}

	private static String sha256(byte[] bytes) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
		} catch (NoSuchAlgorithmException impossible) {
			throw new AssertionError(impossible);
		}
	}

	public static SkinAsset decode(byte[] source) {
		return decode(source, null);
	}

	private static SkinAsset decode(byte[] source, String expectedDigest) {
		if (source.length > MAX_BYTES) throw new IllegalArgumentException("Skin asset too large");
		try {
			return new SkinAsset(source.clone(), expectedDigest);
		} catch (IOException failure) {
			throw new IllegalArgumentException("Truncated skin asset", failure);
		}
	}

	private SkinAsset(byte[] source, String expectedDigest) throws IOException {
		bytes = source;
		digest = sha256(bytes);
		if (expectedDigest != null && !digest.equals(expectedDigest)) throw new IllegalArgumentException("Skin digest mismatch");
		var in = new DataInputStream(new ByteArrayInputStream(source));
		int magic = in.readInt();
		if (magic == 0x46575931 || magic == 0x46575932) {
			palette = pixels(in, in.readUnsignedShort(), in.readUnsignedShort());
			icon = null;
			material = null;
			avatarOffset = bytes.length - in.available();
			effects = new AvatarGeometry(bytes, avatarOffset, palette).validate(magic == 0x46575932);
			return;
		}
		if (magic != 0x46575331 && magic != 0x46575332)
			throw new IllegalArgumentException("Expected FWS1, FWS2, FWY1 or FWY2");
		effects = null;
		avatarOffset = 0;
		palette = pixels(in, 16, 16);
		icon = pixels(in, 32, 32);
		int count = in.readUnsignedByte();
		if (count < 1 || count > 32) throw new IllegalArgumentException("Invalid part count");
		for (int i = 0; i < count; i++) {
			int length = in.readUnsignedByte();
			if (length == 0 || length > 64) throw new IllegalArgumentException("Invalid part name length");
			var name = new String(in.readNBytes(length), StandardCharsets.US_ASCII);
			if (!name.matches("[A-Za-z0-9_.-]+") || parts.containsKey(name))
				throw new IllegalArgumentException("Invalid or repeated skin part");
			int size = in.readUnsignedShort() * 4;
			vertices += size;
			if (size == 0 || vertices > MAX_QUADS * 4) throw new IllegalArgumentException("Invalid quad count");
			int offset = source.length - in.available();
			for (int v = 0; v < size; v++) {
				for (int axis = 0; axis < 3; axis++) {
					if (Math.abs((int) in.readShort()) > 2048) throw new IllegalArgumentException("Vertex outside skin bounds");
				}
				in.readInt(); // two normalized UV coordinates
			}
			parts.put(name, new Part(source, offset, size));
		}
		material = magic == 0x46575332 ? new ItemMaterial(pixels(in, 16, 16), pixels(in, 16, 16)) : null;
		if (in.available() != 0) throw new IllegalArgumentException("Trailing bytes in skin");
	}

	/** Linear ARGB8 LabPBR maps sharing the rigid mesh's 16 by 16 albedo UVs. */
	public record ItemMaterial(SkinPixels normal, SkinPixels specular) {
		public ItemMaterial {
			if (normal.width() != 16 || normal.height() != 16 || specular.width() != 16 || specular.height() != 16)
				throw new IllegalArgumentException("Expected two 16x16 item material maps");
		}
	}

	/** Only FWS2 carries a complete pair. A null value preserves the host's material defaults. */
	public ItemMaterial material() { return material; }

	static SkinPixels pixels(DataInputStream in, int width, int height) throws IOException {
		int count = SkinPixels.pixelCount(width, height);
		if (in.available() < count * 4) throw new IllegalArgumentException("Truncated skin pixels");
		int[] values = new int[count];
		for (int i = 0; i < values.length; i++) values[i] = in.readInt();
		return new SkinPixels(width, height, values);
	}

	public record Avatar(String bodyJson, String armJson, float widthScale, float heightScale) {}

	public boolean isAvatar() { return avatarOffset != 0; }

	/** Only FWY2 carries typed effects. Legacy avatars and rigid items return null. */
	public AvatarEffects effects() { return effects; }

	/** Expand on the model worker. The connection cache retains only the validated binary and pixels. */
	public Avatar avatar() {
		if (!isAvatar()) return null;
		try {
			return new AvatarGeometry(bytes, avatarOffset, palette).expand();
		} catch (IOException impossible) {
			throw new AssertionError("Validated avatar was truncated", impossible);
		}
	}

	public byte[] encoded() { return bytes.clone(); }
	public int encodedSize() { return bytes.length; }
	public String digest() { return digest; }
	public SkinPixels palette() { return palette; }
	public SkinPixels icon() { return icon; }
	public int partCount() { return parts.size(); }
	public int vertexCount() { return vertices; }
	/** Immutable, in the order the author supplied. */
	public Set<String> partNames() { return Collections.unmodifiableSet(parts.keySet()); }
	public Part part(String name) { return parts.get(name); }

	@FunctionalInterface
	public interface VertexWriter {
		void vertex(float x, float y, float z, float u, float v);
	}

	/** One contiguous range of quads. Decode once during VBO construction. */
	public static final class Part {
		private final byte[] source;
		private final int offset;
		private final int count;

		private Part(byte[] source, int offset, int count) {
			this.source = source;
			this.offset = offset;
			this.count = count;
		}

		public int vertexCount() { return count; }

		public void write(VertexWriter out) {
			var data = java.nio.ByteBuffer.wrap(source, offset, count * 10);
			for (int v = 0; v < count; v++) {
				out.vertex(data.getShort() / 1024f, data.getShort() / 1024f, data.getShort() / 1024f,
						Short.toUnsignedInt(data.getShort()) / 65535f, Short.toUnsignedInt(data.getShort()) / 65535f);
			}
		}
	}
}
