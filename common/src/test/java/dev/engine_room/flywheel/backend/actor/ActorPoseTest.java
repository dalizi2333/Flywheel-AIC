package dev.engine_room.flywheel.backend.actor;

import java.lang.reflect.Proxy;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.Arrays;

import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import dev.engine_room.flywheel.api.vertex.MutableVertexList;

import static org.junit.jupiter.api.Assertions.*;

class ActorPoseTest {
	private static final int SLOT_BYTES = 112;
	private final ActorPose pose = new ActorPose();
	private final ByteBuffer data = ByteBuffer.allocate(ActorPose.PAGE_BYTES).order(ByteOrder.nativeOrder());

	@Test
	void pageHeaderAndMatricesAreCopiedBeforeHostPops() {
		pose.reset(2, .25f, 1f, 0f, .5f, 0xFEDC7654, 0x0987FFFF);
		var position = new Matrix4f().translation(3, 4, -2).scale(-2, 3, 4);
		var normal = position.normal(new Matrix3f());
		pose.show(1);
		pose.set(1, position, normal);
		position.identity();
		normal.identity();
		assertTrue(pose.preparePage(0));
		pose.write(data, 0);
		assertTrue(data.capacity() <= 16384);
		assertEquals(.25f, data.getFloat(0));
		assertEquals(.5f, data.getFloat(12));
		assertEquals(65535, data.getInt(16));
		assertEquals(0x0987, data.getInt(20));
		assertEquals(0x7654, data.getInt(24));
		assertEquals(0xFEDC, data.getInt(28));
		int part = 32 + SLOT_BYTES;
		assertEquals(-2, data.getFloat(part));
		assertEquals(3, data.getFloat(part + 48));
		assertEquals(-2, data.getFloat(part + 56));
		assertEquals(1, data.getFloat(part + 60));
		assertEquals(-.5f, data.getFloat(part + 64));
		assertEquals(1f / 3, data.getFloat(part + 84), 1e-6);
		assertEquals(.25f, data.getFloat(part + 104));
	}

	@Test
	void partLightUsesPaddingAndDoesNotLeakAcrossFrames() {
		pose.reset(129, 1, 1, 1, 1, 0x00800040, 0);
		pose.set(128, new Matrix4f(), new Matrix3f(), 0xFEDCFFFF);
		pose.show(128);
		assertTrue(pose.preparePage(128));
		pose.write(data, 128);
		assertEquals(0x40, data.getInt(24));
		assertEquals(0x80, data.getInt(28));
		assertEquals(65535f, data.getFloat(32 + 76));
		assertEquals((float) 0xFEDC, data.getFloat(32 + 92));
		assertEquals(1f, data.getFloat(32 + 104));
		assertEquals(32 + 128 * SLOT_BYTES, data.capacity());

		pose.reset(129, 1, 1, 1, 1, 0x00700060, 0);
		pose.set(128, new Matrix4f(), new Matrix3f());
		pose.show(128);
		assertTrue(pose.preparePage(128));
		pose.write(data.clear(), 128);
		assertEquals(-1f, data.getFloat(32 + 76));
		assertEquals(0f, data.getFloat(32 + 92));
	}

	@Test
	void visibilityAndMatricesDoNotLeakBetweenActorsOrPages() {
		pose.reset(129, 1, 1, 1, 1, 0, 0);
		pose.set(128, new Matrix4f().translation(3, 4, 5), new Matrix3f());
		pose.show(128);
		assertFalse(pose.preparePage(0));
		assertTrue(pose.preparePage(128));
		pose.write(data, 128);
		assertEquals(5, data.getFloat(32 + 56));
		pose.reset(1, 1, 1, 1, 1, 0, 0);
		assertThrows(IndexOutOfBoundsException.class, () -> pose.show(1));
		pose.reset(129, 1, 1, 1, 1, 0, 0);
		pose.show(128);
		pose.set(0, new Matrix4f(), new Matrix3f());
		assertFalse(pose.preparePage(0));
		assertFalse(pose.preparePage(128));
		pose.write(data.clear(), 128);
		assertEquals(0, data.getFloat(32 + 60));
		assertThrows(IllegalArgumentException.class, () -> pose.reset(0, 0, 0, 0, 0, 0, 0));
	}

	@Test
	void fullPaletteUsesAffinePaddingWithoutCorruptingTheDirectPath() {
		var geometry = new ActorGeometry(new int[]{4, 4}, (slot, vertex) -> {
			for (int i = 0; i < 4; ++i) {
				vertex.vertex(slot + (i & 1) * 6, 2 + (i >> 1) * 8, -2, -1, 0, 0, 0, 0, 1);
			}
		});
		assertEquals(8, geometry.whole.vertexCount());
		pose.reset(2, 1, 1, 1, 1, 0, 0);
		pose.set(0, new Matrix4f().translation(2, 3, 5), new Matrix3f(), 0x80A200FF);
		pose.show(0);
		pose.show(1);
		var stream = FloatBuffer.allocate(2 + 4 * ActorPose.STRIDE);
		stream.position(2);
		pose.palette(stream, geometry, false);
		assertEquals(3, stream.get(2 + 3));
		assertEquals(6, stream.get(2 + 7));
		assertEquals(-2, stream.get(2 + 11));
		assertEquals(5, stream.get(2 + 15));
		assertEquals(255, stream.get(2 + 19));
		assertEquals(0x80A2, stream.get(2 + 23));
		assertEquals(-1, stream.get(2 + ActorPose.STRIDE + 15));
		assertTrue(pose.preparePage(0));
		pose.write(data, 0);
		assertEquals(0, data.getFloat(32 + 12));
		assertEquals(1, data.getFloat(32 + 60));
		pose.reset(2, 1, 1, 1, 1, 0, 0);
		pose.show(0);
		pose.palette(stream, geometry, false);
		assertEquals(stream.capacity(), stream.position());
		assertEquals(-1, stream.get(2 + 2 * ActorPose.STRIDE + 15));
		assertEquals(5, stream.get(2 + 15));
	}

	@Test
	void releaseDetachesTheSourceBeforeTheLastPoolRepack() {
		var reads = new int[1];
		var geometry = new ActorGeometry(new int[]{4, 4}, (slot, vertex) -> {
			reads[0]++;
			for (int i = 0; i < 4; i++) vertex.vertex(42, 0, 0, -1, 0, 0, 0, 1, 0);
		});
		float[] x = new float[8], alpha = new float[8];
		var list = (MutableVertexList) Proxy.newProxyInstance(MutableVertexList.class.getClassLoader(),
				new Class<?>[]{MutableVertexList.class}, (proxy, method, args) -> {
					if (method.getName().equals("x")) x[(int) args[0]] = (float) args[1];
					if (method.getName().equals("a")) alpha[(int) args[0]] = (float) args[1];
					return null;
				});
		geometry.whole.write(list);
		assertEquals(4, reads[0]);
		assertEquals(42, x[7]);
		assertEquals(1, alpha[7]);
		geometry.retire();
		geometry.whole.write(list);
		assertEquals(4, reads[0]);
		assertTrue(geometry.retired());
		assertArrayEquals(new float[8], x);
		assertArrayEquals(new float[8], alpha);
	}

	@Test
	void onlyNativeWorldLightNeedsAnExtraHalfTexel() {
		assertEquals(0x00f80028, ActorPose.worldLight(0x00f00020, true));
		assertEquals(0x00080008, ActorPose.worldLight(0, true));
		assertEquals(0x00f00020, ActorPose.worldLight(0x00f00020, false));
		assertEquals(0x00f800f8, ActorPose.worldLight(0xffffffff, true));
	}

	@Test
	void actorGeometryValidatesItsReplaySource() {
		assertThrows(IllegalArgumentException.class, () -> new ActorGeometry(new int[]{4}, (slot, vertex) -> {}));
		assertThrows(IllegalArgumentException.class, () -> new ActorGeometry(new int[]{4}, (slot, vertex) -> {
			for (int i = 0; i < 4; i++) vertex.vertex(Float.NaN, 0, 0, -1, 0, 0, 0, 1, 0);
		}));
	}

	@Test
	void pagesUseActualVertexCountsAndRejectPartialQuads() {
		int[] counts = new int[257];
		Arrays.fill(counts, 4);
		counts[1] = 8;
		counts[256] = 12;
		assertArrayEquals(new int[]{0, 516, 1028, 1040}, ActorMesh.pages(counts));
		assertArrayEquals(new int[]{0, 516}, ActorMesh.pages(Arrays.copyOf(counts, 128)));
		assertThrows(IllegalArgumentException.class, () -> ActorMesh.pages(new int[0]));
		assertThrows(IllegalArgumentException.class, () -> ActorMesh.pages(new int[]{0}));
		assertThrows(IllegalArgumentException.class, () -> ActorMesh.pages(new int[]{3, 5}));
		assertThrows(ArithmeticException.class, () -> ActorMesh.pages(new int[]{Integer.MAX_VALUE - 3, 8}));
	}
}
