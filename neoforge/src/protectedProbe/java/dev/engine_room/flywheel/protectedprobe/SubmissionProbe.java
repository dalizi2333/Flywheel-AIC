package dev.engine_room.flywheel.protectedprobe;

import static org.lwjgl.opengl.GL43C.*;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.ByteBuffer;

import org.joml.Matrix4f;
import org.joml.Matrix4fc;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.opengl.GlStateManager;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.textures.GpuSampler;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.logging.LogUtils;

import dev.engine_room.flywheel.api.backend.Backend;
import dev.engine_room.flywheel.api.backend.BackendManager;
import dev.engine_room.flywheel.backend.engine.TextureBinder;
import dev.engine_room.flywheel.backend.item.RigidPartMesh;
import dev.engine_room.flywheel.backend.item.RigidPartPass;
import dev.engine_room.flywheel.lib.util.ShadersModHelper;
import net.minecraft.client.Minecraft;

/** Isolated target. Replay actual, already authorized MC draw inputs, never a copy on disk. */
public final class SubmissionProbe {
	private static TextureTarget target;
	private static boolean running;
	static final DrawTiming.Counter COUNTER = new DrawTiming.Counter();

	public static void draw(int count) {
		if (running) COUNTER.draw(count);
	}
	private static int next, frame;
	private static final int[] SIZES = Probe.has("submission-reverse") ? new int[]{4, 3, 2, 1} : new int[]{1, 2, 3, 4};
	private static FrameTiming live;
	private static final DrawTiming[] timing = new DrawTiming[2];
	private static final DrawTiming[] completed = new DrawTiming[2];
	private static final int[] samples = new int[2];
	private static MethodHandle original;

	static boolean await() {
		if (live != null) {
			if (!live.done()) return false;
			live = null;
			return advance();
		}
		if (target == null) {
			var backend = Backend.REGISTRY.getIdOrThrow(BackendManager.currentBackend()).toString();
			if (!"flywheel:indirect".equals(backend) || ShadersModHelper.isShaderPackInUse() || !RigidPartPass.supported())
				throw new AssertionError("Expected non-Iris indirect and grouped rigid pipeline: " + backend);
			var main = Minecraft.getInstance().getMainRenderTarget();
			target = new TextureTarget("Submission A/B", main.width, main.height, true);
			LogUtils.getLogger().info("SUBMISSION_BEGIN device={} backend={} iris=false offscreenAndLive=true", glGetString(GL_RENDERER), backend);
			start();
			return false;
		}
		if (++frame > 1000) throw new AssertionError("Missing submission " + samples[0] + "/" + samples[1]);
		if (timing[0] != null || timing[1] != null) return false;
		// Report only aggregate counters, from the probe frame callback after both host draw stacks return.
		for (var result : completed) result.report(target);
		java.util.Arrays.fill(completed, null);
		live = new FrameTiming(SIZES[next]);
		return false;
	}

	private static boolean advance() {
		if (++next < SIZES.length) {
			start();
			return false;
		}
		target.destroyBuffers();
		target = null;
		original = null;
		LogUtils.getLogger().info("SUBMISSION_END frames={} liveFrames={} draws=verified fallback=0",
				frame, SIZES.length * 2 * (DrawTiming.WARM + DrawTiming.SAMPLES));
		return true;
	}

	private static void start() {
		timing[0] = new DrawTiming("tacz", SIZES[next], COUNTER);
		timing[1] = new DrawTiming("ysm", SIZES[next], COUNTER);
	}

	public static boolean wholeFrame() {
		return live != null && !live.done();
	}

	static void beginFrame() {
		if (wholeFrame()) live.begin();
	}

	static boolean endFrame() {
		if (!wholeFrame()) return false;
		live.end();
		// The next normally submitted frame must pass the regular receipt, sample and grant checks.
		return true;
	}

	/** Replace only the measured world gun on the original production target, including in the baseline. */
	public static boolean liveRigid(RigidPartMesh mesh, Matrix4fc[] matrices, int tick, GpuTextureView color,
			GpuTextureView depth, GpuTextureView texture, GpuTextureView light, GpuSampler linear, GpuSampler nearest,
			String label, boolean clip) {
		if (running || !wholeFrame() || mesh.vertexCount() != GunCheck.MARE || !"Flywheel rigid world".equals(label)) return false;
		if (clip || matrices.length != 3 || !RigidPartPass.fits(mesh, live.size)) throw new AssertionError("Live rigid layout");
		running = true;
		COUNTER.reset();
		try {
			var poses = poses(matrices, live.size);
			if (live.grouped()) RigidPartPass.draw(mesh, tick, poses, color, depth, texture, light, linear, nearest);
			else drawHost(mesh, tick, poses, color, depth, texture, light, linear, nearest, label);
			live.drawn(true);
			return true;
		} catch (Throwable failure) {
			throw new AssertionError("Live rigid frame", failure);
		} finally {
			running = false;
		}
	}

	public static boolean liveActor(Object pipeline, Object mesh, ByteBuffer bones, Object input, int palette) {
		if (running || !wholeFrame()) return false;
		running = true;
		COUNTER.reset();
		try {
			SubmissionActors.replay(Minecraft.getInstance().getMainRenderTarget(), null, live,
					pipeline, mesh, bones, input, palette, live.size);
			live.drawn(false);
			return true;
		} catch (Throwable failure) {
			throw new AssertionError("Live actor frame", failure);
		} finally {
			running = false;
		}
	}

	private static Matrix4fc[][] poses(Matrix4fc[] matrices, int size) {
		var poses = new Matrix4fc[size][matrices.length];
		for (int i = 0; i < size; i++) {
			for (int j = 0; j < matrices.length; j++)
				poses[i][j] = new Matrix4f(matrices[j]).translateLocal(offset(i, size), 0, 0);
		}
		return poses;
	}

	private static void drawHost(RigidPartMesh mesh, int tick, Matrix4fc[][] poses, GpuTextureView color,
			GpuTextureView depth, GpuTextureView texture, GpuTextureView light, GpuSampler linear,
			GpuSampler nearest, String label) throws Throwable {
		for (var pose : poses) {
			// Match the world pass. Neither a scope aperture nor a picture-in-picture preview is active.
			boolean ok = (boolean) original.invokeExact(mesh, pose, tick, color, depth, texture, light, linear, nearest, label, false, false);
			if (!ok) throw new AssertionError("TaCZ fell back");
		}
	}

	public static boolean replaying() {
		return running;
	}

	public static void rigid(RigidPartMesh mesh, Matrix4fc[] matrices, int tick, GpuTextureView texture, GpuTextureView light,
			GpuSampler linear, GpuSampler nearest, String label, boolean clip) {
		if (running || timing[0] == null || mesh.vertexCount() != GunCheck.MARE || !"Flywheel rigid world".equals(label)) return;
		if (clip || matrices.length != 3 || !RigidPartPass.fits(mesh, SIZES[next])) throw new AssertionError("Unexpected rigid layout");
		running = true;
		int draw = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING), read = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
		try {
			if (original == null) {
				var type = Class.forName("cn.sh1rocu.tacz.compat.meshloader.render.FlywheelParts");
				var method = type.getDeclaredMethod("submit", RigidPartMesh.class, Matrix4fc[].class, int.class,
						GpuTextureView.class, GpuTextureView.class, GpuTextureView.class, GpuTextureView.class,
						GpuSampler.class, GpuSampler.class, String.class, boolean.class, boolean.class);
				method.setAccessible(true);
				original = MethodHandles.lookup().unreflect(method);
			}
			int size = SIZES[next];
			var poses = poses(matrices, size);
			var color = target.getColorTextureView();
			var depth = target.getDepthTextureView();
			samples[0]++;
			if (timing[0].next(target, () -> drawHost(mesh, tick, poses, color, depth, texture, light, linear, nearest, label),
					() -> RigidPartPass.draw(mesh, tick, poses, color, depth, texture, light, linear, nearest), size, 1,
					"draws=" + size + "/1 paletteWrites=" + size + "/1 matrixBytes=" + (size * matrices.length * 64)
					+ " paletteBlockBytes=8192 staticVertexBytes=" + mesh.vertexBuffer().size() + " vertexUploads=0")) {
				// Both arms and the live world draw share the same buffer. Measure the combined
				// high-water allocation only, never attribute its growth to a single arm.
				var ring = AvatarCheck.field(AvatarCheck.field(mesh, "transforms"), "ringBuffer");
				long ringBytes = 0;
				for (var buffer : (GpuBuffer[]) AvatarCheck.field(ring, "buffers")) ringBytes += buffer.size();
				long textureBytes = 0;
				var image = texture.texture();
				for (int level = 0; level < image.getMipLevels(); level++)
					textureBytes += (long) image.getHeight(level) * image.getWidth(level) * image.getDepthOrLayers() * image.getFormat().pixelSize();
				timing[0].memory("sharedProbeRingBytes=" + ringBytes + " materialBytes=" + textureBytes);
				completed[0] = timing[0];
				timing[0] = null;
			}
		} catch (Throwable failure) {
			throw new AssertionError("Rigid submission replay", failure);
		} finally {
			restore(draw, read);
		}
	}

	public static void avatar(Object owner, Object mesh, ByteBuffer bones, Object inputs, int palette) {
		if (running || timing[1] == null) return;
		running = true;
		int draw = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING), read = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
		try {
			TextureBinder.bindRenderTarget(target);
			samples[1]++;
			if (SubmissionActors.next(target, timing[1], owner, mesh, bones, inputs, palette, SIZES[next])) {
				completed[1] = timing[1];
				timing[1] = null;
				SubmissionActors.release();
			}
		} catch (Throwable failure) {
			throw new AssertionError("Actor submission replay", failure);
		} finally {
			restore(draw, read);
		}
	}

	static float offset(int slot, int size) {
		return (2 * slot + 1 - size) * 1.05f;
	}

	private static void restore(int draw, int read) {
		GlStateManager._glBindFramebuffer(GL_DRAW_FRAMEBUFFER, draw);
		GlStateManager._glBindFramebuffer(GL_READ_FRAMEBUFFER, read);
		running = false;
	}

	static MethodHandle erased(Class<?> type, String name, MethodType erased, Class<?>... parameters) throws Exception {
		var method = type.getDeclaredMethod(name, parameters);
		method.setAccessible(true);
		return MethodHandles.lookup().unreflect(method).asType(erased);
	}
}
