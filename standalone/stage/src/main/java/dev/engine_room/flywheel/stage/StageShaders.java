package dev.engine_room.flywheel.stage;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;

import com.google.gson.JsonObject;

import dev.engine_room.flywheel.render.gl.ActorMesh;

/** Three independent author programs. Only the final composite samples the UI texture. */
final class StageShaders implements AutoCloseable {
	final ActorMesh.Material actors = new ActorMesh.Material();
	final SceneShader scene;
	final UiShader ui;
	private final Path root;
	private boolean custom;
	private StageLight last;
	private final boolean actorPbr = Boolean.parseBoolean(System.getProperty("aic.actorPbr", "true"));

	void lighting(StageLight light) {
		if (!custom || light.equals(last)) return;
		var d = light.direction();
		var c = light.radiance();
		actors.lighting(d.get(0),d.get(1),d.get(2),c.get(0),c.get(1),c.get(2),
				light.ambient(),actorPbr && light.pbr());
		last = light;
	}
	private String diagnostic = "";

	StageShaders(Path root) {
		this.root = root;
		scene = new SceneShader(root);
		ui = new UiShader(root);
	}

	void reload() {
		var errors = new ArrayList<String>();
		try {
			String fragment = Boolean.parseBoolean(System.getProperty("aic.shader", "true"))
					? StageMaterial.source(root) : null;
			if (fragment != null || custom) actors.replace(fragment);
			custom = fragment != null;
			last = null;
		} catch (IOException | RuntimeException failure) {
			errors.add("actor.glsl: " + failure.getMessage());
		}
		String error = scene.reload();
		if (error != null) errors.add(error);
		error = ui.reload();
		if (error != null) errors.add(error);
		diagnostic = String.join("\n",errors);
		if (!diagnostic.isBlank()) System.err.println(diagnostic);
	}

	JsonObject state() {
		var out = new JsonObject();
		out.addProperty("directory", root.resolve("shaders").toString());
		out.addProperty("actor",custom);
		out.addProperty("scene",scene.active());
		out.addProperty("ui",ui.active());
		out.addProperty("diagnostic",diagnostic);
		return out;
	}

	@Override public void close() {
		ui.close();
		scene.close();
		actors.close();
	}
}
