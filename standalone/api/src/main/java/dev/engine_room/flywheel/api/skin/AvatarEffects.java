package dev.engine_room.flywheel.api.skin;

import java.io.DataInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/** Optional FWY2 data. The wire format contains only pixels, body-bone references and bounded numbers. */
public record AvatarEffects(SkinPixels normal, SkinPixels specular, List<Spring> springs, List<Motion> motions) {
	public enum Trigger { ALWAYS, IDLE, WALK, CROUCH, PREVIEW }

	/** Absolute Bedrock tip coordinates in pixels and a cone limit in degrees. */
	public record Spring(String bone, float x, float y, float z, float limit, float stiffness, float drag, float gravity) {}
	/** Additive local Euler amplitudes in degrees. Phase is measured in cycles. */
	public record Motion(String bone, Trigger trigger, int periodTicks, float phase, float x, float y, float z) {}

	public AvatarEffects {
		springs = List.copyOf(springs);
		motions = List.copyOf(motions);
	}

	public int textureBytes() {
		return normal == null ? 0 : normal.width() * normal.height() * 8;
	}

	static AvatarEffects read(DataInputStream in, SkinPixels base, Map<String, float[]> body) throws IOException {
		int flags = in.readUnsignedByte();
		if (flags == 0 || (flags & ~7) != 0) throw new IllegalArgumentException("Unsupported FWY2 fields");
		SkinPixels normal = null, specular = null;
		if ((flags & 1) != 0) {
			normal = SkinAsset.pixels(in, base.width(), base.height());
			specular = SkinAsset.pixels(in, base.width(), base.height());
		}
		var springs = new ArrayList<Spring>();
		var motions = new ArrayList<Motion>();
		var used = new HashSet<String>();
		if ((flags & 2) != 0) {
			for (int i = count(in); i > 0; --i) {
				String name = bone(in, body);
				if (!used.add(name)) throw new IllegalArgumentException("Duplicate spring");
				float x = value(in, -128, 128), y = value(in, -128, 128), z = value(in, -128, 128);
				var pivot = body.get(name);
				float dx = x - pivot[0], dy = y - pivot[1], dz = z - pivot[2];
				if (dx * dx + dy * dy + dz * dz <= 1e-8f * 256) throw new IllegalArgumentException("Degenerate spring");
				springs.add(new Spring(name, x, y, z, value(in, .01f, 80), value(in, 0, 10000),
						value(in, 0, 1000), value(in, 0, 1000)));
			}
		}
		used.clear();
		if ((flags & 4) != 0) {
			var triggers = Trigger.values();
			for (int i = count(in); i > 0; --i) {
				String name = bone(in, body);
				int when = in.readUnsignedByte(), period = in.readUnsignedShort();
				if (when >= triggers.length || period < 2 || period > 1200 || !used.add(name))
					throw new IllegalArgumentException("Invalid or repeated motion");
				float phase = value(in, 0, 1);
				if (phase == 1) throw new IllegalArgumentException("Noncanonical phase");
				motions.add(new Motion(name, triggers[when], period, phase, value(in, -45, 45),
						value(in, -45, 45), value(in, -45, 45)));
			}
		}
		return new AvatarEffects(normal, specular, springs, motions);
	}

	private static int count(DataInputStream in) throws IOException {
		int n = in.readUnsignedByte();
		if (n < 1 || n > 32) throw new IllegalArgumentException("Invalid FWY2 entry count");
		return n;
	}

	private static String bone(DataInputStream in, Map<String, float[]> body) throws IOException {
		int size = in.readUnsignedByte();
		if (size < 1 || size > 64) throw new IllegalArgumentException("Invalid bone reference");
		byte[] bytes = new byte[size];
		in.readFully(bytes);
		String name = new String(bytes, StandardCharsets.US_ASCII);
		if (!body.containsKey(name)) throw new IllegalArgumentException("Unknown FWY2 body bone");
		return name;
	}

	private static float value(DataInputStream in, float min, float max) throws IOException {
		float f = in.readFloat();
		if (!(f >= min && f <= max)) throw new IllegalArgumentException("Invalid FWY2 parameter");
		return f;
	}
}
