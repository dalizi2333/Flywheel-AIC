package dev.engine_room.flywheel.backend.actor;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.util.Arrays;

import org.joml.Matrix3f;
import org.joml.Matrix3fc;
import org.joml.Matrix4fc;
import org.jspecify.annotations.Nullable;

import dev.engine_room.flywheel.lib.instance.PosedInstance;

/**
 * Reusable scratch for one synchronous submission, with evaluated matrices or local channels.
 * Slots are dense indices in the mesh, not entity or animation-library identifiers.
 */
public final class ActorPose {
	// std140: mat4 + three padded columns, with an extra vec4 and ivec4 per page.
	static final int PAGE = 128;
	static final int STRIDE = 28;
	static final int PAGE_BYTES = 32 + Float.BYTES * STRIDE * PAGE;
	private float[] data = new float[0];
	private byte[] status = new byte[0];
	private int count;
	private float red, green, blue, alpha;
	private int light, overlay;
	@Nullable ActorLocalPose locals;
	private @Nullable Object layers;
	private boolean lightOverride;
	private final Matrix3f areaNormal = new Matrix3f();

	/** Number of transforms in a single draw, independent of the total mesh size. */
	public static int pageCapacity() {
		return PAGE;
	}

	/** Drop references to the last local rig while retaining reusable numeric storage. */
	public void clear() {
		locals = null;
		layers = null;
		lightOverride = false;
		count = 0;
	}

	/**
	 * Optional identity token for adjacent materials of the same actor in the same pass.
	 * Use a fresh token per actor submission. Color, overlay and packed light stay per layer.
	 */
	public void layerGroup(Object token) {
		layers = token;
	}

	@Nullable Object layerGroup() {
		return lightOverride ? null : layers;
	}

	public void reset(int parts, float red, float green, float blue, float alpha, int light, int overlay) {
		clear();
		if (parts <= 0) throw new IllegalArgumentException("Empty pose");
		if (status.length < parts) {
			data = new float[Math.multiplyExact(parts, STRIDE)];
			status = new byte[parts];
		} else {
			Arrays.fill(status, 0, parts, (byte) 0);
		}
		this.count = parts;
		this.red = red;
		this.green = green;
		this.blue = blue;
		this.alpha = alpha;
		this.light = light;
		this.overlay = overlay;
	}

	/** Select a complete local hierarchy instead of baked world matrices for this submission. */
	public void solve(ActorLocalPose pose) {
		if (pose.geometry.partCount() != count || !pose.complete()) throw new IllegalArgumentException("Incomplete pose");
		locals = pose;
	}

	/** Copy both matrices before the host reuses or pops its stack. Only affine poses are supported. */
	public void set(int slot, Matrix4fc position, Matrix3fc normal) {
		check(slot);
		int at = slot * STRIDE;
		position.get(data, at);
		// A single collapsed axis makes the inverse transpose undefined. The cofactor
		// still maps the normals of any surviving planes and never divides by scale.
		boolean singular = !normal.isFinite();
		if (singular) normal = areaNormal.set(position).cofactor();
		data[at + 27] = singular ? 1 : 0;
		// Copy the host normal matrix, including mirrored scales and non-uniform scaling.
		data[at + 16] = normal.m00();
		data[at + 17] = normal.m01();
		data[at + 18] = normal.m02();
		// Unused fourth lanes of the std140 normal columns carry an optional light override.
		data[at + 19] = -1f;
		data[at + 23] = 0;
		data[at + 20] = normal.m10();
		data[at + 21] = normal.m11();
		data[at + 22] = normal.m12();
		data[at + 24] = normal.m20();
		data[at + 25] = normal.m21();
		data[at + 26] = normal.m22();
		status[slot] |= 1;
	}

	/** Keep luminous parts in their authored order without splitting the mesh or growing the palette. */
	public void set(int slot, Matrix4fc position, Matrix3fc normal, int packedLight) {
		set(slot, position, normal);
		lightOverride = true;
		int at = slot * STRIDE;
		data[at + 19] = packedLight & 65535;
		data[at + 23] = packedLight >>> 16;
	}

	/** Hidden by default. A visibility bit without a matrix must not resurrect an old pose. */
	public void show(int slot) {
		check(slot);
		status[slot] |= 2;
	}

	private void check(int slot) {
		if (slot < 0 || slot >= count) throw new IndexOutOfBoundsException(slot);
	}

	int size() {
		return count;
	}

	boolean visible(int slot) {
		return status[slot] == 3;
	}

	// The bottom row is redundant in an affine matrix. Carry the local sphere in
	// those four floats for the compute shader without growing the pose payload.
	void palette(FloatBuffer out, ActorGeometry geometry, boolean centerLight) {
		int first = out.position();
		out.put(data, 0, count * STRIDE);
		boolean grouped = layerGroup() != null;
		for (int i = 0; i < count; ++i) {
			var sphere = geometry.parts[i].boundingSphere();
			int at = first + i * STRIDE;
			out.put(at + 3, sphere.x());
			out.put(at + 7, sphere.y());
			out.put(at + 11, sphere.z());
			out.put(at + 15, visible(i) ? sphere.w() : -1);
			if (grouped) out.put(at + 23, visible(i) ? 1 : 0);
			if (centerLight && out.get(at + 19) >= 0) {
				out.put(at + 19, out.get(at + 19) + 8);
				out.put(at + 23, out.get(at + 23) + 8);
			}
		}
	}

	// With no per-part light override, ny.w is free for a 16-bit material mask.
	// The first layer may not even have evaluated the hidden bones. Copy the
	// second layer's own matrices and never require the two hidden sets to agree.
	boolean mergeDisjoint(FloatBuffer out, int start, ActorGeometry geometry, int mask) {
		for (int i = 0; i < count; ++i) {
			if (visible(i) && out.get(start + i * STRIDE + 15) >= 0) return false;
		}
		for (int i = 0; i < count; ++i) {
			if (!visible(i)) continue;
			int src = i * STRIDE;
			int at = start + src;
			out.put(at, data, src, STRIDE);
			var sphere = geometry.parts[i].boundingSphere();
			out.put(at + 3, sphere.x());
			out.put(at + 7, sphere.y());
			out.put(at + 11, sphere.z());
			out.put(at + 15, sphere.w());
			out.put(at + 23, mask);
		}
		return true;
	}

	// 26.1's entity shader samples the texel center. Native Flywheel divides by
	// 256 without that half-texel shift. Colorwheel consumes separate light UVs.
	static int worldLight(int packed, boolean centerLight) {
		if (!centerLight) return packed;
		int block = Math.min(240, packed & 65535), sky = Math.min(240, packed >>> 16);
		return (block + 8) | ((sky + 8) << 16);
	}

	void appearance(ActorInstance instance, boolean centerLight) {
		instance.color(red, green, blue, alpha);
		instance.overlay(overlay);
		instance.light(worldLight(light, centerLight));
	}

	void place(PosedInstance instance, int slot, Matrix4fc position, Matrix3fc normal, float x, float y, float z, boolean centerLight) {
		int at = slot * STRIDE;
		instance.pose.set(data, at).mulLocal(position).translateLocal(x, y, z);
		instance.normal.set(data[at + 16], data[at + 17], data[at + 18],
				data[at + 20], data[at + 21], data[at + 22],
				data[at + 24], data[at + 25], data[at + 26]).mulLocal(normal);
		instance.color(red, green, blue, alpha);
		instance.overlay(overlay);
		int packed = data[at + 19] < 0 ? light : ((int) data[at + 19] | (int) data[at + 23] << 16);
		instance.light(worldLight(packed, centerLight));
		instance.setChanged();
	}

	boolean preparePage(int first) {
		boolean any = false;
		int end = Math.min(first + PAGE, count);
		for (int slot = first; slot < end; slot++) {
			boolean shown = status[slot] == 3;
			// The affine bottom-right component doubles as a clip bit. Set every slot on reuse.
			data[slot * STRIDE + 15] = shown ? 1 : 0;
			any |= shown;
		}
		return any;
	}

	void write(ByteBuffer destination, int first) {
		destination.putFloat(red).putFloat(green).putFloat(blue).putFloat(alpha);
		destination.putInt(overlay & 65535).putInt(overlay >>> 16).putInt(light & 65535).putInt(light >>> 16);
		destination.asFloatBuffer().put(data, first * STRIDE, Math.min(PAGE, count - first) * STRIDE);
	}
}
