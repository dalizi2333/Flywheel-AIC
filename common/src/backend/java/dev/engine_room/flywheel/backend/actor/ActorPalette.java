package dev.engine_room.flywheel.backend.actor;

import java.nio.FloatBuffer;

import org.lwjgl.opengl.GL43C;
import org.lwjgl.system.MemoryUtil;

import dev.engine_room.flywheel.api.backend.Engine;
import dev.engine_room.flywheel.api.backend.RenderContext;

/** Frame-scoped affine palette read by both the culling and the vertex stages. */
final class ActorPalette implements AutoCloseable {
	// Flywheel uses 0..7. Colorwheel uses 0..9 and relocates Iris' pack buffers by 10.
	// Shader pack conflicts must be excluded before enabling this stream.
	static final int BINDING = 15;
	private static final int TARGET = GL43C.GL_SHADER_STORAGE_BUFFER;
	private static final int BIND = GL43C.GL_SHADER_STORAGE_BUFFER_BINDING;
	private final int capacity;
	private FloatBuffer data;
	private int buffer;
	private boolean live;

	static boolean supported() {
		return GL43C.glGetInteger(GL43C.GL_MAX_SHADER_STORAGE_BUFFER_BINDINGS) > BINDING
				&& GL43C.glGetInteger(GL43C.GL_MAX_VERTEX_SHADER_STORAGE_BLOCKS) >= 8
				&& GL43C.glGetInteger(GL43C.GL_MAX_COMPUTE_SHADER_STORAGE_BLOCKS) >= 8;
	}

	ActorPalette() {
		int bytes = Math.min(64 << 20, GL43C.glGetInteger(GL43C.GL_MAX_SHADER_STORAGE_BLOCK_SIZE));
		capacity = bytes / Float.BYTES;
	}

	void begin() {
		if (data != null) data.clear();
		live = false;
	}

	boolean fits(int parts) {
		return parts <= Short.MAX_VALUE && parts <= (capacity - (data == null ? 0 : data.position())) / ActorPose.STRIDE;
	}

	int append(ActorGeometry geometry, ActorPose pose, boolean centerLight) {
		int first = data == null ? 0 : data.position();
		int required = first + geometry.partCount() * ActorPose.STRIDE;
		if (data == null || data.capacity() < required) {
			int size = Math.min(capacity, Math.max(4096, Integer.highestOneBit(required - 1) * 2));
			var next = MemoryUtil.memAllocFloat(size);
			if (data != null) {
				next.put(data.flip());
				MemoryUtil.memFree(data);
			}
			data = next;
		}
		pose.palette(data, geometry, centerLight);
		return first / ActorPose.STRIDE;
	}

	void render(Engine engine, RenderContext context) {
		boolean upload = data != null && data.position() > 0;
		if (!upload && !live) {
			engine.render(context);
			return;
		}
		int generic = GL43C.glGetInteger(BIND);
		int previous = GL43C.glGetIntegeri(BIND, BINDING);
		long start = previous == 0 ? 0 : GL43C.glGetInteger64i(GL43C.GL_SHADER_STORAGE_BUFFER_START, BINDING);
		long size = previous == 0 ? 0 : GL43C.glGetInteger64i(GL43C.GL_SHADER_STORAGE_BUFFER_SIZE, BINDING);
		try {
			if (upload) {
				if (buffer == 0) buffer = GL43C.glGenBuffers();
				GL43C.glBindBuffer(TARGET, buffer);
				GL43C.glBufferData(TARGET, data.flip(), GL43C.GL_STREAM_DRAW);
				data.clear();
				live = true;
			}
			GL43C.glBindBufferBase(TARGET, BINDING, buffer);
			engine.render(context);
		} finally {
			if (previous == 0 || size == 0) GL43C.glBindBufferBase(TARGET, BINDING, previous);
			else GL43C.glBindBufferRange(TARGET, BINDING, previous, start, size);
			GL43C.glBindBuffer(TARGET, generic);
		}
	}

	@Override
	public void close() {
		if (data != null) MemoryUtil.memFree(data);
		if (buffer != 0) GL43C.glDeleteBuffers(buffer);
		data = null;
		buffer = 0;
		live = false;
	}
}
