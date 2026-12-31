package dev.engine_room.flywheel.stage;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;

/** The same immutable source is used by the startup worker, project state and the first redraw. */
record StagePage(Path file, String html, String migration) {
	static final StagePage BUNDLED = new StagePage(null, null, null);
	private static final String MIGRATION = "Ignoring legacy ui.html. Using the bundled Flywheel page. "
			+ "Port the interface to a self-contained flywheel.html beside the project.";

	static boolean scripted(Path input) {
		return StageProject.isGame(input) || input.getFileName().toString().endsWith(".js");
	}

	static StagePage read(Path input) throws IOException {
		// Opening a model or scene must never execute an adjacent page.
		if (!scripted(input)) return BUNDLED;
		var file = input.resolveSibling("flywheel.html");
		if (Files.exists(file, LinkOption.NOFOLLOW_LINKS)) {
			if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS))
				throw new IOException("Expected a regular project file named flywheel.html");
			return new StagePage(file, StageGame.read(input.getParent(), file), null);
		}
		// Do not inspect, load or rename a legacy document, even when it contains script tags.
		if (Files.exists(input.resolveSibling("ui.html"), LinkOption.NOFOLLOW_LINKS)) {
			return new StagePage(null, null, MIGRATION);
		}
		return BUNDLED;
	}
}
