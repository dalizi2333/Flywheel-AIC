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
	void residencySharesOnlyLiveModelsOnTheSameAdapter() {
		var first = SkinAsset.decode(fixture());
		var duplicate = SkinAsset.decode(fixture());
		var distinct = fixture();
		distinct[4] = 1;
		var other = SkinAsset.decode(distinct);
		int budget = first.encodedSize() + 2 * (HEADER - 4) + 2 * SkinResidency.BINDING_BYTES;
		var residency = new SkinResidency<Integer>(budget);
		assertTrue(residency.reserve(1, "tacz", first.palette(), first.icon(), first));
		assertFalse(residency.reserve(2, "other", duplicate.palette(), duplicate.icon(), duplicate));
		assertTrue(residency.reserve(2, "tacz", duplicate.palette(), duplicate.icon(), duplicate));
		assertSame(first, residency.model(2));
		assertTrue(residency.reserve(1, "tacz", duplicate.palette(), duplicate.icon(), duplicate));
		assertFalse(residency.reserve(1, "tacz", other.palette(), other.icon(), other));
		assertSame(first, residency.model(1));
		residency.remove(1);
		assertSame(first, residency.model(2));
		assertTrue(residency.reserve(2, "tacz", other.palette(), other.icon(), other));
		assertSame(other, residency.model(2));
		residency.remove(2);
		assertTrue(residency.reserve(3, "tacz", duplicate.palette(), duplicate.icon(), duplicate));
		assertSame(duplicate, residency.model(3));
		residency.clear();
		assertFalse(residency.contains(3));
		assertTrue(residency.reserve(3, "tacz", first.palette(), first.icon(), first));
		assertSame(first, residency.model(3));
	}

	@Test
	void textureOnlyBindingsCountDecodedAndUploadedPixels() {
		var image = new SkinPixels(1, 1, new int[1]);
		var residency = new SkinResidency<Integer>(SkinResidency.BINDING_BYTES + 8);
		assertFalse(residency.reserve(1, "avatar", image, image, null));
		assertTrue(residency.reserve(1, "avatar", image, null, null));
		assertNull(residency.model(1));
		assertFalse(residency.reserve(2, "avatar", image, null, null));
		residency.remove(1);
		assertTrue(residency.reserve(2, "avatar", image, null, null));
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
