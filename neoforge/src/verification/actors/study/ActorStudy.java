package dev.engine_room.flywheel.actorcheck;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL33C;

import dev.engine_room.flywheel.backend.actor.ActorLocalPose;
import dev.engine_room.flywheel.backend.actor.ActorPose;
import dev.engine_room.flywheel.lib.util.ShadersModHelper;

/** Only in the separate probe mod. Keep reference poses in memory and retire timestamps per block. */
public final class ActorStudy {
	public static final boolean ADAPTIVE = Boolean.getBoolean("actor.study.adaptive");
	private static final boolean TIMING = Boolean.getBoolean("actor.timing");
	private static final boolean FROZEN = Boolean.getBoolean("actor.study.frozen");
	// Keep diagnostic captures close together in real time. Moving clouds and TAA are not part of the pose.
	static final int SAMPLES = FROZEN ? 16 : 160;
	private static final AtomicLong writes = new AtomicLong();
	private static long meshWrites;
	private static int depth;
	private static final int[] queries = new int[2 * SAMPLES];
	private static final long[] gpu = new long[SAMPLES], cpu = new long[SAMPLES], stage = new long[SAMPLES];
	private static final Field DATA = field("data"), MASK = field("status"), SIZE = field("count");
	private static final Field LOCAL = field("locals"), VALUES = localField("values"), ROOT = localField("root"), NORMAL = localField("normal");
	private static final Map<Integer, Pose> held = new HashMap<>();
	private static int mode = TIMING ? 2 : 0;
	private static int index, calls, commands, layers, shadowLayers, bytes, previousCalls, previousCommands;
	private static long started, submitted, frame;
	private static boolean measuring;
	private static int palette, reused, matrixBytes;
	private static int skinCopies, skinUploads, skinCapacity;
	private static int lastMatrixBytes, lastCopies, lastUploads, lastCapacity;
	private static int dispatches, jobs, computeBytes;
	private static boolean shader;

	private record Pose(float[] data, byte[] status, float[] values, Matrix4f root, Matrix3f normal) {
	}

	private static Field localField(String name) {
		return field(ActorLocalPose.class, name);
	}

	private static Field field(String name) {
		return field(ActorPose.class, name);
	}

	private static Field field(Class<?> owner, String name) {
		try {
			var field = owner.getDeclaredField(name);
			field.setAccessible(true);
			return field;
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	static void begin(int selected, boolean measured) {
		mode = selected;
		measuring = measured;
		layers = shadowLayers = calls = commands = bytes = palette = reused = matrixBytes = 0;
		skinCopies = skinUploads = skinCapacity = 0;
		dispatches = jobs = computeBytes = 0;
		submitted = 0;
		if (!measured) return;
		if (index == 0) meshWrites = writes.get();
		depth = 0;
		shader = ShadersModHelper.isShaderPackInUse();
		if (queries[0] == 0) GL33C.glGenQueries(queries);
		GL33C.glQueryCounter(queries[2 * index], GL33C.GL_TIMESTAMP);
		frame = System.nanoTime();
	}

	public static int path() {
		return mode;
	}

	public static void meshWrite() {
		writes.incrementAndGet();
	}

	// Union of entity submission, solid/translucent features and the entire world engine.
	// This includes the frame join on all paths, even when the engine has no actor work.
	public static void enter() {
		if (measuring && depth++ == 0) started = System.nanoTime();
	}

	public static void leave() {
		if (measuring && --depth == 0) submitted += System.nanoTime() - started;
	}

	public static void indirect(int count) {
		if (measuring) {
			calls++;
			commands += count;
		}
	}

	public static void upload(int mask, int parts) {
		if (!measuring) return;
		palette++;
		if (mask > 1) reused++;
		else if (mode == 2) matrixBytes += parts * 112;
	}

	public static void skin(int bones, boolean device, int capacity) {
		if (!measuring) return;
		if (device) skinCopies += bones * 128;
		else skinUploads += bones * 128;
		skinCapacity = Math.max(skinCapacity, capacity);
	}

	public static void compute(int groups, int transferred) {
		if (!measuring) return;
		dispatches++;
		jobs += groups;
		computeBytes += transferred;
	}

	// Optional diagnostic only. Replay the same transforms and masks on AIC paths.
	// DokiReference also freezes the Eyelib reference in a four-way shader comparison.
	public static void pose(ActorPose pose) {
		try {
			int count = SIZE.getInt(pose);
			int slot = ShadersModHelper.isRenderingShadowPass() ? -1 - shadowLayers++ : layers++;
			bytes += count * 112;
			if (!FROZEN) return;
			var data = (float[]) DATA.get(pose);
			var status = (byte[]) MASK.get(pose);
			var local = LOCAL.get(pose);
			float[] values = local == null ? null : (float[]) VALUES.get(local);
			var copy = held.get(slot);
			if (copy == null) {
				if (values != null) {
					var first = held.get(slot < 0 ? slot + 1 : slot - 1);
					if (first != null && first.values != null && first.values.length == values.length) {
						int changes = 0, masks = 0;
						for (int i = 0; i < values.length; ++i) {
							if (values[i] == first.values[i]) continue;
							if (i % 10 == 9) masks++;
							else changes++;
						}
						boolean basis = first.root.equals(ROOT.get(local)) && first.normal.equals(NORMAL.get(local));
						Control.LOG.info("ACTOR_LAYERS slot={} basis={} channels={} masks={}", slot, basis, changes, masks);
					}
				}
				held.put(slot, new Pose(Arrays.copyOf(data, count * 28), Arrays.copyOf(status, count),
						local == null ? null : values.clone(),
						local == null ? null : new Matrix4f((Matrix4f) ROOT.get(local)),
						local == null ? null : new Matrix3f((Matrix3f) NORMAL.get(local))));
			} else {
				Control.check(copy.status.length == count, "Rig changed");
				System.arraycopy(copy.data, 0, data, 0, count * 28);
				System.arraycopy(copy.status, 0, status, 0, count);
				if (local != null) {
					Control.check(copy.values != null && copy.values.length == values.length, "Local rig changed");
					System.arraycopy(copy.values, 0, values, 0, values.length);
					((Matrix4f) ROOT.get(local)).set(copy.root);
					((Matrix3f) NORMAL.get(local)).set(copy.normal);
				}
			}
		} catch (IllegalAccessException e) {
			throw new AssertionError(e);
		}
	}

	private static void timestamp() {
		cpu[index] = System.nanoTime() - frame;
		GL33C.glQueryCounter(queries[index * 2 + 1], GL33C.GL_TIMESTAMP);
		stage[index] = submitted;
		index++;
		measuring = false;
		Control.check(depth == 0 && submitted > 0, "Unbalanced rendering stages");
	}

	static void endTiming() {
		timestamp();
		Control.check(shader, "Shader pack disabled during comparison");
		Control.check(mode == 0 ? layers + shadowLayers == 0 : calls > 0 && layers > 0 && shadowLayers > 0,
				"World pass drift: layers=" + layers + "/" + shadowLayers + " MDI=" + calls);
		if (index > 1) {
			Control.check(previousCalls == calls && previousCommands == commands, "Unstable world commands");
			Control.check(lastMatrixBytes == matrixBytes && lastCopies == skinCopies
					&& lastUploads == skinUploads && lastCapacity == skinCapacity, "Unstable world palette");
		}
		lastMatrixBytes = matrixBytes;
		lastCopies = skinCopies;
		lastUploads = skinUploads;
		lastCapacity = skinCapacity;
		previousCalls = calls;
		previousCommands = commands;
	}

	static void end(int actors) {
		timestamp();
		Control.check(mode == 0 && shader || layers == actors * 2, "Unexpected layers " + layers);
		Control.check(mode == 0 || !shader || shadowLayers == actors * 2, "Unexpected shadow layers " + shadowLayers);
		Control.check(mode >= 2 ? palette == layers + shadowLayers : palette == 0, "Palette path drift");
		boolean share = Boolean.parseBoolean(System.getProperty("dokimobs.aic.shareLayers", "true"));
		Control.check(share ? reused * 2 == palette : reused == 0, "Layer reuse drift " + reused + "/" + palette);
		Control.check(mode == 3 ? jobs + reused == palette && dispatches == (shader ? 2 : 1) && computeBytes > 0 : jobs == 0,
				"Compute path drift, jobs=" + jobs + " dispatches=" + dispatches + " layers=" + palette);
		Control.check(mode == 0 ? calls == 0 : calls > 0, "Indirect draw drift");
		if (index > 1) Control.check(previousCalls == calls && previousCommands == commands, "Unstable draw counts");
		previousCalls = calls;
		previousCommands = commands;
	}

	private static double micros(long[] data, int percentile) {
		return data[(data.length - 1) * percentile / 100] * 1e-3;
	}

	static void report(int actors, int block) {
		Control.check(index == SAMPLES, "Incomplete sample");
		for (int i = 0; i < index; i++) {
			gpu[i] = GL33C.glGetQueryObjectui64(queries[2 * i + 1], GL33C.GL_QUERY_RESULT)
					- GL33C.glGetQueryObjectui64(queries[2 * i], GL33C.GL_QUERY_RESULT);
			Control.check(gpu[i] > 0, "Invalid timestamp");
		}
		Arrays.sort(cpu);
		Arrays.sort(gpu);
		Arrays.sort(stage);
		String path = mode == 3 ? "compute" : mode == 2 ? "palette" : mode == 1 ? "parts" : shader ? "eyelib" : "direct";
		if (TIMING) {
			path = mode == 0 ? "direct" : "world";
			Control.LOG.info("ACTOR_PALETTE block={} mode={} rigidUpload={} skinUpload={} skinCopy={} skinCapacity={}",
					block, path, matrixBytes, skinUploads, skinCopies, skinCapacity);
		}
		Control.LOG.info(String.format(Locale.ROOT,
				"ACTOR_STUDY actors=%d block=%d mode=%s n=%d cpuUs=%.1f/%.1f gpuUs=%.1f/%.1f stagesUs=%.1f/%.1f mdi=%d commands=%d layers=%d shadow=%d poseInput=%d meshWrites=%d frozen=%s solves=%d jobs=%d computeBytes=%d reused=%d matrixBytes=%d",
				actors, block, path, index, micros(cpu, 50), micros(cpu, 95), micros(gpu, 50), micros(gpu, 95),
				micros(stage, 50), micros(stage, 95), calls, commands, layers, shadowLayers, bytes, writes.get() - meshWrites,
				FROZEN, dispatches, jobs, computeBytes, reused, matrixBytes));
		Control.check(meshWrites == writes.get(), "Warm actor geometry rebuilt");
		index = 0;
	}

	static void resetPoses() {
		held.clear();
	}

	static void close() {
		GL33C.glDeleteQueries(queries);
		resetPoses();
	}
}
