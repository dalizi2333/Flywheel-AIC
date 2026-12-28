package dev.engine_room.flywheel.scene;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.joml.Matrix4f;
import com.google.gson.Gson;
import dev.engine_room.flywheel.api.render.ModelData;
import dev.engine_room.flywheel.api.render.Renderer;

/** A render-thread scene. Times in seconds, foot anchors in a 960 by 540 virtual viewport. */
public final class Scene implements AutoCloseable {
	public record Placement(float x, float y, float height, float yaw) {
		public Placement {
			if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(height) || height <= 0 || !Float.isFinite(yaw))
				throw new IllegalArgumentException("Invalid actor placement");
		}
	}
	public record Cue(float at, String pose, float blend, Placement move) {
		public Cue(float at, String pose, float blend) { this(at, pose, blend, null); }
	}
	public record Cast(String id, String model, float x, float y, float height, float yaw,
			String prop, List<Cue> actions, Map<String,String> items, String expressions) {
		public Cast(String id, String model, float x, float y, float height, float yaw,
				String prop, List<Cue> actions) {
			this(id, model, x, y, height, yaw, prop, actions, null, null);
		}
	}
	public record Script(float duration, List<Cast> actors) {}
	/** Immutable, host-independent scene data suitable for a console or a debugging tool. */
	public record ActorState(String id, String model, Placement placement, String pose, String expression,
			String equipment, List<String> poses, List<String> expressions, List<String> items,
			boolean constrained, boolean physics, boolean physicsActive) {
		public ActorState(String id, String model, Placement placement, String pose, String expression,
				String equipment, List<String> poses, List<String> expressions, List<String> items) {
			this(id, model, placement, pose, expression, equipment, poses, expressions, items, false, true, false);
		}
	}

	/** Convert a display asset into mesh data and a transform from prop space to hand space. */
	@FunctionalInterface
	public interface PropLoader { Prop load(Path path) throws IOException; }
	public record Prop(ModelData data, float[] grip) {
		public Prop {
			if (grip.length != 16) throw new IllegalArgumentException("Expected a 4x4 grip transform");
			grip = grip.clone();
		}
	}

	private record Accessory(Renderer.Model mesh, float[] grip) {}
	private record FaceKey(Path model, Path definitions) {}
	private record Resident(OpenModel source, Renderer.Model mesh) {}
	private record Step(float at, OpenModel.Action pose, float blend, Placement position) {}
	private final Map<String, Actor> actors = new LinkedHashMap<>();
	private final Map<Path, Renderer.Model> models = new HashMap<>();
	private final Map<Path, Accessory> props = new HashMap<>();
	private final Map<FaceKey, ExpressionSet> faces = new HashMap<>();
	private final float duration;
	private float last = -1;

	public static Scene open(Renderer renderer, Path path) throws IOException {
		return open(renderer, path, MareIoProp::load);
	}

	public static Scene open(Renderer renderer, Path path, PropLoader loader) throws IOException {
		return open(renderer, path, loader, null);
	}

	/** A host-selected, read-only root for actor models only. Scripts cannot select the mount. */
	public static Scene openWithModels(Renderer renderer, Path path, Path modelDirectory) throws IOException {
		return open(renderer, path, MareIoProp::load, Objects.requireNonNull(modelDirectory));
	}

	private static Scene open(Renderer renderer, Path path, PropLoader loader, Path modelDirectory) throws IOException {
		path = path.toRealPath();
		if (Files.isDirectory(path)) {
			if (modelDirectory != null) throw new IOException("Expected a cast or scene file with a model mount");
			return create(renderer, path, new Script(60, List.of(new Cast("lead", ".", 480, 624, 605, -8,
					null, List.of(new Cue(0, "wave", 0))))), loader);
		}
		ModelInput.check(path, true);
		try (var reader = Files.newBufferedReader(path)) {
			return create(renderer, path.getParent(), new Gson().fromJson(reader, Script.class), loader, modelDirectory);
		}
	}

	private Scene(float duration) {
		if (!Float.isFinite(duration) || duration <= 0) throw new IllegalArgumentException("Invalid duration");
		this.duration = duration;
	}

	private static Path resolve(Path root, String file) throws IOException {
		if (file == null || file.isBlank()) throw new IOException("Missing scene asset path");
		Path relative = Path.of(file);
		if (relative.isAbsolute()) throw new IOException("Expected relative asset path: " + file);
		Path asset = root.resolve(relative).toRealPath();
		if (!asset.startsWith(root)) throw new IOException("Asset outside scene directory: " + file);
		return asset;
	}

	public static Scene create(Renderer renderer, Path directory, Script script) throws IOException {
		return create(renderer, directory, script, MareIoProp::load);
	}

	public static Scene create(Renderer renderer, Path directory, Script script, PropLoader loader) throws IOException {
		return create(renderer, directory, script, loader, null);
	}

	private static Scene create(Renderer renderer, Path directory, Script script, PropLoader loader, Path modelDirectory) throws IOException {
		if (script == null || script.actors == null || script.actors.isEmpty())
			throw new IllegalArgumentException("Missing actors");
		Path root = directory.toRealPath();
		Path models = modelDirectory == null ? root : modelDirectory.toRealPath();
		if (!Files.isDirectory(models)) throw new IOException("Expected a directory for actor models");
		var scene = new Scene(script.duration);
		var cache = new HashMap<Path, Resident>();
		try {
			for (var cast : script.actors) {
				if (cast.id == null || cast.id.isBlank() || scene.actors.containsKey(cast.id))
					throw new IllegalArgumentException("Missing or duplicate actor id: " + cast.id);
				var path = resolve(models, cast.model);
				var resident = cache.get(path);
				if (resident == null) {
					var source = new OpenModel(path);
					resident = new Resident(source, renderer.upload(source.data()));
					scene.models.put(path, resident.mesh);
					cache.put(path, resident);
				}
				var items = new LinkedHashMap<String, Accessory>();
				if (cast.prop != null)
					items.put("default", scene.accessory(renderer, loader, resolve(root, cast.prop)));
				if (cast.items != null) {
					for (var entry : cast.items.entrySet()) {
						var name = entry.getKey();
						if (name == null || name.isBlank() || name.equals("auto") || name.equals("none") || items.containsKey(name))
							throw new IllegalArgumentException("Invalid equipment id: " + name);
						items.put(name, scene.accessory(renderer, loader, resolve(root, entry.getValue())));
					}
				}
				var expressions = ExpressionSet.EMPTY;
				if (cast.expressions != null) {
					var key = new FaceKey(path, resolve(root, cast.expressions));
					expressions = scene.faces.get(key);
					if (expressions == null) {
						expressions = ExpressionSet.load(renderer, resident.source, key.definitions);
						scene.faces.put(key, expressions);
					}
				}
				scene.actors.put(cast.id, new Actor(resident, items, expressions, cast, scene.duration));
			}
			return scene;
		} catch (IOException | RuntimeException | Error e) {
			scene.close();
			throw e;
		}
	}

	private Accessory accessory(Renderer renderer, PropLoader loader, Path file) throws IOException {
		var prop = props.get(file);
		if (prop == null) {
			var loaded = loader.load(file);
			prop = new Accessory(renderer.upload(loaded.data), loaded.grip);
			props.put(file, prop);
		}
		return prop;
	}

	public String firstId() { return actors.keySet().iterator().next(); }

	public List<ActorState> actors() { return actors.keySet().stream().map(this::state).toList(); }

	public ActorState state(String id) {
		return actor(id).snapshot(Math.max(0, last) % duration);
	}

	private Actor actor(String id) {
		var actor = actors.get(id);
		if (actor == null) throw new IllegalArgumentException("Unknown actor " + id);
		return actor;
	}

	public void place(String id, float x, float y, float height, float yaw) {
		actor(id).fixed = new Placement(x, y, height, yaw);
	}

	/** Override until resume. Useful for a dialogue event or an interactive preview. */
	public void play(String id, Preset pose) {
		play(id, Objects.requireNonNull(pose).id);
	}

	/** Select a built-in preset or an action declared by this model. */
	public void play(String id, String name) {
		var actor = actor(id);
		actor.override = actor.motion.action(name);
		actor.start = Math.max(0, last);
		actor.dirty = true;
	}

	/** Disable secondary motion for just this actor. Bind poses always suspend the solver. */
	public void physics(String id, boolean enabled) {
		var actor = actor(id);
		if (actor.physics == enabled) return;
		actor.physics = enabled;
		actor.dirty = true;
	}

	/** Select a declared UV patch. Neutral restores the original atlas without rebaking the model. */
	public void expression(String id, String name) {
		var actor = actor(id);
		if (name == null || !actor.faces.names().contains(name))
			throw new IllegalArgumentException("Unknown expression " + name + " for " + id);
		actor.expression = name;
	}

	/** Explicit items stay visible across pose changes. "none" unequips and "auto" follows armed poses. */
	public void equip(String id, String name) {
		var actor = actor(id);
		if (name == null || !actor.itemNames.contains(name)) throw new IllegalArgumentException("Unknown item " + name + " for " + id);
		actor.equipment = name;
	}

	public void resume(String id) {
		var actor = actor(id);
		actor.override = null;
		actor.fixed = null;
		actor.expression = "neutral";
		actor.equipment = "auto";
		actor.physics = true;
		actor.dirty = true;
	}

	public void draw(float seconds) {
		if (!Float.isFinite(seconds) || seconds < 0) throw new IllegalArgumentException("Invalid scene time");
		float t = seconds % duration;
		boolean reset = last < 0 || seconds < last || seconds - last > .25f || t < last % duration;
		for (var actor : actors.values()) actor.draw(seconds, t, reset ? 0 : seconds - last, reset);
		last = seconds;
	}

	@Override
	public void close() {
		actors.values().forEach(a -> a.instance.close());
		actors.clear();
		props.values().forEach(p -> p.mesh.close());
		props.clear();
		faces.values().forEach(ExpressionSet::close);
		faces.clear();
		models.values().forEach(Renderer.Model::close);
		models.clear();
	}

	private static final class Actor {
		final String id, model;
		final Renderer.Instance instance;
		final OpenModel.Motion motion;
		final Step[] steps;
		final float[] matrix = new float[16];
		final ExpressionSet faces;
		final Map<String, Accessory> items = new LinkedHashMap<>();
		final List<String> itemNames;
		String equipment = "auto", expression = "neutral";
		final int hand;
		final Matrix4f projection = new Matrix4f();
		Placement fixed, cached;
		OpenModel.Action override;
		float start, yaw, previousYaw;
		boolean dirty = true, physics = true;

		Actor(Resident resident, Map<String, Accessory> props, ExpressionSet faces, Cast cast, float duration) {
			id = cast.id;
			model = cast.model;
			this.faces = faces;
			motion = resident.source.motion();
			if (cast.actions == null || cast.actions.isEmpty()) throw new IllegalArgumentException("Missing actions for " + cast.id);
			Placement position = new Placement(cast.x, cast.y, cast.height, cast.yaw);
			steps = new Step[cast.actions.size()];
			for (int i = 0; i < steps.length; i++) {
				var cue = cast.actions.get(i);
				if (!Float.isFinite(cue.at) || !Float.isFinite(cue.blend) || cue.blend < 0 || cue.at + cue.blend > duration
						|| cue.at >= duration || (i == 0 ? cue.at != 0 || cue.blend != 0 :
						cue.at <= steps[i-1].at || cue.at < steps[i-1].at + steps[i-1].blend))
					throw new IllegalArgumentException("Invalid action timing for " + cast.id + " at index " + i);
				if (cue.move != null) position = cue.move;
				steps[i] = new Step(cue.at, motion.action(cue.pose), cue.blend, position);
			}
			if (!props.isEmpty()) {
				hand = resident.source.bone("RightHandLocator");
				int i = hand * ModelData.BONE_BYTES;
				var bones = resident.source.data().skeleton();
				for (var entry : props.entrySet()) {
					var prop = entry.getValue();
					var socket = new Matrix4f().translation(bones.getFloat(i), bones.getFloat(i+4), bones.getFloat(i+8))
							.mul(new Matrix4f().set(prop.grip)).get(new float[16]);
					items.put(entry.getKey(), new Accessory(prop.mesh, socket));
				}
			} else hand = -1;
			var names = new ArrayList<>(List.of("auto", "none"));
			names.addAll(items.keySet());
			itemNames = List.copyOf(names);
			instance = resident.mesh.instantiate();
		}

		void project(Placement a, Placement b, float weight) {
			if (a == b || weight == 1) {
				if (cached == b) return;
				cached = b;
			} else cached = null;
			float x = a.x + (b.x - a.x) * weight;
			float y = a.y + (b.y - a.y) * weight;
			float scale = (a.height + (b.height - a.height) * weight) / 35;
			yaw = a.yaw + (b.yaw - a.yaw) * weight;
			projection.translation(x / 480 - 1, 1 - y / 270, 0)
					.scale(scale / 480, scale / 270, .024f).rotateY((float)Math.toRadians(yaw))
					.scale(-16 * motion.widthScale, 16 * motion.heightScale, 16 * motion.widthScale).get(matrix);
		}

		int currentStep(float t) {
			int i = 0;
			while (i + 1 < steps.length && steps[i+1].at <= t) i++;
			return i;
		}

		static float weight(Step step, float t) {
			float w = step.blend == 0 ? 1 : Math.min(1, (t - step.at) / step.blend);
			return w * w * (3 - 2 * w);
		}

		ActorState snapshot(float t) {
			int i = currentStep(t);
			var current = steps[i];
			var prior = steps[Math.max(0, i-1)];
			float w = weight(current, t);
			var a = prior.position;
			var b = current.position;
			var position = fixed != null ? fixed : w == 1 ? b : new Placement(a.x + (b.x - a.x) * w,
					a.y + (b.y - a.y) * w, a.height + (b.height - a.height) * w, a.yaw + (b.yaw - a.yaw) * w);
			var pose = override != null ? override : w < .5f ? prior.pose : current.pose;
			return new ActorState(id, model, position, pose.id(), expression, equipment, motion.names, faces.names(), itemNames,
					motion.constrained, physics, motion.constrained && physics && !pose.bindPose());
		}

		void draw(float seconds, float t, float delta, boolean reset) {
			int i = currentStep(t);
			var current = steps[i];
			var prior = steps[Math.max(0, i-1)];
			float age = t - current.at;
			float weight = weight(current, t);
			if (fixed == null) project(prior.position, current.position, weight);
			else project(fixed, fixed, 1);
			var pose = override != null ? override : weight < .5f ? prior.pose : current.pose;
			if (dirty || reset || delta != 0) {
				var locals = override == null ? motion.blend(prior.pose, t - prior.at, current.pose, age, weight)
						: motion.sample(override, Math.max(0, seconds - start));
				// Stage mirrors X, so the inverse frame rotation becomes a positive yaw delta.
				float turn = reset || dirty ? 0 : (float) Math.toRadians(yaw - previousYaw);
				instance.update(locals, delta, reset || dirty, physics && !pose.bindPose(), turn);
				dirty = false;
			}
			previousYaw = yaw;
			instance.draw(matrix);
			faces.draw(instance, expression, matrix);
			var item = equipment.equals("auto") ? (pose.armed() ? items.get("default") : null) : items.get(equipment);
			if (item != null) instance.drawAttached(item.mesh, hand, item.grip, matrix);
		}
	}
}
