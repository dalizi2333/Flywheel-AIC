package dev.engine_room.flywheel.protectedprobe;

import static dev.engine_room.flywheel.protectedprobe.AvatarCheck.field;
import static java.lang.invoke.MethodType.methodType;
import static org.lwjgl.opengl.GL43C.*;

import java.lang.invoke.MethodHandle;
import java.lang.reflect.Array;
import java.lang.reflect.RecordComponent;
import java.nio.ByteBuffer;
import java.util.Arrays;

import org.joml.Matrix4f;

import com.mojang.blaze3d.opengl.GlTexture;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;

import dev.engine_room.flywheel.backend.gl.buffer.GlBuffer;

/** Avoid a compile-time YSM dependency. Resolve both entry points outside the measurement. */
final class SubmissionActors {
	private static MethodHandle host, group;
	private static int[] palettes;

	static boolean next(TextureTarget target, DrawTiming timing, Object owner, Object mesh,
			ByteBuffer bones, Object input, int palette, int size) throws Throwable {
		return replay(target, timing, null, field(owner, "pipeline"), mesh, bones, input, palette, size);
	}

	static boolean replay(RenderTarget target, DrawTiming timing, FrameTiming frame, Object pipeline,
			Object mesh, ByteBuffer bones, Object input, int palette, int size) throws Throwable {
		if (palette == 0 || !"SSBO".equals(field(pipeline, "mode").toString())
				|| (int) field(input, "normalTexture") == 0 || (int) field(input, "specularTexture") == 0
				|| (int) field(input, "width") != target.width || (int) field(input, "height") != target.height)
			throw new AssertionError("Missing SSBO, PBR or matching frame size");
		var inputs = (Object[]) Array.newInstance(input.getClass(), size);
		if (palettes == null) {
			host = SubmissionProbe.erased(pipeline.getClass(), "draw",
					methodType(void.class, Object.class, Object.class, ByteBuffer.class, Object.class, int.class),
					mesh.getClass(), ByteBuffer.class, input.getClass(), int.class);
			group = SubmissionProbe.erased(pipeline.getClass(), "drawGroup",
					methodType(void.class, Object.class, Object.class, Object[].class, int[].class),
					mesh.getClass(), inputs.getClass(), int[].class);
			palettes = new int[size];
			glGenBuffers(palettes);
			// Freeze the real solver output for the comparison. Separate buffers prevent a false
			// fast path from a repeated binding of one palette. No readback of the model or pose.
			int read = glGetInteger(GL_COPY_READ_BUFFER_BINDING), write = glGetInteger(GL_COPY_WRITE_BUFFER_BINDING);
			try {
				glBindBuffer(GL_COPY_READ_BUFFER, palette);
				if (glGetBufferParameteri(GL_COPY_READ_BUFFER, GL_BUFFER_SIZE) < bones.remaining())
					throw new AssertionError("Short pose buffer");
				glMemoryBarrier(GL_BUFFER_UPDATE_BARRIER_BIT);
				for (int id : palettes) {
					glBindBuffer(GL_COPY_WRITE_BUFFER, id);
					glBufferData(GL_COPY_WRITE_BUFFER, bones.remaining(), GL_STATIC_COPY);
					glCopyBufferSubData(GL_COPY_READ_BUFFER, GL_COPY_WRITE_BUFFER, 0, 0, bones.remaining());
				}
			} finally {
				glBindBuffer(GL_COPY_READ_BUFFER, read);
				glBindBuffer(GL_COPY_WRITE_BUFFER, write);
			}
		}

		var fields = input.getClass().getRecordComponents();
		var constructor = input.getClass().getDeclaredConstructor(Arrays.stream(fields)
				.map(RecordComponent::getType).toArray(Class<?>[]::new));
		constructor.setAccessible(true);
		var args = new Object[fields.length];
		for (int j = 0; j < fields.length; j++) {
			args[j] = switch (fields[j].getName()) {
				case "depthTexture" -> ((GlTexture) target.getDepthTexture()).glId();
				default -> field(input, fields[j].getName());
			};
		}
		for (int i = 0; i < size; i++) {
			args[2] = new Matrix4f((Matrix4f) field(input, "pose")).translateLocal(SubmissionProbe.offset(i, size), 0, 0);
			inputs[i] = constructor.newInstance(args);
		}
		int solid = (int) field(mesh, "solidCount"), translucent = (int) field(mesh, "translucentCount");
		boolean oit = translucent > 0 || (int) field(input, "argb") >>> 24 != 255;
		if (frame != null) {
			if (frame.grouped()) group.invokeExact(pipeline, mesh, inputs, palettes);
			else for (int i = 0; i < size; i++) host.invokeExact(pipeline, mesh, bones, inputs[i], palettes[i]);
			return true;
		}
		boolean done = timing.next((TextureTarget) target, () -> {
			for (int i = 0; i < size; i++) host.invokeExact(pipeline, mesh, bones, inputs[i], palettes[i]);
		}, () -> {
			group.invokeExact(pipeline, mesh, inputs, palettes);
		}, oit ? size * 3 : size, oit ? 2 * size + 1 : size, "draws=" + (oit ? size * 3 : size) + "/" + (oit ? 2 * size + 1 : size)
				+ " solid=" + solid + " translucent=" + translucent + " pbr=true ssbo=true paletteWrites=0"
				+ " paletteBytes=" + size * bones.remaining() + " staticVertexBytes=" + ((GlBuffer) field(mesh, "vertices")).size()
				+ " oitBytes=" + (oit ? target.width * target.height * 10 : 0) + " vertexUploads=0");
		if (done) {
			long textures = 0;
			int old = glGetInteger(GL_TEXTURE_BINDING_2D);
			try {
				for (var name : new String[]{"baseTexture", "normalTexture", "specularTexture"}) {
					glBindTexture(GL_TEXTURE_2D, (int) field(input, name));
					if (glGetTexLevelParameteri(GL_TEXTURE_2D, 0, GL_TEXTURE_INTERNAL_FORMAT) != GL_RGBA8
							|| glGetTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAX_LEVEL) != 0)
						throw new AssertionError("Unexpected actor texture storage");
					textures += 4L * glGetTexLevelParameteri(GL_TEXTURE_2D, 0, GL_TEXTURE_WIDTH)
							* glGetTexLevelParameteri(GL_TEXTURE_2D, 0, GL_TEXTURE_HEIGHT);
				}
			} finally {
				glBindTexture(GL_TEXTURE_2D, old);
			}
			timing.memory("materialBytes=" + textures);
		}
		return done;
	}

	static void release() {
		glDeleteBuffers(palettes);
		palettes = null;
		host = group = null;
	}
}
