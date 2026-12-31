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
import static org.lwjgl.opengl.GL43C.glGetUniformLocation;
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
 * Construct, draw and close with the same OpenGL 3.3+ context and LWJGL capabilities current.
 */
public final class GlUiRenderer implements UiRenderer {
	private static final int STRIDE = 6 * Float.BYTES + Integer.BYTES;
	private static final int BATCH_SIZE = 4096;

	private final GLCapabilities capabilities = GL.getCapabilities();
	private final ByteBuffer staging;
	private final int stride;

	/** Affine mapping in logical coordinates. Equal adjacent matrices share a draw. */
	public record Transform(float a, float b, float c, float d, float e, float f) {
		public static final Transform IDENTITY = new Transform(1, 0, 0, 1, 0, 0);
	}

	/** Optional top-left clip and mask origin in physical atlas pixels. u=-1 selects a box, u>=0 a mask, u <= -2 an image. */
	record Detail(float left, float top, float right, float bottom, int u, int v, Transform transform) {
		void put(ByteBuffer out) {
			out.putFloat(left).putFloat(top).putFloat(right).putFloat(bottom).putInt(u).putInt(v);
		}
	}
	private int program;
	private int target;
	private int transformX, transformY;
	private int vao;
	private int instances;
	private boolean closed;
	private int lastDrawCalls;
	private long lastUploadBytes;

	public GlUiRenderer() {
		this(false);
	}

	GlUiRenderer(boolean page) {
		stride = page ? STRIDE + 24 : STRIDE;
		if (!capabilities.OpenGL33) {
			throw new IllegalStateException("OpenGL 3.3 is required");
		}
		staging = memAlloc(BATCH_SIZE * stride);
		try (var bindings = GlState.capture()) {
			program = BoxProgram.create(page, capabilities.OpenGL43);
			target = glGetUniformLocation(program, "target");
			if (page) {
				transformX = glGetUniformLocation(program, "transformX");
				transformY = glGetUniformLocation(program, "transformY");
			}
			vao = glGenVertexArrays();
			instances = glGenBuffers();
			if (vao == 0 || instances == 0) {
				throw new IllegalStateException("Could not allocate UI box resources");
			}
			glBindVertexArray(vao);
			glBindBuffer(GL_ARRAY_BUFFER, instances);
			glVertexAttribPointer(0, 4, GL_FLOAT, false, stride, 0L);
			glVertexAttribPointer(1, 2, GL_FLOAT, false, stride, 4L * Float.BYTES);
			glVertexAttribIPointer(2, 1, GL_UNSIGNED_INT, stride, 6L * Float.BYTES);
			if (page) {
				glVertexAttribPointer(3, 4, GL_FLOAT, false, stride, STRIDE);
				glVertexAttribIPointer(4, 2, org.lwjgl.opengl.GL43C.GL_INT, stride, STRIDE + 16);
			}
			for (int attribute = 0; attribute < (page ? 5 : 3); attribute++) {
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
		draw(frame, null);
	}

	void draw(UiFrame frame, java.util.List<Detail> details) {
		if ((details == null) != (stride == STRIDE) || details != null && details.size() != frame.boxes().size())
			throw new IllegalArgumentException("Mismatched page attributes");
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
			glUniform3f(target, width, height, frame.scale());
			glBindVertexArray(vao);
			glBindBuffer(GL_ARRAY_BUFFER, instances);
			staging.clear();
			Transform matrix = null;
			for (int i = 0; i < frame.boxes().size(); i++) {
				var box = frame.boxes().get(i);
				if (box.width() == 0 || box.height() == 0 || (box.argb() >>> 24) == 0) {
					continue;
				}
				if (details != null && !details.get(i).transform.equals(matrix)) {
					if (staging.position() > 0) flush();
					matrix = details.get(i).transform;
					glUniform3f(transformX, matrix.a, matrix.c, matrix.e * frame.scale());
					glUniform3f(transformY, matrix.b, matrix.d, matrix.f * frame.scale());
				}
				staging.putFloat(box.x()).putFloat(box.y()).putFloat(box.width()).putFloat(box.height());
				staging.putFloat(box.radius()).putFloat(box.exponent()).putInt(box.argb());
				if (details != null) details.get(i).put(staging);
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
		glDrawArraysInstanced(GL_TRIANGLE_STRIP, 0, 4, bytes / stride);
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
