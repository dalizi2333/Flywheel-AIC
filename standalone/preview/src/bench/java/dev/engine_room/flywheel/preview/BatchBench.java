package dev.engine_room.flywheel.preview;

import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL43C.*;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;
import java.util.function.Supplier;

import org.joml.Matrix4f;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL;

import dev.engine_room.flywheel.api.render.ModelData;
import dev.engine_room.flywheel.backend.pose.GpuPose;
import dev.engine_room.flywheel.render.gl.ActorMesh;
import dev.engine_room.flywheel.scene.OpenModel;

/** Paired GPU pose benchmark. All solves precede all draws on both paths. No instanced draws. */
public final class BatchBench implements AutoCloseable {
	private static final int WIDTH = 1280, HEIGHT = 720, ROUNDS = 24, WARMUP = 8;
	private static final float DT = 1f / 60;
	private final int actors, columns, rows, localBytes, paletteBytes, block;
	private final boolean scaled;
	private final ActorMesh mesh;
	private final ActorMesh.Palette path;
	private final float[][] matrices;
	private final Sampler[] motions;
	private final GpuPose[] singles;
	private final GpuPose batch;
	private final int[] palettes;
	private final ByteBuffer steps, packed;
	private final ByteBuffer[] ready = new ByteBuffer[8];
	private final ByteBuffer[][] slices;
	private int batchPalette;

	@FunctionalInterface
	public interface Sampler {
		ByteBuffer sample(float seconds);
	}

	private BatchBench(ModelData data, ActorMesh mesh, ActorMesh.Palette path, int actors, boolean scaled,
			float widthScale, float heightScale, Supplier<Sampler> factory) {
		this.actors = actors;
		this.mesh = mesh;
		this.path = path;
		this.scaled = scaled;
		int bones = data.skeleton().remaining() / ModelData.BONE_BYTES;
		block = bones > 128 ? 8 : 16;
		localBytes = bones * (scaled ? GpuPose.SCALED_LOCAL_STRIDE : GpuPose.LOCAL_STRIDE);
		paletteBytes = bones * GpuPose.PALETTE_STRIDE;
		steps = BufferUtils.createByteBuffer(actors * GpuPose.STEP_STRIDE);
		packed = BufferUtils.createByteBuffer(actors * localBytes);
		palettes = new int[actors];
		motions = new Sampler[actors];
		matrices = new float[actors][16];
		columns = actors == 2 ? 2 : actors == 128 ? 16 : (int)Math.sqrt(actors);
		rows = actors / columns;
		float size = Math.min((float)WIDTH / columns, (float)HEIGHT / rows) * .41f;
		for (int i = 0; i < actors; i++) {
			steps.putFloat(i * GpuPose.STEP_STRIDE + 12, DT);
			motions[i] = factory.get();
			float x = (2f * (i % columns) + 1) / columns - 1;
			float y = 1 - (2f * (i / columns) + 1) / rows;
			new Matrix4f().translation(x, y, 0).scale(-size / WIDTH, size / HEIGHT, .1f)
					.rotateY(.13f).translate(0, -1.04f, 0)
					.scale(widthScale, heightScale, widthScale).get(matrices[i]);
		}

		// Solve-only compares identical prepacked samples. Individual calls borrow views of the same bytes.
		slices = new ByteBuffer[ready.length][actors];
		for (int f = 0; f < ready.length; f++) {
			var all = ready[f] = BufferUtils.createByteBuffer(packed.capacity());
			for (int i = 0; i < actors; i++) {
				all.put(i * localBytes, sample(f, i), 0, localBytes);
				slices[f][i] = all.slice(i * localBytes, localBytes).order(ByteOrder.nativeOrder());
			}
		}
		if (slices[0][0].equals(slices[0][1]) || slices[0][0].equals(slices[1][0]))
			throw new AssertionError("Expected distinct poses across actors and frames");

		singles = new GpuPose[actors];
		batch = solver(data, actors);
		try {
			for (int i = 0; i < actors; i++) singles[i] = solver(data, 1);
		} catch (RuntimeException | Error e) {
			close();
			throw e;
		}
	}

	private GpuPose solver(ModelData data, int count) {
		if (path == ActorMesh.Palette.STORAGE) return GpuPose.storage(data.skeleton(), count, scaled);
		return scaled ? GpuPose.scaled(data.skeleton(), count) : new GpuPose(data.skeleton(), count);
	}

	private ByteBuffer sample(int frame, int actor) {
		return motions[actor].sample((frame + actor * 13) * DT);
	}

	private void frame(boolean grouped, int frame, boolean render) {
		int f = frame % ready.length;
		if (render) glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
		if (grouped) {
			if (render) {
				for (int i = 0; i < actors; i++) packed.put(i * localBytes, sample(frame, i), 0, localBytes);
			}
			batchPalette = batch.solveBatch(render ? packed : ready[f], steps);
		} else {
			for (int i = 0; i < actors; i++) {
				var locals = render ? sample(frame, i) : slices[f][i];
				palettes[i] = singles[i].solve(locals, DT, 0, 0, 0, false);
			}
		}
		if (render) {
			for (int i = 0; i < actors; i++) {
				mesh.drawPalette(grouped ? batchPalette : palettes[i], grouped ? i : 0, scaled, matrices[i]);
			}
		}
	}

	/** Outside timing, compare every byte of every GPU pose plus the actual color target. */
	private void verify() {
		var first = BufferUtils.createByteBuffer(WIDTH * HEIGHT * 4);
		var second = BufferUtils.createByteBuffer(first.capacity());
		var independent = BufferUtils.createByteBuffer(actors * paletteBytes);
		var grouped = BufferUtils.createByteBuffer(independent.capacity());
		int old = glGetInteger(GL_COPY_READ_BUFFER_BINDING);
		try {
			for (int frame : new int[]{0, 47, 114, 164}) {
				frame(false, frame, true);
				glReadPixels(0, 0, WIDTH, HEIGHT, GL_RGBA, GL_UNSIGNED_BYTE, first);
				for (int i = 0; i < actors; i++) {
					glBindBuffer(GL_COPY_READ_BUFFER, palettes[i]);
					glGetBufferSubData(GL_COPY_READ_BUFFER, 0, independent.slice(i * paletteBytes, paletteBytes));
				}
				frame(true, frame, true);
				glReadPixels(0, 0, WIDTH, HEIGHT, GL_RGBA, GL_UNSIGNED_BYTE, second);
				glBindBuffer(GL_COPY_READ_BUFFER, batchPalette);
				// UBO slots are padded. Only the active bone records in each slot have defined contents.
				for (int i = 0; i < actors; i++) {
					glGetBufferSubData(GL_COPY_READ_BUFFER, (long)i * batch.paletteBytesPerInstance(),
							grouped.slice(i * paletteBytes, paletteBytes));
				}
				int diff = independent.mismatch(grouped);
				if (diff >= 0) throw new AssertionError("Pose mismatch at actor " + diff / paletteBytes
						+ " byte " + diff % paletteBytes + " frame " + frame);
				if (!first.equals(second)) throw new AssertionError("Different RGBA at frame " + frame);
				for (int i = 0; i < actors; i++) {
					int x = (i % columns) * WIDTH / columns, y = (rows - 1 - i / columns) * HEIGHT / rows;
					int solid = 0;
					for (int v = y; v < y + HEIGHT / rows; v++)
						for (int u = x; u < x + WIDTH / columns; u++)
							if (first.get((v * WIDTH + u) * 4 + 3) != 0) solid++;
					if (solid < 30) throw new AssertionError("Empty actor cell " + i);
				}
			}
		} finally {
			glBindBuffer(GL_COPY_READ_BUFFER, old);
		}
		if (glGetError() != GL_NO_ERROR) throw new AssertionError("GL error during verification");
		System.out.printf("BATCH_MATCH palette=%s actors=%d frames=4 poseBytes=%d rgba=exact%n", path, actors, grouped.capacity());
	}

	private static final class Samples {
		final long[] gpu = new long[ROUNDS], cpu = new long[ROUNDS];
	}

	private void measure(boolean render) {
		var separate = new Samples();
		var grouped = new Samples();
		int query = glGenQueries();
		try {
			for (int round = -WARMUP; round < ROUNDS; round++) {
				for (int pass = 0; pass < 2; pass++) {
					boolean batched = ((round + pass) & 1) != 0;
					int startFrame = (round + WARMUP) * block;
					glFinish();
					glBeginQuery(GL_TIME_ELAPSED, query);
					long start = System.nanoTime();
					for (int t = 0; t < block; t++) frame(batched, startFrame + t, render);
					long submit = System.nanoTime() - start;
					glEndQuery(GL_TIME_ELAPSED);
					long elapsed = glGetQueryObjectui64(query, GL_QUERY_RESULT);
					if (elapsed <= 0 || glGetError() != GL_NO_ERROR) throw new AssertionError("Invalid GL timing");
					if (round < 0) continue;
					var timing = batched ? grouped : separate;
					timing.cpu[round] = submit;
					timing.gpu[round] = elapsed;
				}
			}
		} finally {
			glDeleteQueries(query);
		}
		report(render, "GPU", separate.gpu, grouped.gpu);
		report(render, "CPU", separate.cpu, grouped.cpu);
	}

	private void report(boolean render, String clock, long[] a, long[] b) {
		int wins = 0;
		for (int i = 0; i < ROUNDS; i++) if (a[i] > b[i]) wins++;
		Arrays.sort(a);
		Arrays.sort(b);
		int mid = ROUNDS / 2, p95 = ROUNDS * 95 / 100;
		double a50 = .5 * (a[mid-1] + a[mid]), b50 = .5 * (b[mid-1] + b[mid]);
		double us = block * 1000.0;
		System.out.printf(Locale.ROOT,
				"BATCH palette=%s actors=%d stage=%s clock=%s separate_us=%.3f/%.3f batch_us=%.3f/%.3f ratio=%.2f wins=%d/%d frames=%d%n",
				path, actors, render ? "render" : "solve", clock, a50/us, a[p95]/us, b50/us, b[p95]/us,
				a50 / b50, wins, ROUNDS, block * ROUNDS);
	}

	@Override
	public void close() {
		for (var pose : singles) if (pose != null) pose.close();
		batch.close();
	}

	public static void run(ModelData data, boolean scaled, float widthScale, float heightScale, Supplier<Sampler> factory) {
		if (!glfwInit()) throw new IllegalStateException("GLFW unavailable");
		try {
			glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
			glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 4);
			glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3);
			glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE);
			long window = glfwCreateWindow(WIDTH, HEIGHT, "GPU pose batch A/B", 0, 0);
			if (window == 0) throw new IllegalStateException("OpenGL 4.3 required");
			glfwMakeContextCurrent(window);
			GL.createCapabilities();
			System.out.println(glGetString(GL_RENDERER) + " / " + glGetString(GL_VERSION));
			System.out.printf("bones=%d triangles=%d scaled=%b%n", data.skeleton().remaining() / ModelData.BONE_BYTES,
					data.triangles().remaining() / (3 * ModelData.VERTEX_BYTES), scaled);
			glViewport(0, 0, WIDTH, HEIGHT);
			glClearColor(.1f, .15f, .23f, 0);
			glEnable(GL_DEPTH_TEST);
			for (var path : new ActorMesh.Palette[]{ActorMesh.Palette.STORAGE, ActorMesh.Palette.UNIFORM}) {
				if (path == ActorMesh.Palette.UNIFORM && data.skeleton().remaining() / ModelData.BONE_BYTES > GpuPose.MAX_BONES)
					continue;
				try (var mesh = new ActorMesh(data, path)) {
					for (int actors : new int[]{128, 64, 16, 4, 2}) {
						try (var ab = new BatchBench(data, mesh, path, actors, scaled, widthScale, heightScale, factory)) {
							ab.verify();
							// Start each palette at full load. Exercise the draw path before the shorter solve-only blocks.
							if (actors == GpuPose.MAX_INSTANCES) {
								// Small rigs finish too quickly to warm up the driver with only 256 pairs.
								int pairs = data.skeleton().remaining() / ModelData.BONE_BYTES <= GpuPose.MAX_BONES ? 2048 : 256;
								for (int f = 0; f < pairs; f++) {
									ab.frame(false, f, true);
									ab.frame(true, f, true);
								}
								glFinish();
							}
							ab.measure(false);
							ab.measure(true);
						}
					}
				}
			}
		} finally {
			glfwTerminate();
		}
	}

	public static void main(String[] args) throws Exception {
		var model = new OpenModel(Path.of(args[0]));
		run(model.data(), false, model.widthScale, model.heightScale, () -> model.motion()::sample);
	}
}
