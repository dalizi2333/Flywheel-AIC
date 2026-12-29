package dev.engine_room.flywheel.backend.actor;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;

/**
 * Immutable actor geometry in the standard entity vertex format. UV1 stores the local page slot.
 * Bone pages share a VBO, so an actor may exceed the portable uniform block capacity.
 */
public final class ActorMesh implements AutoCloseable {
	@FunctionalInterface
	public interface Source {
		void write(int part, Writer vertices);
	}

	public static final class Writer {
		private final BufferBuilder builder;
		private int slot, written;

		private Writer(BufferBuilder builder) {
			this.builder = builder;
		}

		public void vertex(float x, float y, float z, int color, float u, float v, float nx, float ny, float nz) {
			builder.addVertex(x, y, z).setColor(color).setUv(u, v).setUv1(slot, 0).setUv2(0, 0).setNormal(nx, ny, nz);
			written++;
		}
	}

	final GpuBuffer vertices;
	final int[] starts;
	private boolean closed;

	public ActorMesh(int[] counts, Source source) {
		starts = pages(counts);
		try (var scratch = ByteBufferBuilder.exactlySized(vertexBytes())) {
			var builder = new BufferBuilder(scratch, VertexFormat.Mode.QUADS, DefaultVertexFormat.ENTITY);
			var writer = new Writer(builder);
			for (int i = 0; i < counts.length; i++) {
				writer.slot = i % ActorPose.PAGE;
				writer.written = 0;
				source.write(i, writer);
				if (writer.written != counts[i]) throw new IllegalArgumentException("Unexpected vertex count for part " + i);
			}
			try (var data = builder.buildOrThrow()) {
				if (data.vertexBuffer().remaining() != vertexBytes()) throw new IllegalArgumentException("Actor mesh size mismatch");
				vertices = RenderSystem.getDevice().createBuffer(() -> "Flywheel actor", GpuBuffer.USAGE_VERTEX, data.vertexBuffer());
			}
		}
		partCount = counts.length;
	}

	private final int partCount;

	static int[] pages(int[] counts) {
		int[] pages = new int[Math.ceilDiv(counts.length, ActorPose.PAGE) + 1];
		int vertices = 0;
		for (int i = 0; i < counts.length; i++) {
			if (counts[i] <= 0 || (counts[i] & 3) != 0) throw new IllegalArgumentException("Expected complete quads at " + i);
			if (i % ActorPose.PAGE == 0) pages[i / ActorPose.PAGE] = vertices;
			vertices = Math.addExact(vertices, counts[i]);
		}
		if (vertices == 0) throw new IllegalArgumentException("Empty actor mesh");
		pages[pages.length - 1] = vertices;
		return pages;
	}

	public int partCount() {
		return partCount;
	}

	public int vertexCount() {
		return starts[starts.length - 1];
	}

	public int vertexBytes() {
		return Math.multiplyExact(vertexCount(), DefaultVertexFormat.ENTITY.getVertexSize());
	}

	@Override
	public void close() {
		if (!closed) {
			closed = true;
			vertices.close();
		}
	}
}
