package dev.engine_room.flywheel.api.skin;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AvatarGeometryTest {
	private static final int WIDTH = 4, SCALE = 12, BODY = 20;
	// The first two bones in the default fixture have two-character names.
	private static final int ROOT = BODY + 2, CHILD = ROOT + 19, CUBE = CHILD + 19;
	private static final int FACES = CUBE + 24, UV = FACES + 1 + 24;

	private static byte[] fixture(int bones, int cubes, boolean chain) {
		var b = ByteBuffer.allocate(SkinAsset.MAX_BYTES);
		b.putInt(0x46575931).putShort((short) 1).putShort((short) 1).putInt(0xff11aabb);
		b.putFloat(.75f).putFloat(1.25f).putShort((short) bones);
		for (int i = 0; i < bones; i++) bone(b, "B" + i, chain ? i : 0, i == bones - 1 ? cubes : 0);
		b.putShort((short) 1);
		bone(b, "Arm", 0, 1);
		return Arrays.copyOf(b.array(), b.position());
	}

	private static void bone(ByteBuffer b, String name, int parent, int count) {
		b.put((byte) name.length()).put(name.getBytes(StandardCharsets.US_ASCII)).putShort((short) parent);
		b.putFloat(0).putFloat(2).putFloat(0).putShort((short) count);
		for (int i = 0; i < count; i++) {
			b.putFloat(-1).putFloat(0).putFloat(0);
			b.putFloat(2).putFloat(3).putFloat(0); // A rotated card with only its north face.
			b.put((byte) 65).putFloat(0).putFloat(0).putFloat(0).putFloat(0).putFloat(0).putFloat(-15);
			b.putShort((short) 0).putShort((short) 0).putShort((short) 1).putShort((short) 1);
		}
	}

	@Test
	void validatedAvatarExpandsOnlyToLocalBedrockFields() {
		byte[] bytes = fixture(2, 1, true);
		var model = SkinAsset.decode(bytes);
		assertTrue(model.isAvatar());
		assertNull(model.icon());
		assertEquals(0, model.vertexCount());
		assertEquals(0, model.partCount());
		assertEquals(0xff11aabb, model.palette().argb(0, 0));
		assertArrayEquals(bytes, model.encoded());
		var verified = SkinAsset.verified(bytes, model.digest());
		Arrays.fill(bytes, (byte) 0);
		var avatar = model.avatar();
		assertEquals(verified.avatar(), avatar);
		assertEquals(.75f, avatar.widthScale());
		assertEquals(1.25f, avatar.heightScale());
		assertTrue(avatar.bodyJson().contains("\"name\":\"B1\",\"parent\":\"B0\""));
		assertTrue(avatar.bodyJson().contains("\"rotation\":[0.0,0.0,-15.0]"));
		assertTrue(avatar.bodyJson().contains("\"north\":{\"uv\":[0,0],\"uv_size\":[1,1]}"));
		assertFalse(avatar.bodyJson().contains("\"Arm\""));
		assertTrue(avatar.armJson().contains("\"Arm\""));
	}

	@Test
	void limitsApplyAcrossBothSkeletons() {
		assertTrue(SkinAsset.decode(fixture(255, 679, false)).isAvatar());
		assertTrue(SkinAsset.decode(fixture(32, 1, true)).isAvatar());
		reject(fixture(256, 1, false));
		reject(fixture(2, 680, true));
		reject(fixture(33, 1, true));
		reject(fixture(0, 0, false));
		reject(fixture(1, 0, false));
	}

	@Test
	void rejectsInvalidNamesAndHierarchyBeforeExpansion() {
		for (int value : new int[]{0, 65}) reject(edit().put(ROOT, (byte) value).array());
		for (byte c : new byte[]{'"', '/', 0, -1, '0'}) reject(edit().put(ROOT + 1, c).array());
		reject(edit().put(CHILD + 2, (byte) '0').array()); // duplicate B0
		reject(edit().putShort(ROOT + 3, (short) 2).array()); // forward reference
		reject(edit().putShort(CHILD + 3, (short) 2).array()); // self
		reject(edit().putShort(CHILD + 3, (short) -1).array());
	}

	@Test
	void rejectsInvalidGeometryBeforeExpansion() {
		for (int position : new int[]{SCALE, SCALE + 4, ROOT + 5, CUBE, CUBE + 12, FACES + 1, FACES + 13}) {
			for (float f : new float[]{Float.NaN, Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY, 361})
				reject(edit().putFloat(position, f).array());
		}
		for (int size : new int[]{0, 257}) reject(edit().putShort(WIDTH, (short) size).array());
		for (float scale : new float[]{0, .2f, 4.01f}) reject(edit().putFloat(SCALE, scale).array());
		reject(edit().putFloat(CUBE, 127).array()); // end of the cube exceeds 128
		for (float size : new float[]{-1, 0, .00001f, 65}) reject(edit().putFloat(CUBE + 12, size).array());
		for (int flags : new int[]{64, 68, 193}) reject(edit().put(FACES, (byte) flags).array());
		for (int i = 0; i < 8; i += 2) reject(edit().putShort(UV + i, (short) 2).array());
		reject(edit().putShort(UV + 4, (short) 0).array());
		byte[] bytes = fixture(2, 1, true);
		for (int n = 0; n < bytes.length; n++) reject(Arrays.copyOf(bytes, n));
		reject(Arrays.copyOf(bytes, bytes.length + 1));
	}

	private static ByteBuffer edit() {
		return ByteBuffer.wrap(fixture(2, 1, true));
	}

	private static void reject(byte[] bytes) {
		assertThrows(IllegalArgumentException.class, () -> SkinAsset.decode(bytes));
	}
}
