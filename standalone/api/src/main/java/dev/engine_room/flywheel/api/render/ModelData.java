package dev.engine_room.flywheel.api.render;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Borrowed only during upload. Buffers are direct, native-order, positioned at the first record.
 * Skeleton: parent-first 48-byte records. Triangles: XYZ, UV, normal XYZ (all float), metadata
 * (low 16 bits = bone index). Atlases are tightly packed RGBA8 with identical dimensions.
 * The optional normal and specular pair holds linear LabPBR data, including both alpha channels.
 * See docs/pose-compute.md.
 */
public record ModelData(ByteBuffer skeleton, ByteBuffer triangles, int width, int height, ByteBuffer rgba,
		ByteBuffer normal, ByteBuffer specular, ByteBuffer constraints) {
	public static final int BONE_BYTES = 48;
	public static final int CONSTRAINT_BYTES = 160;
	public static final int VERTEX_BYTES = 36;
	public static final int LOCAL_BYTES = 48;
	public static final int MAX_BONES = 1 << 16;

	public ModelData(ByteBuffer skeleton, ByteBuffer triangles, int width, int height, ByteBuffer rgba) {
		this(skeleton, triangles, width, height, rgba, null, null);
	}

	public ModelData(ByteBuffer skeleton, ByteBuffer triangles, int width, int height, ByteBuffer rgba,
			ByteBuffer normal, ByteBuffer specular) {
		this(skeleton, triangles, width, height, rgba, normal, specular, null);
	}

	public ModelData {
		if (!nativeBuffer(skeleton) || !skeleton.hasRemaining() || skeleton.remaining() % BONE_BYTES != 0
				|| skeleton.remaining() / BONE_BYTES > MAX_BONES)
			throw new IllegalArgumentException("Invalid skeleton");
		if (constraints != null && (!nativeBuffer(constraints)
				|| constraints.remaining() != skeleton.remaining() / BONE_BYTES * CONSTRAINT_BYTES))
			throw new IllegalArgumentException("Expected one visual constraint record per bone");
		if (!nativeBuffer(triangles) || !triangles.hasRemaining() || triangles.remaining() % (3 * VERTEX_BYTES) != 0)
			throw new IllegalArgumentException("Invalid triangle data");
		if (!rgba.isDirect() || width <= 0 || height <= 0 || rgba.remaining() != 4L * width * height)
			throw new IllegalArgumentException("Invalid atlas");
		if (normal != null || specular != null) {
			if (normal == null || specular == null || !normal.isDirect() || !specular.isDirect()
					|| normal.remaining() != rgba.remaining() || specular.remaining() != rgba.remaining())
				throw new IllegalArgumentException("Expected a matching normal and specular atlas pair");
		}
		for (int i = triangles.position() + 32; i < triangles.limit(); i += VERTEX_BYTES)
			if ((triangles.getInt(i) & 65535) >= skeleton.remaining() / BONE_BYTES)
				throw new IllegalArgumentException("Invalid bone index");
	}

	public boolean hasMaterialMaps() { return normal != null; }

	private static boolean nativeBuffer(ByteBuffer buffer) {
		return buffer.isDirect() && buffer.order() == ByteOrder.nativeOrder();
	}
}
