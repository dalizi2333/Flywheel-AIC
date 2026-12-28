package dev.engine_room.flywheel.api.skin;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.regex.Pattern;

/**
 * FWY1 and FWY2, big endian. After the u16 texture dimensions and packed ARGB8 pixels come two
 * f32 scales and two skeletons (body, arms). Each starts with a u16 bone count.
 * Bones are parent-first: u8 name length, ASCII name, u16 parent (one-based, zero root),
 * f32x3 pivot, u16 cube count. Cubes contain f32x3 origin and size, a u8 face mask,
 * optional f32x3 pivot and Euler angles (bit 6), then a u16 x,y,w,h per enabled face.
 */
final class AvatarGeometry {
	private static final String[] FACES = {"north", "south", "west", "east", "up", "down"};
	private static final int[] PLANE_FACES = {0x0c, 0x30, 0x03};
	private static final Pattern NAME = Pattern.compile("[A-Za-z_][A-Za-z0-9_]{0,63}");
	private final DataInputStream in;
	private final SkinPixels texture;
	private int bones, cubes, quads;
	private StringBuilder json;
	private HashMap<String, float[]> pivots;

	AvatarGeometry(byte[] bytes, int offset, SkinPixels texture) {
		this.in = new DataInputStream(new ByteArrayInputStream(bytes, offset, bytes.length - offset));
		this.texture = texture;
	}

	AvatarEffects validate(boolean advanced) throws IOException {
		if (advanced) pivots = new HashMap<>();
		read(false);
		var effects = advanced ? AvatarEffects.read(in, texture, pivots) : null;
		if (in.available() != 0) throw new IllegalArgumentException("Trailing avatar bytes");
		return effects;
	}

	SkinAsset.Avatar expand() throws IOException {
		return read(true);
	}

	// Expansion only runs against previously validated immutable bytes. Never decode textures again.
	private SkinAsset.Avatar read(boolean expand) throws IOException {
		if (expand) json = new StringBuilder();
		float width = scalar(.25f, 4), height = scalar(.25f, 4);
		String body = skeleton("main");
		String arm = skeleton("arm");
		return expand ? new SkinAsset.Avatar(body, arm, width, height) : null;
	}

	private String skeleton(String id) throws IOException {
		int count = in.readUnsignedShort(), start = cubes;
		bones += count;
		if (count == 0 || bones > 256) throw new IllegalArgumentException("Invalid avatar bone count");
		if (json != null) {
			json.setLength(0);
			json.append("{\"format_version\":\"1.12.0\",\"minecraft:geometry\":[{\"description\":{")
					.append("\"identifier\":\"geometry.flywheel.").append(id)
					.append("\",\"texture_width\":").append(texture.width())
					.append(",\"texture_height\":").append(texture.height()).append("},\"bones\":[");
		}
		var seen = new HashSet<String>();
		var names = new String[count + 1];
		var depths = new int[count + 1];
		for (int i = 1; i <= count; i++) {
			int length = in.readUnsignedByte();
			if (length == 0 || length > 64) throw new IllegalArgumentException("Invalid avatar name length");
			byte[] name = new byte[length];
			in.readFully(name);
			names[i] = new String(name, StandardCharsets.US_ASCII);
			if (!NAME.matcher(names[i]).matches() || !seen.add(names[i]))
				throw new IllegalArgumentException("Invalid or duplicate avatar bone");
			int parent = in.readUnsignedShort();
			if (parent >= i || depths[parent] >= 32) throw new IllegalArgumentException("Invalid avatar hierarchy");
			depths[i] = depths[parent] + 1;
			if (json != null) {
				if (i > 1) json.append(',');
				json.append("{\"name\":\"").append(names[i]).append('"');
				if (parent != 0) json.append(",\"parent\":\"").append(names[parent]).append('"');
				json.append(",\"pivot\":");
			}
			var pivot = vector(-128, 128);
			if (pivots != null && "main".equals(id)) pivots.put(names[i], pivot);
			int size = in.readUnsignedShort();
			cubes += size;
			if (cubes > 680) throw new IllegalArgumentException("Too many avatar cubes");
			if (json != null) json.append(",\"cubes\":[");
			for (int j = 0; j < size; j++) {
				if (json != null && j > 0) json.append(',');
				cube();
			}
			if (json != null) json.append("]}");
		}
		if (cubes == start) throw new IllegalArgumentException("Empty avatar skeleton");
		return json == null ? null : json.append("]}]}").toString();
	}

	private void cube() throws IOException {
		if (json != null) json.append("{\"origin\":");
		float[] origin = vector(-128, 128);
		if (json != null) json.append(",\"size\":");
		float[] size = vector(0, 64);
		int flags = in.readUnsignedByte(), faces = flags & 63, allowed = 63;
		for (int i = 0; i < 3; i++) {
			// A zero-thickness card may only expose faces normal to its flat axis.
			if (size[i] == 0) allowed &= PLANE_FACES[i];
			else if (size[i] < 1f / 1024 || (double) origin[i] + size[i] > 128)
				throw new IllegalArgumentException("Invalid avatar extent");
		}
		quads += Integer.bitCount(faces);
		if (flags >= 128 || faces == 0 || (faces & ~allowed) != 0 || quads > 4096)
			throw new IllegalArgumentException("Invalid avatar faces");
		if ((flags & 64) != 0) {
			if (json != null) json.append(",\"pivot\":");
			vector(-128, 128);
			if (json != null) json.append(",\"rotation\":");
			vector(-360, 360);
		}
		if (json != null) json.append(",\"uv\":{");
		boolean first = true;
		for (int i = 0; i < FACES.length; i++) {
			if ((faces & (1 << i)) == 0) continue;
			int x = in.readUnsignedShort(), y = in.readUnsignedShort();
			int w = in.readUnsignedShort(), h = in.readUnsignedShort();
			if (w == 0 || h == 0 || x + w > texture.width() || y + h > texture.height())
				throw new IllegalArgumentException("Avatar UV outside texture");
			if (json != null) {
				if (!first) json.append(',');
				json.append('"').append(FACES[i]).append("\":{\"uv\":[").append(x).append(',').append(y)
						.append("],\"uv_size\":[").append(w).append(',').append(h).append("]}");
			}
			first = false;
		}
		if (json != null) json.append("}}");
	}

	private float[] vector(float min, float max) throws IOException {
		float x = scalar(min, max), y = scalar(min, max), z = scalar(min, max);
		if (json != null) json.append('[').append(x).append(',').append(y).append(',').append(z).append(']');
		return new float[]{x, y, z};
	}

	private float scalar(float min, float max) throws IOException {
		float value = in.readFloat();
		if (!Float.isFinite(value) || value < min || value > max)
			throw new IllegalArgumentException("Invalid avatar coordinate or scale");
		return value;
	}
}
