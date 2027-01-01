package dev.engine_room.flywheel.backend.actor;

import java.nio.FloatBuffer;
import java.util.Arrays;

import org.joml.Matrix3f;
import org.joml.Matrix3fc;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3fc;

/**
 * Local animation channels for one rigid mesh. The node order can differ from mesh slots,
 * and pivots without geometry can still have children. Root transforms include the host basis.
 * This object is reusable as soon as WorldActors.submit returns.
 */
public final class ActorLocalPose {
	static final int CHANNELS = 10;
	static final int NODE = 9;
	final ActorGeometry geometry;
	final Matrix4f root = new Matrix4f();
	final Matrix3f normal = new Matrix3f();
	final float[] layout;
	final float[] values;
	private final int[] slots;
	private int next;
	private boolean valid;

	/**
	 * Map each node to its parent (-1 for a root), pivot and mesh part (-1 for an empty node).
	 * Every geometry part must have exactly one node. All inputs are copied.
	 */
	public ActorLocalPose(ActorGeometry geometry, int[] parents, Vector3fc[] pivots, int[] parts) {
		int n = parents.length;
		if (n == 0 || n > ActorPalette.MAX_BYTES / (Float.BYTES * ActorPose.STRIDE)
				|| pivots.length != n || parts.length != n || n < geometry.partCount()) {
			throw new IllegalArgumentException("Invalid rig dimensions");
		}
		this.geometry = geometry;
		slots = new int[n];
		int empty = geometry.partCount();
		boolean[] assigned = new boolean[empty];
		int[] first = new int[n], sibling = new int[n], order = new int[n], ends = new int[n];
		Arrays.fill(first, -1);
		int tail = 0;
		for (int i = 0; i < n; ++i) {
			int slot = parts[i];
			if (slot < -1 || slot >= assigned.length || (slot >= 0 && assigned[slot]) || !pivots[i].isFinite()) {
				throw new IllegalArgumentException("Invalid part or pivot");
			}
			if (slot >= 0) assigned[slot] = true;
			slots[i] = slot < 0 ? empty++ : slot;
			int parent = parents[i];
			if (parent == -1) {
				order[tail++] = i;
			} else {
				if (parent < 0 || parent >= n) throw new IllegalArgumentException("Invalid parent");
				sibling[i] = first[parent];
				first[parent] = i;
			}
		}
		if (empty != n) throw new IllegalArgumentException("Missing mesh parts");
		int head = 0, levels = 0;
		while (head < tail) {
			int end = tail;
			ends[levels++] = end;
			while (head < end) {
				for (int node = first[order[head++]]; node >= 0; node = sibling[node]) order[tail++] = node;
			}
		}
		if (tail != n) throw new IllegalArgumentException("Cyclic hierarchy");

		// The schedule is level-ordered, while channels and the result use dense part order.
		layout = new float[1 + levels + n * NODE];
		layout[0] = levels;
		for (int i = 0; i < levels; ++i) layout[1 + i] = ends[i];
		for (int i = 0; i < n; ++i) {
			int node = order[i], index = 1 + levels + i * NODE;
			layout[index] = slots[node];
			layout[index + 1] = parents[node] < 0 ? -1 : slots[parents[node]];
			var pivot = pivots[node];
			layout[index + 2] = pivot.x();
			layout[index + 3] = pivot.y();
			layout[index + 4] = pivot.z();
			if (parts[node] >= 0) {
				var sphere = geometry.parts[parts[node]].boundingSphere();
				layout[index + 5] = sphere.x();
				layout[index + 6] = sphere.y();
				layout[index + 7] = sphere.z();
				layout[index + 8] = sphere.w();
			} else {
				layout[index + 8] = -1;
			}
		}
		values = new float[n * CHANNELS];
	}

	public int size() {
		return slots.length;
	}

	// Some outfits reference a few bones at the ends of deep public chains. Avoid uploading
	// more data than their evaluated matrices, including the amortized schedule and job table.
	boolean savesUpload() {
		int group = ActorPopulation.GROUP_SIZE;
		return layout.length + group * (3 + 25 + values.length) < group * geometry.partCount() * ActorPose.STRIDE;
	}

	public void reset(Matrix4fc transform, Matrix3fc normal) {
		root.set(transform);
		this.normal.set(normal);
		next = 0;
		valid = transform.isFinite() && normal.isFinite();
	}

	/** Append in constructor order. Rotations are radians, composed as Rz Ry Rx before scaling. */
	public void append(Vector3fc position, Vector3fc rotation, Vector3fc scale, boolean visible) {
		if (next >= slots.length) throw new IllegalStateException("Too many nodes");
		int at = slots[next++] * CHANNELS;
		valid &= position.isFinite() && rotation.isFinite() && scale.isFinite();
		values[at] = position.x();
		values[at + 1] = position.y();
		values[at + 2] = position.z();
		values[at + 3] = rotation.x();
		values[at + 4] = rotation.y();
		values[at + 5] = rotation.z();
		values[at + 6] = scale.x();
		values[at + 7] = scale.y();
		values[at + 8] = scale.z();
		values[at + 9] = visible ? 1 : 0;
	}

	public boolean complete() {
		return valid && next == slots.length;
	}

	// The staged record is immutable except for visibility. No probabilistic hashes.
	boolean mergeVisibility(FloatBuffer input, int start, int mask) {
		for (int i = 0; i < values.length; i += CHANNELS) {
			for (int k = 0; k < CHANNELS - 1; ++k) {
				if (values[i + k] != input.get(start + i + k)) return false;
			}
		}
		for (int i = CHANNELS - 1; i < values.length; i += CHANNELS) {
			if (values[i] != 0) input.put(start + i, input.get(start + i) + mask);
		}
		return true;
	}
}
