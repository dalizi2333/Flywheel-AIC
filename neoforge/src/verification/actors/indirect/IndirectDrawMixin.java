package dev.engine_room.flywheel.actorcheck.mixin;

import org.lwjgl.opengl.GL46C;
import org.lwjgl.system.MemoryStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import dev.engine_room.flywheel.api.backend.Backend;
import dev.engine_room.flywheel.api.backend.BackendManager;
import dev.engine_room.flywheel.backend.gl.GlCompat;
import dev.engine_room.flywheel.backend.gl.shader.GlProgram;
import dev.engine_room.flywheel.lib.util.ShadersModHelper;

/** Only install in the isolated verification scene. Synchronous GPU reads invalidate timings. */
@Mixin(value = GlCompat.class, remap = false)
abstract class IndirectDrawMixin {
	@Unique private static int actor$query;
	@Unique private static int actor$normal, actor$shadow;
	@Unique private static int actor$empty;
	@Unique private static boolean actor$normalShared, actor$shadowShared;

	@Inject(method = "safeMultiDrawElementsIndirect", at = @At("HEAD"))
	private static void actor$before(GlProgram program, int mode, int type, int start, int end, long stride, CallbackInfo ci) {
		boolean shadow = ShadersModHelper.isRenderingShadowPass();
		if (shadow ? actor$shadow >= 4 && actor$shadowShared : actor$normal >= 4 && actor$normalShared) return;
		if (GL46C.glGetQueryi(GL46C.GL_SAMPLES_PASSED, GL46C.GL_CURRENT_QUERY) != 0) return;
		actor$query = GL46C.glGenQueries();
		GL46C.glBeginQuery(GL46C.GL_SAMPLES_PASSED, actor$query);
	}

	@Inject(method = "safeMultiDrawElementsIndirect", at = @At("RETURN"))
	private static void actor$after(GlProgram program, int mode, int type, int start, int end, long stride, CallbackInfo ci) {
		if (actor$query == 0) return;
		GL46C.glEndQuery(GL46C.GL_SAMPLES_PASSED);
		int samples = GL46C.glGetQueryObjecti(actor$query, GL46C.GL_QUERY_RESULT);
		GL46C.glDeleteQueries(actor$query);
		actor$query = 0;
		if (end <= start) return;
		boolean shadow = ShadersModHelper.isRenderingShadowPass();
		if (samples <= 0 && (!shadow || actor$empty++ > 3)) return;
		int step = Math.toIntExact(stride) / Integer.BYTES;
		int largest = 0, instances = 0;
		long indices = 0;
		try (var stack = MemoryStack.stackPush()) {
			var buffer = stack.mallocInt((end - start) * step);
			GL46C.glMemoryBarrier(GL46C.GL_BUFFER_UPDATE_BARRIER_BIT);
			GL46C.glGetBufferSubData(GL46C.GL_DRAW_INDIRECT_BUFFER, start * stride, buffer);
			for (int i = 0; i < buffer.limit(); i += step) {
				int count = buffer.get(i + 1);
				largest = Math.max(largest, count);
				instances += count;
				indices += (long) buffer.get(i) * count;
			}
		}
		if (samples <= 0) {
			System.out.println("ACTOR_EMPTY shadow=" + shadow + " instances=" + instances + " indices=" + indices);
			if (actor$empty <= 2) {
				float[] planes = new float[48], sphere = new float[4], camera = new float[8];
				int old = GL46C.glGetInteger(GL46C.GL_COPY_READ_BUFFER_BINDING);
				GL46C.glBindBuffer(GL46C.GL_COPY_READ_BUFFER, GL46C.glGetIntegeri(GL46C.GL_UNIFORM_BUFFER_BINDING, 1));
				GL46C.glGetBufferSubData(GL46C.GL_COPY_READ_BUFFER, 0, planes);
				GL46C.glBindBuffer(GL46C.GL_COPY_READ_BUFFER, GL46C.glGetIntegeri(GL46C.GL_UNIFORM_BUFFER_BINDING, 0));
				GL46C.glGetBufferSubData(GL46C.GL_COPY_READ_BUFFER, 0, camera);
				int ssbo = GL46C.glGetIntegeri(GL46C.GL_SHADER_STORAGE_BUFFER_BINDING, 1);
				if (ssbo != 0) {
					GL46C.glBindBuffer(GL46C.GL_COPY_READ_BUFFER, ssbo);
					GL46C.glGetBufferSubData(GL46C.GL_COPY_READ_BUFFER, 0, sphere);
				}
				GL46C.glBindBuffer(GL46C.GL_COPY_READ_BUFFER, old);
				System.out.println("ACTOR_CULL camera=" + java.util.Arrays.toString(camera)
						+ " bounds=" + java.util.Arrays.toString(sphere) + " planes=" + java.util.Arrays.toString(planes));
			}
			return;
		}
		if (indices <= 0 || instances <= 0) throw new AssertionError("No indirect commands for visible samples");
		// Each wolf contributes one 5,676-index layer. Two layers on a *single*
		// sheep can also produce max=2, so check the shared wolf geometry as well.
		boolean wolves = largest == 2 && indices == 2 * 5676;
		if (shadow) {
			if (actor$shadow++ >= 4 && !wolves) return;
			actor$shadowShared |= wolves;
		} else {
			if (actor$normal++ >= 4 && !wolves) return;
			actor$normalShared |= wolves;
		}
		System.out.println("ACTOR_MDI backend=" + Backend.REGISTRY.getIdOrThrow(BackendManager.currentBackend())
				+ " shadow=" + shadow + " commands=" + (end - start) + " instances=" + instances
				+ " max=" + largest + " indices=" + indices + " samples=" + samples);
	}
}
