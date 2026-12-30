package dev.engine_room.flywheel.impl;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.engine_room.flywheel.api.skin.SkinAsset;

class ActorPartsTest {
	private static byte[] model(boolean pbr, String... names) {
		var out = ByteBuffer.allocate(16 * 1024);
		out.putInt(pbr ? 0x46575332 : 0x46575331);
		out.position(out.position() + 4 * (16 * 16 + 32 * 32));
		out.put((byte) names.length);
		for (String name : names) {
			var ascii = name.getBytes(StandardCharsets.US_ASCII);
			out.put((byte) ascii.length).put(ascii).putShort((short) 1);
			for (int i = 0; i < 4; i++) {
				out.putShort((short) -2048).putShort((short) 1024).putShort((short) 2048);
				out.putShort((short) 65535).putShort((short) 0);
			}
		}
		if (pbr) out.position(out.position() + 2 * 16 * 16 * 4);
		return Arrays.copyOf(out.array(), out.position());
	}

	@Test
	void authorOrderAndDataSurviveMultipleConsumers() {
		for (boolean pbr : new boolean[]{false, true}) {
			byte[] payload = model(pbr, "head", "armRight", "armLeft");
			var asset = SkinAsset.decode(payload);
			Arrays.fill(payload, (byte) 0);
			assertEquals(pbr, asset.material() != null);
			assertEquals(List.of("head", "armRight", "armLeft"), List.copyOf(asset.partNames()));
			assertThrows(UnsupportedOperationException.class, () -> asset.partNames().remove("head"));
			assertThrows(UnsupportedOperationException.class, () -> asset.partNames().clear());
			assertEquals(12, asset.vertexCount());
			assertNull(asset.part("Head"));
			for (String name : asset.partNames()) {
				var part = asset.part(name);
				assertEquals(4, part.vertexCount());
				part.write((x, y, z, u, v) -> assertArrayEquals(new float[]{-2, 1, 2, 1, 0}, new float[]{x, y, z, u, v}));
			}
		}
	}

	@Test
	void ambiguousAndUnsafeGroupNamesAreRejectedBeforeHostLookup() {
		assertThrows(IllegalArgumentException.class, () -> SkinAsset.decode(model(false, "blade", "blade")));
		assertThrows(IllegalArgumentException.class, () -> SkinAsset.decode(model(true, "head/arm")));
		assertThrows(IllegalArgumentException.class, () -> SkinAsset.decode(model(true, "")));
		assertThrows(IllegalArgumentException.class, () -> SkinAsset.decode(model(true, "b".repeat(65))));
		assertThrows(IllegalArgumentException.class, () -> SkinAsset.decode(model(false)));
	}
}
