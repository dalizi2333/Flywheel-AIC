package dev.engine_room.flywheel.backend.actor;

import org.joml.Vector4f;
import org.joml.Vector4fc;
import org.jspecify.annotations.Nullable;

import dev.engine_room.flywheel.api.vertex.MutableVertexList;
import dev.engine_room.flywheel.lib.model.QuadMesh;
import net.minecraft.util.ARGB;

/**
 * Reusable, rigid quad parts. The source must remain immutable and replayable until
 * the world releases this model. It is read for bounds and on mesh-pool uploads only.
 */
public final class ActorGeometry {
	@FunctionalInterface
	public interface Source {
		void write(int part, Vertex out);
	}

	@FunctionalInterface
	public interface Vertex {
		void vertex(float x, float y, float z, int argb, float u, float v, float nx, float ny, float nz);
	}

	final Part[] parts;
	final QuadMesh whole;
	private volatile @Nullable Source source;

	public ActorGeometry(int[] counts, Source source) {
		var pages = ActorMesh.pages(counts);
		this.source = source;
		parts = new Part[counts.length];
		for (int i = 0; i < counts.length; ++i) {
			parts[i] = new Part(i, counts[i], source);
		}
		whole = new Whole(pages[pages.length - 1]);
	}

	public int partCount() {
		return parts.length;
	}

	/**
	 * Permanently invalidate this mesh and release its source, even if the world stops
	 * rendering before pool compaction. Call on the render thread after the last use.
	 */
	public void retire() {
		source = null;
	}

	boolean retired() {
		return source == null;
	}

	private final class Whole implements QuadMesh {
		private final int count;
		private final Vector4f bounds = new Vector4f();

		Whole(int count) {
			this.count = count;
			for (var part : parts) {
				var s = part.sphere;
				float reach = (float) Math.sqrt(s.x * s.x + s.y * s.y + s.z * s.z) + s.w;
				bounds.w = Math.max(bounds.w, reach);
			}
		}

		@Override
		public int vertexCount() {
			return count;
		}

		@Override
		public Vector4fc boundingSphere() {
			return bounds;
		}

		@Override
		public void write(MutableVertexList list) {
			int base = 0;
			for (Part part : parts) {
				part.write(list, base, part.slot);
				base += part.count;
			}
		}
	}

	final class Part implements QuadMesh {
		private final int slot;
		private final int count;
		private final Vector4f sphere = new Vector4f();

		private Part(int slot, int count, Source source) {
			this.slot = slot;
			this.count = count;
			var bounds = new Bounds();
			source.write(slot, bounds);
			if (bounds.written != count) throw new IllegalArgumentException("Unexpected vertex count at " + slot);
			bounds.sphere(sphere);
		}

		@Override
		public int vertexCount() {
			return count;
		}

		@Override
		public Vector4fc boundingSphere() {
			return sphere;
		}

		@Override
		public void write(MutableVertexList list) {
			write(list, 0, 0);
		}

		void write(MutableVertexList list, int base, int slotId) {
			var writer = new Vertex() {
				int at = base;

				@Override
				public void vertex(float x, float y, float z, int argb, float u, float v, float nx, float ny, float nz) {
					if (at - base >= count) throw new IllegalStateException("Changed actor source");
					list.x(at, x);
					list.y(at, y);
					list.z(at, z);
					list.r(at, ARGB.red(argb) / 255f);
					list.g(at, ARGB.green(argb) / 255f);
					list.b(at, ARGB.blue(argb) / 255f);
					list.a(at, ARGB.alpha(argb) / 255f);
					list.u(at, u);
					list.v(at, v);
					list.normalX(at, nx);
					list.normalY(at, ny);
					list.normalZ(at, nz);
					list.light(at, 0);
					list.overlay(at, slotId);
					at++;
				}
			};
			var current = source;
			if (current != null) {
				current.write(slot, writer);
			} else {
				// A pending pool repack may still see a retired mesh. Preserve offsets
				// and overwrite its old range with invisible, degenerate primitives.
				for (int i = 0; i < count; ++i) writer.vertex(0, 0, 0, 0, 0, 0, 0, 1, 0);
			}
			if (writer.at - base != count) throw new IllegalStateException("Changed actor source");
		}
	}

	private static final class Bounds implements Vertex {
		float x0 = Float.POSITIVE_INFINITY, y0 = Float.POSITIVE_INFINITY, z0 = Float.POSITIVE_INFINITY;
		float x1 = Float.NEGATIVE_INFINITY, y1 = Float.NEGATIVE_INFINITY, z1 = Float.NEGATIVE_INFINITY;
		int written;

		@Override
		public void vertex(float x, float y, float z, int argb, float u, float v, float nx, float ny, float nz) {
			x0 = Math.min(x0, x);
			y0 = Math.min(y0, y);
			z0 = Math.min(z0, z);
			x1 = Math.max(x1, x);
			y1 = Math.max(y1, y);
			z1 = Math.max(z1, z);
			written++;
		}

		void sphere(Vector4f result) {
			float x = x1 - x0, y = y1 - y0, z = z1 - z0;
			result.set((x0 + x1) * 0.5f, (y0 + y1) * 0.5f, (z0 + z1) * 0.5f,
					(float) Math.sqrt(x * x + y * y + z * z) * 0.5f);
			if (!result.isFinite()) throw new IllegalArgumentException("Invalid actor bounds");
		}
	}
}
