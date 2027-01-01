package dev.engine_room.flywheel.backend.actor;

import java.nio.ByteBuffer;

import org.lwjgl.opengl.GL43C;

import dev.engine_room.flywheel.api.backend.Engine;
import dev.engine_room.flywheel.api.backend.RenderContext;

/**
 * Preserve a solved std140 pose until the last transparent draw. The caller can use
 * a single scratch palette for several actors. GPU results never cross into Java.
 */
final class SkinPalette implements AutoCloseable {
	static final int BINDING = 13;
	static final int STRIDE = 128;
	private static final int READ = GL43C.GL_COPY_READ_BUFFER;
	private static final int WRITE = GL43C.GL_COPY_WRITE_BUFFER;
	private final int limit = Math.min(ActorPalette.MAX_BYTES, GL43C.glGetInteger(GL43C.GL_MAX_SHADER_STORAGE_BLOCK_SIZE));
	private int buffer, capacity, used;
	private boolean live;

	void begin() {
		used = 0;
		live = false;
	}

	boolean fits(int bones) {
		return bones > 0 && bones <= (limit - used) / STRIDE;
	}

	int append(int bones, int gpu, ByteBuffer cpu) {
		int bytes = bones * STRIDE;
		int read = GL43C.glGetInteger(READ);
		int write = GL43C.glGetInteger(WRITE);
		try {
			int required = used + bytes;
			if (required > capacity) {
				int next = GL43C.glGenBuffers();
				GL43C.glBindBuffer(WRITE, next);
				capacity = Math.min(limit, Math.max(65536, Integer.highestOneBit(required - 1) * 2));
				GL43C.glBufferData(WRITE, capacity, GL43C.GL_STREAM_COPY);
				if (used != 0) {
					GL43C.glBindBuffer(READ, buffer);
					GL43C.glCopyBufferSubData(READ, WRITE, 0, 0, used);
				}
				if (buffer != 0) GL43C.glDeleteBuffers(buffer);
				buffer = next;
			} else {
				GL43C.glBindBuffer(WRITE, buffer);
				// Orphan once per pass, never overwrite an earlier draw still in flight.
				if (used == 0) GL43C.glBufferData(WRITE, capacity, GL43C.GL_STREAM_COPY);
			}
			if (gpu == 0) {
				GL43C.glBufferSubData(WRITE, used, cpu);
			} else {
				GL43C.glMemoryBarrier(GL43C.GL_BUFFER_UPDATE_BARRIER_BIT);
				GL43C.glBindBuffer(READ, gpu);
				GL43C.glCopyBufferSubData(READ, WRITE, 0, used, bytes);
			}
			int first = used / STRIDE;
			used = required;
			return first;
		} finally {
			GL43C.glBindBuffer(READ, read);
			GL43C.glBindBuffer(WRITE, write);
		}
	}

	void render(ActorPalette actors, Engine engine, RenderContext context) {
		if (used == 0 && !live) {
			actors.render(engine, context);
			return;
		}
		int previous = GL43C.glGetInteger(GL43C.GL_SHADER_STORAGE_BUFFER_BINDING);
		var binding = ActorPalette.Binding.save(BINDING);
		try {
			GL43C.glBindBufferBase(GL43C.GL_SHADER_STORAGE_BUFFER, BINDING, buffer);
			used = 0;
			live = true;
			actors.render(engine, context);
		} finally {
			binding.restore();
			GL43C.glBindBuffer(GL43C.GL_SHADER_STORAGE_BUFFER, previous);
		}
	}

	@Override
	public void close() {
		if (buffer != 0) GL43C.glDeleteBuffers(buffer);
		buffer = capacity = 0;
		begin();
	}
}
