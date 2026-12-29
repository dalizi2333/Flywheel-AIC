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
		assertFalse(model.isAvatar());
		assertNull(model.avatar());
		assertNull(model.material());
		assertArrayEquals(bytes, model.encoded());
		bytes[0] = 0;
		assertEquals(0x46, model.encoded()[0]);
		assertEquals(4, model.vertexCount());
		var vertices = new java.util.ArrayList<float[]>();
		model.part("a").write((x, y, z, u, v) -> vertices.add(new float[]{x, y, z, u, v}));
		assertArrayEquals(new float[]{-1, .5f, 0, 0, 1}, vertices.getFirst());
	}

	@Test
	void itemMaterialHasTwoAtomicMapsAndCountsAgainstBothBudgets() {
		var original = fixture();
		var data = ByteBuffer.allocate(original.length + 2048).put(original).putInt(0, 0x46575332);
		for (int i = 0; i < 256; i++) data.putInt(0xff8080ff);
		for (int i = 0; i < 256; i++) data.putInt(0x30abe700 + i);
		var bytes = data.array();
		var model = SkinAsset.decode(bytes);
		assertFalse(model.isAvatar());
		assertNull(model.effects());
		assertEquals(4, model.part("a").vertexCount());
		assertEquals(0xff8080ff, model.material().normal().argb(0, 0));
		assertEquals(0x30abe7ff, model.material().specular().argb(15, 15));
		assertEquals(bytes.length + HEADER - 4 + 2048, SkinResidency.payload(model.palette(), model.icon(), model));
		int budget = bytes.length + 2 * (HEADER - 4 + 2048) + SkinResidency.BINDING_BYTES;
		assertFalse(new SkinResidency<Integer>(budget - 1).reserve(1, "guns", model.palette(), model.icon(), model));
		assertTrue(new SkinResidency<Integer>(budget).reserve(1, "guns", model.palette(), model.icon(), model));
		for (int cut : new int[]{original.length, original.length + 1024, bytes.length - 1, bytes.length + 1})
			assertThrows(IllegalArgumentException.class, () -> SkinAsset.decode(Arrays.copyOf(bytes, cut)));
		bytes[bytes.length - 1] = 1;
		assertThrows(IllegalArgumentException.class, () -> SkinAsset.verified(bytes, model.digest()));
		assertEquals(0x30abe7ff, model.material().specular().argb(15, 15));
		bytes[3] = '1';
		assertThrows(IllegalArgumentException.class, () -> SkinAsset.decode(bytes));
	}

	@Test
	void changingOnlySpecularDoesNotAliasTheOriginalItem() {
		var original = fixture();
		var bytes = ByteBuffer.allocate(original.length + 2048).put(original).putInt(0, 0x46575332).array();
		var matte = SkinAsset.decode(bytes);
		var duplicate = SkinAsset.decode(bytes);
		bytes[original.length + 1024 + 1] = (byte) 255;
		var polished = SkinAsset.decode(bytes);
		assertNotEquals(matte.digest(), polished.digest());
		assertEquals(0, matte.material().specular().argb(0, 0));
		assertEquals(0x00ff0000, polished.material().specular().argb(0, 0));

		int oneModel = bytes.length + 2 * (HEADER - 4 + 2048);
		var pool = new SkinResidency<Integer>(oneModel + 2 * SkinResidency.BINDING_BYTES);
		pool.grant(1, "guns", matte);
		assertSame(matte, pool.canonical("guns", duplicate));
		assertSame(polished, pool.canonical("guns", polished));
		assertTrue(pool.reserve(1, "guns", matte.palette(), matte.icon(), matte));
		assertTrue(pool.reserve(2, "guns", duplicate.palette(), duplicate.icon(), duplicate));
		assertFalse(pool.reserve(1, "guns", polished.palette(), polished.icon(), polished));
		assertSame(matte, pool.model(1));
		pool.remove(2);
		pool.grant(1, "guns", polished);
		assertNull(pool.lookup("guns", matte.digest()));
		assertTrue(pool.reserve(1, "guns", polished.palette(), polished.icon(), polished));
		assertSame(polished, pool.model(1));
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
	void referencesSeeQueuedGrantsButNotRetiringResources() {
		var pool = new SkinResidency<Integer>(1 << 20);
		var first = SkinAsset.decode(fixture());
		var copy = SkinAsset.verified(fixture(), first.digest());
		var digest = first.digest();
		assertEquals(64, digest.length());
		assertThrows(IllegalArgumentException.class, () -> SkinAsset.verified(fixture(), "0".repeat(64)));
		pool.grant(1, "guns", first);
		assertSame(first, pool.lookup("guns", digest));
		assertSame(first, pool.canonical("guns", copy));
		assertNull(pool.lookup("avatar", digest));
		assertNull(pool.lookup("guns", "0".repeat(64)));
		pool.grant(2, "guns", first);
		pool.grant(2, "guns", first);
		pool.withdraw(1);
		assertSame(first, pool.lookup("guns", digest));
		assertTrue(pool.reserve(2, "guns", first.palette(), first.icon(), first));
		pool.withdraw(2);
		assertTrue(pool.contains(2));
		assertNull(pool.lookup("guns", digest));
		pool.remove(2);
		assertSame(copy, pool.canonical("guns", copy));
		pool.grant(1, "guns", copy);
		pool.clear();
		assertNull(pool.lookup("guns", digest));
	}

	@Test
	void replacementAndCancellationRetireQueuedModels() {
		var pool = new SkinResidency<Integer>(1);
		var first = SkinAsset.decode(fixture());
		var bytes = fixture();
		bytes[4] = 1;
		var second = SkinAsset.decode(bytes);
		pool.grant(1, "guns", first);
		pool.grant(1, "guns", second);
		assertNull(pool.lookup("guns", first.digest()));
		assertFalse(pool.reserve(1, "guns", second.palette(), second.icon(), second));
		pool.withdraw(1);
		assertNull(pool.lookup("guns", second.digest()));
		assertSame(first, pool.canonical("guns", first));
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
