package dev.engine_room.flywheel.legacy;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import com.elfmcys.quickbuf.ProtoSource;
import com.elfmcys.ysm.format.schema.file.FileChunkDataSource;
import com.elfmcys.ysm.format.schema.model.ModelFileView;
import com.elfmcys.ysm.natives.legacy.LegacyModelImporter;
import com.elfmcys.ysm.proto.mixel.asset.model.data.BoneKeyFrameProto;
import com.elfmcys.ysm.proto.mixel.asset.model.data.CubeLegacyProto;
import com.elfmcys.ysm.proto.mixel.asset.model.data.CubesProto;
import com.elfmcys.ysm.proto.mixel.asset.model.data.GeoModelProto;
import dev.engine_room.flywheel.api.render.ModelData;
import it.unimi.dsi.fastutil.floats.FloatList;

/**
 * Local render probe for the official YSM 3.0 snap2 jar. Uses the public importer and
 * image codec. No game session, model scripts, or distribution of converted assets.
 * Caller initializes the matching JNI library and owns a private temporary staging directory.
 */
public final class LegacyModel {
	public static final int LOCAL_BYTES = 64;
	private static final int[] QUAD = {0, 1, 2, 2, 3, 0};

	private LegacyModel() {}

	/** Matching parent-first slot order. Locals are writable, with a literal preview pose. */
	public record Rig(ModelData data, ByteBuffer locals, List<String> names, float widthScale, float heightScale) {}

	public static ModelData load(Path src, Path staging) throws IOException {
		return read(src, staging).data();
	}

	public static Rig read(Path src, Path staging) throws IOException {
		var result = new LegacyModelImporter().stage(src.toRealPath(), staging.toRealPath());
		try (var channel = Files.newByteChannel(result.stagedContainer())) {
			var view = new ModelFileView(channel);
			if (!view.supported() || view.getPlayer() == null || !result.modelHash().equals(view.getModelHash()))
				throw new IOException("Invalid staged YSM player");
			var source = new FileChunkDataSource(result.stagedContainer());
			var player = view.getPlayer();
			var definition = player.readDefinition(() -> false, source);
			var main = definition.geoModels().get("main");
			if (main == null) throw new IOException("Missing YSM main geometry");
			var geometry = GeoModelProto.parseFrom(ProtoSource.newInstance(main.duplicate()));
			var texture = player.getTextureNames().stream().sorted().findFirst()
					.orElseThrow(() -> new IOException("Missing YSM player atlas"));
			var images = player.textureSources(source, texture);
			try (var uv = images.uv(); var normal = images.normal(); var specular = images.specular();
					var image = uv.open(); var pixels = image.decodeToBuffer()) {
				// Own a copy beyond the native decoder and temporary container lifetimes.
				var rgba = buffer(pixels.size()).put(pixels.nio()).flip();
				var settings = view.getMetadata().getPlayerSettings();
				var rig = bake(geometry, image.width(), image.height(), rgba, settings.widthScale(), settings.heightScale());
				var animations = definition.animationFiles().get("main");
				if (animations != null) {
					var slots = new HashMap<String, Integer>();
					for (int i = 0; i < rig.names().size(); i++) slots.put(rig.names().get(i), i);
					for (String clip : List.of("pre_parallel0", "parallel2", "idle_ground")) {
						for (var anim : animations.animations()) {
							if (!clip.equals(anim.name())) continue;
							for (var track : anim.boneAnimations()) {
								Integer slot = slots.get(track.boneName());
								if (slot == null) continue;
								int base = slot * LOCAL_BYTES;
								apply(rig.locals(), base, track.rotation(), 0);
								apply(rig.locals(), base, track.position(), 16);
								apply(rig.locals(), base, track.scale(), 48);
							}
						}
					}
					for (String group : System.getProperty("aic.probe.hide", "").split(",")) {
						if (group.isBlank()) continue;
						if (!slots.containsKey(group)) throw new IOException("Unknown preview group " + group);
						int base = slots.get(group) * LOCAL_BYTES;
						rig.locals().putInt(base+40, 0).putFloat(base+60, 1);
					}
				}
				return rig;
			}
		} finally {
			Files.deleteIfExists(result.stagedContainer());
		}
	}

	// Sample the first value of each selected channel. Expressions and controllers stay dormant.
	private static void apply(ByteBuffer out, int base, List<BoneKeyFrameProto> keys, int channel) throws IOException {
		if (keys.isEmpty()) return;
		var first = keys.getFirst();
		var values = first.post().isEmpty() || first.startTick() > 0 ? first.pre() : first.post();
		if (values.size() != 3) return;
		for (int i = 0; i < 3; i++) {
			if (!values.get(i).hasNum()) continue;
			float value = finite(values.get(i).num());
			int p = base + channel + 4*i;
			switch (channel) {
				case 0 -> out.putFloat(p, out.getFloat(p) + (float) Math.toRadians(i == 2 ? value : -value));
				case 16 -> out.putFloat(p, out.getFloat(p) + (i == 0 ? -value : value) / 16);
				case 48 -> out.putFloat(p, out.getFloat(p) * value);
			}
		}
	}

	private static ByteBuffer buffer(int size) {
		return ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder());
	}

	private static Rig bake(GeoModelProto geometry, int width, int height, ByteBuffer rgba,
			float widthScale, float heightScale) throws IOException {
		var bones = geometry.bones();
		int count = bones.size();
		if (count < 1 || count > 65536) throw new IOException("Invalid YSM bone count");
		var cubes = CubesProto.parseFrom(ProtoSource.newInstance(geometry.cubes().duplicate())).cubesLegacy();
		// Cube spans are in definition order and must stay attached to their original bone.
		int[] first = new int[count + 1];
		var byName = new HashMap<String, Integer>();
		var children = new ArrayList<List<Integer>>(count);
		for (int i = 0; i < count; i++) {
			var bone = bones.get(i);
			if (byName.put(bone.name(), i) != null) throw new IOException("Duplicate YSM bone");
			children.add(new ArrayList<>());
			int n = bone.cubeCount().orElse(0);
			if (n < 0 || n > cubes.size() - first[i]) throw new IOException("Invalid YSM cube span");
			first[i+1] = first[i] + n;
		}
		if (first[count] != cubes.size()) throw new IOException("Unassigned YSM cubes");

		var order = new ArrayList<Integer>(count);
		for (int i = 0; i < count; i++) {
			var bone = bones.get(i);
			if (bone.parentNullOrEmpty()) order.add(i);
			else {
				Integer parent = byName.get(bone.parentUnsafe());
				if (parent == null) throw new IOException("Missing YSM bone parent");
				children.get(parent).add(i);
			}
		}
		for (int i = 0; i < order.size(); i++) order.addAll(children.get(order.get(i)));
		if (order.size() != count) throw new IOException("Cyclic YSM bone hierarchy");

		long faces = 0;
		for (var cube : cubes) {
			if (cube.faceCount() < 0 || cube.faceCount() > 6) throw new IOException("Invalid YSM face count");
			faces += cube.faceCount();
		}
		var triangles = buffer(Math.toIntExact(faces * QUAD.length * ModelData.VERTEX_BYTES));
		var skeleton = buffer(count * ModelData.BONE_BYTES);
		var locals = buffer(count * LOCAL_BYTES);
		var names = new ArrayList<String>(count);
		int[] slots = new int[count];
		for (int slot = 0; slot < count; slot++) {
			int i = order.get(slot);
			slots[i] = slot;
			var bone = bones.get(i);
			names.add(bone.name());
			int parent = bone.parentNullOrEmpty() ? -1 : slots[byName.get(bone.parentUnsafe())];
			int depth = parent < 0 ? 0 : 1 + skeleton.getInt(parent * ModelData.BONE_BYTES + 44);
			int base = slot * ModelData.BONE_BYTES;
			// The container already uses YSM axes and ZYX radians. Pivots alone use pixel units.
			putVector(skeleton, base, bone.pivot(), 1f / 16);
			skeleton.putInt(base + 12, parent).putInt(base + 44, depth);
			int l = slot * LOCAL_BYTES;
			putVector(locals, l, bone.rotate(), 1f);
			locals.putInt(l+32, -1).putInt(l+36, -1).putInt(l+40, 1);
			locals.putFloat(l+48, 1).putFloat(l+52, 1).putFloat(l+56, 1);
			for (int j = first[i]; j < first[i+1]; j++) writeCube(triangles, cubes.get(j), slot);
		}
		return new Rig(new ModelData(skeleton, triangles.flip(), width, height, rgba), locals,
				List.copyOf(names), widthScale, heightScale);
	}

	private static void putVector(ByteBuffer out, int base, FloatList v, float scale) throws IOException {
		if (v.size() != 3) throw new IOException("Invalid YSM bone vector");
		for (int i = 0; i < 3; i++) out.putFloat(base + i * 4, finite(v.getFloat(i)) * scale);
	}

	private static float finite(float value) throws IOException {
		if (!Float.isFinite(value)) throw new IOException("Non-finite YSM component");
		return value;
	}

	private static void writeCube(ByteBuffer out, CubeLegacyProto cube, int slot) throws IOException {
		int n = cube.faceCount();
		var xyz = cube.pos();
		var uv = cube.uv();
		var normals = cube.normal();
		if (xyz.size() % 3 != 0 || xyz.size() > 24 || uv.size() % 2 != 0 || normals.size() != n * 3
				|| cube.posIndices().size() != n * 4 || cube.uvIndices().size() != n * 4)
			throw new IOException("Invalid YSM cube layout");
		for (int f = 0; f < n; f++) {
			for (int corner : QUAD) {
				int p = cube.posIndices().getInt(f * 4 + corner);
				int t = cube.uvIndices().getInt(f * 4 + corner);
				if (p < 0 || p >= xyz.size() / 3 || t < 0 || t >= uv.size() / 2)
					throw new IOException("Invalid YSM face index");
				for (int i = 0; i < 3; i++) out.putFloat(finite(xyz.getFloat(p * 3 + i)));
				for (int i = 0; i < 2; i++) out.putFloat(finite(uv.getFloat(t * 2 + i)));
				for (int i = 0; i < 3; i++) out.putFloat(finite(normals.getFloat(f * 3 + i)));
				out.putInt(slot);
			}
		}
	}
}
