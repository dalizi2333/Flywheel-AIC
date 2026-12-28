package dev.engine_room.flywheel.stage;

import java.io.IOException;
import java.nio.file.Path;

final class StageMaterial {
	static String source(Path root) throws IOException {
		if (java.nio.file.Files.exists(root.resolve("shaders/actor.glsl")))
			throw new IOException("Rebuild with Colorwheel desktop to enable actor materials");
		return null;
	}
}
