package dev.engine_room.flywheel.backend.actor;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;

import org.jetbrains.annotations.Nullable;
import org.joml.Vector3fc;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import dev.engine_room.flywheel.api.skin.ClientSkins;
import dev.engine_room.flywheel.api.skin.EntitySkinHost;
import dev.engine_room.flywheel.api.skin.SkinAsset;
import dev.engine_room.flywheel.api.skin.SkinTextures;
import dev.engine_room.flywheel.api.skin.SkinUpdate;
import net.minecraft.resources.Identifier;

/**
 * Render-thread FWS receiver for actor hosts. Bindings are per target. Geometry, material and
 * reusable rig scratch belong to the live model. Never store a Model in a persistent render state, a
 * resource pack or an atlas. Resolve it from the public target when submitting each frame.
 */
public final class SessionParts implements ClientSkins.Receiver {
	private final SkinTextures textures = new SkinTextures();
	private final Map<Identifier, Model> active = new HashMap<>();
	private final Map<UUID, Identifier> entities = new HashMap<>();
	private final Map<SkinAsset, Model> shared = new IdentityHashMap<>();
	private long installs, uploads, releases;

	public SessionParts(Identifier adapter) {
		ClientSkins.register(adapter, this);
	}

	/** Look up a visible entity without formatting its UUID on every frame. */
	public @Nullable Identifier entityTarget(UUID entity) {
		return entities.get(entity);
	}

	public @Nullable Model get(Identifier target) {
		return active.get(target);
	}

	/** An opaque per-installation marker. GUI caches must not use the Model itself as a key. */
	public @Nullable Object iconIdentity(Identifier target) {
		var binding = textures.get(target);
		return binding == null ? null : binding.iconIdentity();
	}

	@Override
	public boolean supportsItemMaterials() {
		return true;
	}

	@Override
	public void replaceModel(SkinUpdate update, SkinAsset asset) {
		textures.installItem(update, asset);
		var model = shared.computeIfAbsent(asset, key -> new Model(key, textures.get(update.target()).base()));
		model.references++;
		release(active.put(update.target(), model));
		var entity = EntitySkinHost.entityId(update.target());
		if (entity != null) entities.put(entity, update.target());
		installs++;
	}

	@Override
	public void replace(SkinUpdate update) {
		// Without a geometry contract a palette has no meaningful UV mapping to the public mesh.
		if (update.base() != null) throw new IllegalArgumentException("Expected a complete session model");
		release(active.remove(update.target()));
		var entity = EntitySkinHost.entityId(update.target());
		if (entity != null) entities.remove(entity);
		textures.replace(update);
	}

	private void release(@Nullable Model model) {
		if (model != null && --model.references == 0) {
			shared.remove(model.asset);
			model.releaseMeshes();
		}
	}

	/** Release the GPU copy on resource reload. The connection still owns the authorized bytes. */
	public void releaseMeshes() {
		shared.values().forEach(Model::releaseMeshes);
	}

	@Override
	public void disconnect() {
		active.clear();
		entities.clear();
		for (var model : shared.values()) {
			model.references = 0;
			model.releaseMeshes();
		}
		shared.clear();
		textures.disconnect();
	}

	public record Stats(int targets, int models, long installs, long uploads, long releases) {}

	public Stats stats() {
		return new Stats(active.size(), shared.size(), installs, uploads, releases);
	}

	@FunctionalInterface
	public interface Vertex {
		void add(float x, float y, float z, float u, float v, float nx, float ny, float nz);
	}

	/** Constructs a skeleton bound to the session mesh without exposing the mesh or its source. */
	@FunctionalInterface
	public interface PoseFactory {
		ActorLocalPose create(int[] parents, Vector3fc[] pivots, int[] slots);
	}

	public final class Model {
		private final SkinAsset asset;
		private final Identifier texture;
		private final String[] names;
		private final ActorMesh[] groups;
		private ActorMesh body;
		private ActorGeometry world;
		private Object skeleton;
		private Object bound;
		private int references;

		private Model(SkinAsset asset, Identifier texture) {
			this.asset = asset;
			this.texture = texture;
			names = asset.partNames().toArray(String[]::new);
			groups = new ActorMesh[names.length];
		}

		public Identifier texture() { return texture; }
		public int size() { return names.length; }
		public String name(int slot) { return names[slot]; }
		public int slot(String part) {
			for (int i = 0; i < names.length; i++) if (names[i].equals(part)) return i;
			return -1;
		}

		private ActorGeometry geometry() {
			if (references == 0) throw new IllegalStateException("Released session model");
			if (world == null) {
				world = new ActorGeometry(counts(), (slot, out) ->
						write(slot, (x, y, z, u, v, nx, ny, nz) -> out.vertex(x, y, z, -1, u, v, nx, ny, nz)));
				uploads++;
			}
			return world;
		}

		/**
		 * Bind only the latest public skeleton by identity. Scratch is reused synchronously, never
		 * across a reload, replacement or final release. Do not retain the factory or the result.
		 */
		public <T> T bindRig(Object skeleton, Class<T> type, Function<PoseFactory, T> build) {
			if (references == 0) throw new IllegalStateException("Released session model");
			if (this.skeleton != skeleton || !type.isInstance(bound)) {
				T created = build.apply((parents, pivots, slots) -> new ActorLocalPose(geometry(), parents, pivots, slots));
				bound = Objects.requireNonNull(created);
				this.skeleton = skeleton;
			}
			return type.cast(bound);
		}

		/** Submit only a live binding. Keep the session geometry internal to avoid host retention. */
		public boolean submit(WorldActors actors, Identifier entity, ActorPose pose, RenderPipeline pipeline) {
			if (references == 0 || !WorldActors.supports(pipeline) || pipeline.getStencilTest().isPresent()) return false;
			return actors.submit(entity, geometry(), pose, pipeline, texture);
		}

		private int[] counts() {
			int[] counts = new int[names.length];
			for (int i = 0; i < counts.length; i++) counts[i] = asset.part(names[i]).vertexCount();
			return counts;
		}

		/** One paged mesh for all the bones of a rig. */
		public ActorMesh mesh() {
			if (references == 0) throw new IllegalStateException("Released session model");
			if (body == null) {
				body = new ActorMesh(counts(), this::upload);
				uploads++;
			}
			return body;
		}

		/** Independently drawn groups, e.g. a sword in one hand and a sheath in the other. */
		public ActorMesh group(int slot) {
			if (references == 0) throw new IllegalStateException("Released session model");
			if (groups[slot] == null) {
				int count = asset.part(names[slot]).vertexCount();
				groups[slot] = new ActorMesh(new int[]{count}, (ignored, out) -> upload(slot, out));
				uploads++;
			}
			return groups[slot];
		}

		private void upload(int slot, ActorMesh.Writer out) {
			write(slot, (x, y, z, u, v, nx, ny, nz) -> out.vertex(x, y, z, -1, u, v, nx, ny, nz));
		}

		/** The host vertex path is used for shader packs, foil and unsupported pipelines. */
		public void write(int slot, Vertex out) {
			if (references == 0) return;
			asset.part(names[slot]).write(new Quad(out));
		}

		public void drawHost(int slot, PoseStack.Pose matrix, VertexConsumer consumer, int color, int light, int overlay) {
			write(slot, (x, y, z, u, v, nx, ny, nz) -> consumer.addVertex(matrix, x, y, z)
					.setColor(color).setUv(u, v).setOverlay(overlay).setLight(light).setNormal(matrix, nx, ny, nz));
		}

		private void releaseMeshes() {
			skeleton = bound = null;
			if (world != null) {
				world.retire();
				world = null;
				releases++;
			}
			if (body != null) {
				body.close();
				body = null;
				releases++;
			}
			for (int i = 0; i < groups.length; i++) {
				if (groups[i] == null) continue;
				groups[i].close();
				groups[i] = null;
				releases++;
			}
		}
	}

	// Flat normals from the two diagonals also work for triangles with a repeated last corner.
	private static final class Quad implements SkinAsset.VertexWriter {
		private final Vertex out;
		private final float[] p = new float[20];
		private int i;

		Quad(Vertex out) {
			this.out = out;
		}

		@Override
		public void vertex(float x, float y, float z, float u, float v) {
			p[i++] = x;
			p[i++] = y;
			p[i++] = z;
			p[i++] = u;
			p[i++] = v;
			if (i != 20) return;
			i = 0;
			float ax = p[10] - p[0], ay = p[11] - p[1], az = p[12] - p[2];
			float bx = p[15] - p[5], by = p[16] - p[6], bz = p[17] - p[7];
			float nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx;
			float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
			if (len == 0) {
				ny = 1;
				len = 1;
			}
			for (int j = 0; j < p.length; j += 5)
				out.add(p[j], p[j + 1], p[j + 2], p[j + 3], p[j + 4], nx / len, ny / len, nz / len);
		}
	}
}
