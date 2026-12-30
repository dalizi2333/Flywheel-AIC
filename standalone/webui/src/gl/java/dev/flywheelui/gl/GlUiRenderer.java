package dev.flywheelui.gl;

import static org.lwjgl.opengl.GL43C.GL_ARRAY_BUFFER;
import static org.lwjgl.opengl.GL43C.GL_FLOAT;
import static org.lwjgl.opengl.GL43C.GL_STREAM_DRAW;
import static org.lwjgl.opengl.GL43C.GL_TRIANGLE_STRIP;
import static org.lwjgl.opengl.GL43C.GL_UNSIGNED_INT;
import static org.lwjgl.opengl.GL43C.glBindBuffer;
import static org.lwjgl.opengl.GL43C.glBindVertexArray;
import static org.lwjgl.opengl.GL43C.glBufferData;
import static org.lwjgl.opengl.GL43C.glDeleteBuffers;
import static org.lwjgl.opengl.GL43C.glDeleteProgram;
import static org.lwjgl.opengl.GL43C.glDeleteVertexArrays;
import static org.lwjgl.opengl.GL43C.glDrawArraysInstanced;
import static org.lwjgl.opengl.GL43C.glEnableVertexAttribArray;
import static org.lwjgl.opengl.GL43C.glGenBuffers;
import static org.lwjgl.opengl.GL43C.glGenVertexArrays;
import static org.lwjgl.opengl.GL43C.glUniform3f;
import static org.lwjgl.opengl.GL43C.glUseProgram;
import static org.lwjgl.opengl.GL43C.glVertexAttribDivisor;
import static org.lwjgl.opengl.GL43C.glVertexAttribIPointer;
import static org.lwjgl.opengl.GL43C.glVertexAttribPointer;
import static org.lwjgl.system.MemoryUtil.memAlloc;
import static org.lwjgl.system.MemoryUtil.memFree;

import java.nio.ByteBuffer;

import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GLCapabilities;

import dev.flywheelui.api.UiFrame;
import dev.flywheelui.api.UiRenderer;

/**
 * Draws into the host's current draw framebuffer at viewport index zero. The host sets
 * the viewport origin and the extent rounded from the frame's logical size times scale.
 * Construct, draw and close with the same OpenGL 4.3 context and LWJGL capabilities current.
 */
public final class GlUiRenderer implements UiRenderer {
	private static final int STRIDE = 6 * Float.BYTES + Integer.BYTES;
	private static final int BATCH_SIZE = 4096;

	private final GLCapabilities capabilities = GL.getCapabilities();
	private final ByteBuffer staging;
	private int program;
	private int vao;
	private int instances;
	private boolean closed;
	private int lastDrawCalls;
	private long lastUploadBytes;

	public GlUiRenderer() {
		if (!capabilities.OpenGL43) {
			throw new IllegalStateException("OpenGL 4.3 is required");
		}
		staging = memAlloc(BATCH_SIZE * STRIDE);
		try (var bindings = GlState.capture()) {
			program = BoxProgram.create();
			vao = glGenVertexArrays();
			instances = glGenBuffers();
			if (vao == 0 || instances == 0) {
				throw new IllegalStateException("Could not allocate UI box resources");
			}
			glBindVertexArray(vao);
			glBindBuffer(GL_ARRAY_BUFFER, instances);
			glVertexAttribPointer(0, 4, GL_FLOAT, false, STRIDE, 0L);
			glVertexAttribPointer(1, 2, GL_FLOAT, false, STRIDE, 4L * Float.BYTES);
			glVertexAttribIPointer(2, 1, GL_UNSIGNED_INT, STRIDE, 6L * Float.BYTES);
			for (int attribute = 0; attribute < 3; attribute++) {
				glEnableVertexAttribArray(attribute);
				glVertexAttribDivisor(attribute, 1);
			}
		} catch (RuntimeException | Error failure) {
			close();
			throw failure;
		}
	}

	@Override
	public void draw(UiFrame frame) {
		if (closed) {
			throw new IllegalStateException("UI renderer is closed");
		}
		checkContext();
		lastDrawCalls = 0;
		lastUploadBytes = 0;
		int width = Math.round(frame.width() * frame.scale());
		int height = Math.round(frame.height() * frame.scale());
		if (frame.boxes().isEmpty() || width == 0 || height == 0) {
			return;
		}

		try (var state = GlState.capture()) {
			state.prepare();
			glUseProgram(program);
			glUniform3f(0, width, height, frame.scale());
			glBindVertexArray(vao);
			glBindBuffer(GL_ARRAY_BUFFER, instances);
			staging.clear();
			for (var box : frame.boxes()) {
				if (box.width() == 0 || box.height() == 0 || (box.argb() >>> 24) == 0) {
					continue;
				}
				staging.putFloat(box.x()).putFloat(box.y()).putFloat(box.width()).putFloat(box.height());
				staging.putFloat(box.radius()).putFloat(box.exponent()).putInt(box.argb());
				if (!staging.hasRemaining()) {
					flush();
				}
			}
			if (staging.position() > 0) {
				flush();
			}
		}
	}

	private void flush() {
		staging.flip();
		int bytes = staging.remaining();
		glBufferData(GL_ARRAY_BUFFER, staging, GL_STREAM_DRAW);
		lastUploadBytes += bytes;
		glDrawArraysInstanced(GL_TRIANGLE_STRIP, 0, 4, bytes / STRIDE);
		lastDrawCalls++;
		staging.clear();
	}

	/** Number of instanced draw calls issued during the last frame. */
	public int lastDrawCalls() {
		return lastDrawCalls;
	}

	/** Instance payload bytes passed to glBufferData during the last frame. */
	public long lastUploadBytes() {
		return lastUploadBytes;
	}

	private void checkContext() {
		if (GL.getCapabilities() != capabilities) {
			throw new IllegalStateException("Restore the UI renderer's OpenGL context and capabilities");
		}
	}

	@Override
	public void close() {
		if (closed) {
			return;
		}
		checkContext();
		glDeleteVertexArrays(vao);
		glDeleteBuffers(instances);
		glDeleteProgram(program);
		memFree(staging);
		closed = true;
	}
}
