package dev.engine_room.flywheel.backend.actor;

import java.lang.reflect.Proxy;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import org.junit.jupiter.api.Test;

import dev.engine_room.flywheel.api.vertex.MutableVertexList;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SkinnedGeometryTest {
	private static ByteBuffer source() {
		var data = ByteBuffer.allocate(8 + 12 * 36).order(ByteOrder.nativeOrder()).position(8);
		for (int meta : new int[]{3, 2 << 16 | 1}) {
			for (int i : new int[]{0, 1, 2, 2, 3, 0}) {
				data.putFloat(i).putFloat(4).putFloat(0).putFloat(i).putFloat(0);
				data.putFloat(0).putFloat(0).putFloat(-1).putInt(meta);
			}
		}
		return data.flip().position(8);
	}

	@Test
	void compactsBothLayersWithoutBorrowingInputAndClearsRetiredMesh() {
		var data = source();
		var mesh = SkinnedGeometry.fromTriangles(data, 6, 6, 4);
		assertNotNull(mesh);
		assertEquals(8, data.position());
		assertEquals(224, SkinnedGeometry.storage(6, 6));
		assertEquals(4, mesh.solid.vertexCount());
		assertEquals(4, mesh.blend.vertexCount());
		assertEquals(5, mesh.solid.boundingSphere().w());
		data.putFloat(8, -7);
		float[] x = new float[4];
		float[] n = new float[4];
		int[] overlays = new int[4];
		var target = (MutableVertexList) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{MutableVertexList.class},
				(proxy, method, args) -> {
					int i = (int) args[0];
					switch (method.getName()) {
						case "x" -> x[i] = (float) args[1];
						case "normalZ" -> n[i] = (float) args[1];
						case "overlay" -> overlays[i] = (int) args[1];
					}
					return null;
				});
		mesh.solid.write(target);
		assertArrayEquals(new float[]{0, 1, 2, 3}, x);
		assertArrayEquals(new float[]{-1, -1, -1, -1}, n);
		assertArrayEquals(new int[]{3, 3, 3, 3}, overlays);
		mesh.blend.write(target);
		assertEquals(2 << 16 | 1, overlays[3]);
		mesh.close();
		assertTrue(mesh.retired());
		mesh.solid.write(target);
		assertArrayEquals(new float[4], x);
		assertArrayEquals(new int[4], overlays);
	}

	@Test
	void rejectsInvalidBonesUnpairedTrianglesMixedFacesAndNonFiniteValues() {
		assertNull(SkinnedGeometry.fromTriangles(source(), 6, 6, 3));
		assertNull(SkinnedGeometry.fromTriangles(source(), 3, 9, 4));
		assertNull(SkinnedGeometry.fromTriangles(source().putFloat(8 + 5 * 36, 1), 6, 6, 4));
		assertNull(SkinnedGeometry.fromTriangles(source().putInt(8 + 36 + 32, 1), 6, 6, 4));
		assertNull(SkinnedGeometry.fromTriangles(source().putFloat(8 + 36, Float.NaN), 6, 6, 4));
	}
}
