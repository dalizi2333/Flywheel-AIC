package dev.engine_room.flywheel.actorcheck;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.lwjgl.opengl.GL43C;

import dev.engine_room.flywheel.backend.actor.ActorGeometry;
import dev.engine_room.flywheel.backend.actor.ActorPose;
import dev.engine_room.flywheel.lib.util.ShadersModHelper;

/** Test-only, after the dispatch and before culling. Never use in a performance run. */
public final class SolveProbe {
	private record Expected(int offset, int layerMask, float[] pose, byte[] status) {}
	private static final List<Expected> pending = new ArrayList<>();
	private static final int[] frames = new int[2], checked = new int[2], singular = new int[2];
	private static final float[] error = new float[2];
	private static final float[] position = new float[2], linear = new float[2], relative = new float[2];
	private static final double[] direction = new double[2];
	private static final Field DATA = field(ActorPose.class, "data");
	private static final Field STATUS = field(ActorPose.class, "status");
	private static final Field LOCAL = field(ActorPose.class, "locals");

	private static Field field(Class<?> type, String name) {
		try {
			Field f = type.getDeclaredField(name);
			f.setAccessible(true);
			return f;
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	public static void record(ActorGeometry mesh, ActorPose pose, int first, int layerMask) {
		try {
			var local = LOCAL.get(pose);
			if (local == null) throw new AssertionError("Unexpected CPU hierarchy");
			int parts = mesh.partCount();
			pending.add(new Expected(first, layerMask, Arrays.copyOf((float[]) DATA.get(pose), parts * 28),
					Arrays.copyOf((byte[]) STATUS.get(pose), parts)));
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	public static void check() {
		boolean shadow = ShadersModHelper.isRenderingShadowPass();
		int pass = shadow ? 1 : 0;
		int binding = GL43C.glGetIntegeri(GL43C.GL_SHADER_STORAGE_BUFFER_BINDING, 15);
		int previous = GL43C.glGetInteger(GL43C.GL_SHADER_STORAGE_BUFFER_BINDING);
		if (binding == 0 || pending.isEmpty()) throw new AssertionError("Empty compute pass");
		try {
			GL43C.glBindBuffer(GL43C.GL_SHADER_STORAGE_BUFFER, binding);
			GL43C.glMemoryBarrier(GL43C.GL_BUFFER_UPDATE_BARRIER_BIT);
			for (var expected : pending) compare(pass, expected);
		} finally {
			GL43C.glBindBuffer(GL43C.GL_SHADER_STORAGE_BUFFER, previous);
			pending.clear();
		}
		int n = ++frames[pass];
		if (n == 16 || n % 200 == 0) {
			System.out.println("ACTOR_SOLVE_PASS shadow=" + shadow + " batches=" + n + " bones=" + checked[pass]
					+ " singular=" + singular[pass] + " maxError=" + error[pass]
					+ " translation=" + position[pass] + " linear=" + linear[pass]
					+ " relative=" + relative[pass] + " normalDirection=" + direction[pass]);
		}
	}

	private static void compare(int pass, Expected expected) {
		var gpu = new float[expected.pose.length];
		GL43C.glGetBufferSubData(GL43C.GL_SHADER_STORAGE_BUFFER, (long) expected.offset * 112, gpu);
		for (int slot = 0; slot < expected.status.length; ++slot) {
			int at = slot * 28;
			boolean visible = expected.status[slot] == 3;
			boolean shown = gpu[at + 15] >= 0 && (expected.layerMask == 0 || ((int) gpu[at + 23] & expected.layerMask) != 0);
			if (visible != shown) throw new AssertionError("Visibility mismatch at part " + slot + ", layer " + expected.layerMask);
			if (!visible) continue;
			gpu[at + 3] = gpu[at + 7] = gpu[at + 11] = 0;
			gpu[at + 15] = 1;
			if (expected.pose[at + 27] != gpu[at + 27]) throw new AssertionError("Singular transform mismatch at part " + slot);
			if (gpu[at + 27] != 0) singular[pass]++;
			for (int i = 0; i < 27; ++i) {
				if (i >= 16 && i % 4 == 3) continue;
				float reference = expected.pose[at + i];
				float actual = gpu[at + i];
				float delta = Math.abs(actual - reference);
				if (!(delta <= .00025f * Math.max(1, Math.abs(reference)))) {
					throw new AssertionError("Hierarchy mismatch part=" + slot + " lane=" + i + " gpu=" + actual + " host=" + reference);
				}
				error[pass] = Math.max(error[pass], delta);
				relative[pass] = Math.max(relative[pass], delta / Math.max(1, Math.abs(reference)));
				if (i < 12) linear[pass] = Math.max(linear[pass], delta);
				else if (i < 15) position[pass] = Math.max(position[pass], delta);
			}
			// Inverse scales can make one component enormous. Compare normalized column
			// directions in addition to the per-component check, excluding collapsed axes.
			for (int i = at + 16; i < at + 28; i += 4) {
				double h = length(expected.pose, i), g = length(gpu, i);
				if (h < 1e-8 || g < 1e-8) continue;
				double delta = 0;
				for (int j = 0; j < 3; j++) {
					double d = expected.pose[i + j] / h - gpu[i + j] / g;
					delta += d * d;
				}
				direction[pass] = Math.max(direction[pass], Math.sqrt(delta));
				if (!(direction[pass] <= .0005)) throw new AssertionError("Normal direction mismatch " + direction[pass]);
			}
			checked[pass]++;
		}
	}

	private static double length(float[] xyz, int first) {
		double x = xyz[first], y = xyz[first + 1], z = xyz[first + 2];
		return Math.sqrt(x * x + y * y + z * z);
	}
}
