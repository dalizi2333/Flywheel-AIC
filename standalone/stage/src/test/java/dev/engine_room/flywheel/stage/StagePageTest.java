package dev.engine_room.flywheel.stage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class StagePageTest {
	@TempDir Path root;

	@Test void scriptsUseTheBundledPageEvenWhenAnUntrustedOldPageIsPresent() throws IOException {
		Path game = root.resolve("game.json");
		assertSame(StagePage.BUNDLED, StagePage.read(game));
		var legacy = Files.createDirectory(root.resolve("ui.html"));
		var page = StagePage.read(game);
		assertNull(page.file());
		assertNull(page.html());
		assertTrue(page.migration().contains("flywheel.html"));
		assertTrue(Files.isDirectory(legacy));
	}

	@Test void customPageIsReadOnceAndCanBeReloaded() throws IOException {
		var file = root.resolve("flywheel.html");
		Path story = root.resolve("chapter.js");
		Files.writeString(file, "<html>first</html>");
		var snapshot = StagePage.read(story);
		Files.writeString(file, "<html>next</html>");
		assertEquals(file, snapshot.file());
		assertEquals("<html>first</html>", snapshot.html());
		assertEquals("<html>next</html>", StagePage.read(story).html());
		assertNull(snapshot.migration());
	}

	@Test void emptyCustomPageIsDistinctFromAnAbsentPage() throws IOException {
		Path story = root.resolve("story.js");
		assertNull(StagePage.read(story).html());
		Files.createFile(root.resolve("flywheel.html"));
		assertEquals("", StagePage.read(story).html());
	}

	@Test void malformedCustomPageDoesNotFallBackToTheLegacyDocument() throws IOException {
		var old = Files.writeString(root.resolve("ui.html"), "never read");
		Files.write(root.resolve("flywheel.html"), new byte[]{(byte) 0xff});
		assertThrows(IOException.class, () -> StagePage.read(root.resolve("game.json")));
		assertEquals("never read", Files.readString(old));
	}

	@Test void invalidUiSelectionFailsBeforeCreatingAWindow() {
		String old = System.setProperty("aic.ui", "unknown");
		try {
			var error = assertThrows(IllegalArgumentException.class, () -> Stage.main(new String[]{"game.json"}));
			assertTrue(error.getMessage().contains("flywheel.html"));
			assertFalse(error.getMessage().contains("unknown"));
		} finally {
			if (old == null) System.clearProperty("aic.ui");
			else System.setProperty("aic.ui", old);
		}
	}
}
