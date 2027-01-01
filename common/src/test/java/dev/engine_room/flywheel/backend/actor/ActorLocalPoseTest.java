package dev.engine_room.flywheel.backend.actor;

import java.nio.FloatBuffer;
import java.util.Arrays;

import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ActorLocalPoseTest {
	private final ActorGeometry mesh = new ActorGeometry(new int[]{4, 4}, (slot, out) -> {
		for (int i = 0; i < 4; ++i) out.vertex(i, slot, 0, -1, 0, 0, 0, 0, 1);
	});
	private final Vector3f zero = new Vector3f();
	private final Vector3f one = new Vector3f(1);
	private final Vector3fc[] pivots = {zero, one, zero};

	@Test
	void comparesSharedLayoutAndLocalChannelsToTheSlotsActuallyDrawn() {
		assertTrue(new ActorLocalPose(mesh, new int[]{-1, 0}, new Vector3fc[]{zero, one}, new int[]{0, 1}).savesUpload());
		assertFalse(new ActorLocalPose(mesh, new int[]{-1, 0, 1}, pivots, new int[]{0, -1, 1}).savesUpload());
	}

	@Test
	void sortsUnorderedParentsAndKeepsEmptyPivotsAfterDrawableSlots() {
		var local = new ActorLocalPose(mesh, new int[]{1, 2, -1}, pivots, new int[]{1, -1, 0});
		assertArrayEquals(new float[]{3, 1, 2, 3}, Arrays.copyOf(local.layout, 4));
		assertEquals(0, local.layout[4]);
		assertEquals(-1, local.layout[5]);
		int pivot = 4 + ActorLocalPose.NODE;
		assertEquals(2, local.layout[pivot]);
		assertEquals(0, local.layout[pivot + 1]);
		assertEquals(1, local.layout[pivot + 3]);
		assertEquals(-1, local.layout[pivot + 8]);
		assertEquals(1, local.layout[pivot + ActorLocalPose.NODE]);
		assertEquals(2, local.layout[pivot + ActorLocalPose.NODE + 1]);
		var pose = new ActorPose();
		pose.reset(2, 1, 1, 1, 1, 0, 0);
		local.reset(new Matrix4f(), new Matrix3f());
		local.append(new Vector3f(3, 0, 0), zero, one, false);
		local.append(zero, one, one, false);
		assertThrows(IllegalArgumentException.class, () -> pose.solve(local));
		local.append(new Vector3f(7, 0, 0), zero, one, true);
		assertTrue(local.complete());
		assertEquals(7, local.values[0]);
		assertEquals(1, local.values[9]);
		assertEquals(3, local.values[ActorLocalPose.CHANNELS]);
		assertEquals(0, local.values[ActorLocalPose.CHANNELS + 9]);
		pose.solve(local);
		assertSame(local, pose.locals);
		pose.clear();
		assertNull(pose.locals);
		assertEquals(0, pose.size());
		assertThrows(IllegalArgumentException.class, () -> pose.solve(local));
		pose.reset(2, 1, 1, 1, 1, 0, 0);
		pose.solve(local);
		pose.reset(2, 1, 1, 1, 1, 0, 0);
		assertNull(pose.locals);
		local.reset(new Matrix4f(), new Matrix3f());
		assertFalse(local.complete());
		local.append(new Vector3f(Float.NaN, 0, 0), zero, one, true);
		local.append(zero, zero, one, false);
		local.append(zero, zero, one, true);
		assertFalse(local.complete());
	}

	@Test
	void rejectsCyclesMissingParentsAndAmbiguousMappings() {
		int[] parts = {-1, 0, 1};
		assertThrows(IllegalArgumentException.class, () -> new ActorLocalPose(mesh, new int[]{2, -1, 0}, pivots, parts));
		assertThrows(IllegalArgumentException.class, () -> new ActorLocalPose(mesh, new int[]{4, 0, -1}, pivots, parts));
		int[] roots = {-1, -1, -1};
		assertThrows(IllegalArgumentException.class, () -> new ActorLocalPose(mesh, roots, pivots, new int[]{1, 1, 0}));
		assertThrows(IllegalArgumentException.class, () -> new ActorLocalPose(mesh, roots, pivots, new int[]{-1, -1, 1}));
		assertThrows(IllegalArgumentException.class, () -> new ActorLocalPose(mesh, roots, pivots, new int[]{0, 1, 2}));
	}

	@Test
	void schedulesWideAndDeepRigsWithoutRecursiveTraversal() {
		int n = 1025;
		var parents = new int[n];
		var parts = new int[n];
		var points = new Vector3fc[n];
		Arrays.fill(points, zero);
		Arrays.fill(parts, -1);
		parts[1] = 0;
		parts[n - 1] = 1;
		parents[0] = -1;
		var wide = new ActorLocalPose(mesh, parents, points, parts);
		assertEquals(2, wide.layout[0]);
		assertEquals(n, wide.layout[2]);
		for (int i = 1; i < n; ++i) parents[i] = i - 1;
		var deep = new ActorLocalPose(mesh, parents, points, parts);
		assertEquals(n, deep.layout[0]);
		assertEquals(n, deep.layout[n]);
	}

	@Test
	void disjointLayersKeepSeparateVisibilityAndIgnoreStaleParts() {
		var pose = new ActorPose();
		var token = new Object();
		var combined = FloatBuffer.allocate(2 * ActorPose.STRIDE + 3);
		pose.reset(2, 1, 1, 1, 1, 0, 0);
		pose.layerGroup(token);
		pose.set(0, new Matrix4f().translation(4, 0, 0), new Matrix3f());
		pose.show(0);
		pose.palette(combined.position(3), mesh, false);
		assertEquals(1, combined.get(3 + 23));
		assertEquals(-1, combined.get(3 + 28 + 15));
		pose.reset(2, 1, 1, 1, 1, 0, 0);
		assertNull(pose.layerGroup());
		pose.layerGroup(token);
		pose.set(1, new Matrix4f().translation(8, 0, 0), new Matrix3f());
		pose.show(1);
		assertTrue(pose.mergeDisjoint(combined, 3, mesh, 2));
		assertEquals(1, combined.get(3 + 23));
		assertEquals(2, combined.get(3 + 28 + 23));
		assertEquals(4, combined.get(3 + 12));
		assertEquals(8, combined.get(3 + 28 + 12));
		assertEquals(combined.capacity(), combined.position());
		var before = combined.array().clone();
		assertFalse(pose.mergeDisjoint(combined, 3, mesh, 4));
		assertArrayEquals(before, combined.array());
		pose.set(1, new Matrix4f(), new Matrix3f(), 0xf000f0);
		assertNull(pose.layerGroup());
	}

	@Test
	void gpuLayersShareOnlyAnExactHierarchyAndKeepMasksAtomic() {
		var local = new ActorLocalPose(mesh, new int[]{-1, 0, 1}, pivots, new int[]{-1, 0, 1});
		local.reset(new Matrix4f(), new Matrix3f());
		local.append(zero, zero, one, true);
		local.append(zero, zero, one, true);
		local.append(zero, zero, one, false);
		var staged = FloatBuffer.allocate(7 + local.values.length).position(7).put(local.values);
		local.reset(new Matrix4f(), new Matrix3f());
		local.append(zero, zero, one, true);
		local.append(zero, zero, one, false);
		local.append(zero, zero, one, true);
		assertTrue(local.mergeVisibility(staged, 7, 2));
		assertEquals(1, staged.get(7 + 9));
		assertEquals(2, staged.get(7 + 19));
		assertEquals(3, staged.get(7 + 29));
		assertTrue(local.mergeVisibility(staged, 7, 0x8000));
		assertEquals(0x8002, staged.get(7 + 19));
		var before = staged.array().clone();
		local.values[28] = .5f;
		assertFalse(local.mergeVisibility(staged, 7, 4));
		assertArrayEquals(before, staged.array());
	}

	@Test
	void singularScalePreservesSurvivingPlaneNormalAndClearsOnReuse() {
		var pose = new ActorPose();
		var data = FloatBuffer.allocate(2 * ActorPose.STRIDE);
		pose.reset(2, 1, 1, 1, 1, 0, 0);
		var plane = new Matrix4f().scale(-2, 3, 0);
		var broken = plane.normal(new Matrix3f());
		assertFalse(broken.isFinite());
		pose.set(0, plane, broken);
		pose.show(0);
		pose.palette(data, mesh, false);
		for (int i = 0; i < ActorPose.STRIDE; ++i) assertTrue(Float.isFinite(data.get(i)));
		assertEquals(-6, data.get(26));
		assertEquals(1, data.get(27));
		pose.set(0, new Matrix4f(), new Matrix3f());
		pose.palette(data.clear(), mesh, false);
		assertEquals(1, data.get(26));
		assertEquals(0, data.get(27));
	}
}
