package dev.engine_room.flywheel.api.skin;

import java.nio.ByteBuffer;
import java.util.Arrays;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SkinAssetTest {
	private static final int HEADER = 4 + 4 * (16 * 16 + 32 * 32);

	private byte[] fixture() {
		var buf = ByteBuffer.allocate(HEADER + 45);
		buf.putInt(0x46575331).position(HEADER);
		buf.put((byte) 1).put((byte) 1).put((byte) 'a').putShort((short) 1);
		buf.putShort((short) -1024).putShort((short) 512).putShort((short) 0).putInt(65535);
		return buf.array();
	}

	@Test
	void roundTrip() {
		var bytes = fixture();
		var model = SkinAsset.decode(bytes);
		assertArrayEquals(bytes, model.encoded());
		bytes[0] = 0;
		assertEquals(0x46, model.encoded()[0]);
		assertEquals(4, model.vertexCount());
		var vertices = new java.util.ArrayList<float[]>();
		model.part("a").write((x, y, z, u, v) -> vertices.add(new float[]{x, y, z, u, v}));
		assertArrayEquals(new float[]{-1, .5f, 0, 0, 1}, vertices.getFirst());
	}

	@Test
	void rejectsMalformedAssets() {
		var bytes = fixture();
		for (int n : new int[]{0, HEADER, bytes.length - 1, bytes.length + 1, SkinAsset.MAX_BYTES + 1})
			assertThrows(IllegalArgumentException.class, () -> SkinAsset.decode(Arrays.copyOf(bytes, n)));
		for (int i : new int[]{0, HEADER, HEADER + 1, HEADER + 2, HEADER + 3, HEADER + 5}) {
			byte[] bad = fixture();
			bad[i] = 0x7f;
			assertThrows(IllegalArgumentException.class, () -> SkinAsset.decode(bad));
		}
	}
}
