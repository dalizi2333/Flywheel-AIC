package dev.engine_room.flywheel.stage;

import java.io.IOException;
import java.nio.file.Path;

final class StageMaterial {
	static String source(Path root) throws IOException {
		return dev.djefrey.colorwheel.desktop.ActorMaterial.fragment(root);
	}
}
