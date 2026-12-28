package dev.engine_room.flywheel.scene;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.engine_room.flywheel.api.render.ModelData;
import dev.engine_room.flywheel.api.render.Renderer;

/** Runs against the sample duo.json without a GL context or CEF. */
public final class SceneCheck implements Renderer {
	int uploads, materials, models, instances, updates, props;
	int pose;
	float[] transform;
	final Map<Model,Integer> facePatches = new HashMap<>();
	int[] expressions = new int[2];

	@Override
	public Model upload(ModelData data) {
		uploads++;
		if (data.hasMaterialMaps()) materials++;
		models++;
		var model = new Model() {
			int users;

			public Instance instantiate() {
				users++;
				int index = instances++;
				return new Instance() {
					public void update(ByteBuffer locals, float dt, boolean reset) {
						if (index == 0) pose = locals.hashCode();
						updates++;
					}

					public void draw(float[] matrix) {
						if (index == 0) transform = matrix.clone();
					}

					public void drawAttached(Model prop, int bone, float[] grip, float[] matrix) {
						check(bone >= 0 && grip.length == 16, "Wrong actor socket");
						if (facePatches.containsKey(prop)) expressions[index] = facePatches.get(prop);
						else {
							check(index == 0, "Wrong actor received equipment");
							props++;
						}
					}

					public void close() { users--; instances--; }
				};
			}

			public void close() {
				check(users == 0, "Model closed with live actors");
				facePatches.remove(this);
				models--;
			}
		};
		if (data.triangles().remaining() == 6 * ModelData.VERTEX_BYTES && data.width() == 18 && data.height() == 16)
			facePatches.put(model, data.rgba().hashCode());
		return model;
	}

	private static void check(boolean ok, String message) {
		if (!ok) throw new AssertionError(message);
	}

	private static void rejected(Runnable action) {
		try {
			action.run();
			throw new AssertionError("Expected bad actor command to fail");
		} catch (IllegalArgumentException expected) {
			// Rejection must leave the old selection intact.
		}
	}

	private static void rejectMaps(Path root, JsonObject manifest) throws IOException {
		Files.writeString(root.resolve("ysm.json"), manifest.toString());
		try {
			new OpenModel(root);
			throw new AssertionError("Accepted invalid material pair");
		} catch (IOException expected) {
			// Refuse ambiguous or invalid input before upload.
		}
	}

	private static void materialMaps(Path root) throws IOException {
		var data = new OpenModel(root).data();
		check(data.hasMaterialMaps() && data.width() == 128 && data.height() == 64, "Missing Mare-io maps");
		boolean gold = false;
		for (int i = 0; i < data.specular().remaining(); i += 4) {
			if ((data.specular().get(i+1) & 255) == 231) {
				check((data.specular().get(i) & 255) == 206 && (data.specular().get(i+3) & 255) == 255
						&& (data.normal().get(i+3) & 255) >= 244, "LabPBR channel mismatch");
				gold = true;
			}
		}
		check(gold, "Gold code was lost");
		rejected(() -> new ModelData(data.skeleton(), data.triangles(), data.width(), data.height(),
				data.rgba(), null, data.specular()));
		rejected(() -> new ModelData(data.skeleton(), data.triangles(), data.width(), data.height(),
				data.rgba(), data.normal(), ByteBuffer.allocateDirect(4)));

		var path = root.resolve("ysm.json");
		var original = Files.readString(path);
		var manifest = JsonParser.parseString(original).getAsJsonObject();
		var skin = manifest.getAsJsonObject("files").getAsJsonObject("player")
				.getAsJsonArray("texture").get(0).getAsJsonObject();
		Files.copy(root.resolve("textures/marigold_s.png"), root.getParent().resolve("outside.png"));
		skin.addProperty("specular", "../outside.png");
		rejectMaps(root, manifest);
		ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_ARGB), "png", root.resolve("tiny.png").toFile());
		skin.addProperty("specular", "tiny.png");
		rejectMaps(root, manifest);
		skin.remove("specular");
		rejectMaps(root, manifest);
		skin.remove("normal");
		Files.writeString(path, manifest.toString());
		check(!new OpenModel(root).data().hasMaterialMaps(), "Loaded undeclared material maps");
		Files.writeString(path, original);
	}

	private static void storyActors(Path root) throws Exception {
		var r = new SceneCheck();
		var dir = Files.createTempDirectory("stage-cast-");
		try {
			for (String path : List.of("mare-io.fwskin", "model/ysm.json", "model/models/main.json",
					"model/models/arm.json", "model/textures/marigold.png",
					"model/textures/marigold_n.png", "model/textures/marigold_s.png")) {
				var target = dir.resolve(path);
				Files.createDirectories(target.getParent());
				Files.copy(root.resolve(path), target);
			}
			materialMaps(dir.resolve("model"));
			for (String name : List.of("cast.json", "mare-faces.json"))
				Files.copy(Path.of("..", "examples", name), dir.resolve(name));
			try (var scene = Scene.open(r, dir.resolve("cast.json"))) {
				check(r.uploads == 5 && r.instances == 2, "Expected shared body, equipment and three face patches");
				check(r.materials == 1, "Only the shared body should supply material maps");
				var initial = scene.actors();
				check(initial.get(0).id().equals("mare") && initial.get(1).id().equals("partner"), "Cast order");
				check(initial.get(0).expressions().containsAll(List.of("neutral", "happy", "wink", "surprised"))
						&& initial.get(0).items().contains("default") && !initial.get(1).items().contains("default"), "Capabilities");
				scene.draw(0);
				scene.expression("mare", "wink");
				scene.expression("partner", "happy");
				scene.equip("mare", "default");
				scene.draw(0);
				check(r.expressions[0] != 0 && r.expressions[1] != 0 && r.expressions[0] != r.expressions[1],
						"Expressions did not select independent textures");
				check(r.props == 1 && r.updates == 2, "Paused attachment change recomputed bones or missed the item");
				scene.play("mare", Preset.HOLD_RIFLE);
				scene.place("mare", 350, 510, 370, 23);
				scene.equip("mare", "none");
				scene.expression("mare", "neutral");
				var current = scene.state("mare");
				check(current.placement().x() == 350 && current.pose().equals("tac:hold:rifle")
						&& current.equipment().equals("none"), "Snapshot does not reflect overrides");
				Arrays.fill(r.expressions, 0);
				scene.draw(0);
				check(r.props == 1 && r.expressions[0] == 0 && r.expressions[1] != 0, "Unequip or neutral failed");
				rejected(() -> scene.expression("mare", "invalid"));
				rejected(() -> scene.equip("partner", "default"));
				rejected(() -> scene.equip("mare", "mare-io.fwskin"));
				check(scene.state("mare").equals(current), "Failed command changed actor");
				scene.equip("mare", "auto");
				scene.draw(0);
				check(r.props == 2, "Automatic equipment did not follow armed pose");
				scene.resume("mare");
				scene.resume("partner");
				check(scene.actors().equals(initial), "Resume did not restore script defaults");
			}
			check(r.models == 0 && r.instances == 0 && r.facePatches.isEmpty(), "Leaked scene resources");
			var alias = new Scene.Cast("actor", "model", 0, 0, 350, 0, null, List.of(new Scene.Cue(0,"idle",0)),
					Map.of("pistol", "mare-io.fwskin", "same", "mare-io.fwskin"), null);
			try (var scene = Scene.create(r, dir, new Scene.Script(10, List.of(alias)))) {
				check(r.models == 2, "Aliases duplicated a prop mesh");
				scene.equip("actor", "pistol");
				scene.draw(0);
				check(r.props == 3, "Explicit item alias ignored");
			}
			var file = dir.resolve("mare-faces.json");
			Files.writeString(file, Files.readString(file).replace("\"surprised\": [", "\"surprised\": [\"bad-row\","));
			try (var ignored = Scene.open(r, dir.resolve("cast.json"))) {
				throw new AssertionError("Accepted malformed face patch");
			} catch (IllegalArgumentException expected) {
				check(r.models == 0 && r.instances == 0 && r.facePatches.isEmpty(), "Failed expression load leaked resources");
			}
		} finally {
			try (var paths = Files.walk(dir)) {
				for (var path : paths.sorted(java.util.Comparator.reverseOrder()).toList()) Files.delete(path);
			}
		}
	}

	public static void main(String[] args) throws Exception {
		var file = java.nio.file.Files.createTempFile("stage-header-", ".ysm");
		try {
			java.nio.file.Files.write(file, new byte[]{-17,-69,-65,'Y','S','G','P','2',10,10});
			check(ModelInput.probe(file) == ModelInput.ASSET_CONTAINER, "Current container confused with v3");
			java.nio.file.Files.write(file, new byte[]{-17,-69,-65,'Y','S','G','P',13,10});
			check(ModelInput.probe(file) == ModelInput.LEGACY_V3, "Encrypted header unrecognized");
			java.nio.file.Files.write(file, new byte[]{'Y','S','G','P',0,0,0,2});
			check(ModelInput.probe(file) == ModelInput.LEGACY_RAW, "Legacy raw header unrecognized");
			java.nio.file.Files.write(file, new byte[]{'Y','S','G','P'});
			check(ModelInput.probe(file) == ModelInput.UNKNOWN, "Truncated header accepted");
		} finally {
			java.nio.file.Files.deleteIfExists(file);
		}
		var r = new SceneCheck();
		Path root = Path.of(args[0]);
		try (var scene = Scene.open(r, root.resolve("duo.json"))) {
			check(r.uploads == 2 && r.instances == 2, "Expected one YSM and one prop upload");
			scene.draw(0);
			int first = r.pose;
			scene.draw(0);
			check(r.updates == 2 && r.props == 0, "Pause recomputed poses or showed prop");
			scene.draw(3.325f);
			int mid = r.pose;
			var matrix = r.transform;
			scene.draw(4);
			check(r.props > 0 && r.pose != mid && !Arrays.equals(matrix, r.transform), "No transition");
			scene.draw(7);
			scene.draw(3.325f);
			check(r.pose == mid && Arrays.equals(matrix, r.transform), "Seek changed transition");
			scene.draw(14);
			check(r.pose == first, "Loop changed pose");
			scene.place("mare", 480, 270, 300, 5);
			for (var preset : Preset.values()) {
				scene.play("mare", preset);
				int before = r.props;
				scene.draw(14);
				check(r.props - before == (preset.armed() ? 1 : 0), "Prop mismatch " + preset);
				check(r.transform[12] == 0 && r.transform[13] == 0, "Foot anchor ignored");
			}
			scene.resume("mare");
			scene.draw(14);
			check(r.pose == first && r.transform[12] != 0, "Resume failed");
		}
		var lead = new Scene.Cast("a", "model", 0,0,350,0,null,List.of(new Scene.Cue(0,"idle",0)));
		for (var cues : List.of(List.of(new Scene.Cue(0,"missing",0)), List.of(new Scene.Cue(1,"idle",0)),
				List.of(new Scene.Cue(0,"idle",0),new Scene.Cue(1,"wave",2),new Scene.Cue(2,"nod",0)))) {
			var invalid = new Scene.Cast("b","model",0,0,350,0,null,cues);
			try (var ignored = Scene.create(r, root, new Scene.Script(5, List.of(lead, invalid)))) {
				throw new AssertionError("Accepted invalid cues");
			} catch (IllegalArgumentException expected) {
				check(r.instances == 0 && r.models == 0, "Leak after invalid script");
			}
		}
		storyActors(root);
		System.out.println("SCENE_PASS LabPBR, shared meshes, pause, seek, loop, controls, attachments, expressions, snapshots, cleanup");
	}
}
