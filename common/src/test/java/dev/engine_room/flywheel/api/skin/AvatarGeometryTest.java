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

	private static ByteBuffer advanced() {
		var b = ByteBuffer.allocate(1024).put(fixture(2, 1, true));
		b.put(3, (byte) '2').put((byte) 7).putInt(0xff80ffff).putInt(0x00112233);
		b.put((byte) 1).put((byte) 2).put((byte) 'B').put((byte) '1');
		b.putFloat(0).putFloat(3).putFloat(0).putFloat(12).putFloat(220).putFloat(25).putFloat(1.2f);
		b.put((byte) 1).put((byte) 2).put((byte) 'B').put((byte) '0').put((byte) 4).putShort((short) 40);
		b.putFloat(.5f).putFloat(15).putFloat(-10).putFloat(0);
		return ByteBuffer.wrap(Arrays.copyOf(b.array(), b.position()));
	}

	@Test
	void advancedKeepsGeometryAndBudgetsAllThreeTextures() {
		var old = SkinAsset.decode(fixture(2, 1, true));
		var model = SkinAsset.decode(advanced().array());
		assertNull(old.effects());
		assertEquals(old.avatar(), model.avatar());
		assertNotEquals(old.digest(), model.digest());
		var effects = model.effects();
		assertEquals(0xff80ffff, effects.normal().argb(0, 0));
		assertEquals(0x00112233, effects.specular().argb(0, 0));
		assertEquals("B1", effects.springs().getFirst().bone());
		assertEquals(AvatarEffects.Trigger.PREVIEW, effects.motions().getFirst().trigger());
		assertThrows(UnsupportedOperationException.class, () -> effects.motions().clear());
		assertEquals(model.encodedSize() + 12, SkinResidency.payload(model.palette(), null, model));
		long bytes = model.encodedSize() + 24 + SkinResidency.BINDING_BYTES;
		assertTrue(new SkinResidency<>(bytes).reserve("a", "ysm:avatar", model.palette(), null, model));
		assertFalse(new SkinResidency<>(bytes - 1).reserve("a", "ysm:avatar", model.palette(), null, model));
	}

	@Test
	void rejectsMalformedEffectsBeforeDispatch() {
		int offset = fixture(2, 1, true).length;
		int spring = offset + 9, motion = spring + 32;
		byte[] all = advanced().array();
		for (int n = offset; n < all.length; n++) reject(Arrays.copyOf(all, n));
		reject(Arrays.copyOf(all, all.length + 1));
		for (int field : new int[]{0, 8, 255}) reject(advanced().put(offset, (byte) field).array());
		for (int track : new int[]{spring, motion}) {
			for (int size : new int[]{0, 33}) reject(advanced().put(track, (byte) size).array());
			reject(advanced().put(track + 3, (byte) '9').array());
			int end = track == spring ? motion : all.length;
			reject(ByteBuffer.allocate(all.length + end - track - 1).put(all, 0, end).put(track, (byte) 2)
					.put(all, track + 1, end - track - 1).put(all, end, all.length - end).array());
		}
		reject(ByteBuffer.allocate(all.length + 1).put(all, 0, spring + 1).put((byte) 3)
				.put("Arm".getBytes(StandardCharsets.US_ASCII)).put(all, spring + 4, all.length - spring - 4).array());
		reject(advanced().putFloat(spring + 8, 2).array());
		reject(advanced().putFloat(spring + 16, 81).array());
		reject(advanced().putFloat(spring + 20, Float.NaN).array());
		reject(advanced().put(motion + 4, (byte) 5).array());
		for (int ticks : new int[]{1, 1201}) reject(advanced().putShort(motion + 5, (short) ticks).array());
		reject(advanced().putFloat(motion + 7, 1f).array());
		reject(advanced().putFloat(motion + 11, 46f).array());
	}

	private static ByteBuffer edit() {
		return ByteBuffer.wrap(fixture(2, 1, true));
	}

	private static void reject(byte[] bytes) {
		assertThrows(IllegalArgumentException.class, () -> SkinAsset.decode(bytes));
	}
}
