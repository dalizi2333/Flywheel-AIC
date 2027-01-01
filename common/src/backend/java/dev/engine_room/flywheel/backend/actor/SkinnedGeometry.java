package dev.engine_room.flywheel.backend.actor;

import java.nio.ByteBuffer;

import org.joml.Vector4f;
import org.joml.Vector4fc;
import org.jspecify.annotations.Nullable;

import dev.engine_room.flywheel.api.vertex.MutableVertexList;
import dev.engine_room.flywheel.lib.model.QuadMesh;

/**
 * Static world mesh for the 36-byte rigid skin format. One compact, replayable copy shared
 * by all instances. Does not retain the caller's triangle span or any animated vertices.
 */
public final class SkinnedGeometry implements AutoCloseable {
	private static final int STRIDE = 36;
	private static final int WORDS = 7;
	private static final int[] CORNERS = {0, 1, 2, 4};
	final @Nullable Layer solid;
	final @Nullable Layer blend;
	final int bones;

	private SkinnedGeometry(ByteBuffer data, int opaque, int translucent, int bones) {
		this.bones = bones;
		solid = opaque == 0 ? null : new Layer(data, 0, opaque);
		blend = translucent == 0 ? null : new Layer(data, opaque, translucent);
	}

	public static long storage(int opaque, int translucent) {
		return ((long) opaque + translucent) / 6 * 4 * WORDS * Integer.BYTES;
	}

	/**
	 * Accept only verified pairs of triangles (012,230) with a single bone and material.
	 * Unrecognized triangle lists stay with the host renderer. The input position is unchanged.
	 */
	public static @Nullable SkinnedGeometry fromTriangles(ByteBuffer data, int opaque, int translucent, int bones) {
		if (opaque < 0 || translucent < 0 || opaque % 6 != 0 || translucent % 6 != 0 || bones < 1 || bones > 65535
				|| data.remaining() == 0 || data.remaining() != ((long) opaque + translucent) * STRIDE) return null;
		for (int p = data.position(); p < data.limit(); p += 6 * STRIDE) {
			int meta = data.getInt(p + 32);
			if ((meta & 65535) >= bones || (meta >>> 16) > Short.MAX_VALUE
					|| !same(data, p, p + 5 * STRIDE) || !same(data, p + 2 * STRIDE, p + 3 * STRIDE)) return null;
			for (int index : CORNERS) {
				int start = p + index * STRIDE;
				if (data.getInt(start + 32) != meta) return null;
				for (int j = 0; j < 32; j += 4) {
					if (!Float.isFinite(data.getFloat(start + j))) return null;
				}
			}
		}
		return new SkinnedGeometry(data, opaque, translucent, bones);
	}

	private static boolean same(ByteBuffer source, int a, int b) {
		for (int i = 0; i < STRIDE; i += 4) {
			if (source.getInt(a + i) != source.getInt(b + i)) return false;
		}
		return true;
	}

	boolean retired() {
		return solid != null && solid.data == null || blend != null && blend.data == null;
	}

	@Override
	public void close() {
		if (solid != null) solid.data = null;
		if (blend != null) blend.data = null;
	}

	static final class Layer implements QuadMesh {
		private final int count;
		private final Vector4f bounds = new Vector4f();
		private volatile int @Nullable [] data;

		Layer(ByteBuffer input, int first, int size) {
			count = size / 6 * 4;
			var out = new int[count * WORDS];
			int at = 0;
			double max = 0;
			for (int v = first; v < first + size; v += 6) {
				for (int index : CORNERS) {
					int p = input.position() + (v + index) * STRIDE;
					double x = input.getFloat(p), y = input.getFloat(p + 4), z = input.getFloat(p + 8);
					max = Math.max(max, x * x + y * y + z * z);
					for (int i = 0; i < 20; i += 4) out[at++] = input.getInt(p + i);
					out[at++] = pack(input.getFloat(p + 20)) | pack(input.getFloat(p + 24)) << 8 | pack(input.getFloat(p + 28)) << 16;
					out[at++] = input.getInt(p + 32);
				}
			}
			bounds.w = (float) Math.sqrt(max);
			data = out;
		}

		private static int pack(float n) {
			return Math.round(Math.clamp(n, -1f, 1f) * 127f) & 255;
		}

		boolean retired() {
			return data == null;
		}

		@Override
		public int vertexCount() {
			return count;
		}

		@Override
		public Vector4fc boundingSphere() {
			return bounds;
		}

		@Override
		public void write(MutableVertexList list) {
			var src = data;
			for (int i = 0, p = 0; i < count; ++i, p += WORDS) {
				// A late repack of a retired layer must not expose any previous contents.
				list.x(i, src == null ? 0 : Float.intBitsToFloat(src[p]));
				list.y(i, src == null ? 0 : Float.intBitsToFloat(src[p + 1]));
				list.z(i, src == null ? 0 : Float.intBitsToFloat(src[p + 2]));
				list.u(i, src == null ? 0 : Float.intBitsToFloat(src[p + 3]));
				list.v(i, src == null ? 0 : Float.intBitsToFloat(src[p + 4]));
				int n = src == null ? 127 << 8 : src[p + 5];
				list.normalX(i, (byte) n / 127f);
				list.normalY(i, (byte) (n >> 8) / 127f);
				list.normalZ(i, (byte) (n >> 16) / 127f);
				list.r(i, 1);
				list.g(i, 1);
				list.b(i, 1);
				list.a(i, src == null ? 0 : 1);
				list.light(i, 0);
				list.overlay(i, src == null ? 0 : src[p + 6]);
			}
		}
	}
}
