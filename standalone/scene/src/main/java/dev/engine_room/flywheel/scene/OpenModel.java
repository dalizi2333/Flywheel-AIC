package dev.engine_room.flywheel.scene;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.StringReader;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;

import com.elfmcys.ysm.model.BedrockGeometry;
import com.elfmcys.ysm.model.PlayerAsset;
import com.elfmcys.ysm.model.VisualConstraints;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.engine_room.flywheel.api.render.ModelData;

/** Desktop image adapter. Geometry and YSM asset resolution come from ysm-model. */
public final class OpenModel {
	private final Map<String, Integer> slots = new HashMap<>();
	private final ModelData data;
	private final ByteBuffer locals;
	private final Map<String,Action> actions = new LinkedHashMap<>();
	private final float waveScale;
	public final float widthScale, heightScale;

	record Action(String id, Preset preset, NumericClips.Clip clip) {
		boolean armed() { return preset != null && preset.armed(); }
		boolean bindPose() { return clip != null && clip.bindPose(); }
	}

	private static ByteBuffer buffer(int size) {
		return ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder());
	}

	private static ByteBuffer pixels(BufferedImage image) {
		var pixels = buffer(image.getWidth() * image.getHeight() * 4);
		for (int y = 0; y < image.getHeight(); y++) {
			for (int x = 0; x < image.getWidth(); x++) {
				int argb = image.getRGB(x, y);
				pixels.put((byte)(argb >> 16)).put((byte)(argb >> 8)).put((byte)argb).put((byte)(argb >> 24));
			}
		}
		return pixels.flip();
	}

	// PlayerAsset resolves the first skin but exposes only its base color. Use its bounded
	// local resolver for explicit sidecars as well. Never infer them from neighboring files.
	private static JsonObject material(JsonObject manifest) throws IOException {
		var skin = manifest.getAsJsonObject("files").getAsJsonObject("player").getAsJsonArray("texture").get(0);
		if (!skin.isJsonObject()) return null;
		var maps = skin.getAsJsonObject();
		if (maps.has("normal") != maps.has("specular"))
			throw new IOException("Expected normal and specular together in ysm.json");
		return maps.has("normal") ? maps : null;
	}

	private static ByteBuffer map(Path root, JsonObject maps, String key, int width, int height) throws IOException {
		if (maps == null) return null;
		var entry = maps.get(key);
		if (!entry.isJsonPrimitive() || !entry.getAsJsonPrimitive().isString() || entry.getAsString().isBlank())
			throw new IOException("Expected a relative PNG path for " + key);
		var bytes = PlayerAsset.readLocal(root, entry.getAsString(), 32 << 20);
		var reader = ImageIO.getImageReadersByFormatName("PNG").next();
		try (var stream = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
			reader.setInput(stream, true, true);
			if (reader.getWidth(0) != width || reader.getHeight(0) != height)
				throw new IOException("Expected a " + width + "x" + height + " " + key + " atlas");
			return pixels(reader.read(0));
		} finally {
			reader.dispose();
		}
	}

	public OpenModel(Path directory) throws IOException {
		ModelInput.check(directory, false);
		var asset = PlayerAsset.load(directory);
		widthScale = asset.widthScale();
		heightScale = asset.heightScale();
		var image = ImageIO.read(new ByteArrayInputStream(asset.png()));
		if (image == null) throw new IOException("Unsupported atlas");
		int width = image.getWidth(), height = image.getHeight();
		var geometry = BedrockGeometry.read(new StringReader(asset.bodyJson()), width, height,
				(x, y) -> image.getRGB(x, y) >>> 24, null);
		var bytes = PlayerAsset.readLocal(directory, "ysm.json", 8 << 20);
		var manifest = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject();
		var maps = material(manifest);
		var props = manifest.getAsJsonObject("properties");
		waveScale = props != null && props.has("stage_wave_scale") ? props.get("stage_wave_scale").getAsFloat() : 1;
		if (!(waveScale >= 0 && waveScale <= 1)) throw new IOException("Expected stage_wave_scale in [0,1]");
		var skeleton = buffer(geometry.nodes().size() * ModelData.BONE_BYTES);
		locals = buffer(geometry.nodes().size() * ModelData.LOCAL_BYTES);
		for (var node : geometry.nodes()) {
			slots.put(node.name(), node.index());
			int offset = node.index() * ModelData.BONE_BYTES;
			node.pivot().get(offset, skeleton);
			skeleton.putInt(offset + 12, node.parent()).putInt(offset + 44, node.depth());
			node.rotation().get(node.index() * ModelData.LOCAL_BYTES, locals);
		}
		for (var preset : Preset.values()) actions.put(preset.id, new Action(preset.id, preset, null));
		NumericClips.load(directory, manifest, slots).forEach((id, clip) ->
				actions.put(id, new Action(id, null, clip)));
		int count = geometry.solidCount() + geometry.translucentCount();
		var vertices = buffer(count * BedrockGeometry.VERTEX_STRIDE);
		geometry.write(vertices);
		ByteBuffer constraints = null;
		if (asset.fromManifest() && asset.physics() != null) {
			var physics = asset.physics();
			if (VisualConstraints.requiresConstraints(physics)) {
				var rig = VisualConstraints.compile(geometry, physics);
				if (geometry.nodes().size() > 128)
					throw new IOException("Visual constraint workgroup currently supports at most 128 bones");
				skeleton = rig.skeleton();
				constraints = rig.constraints();
				System.out.printf("YSM visual approximation: %d dynamic bones, %d links, %d colliders; host controls active%n",
						rig.dynamicBones(), rig.links(), rig.colliders());
			} else {
				System.err.println("YSM: desktop visual constraints unavailable for this chain format; animation only");
			}
		}
		data = new ModelData(skeleton, vertices.flip(), width, height, pixels(image),
				map(directory, maps, "normal", width, height), map(directory, maps, "specular", width, height), constraints);
		System.out.printf("YSM: %d bones, %d triangles, %dx%d atlas, LabPBR=%s%n",
				slots.size(), count / 3, width, height, data.hasMaterialMaps());
	}

	public ModelData data() { return data; }

	int bone(String name) {
		Integer index = slots.get(name);
		if (index == null) throw new IllegalArgumentException("Missing bone " + name);
		return index;
	}

	/** One animation scratch per instance. Instances do not retain the source mesh or image. */
	public Motion motion() {
		return new Motion(this);
	}

	public static final class Motion {
		private final Map<String, Integer> slots;
		private final ByteBuffer rest, locals, previous;
		private final Map<Preset, ByteBuffer> poses = new java.util.EnumMap<>(Preset.class);
		private final Map<String,Action> actions;
		final List<String> names;
		final boolean constrained;
		private final float waveScale;
		public final float widthScale, heightScale;

		private Motion(OpenModel source) {
			actions = Map.copyOf(source.actions);
			names = List.copyOf(source.actions.keySet());
			constrained = source.data.constraints() != null;
			waveScale = source.waveScale;
			slots = Map.copyOf(source.slots);
			rest = source.locals.asReadOnlyBuffer().order(ByteOrder.nativeOrder());
			locals = buffer(rest.remaining());
			previous = buffer(rest.remaining());
			for (var preset : Preset.values()) {
				if (!preset.armed()) continue;
				var pose = buffer(rest.remaining()).put(rest.duplicate()).flip();
				preset.bind(slots, pose);
				poses.put(preset, pose);
			}
			widthScale = source.widthScale;
			heightScale = source.heightScale;
		}

		private void rotate(String name, float x, float y, float z) {
			var slot = slots.get(name);
			if (slot == null) return;
			int base = slot * ModelData.LOCAL_BYTES;
			locals.putFloat(base, rest.getFloat(base) + x);
			locals.putFloat(base + 4, rest.getFloat(base + 4) - y);
			locals.putFloat(base + 8, rest.getFloat(base + 8) - z);
		}

		public ByteBuffer sample(float time) {
			return sample(Preset.WAVE, time);
		}

		/** Local model actions and presets. The returned buffer is borrowed until the next sample. */
		public List<String> actions() { return names; }
		public boolean bindPose(String id) { return action(id).bindPose(); }
		public ByteBuffer sampleAction(String id, float time) { return sample(action(id), time); }

		public ByteBuffer blend(Preset from, float before, Preset to, float now, float weight) {
			return blend(action(from.id), before, action(to.id), now, weight);
		}

		Action action(String id) {
			var action = actions.get(id);
			if (action == null) throw new IllegalArgumentException("Unknown pose " + id);
			return action;
		}

		ByteBuffer sample(Action action, float time) {
			if (action.preset != null) return sample(action.preset, time);
			locals.put(0, rest, 0, rest.capacity());
			action.clip.sample(locals, time);
			return locals;
		}

		ByteBuffer blend(Action from, float before, Action to, float now, float weight) {
			if (weight >= 1) return sample(to, now);
			previous.put(0, sample(from, before), 0, locals.capacity());
			sample(to, now);
			for (int base = 0; base < locals.capacity(); base += ModelData.LOCAL_BYTES) {
				for (int i = 0; i < 28; i += 4) {
					float a = previous.getFloat(base + i);
					locals.putFloat(base + i, a + weight * (locals.getFloat(base + i) - a));
				}
			}
			return locals;
		}

		public ByteBuffer sample(Preset preset, float time) {
			locals.put(0, poses.getOrDefault(preset, rest), 0, rest.capacity());
			float wave = (float) Math.sin(time * 2.6);
			float turn = (float) Math.sin(time * 1.3);
			float greet = preset == Preset.WAVE ? 0.5f - 0.5f * (float) Math.cos(time * 1.3) : 0;
			if (!preset.armed()) {
				rotate("Head", 0.06f * wave, 0.18f * turn, -0.09f * greet);
				rotate("UpBody", 0, turn * 0.06f, 0.025f * wave);
				rotate("RightArm", 0.15f, 0, -0.12f - 0.97f * greet * waveScale);
				rotate("RightForeArm", 0.12f, 0, -greet * (1.35f + 0.35f * wave) * waveScale);
				rotate("LeftArm", -0.04f, 0, 0.12f + 0.035f * wave);
			}
			rotate("Tail", 0, turn * 0.25f, wave * 0.12f);
			rotate("HairBack", 0, 0, 0.07f * wave);
			rotate("LeftEar", 0, 0, -0.12f * wave);
			if (preset == Preset.NOD) rotate("Head", 0.26f * (float) Math.sin(time * 5), 0, 0);
			if (preset.armed()) {
				var torso = slots.get("UpBody");
				if (torso != null) locals.putFloat(torso * ModelData.LOCAL_BYTES + 20, wave * 0.006f);
			}
			return locals;
		}
	}
}
