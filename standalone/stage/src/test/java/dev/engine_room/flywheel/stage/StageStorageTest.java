package dev.engine_room.flywheel.stage;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;

final class StageStorageTest {
	@TempDir Path root;

	@Test
	@ResourceLock(Resources.SYSTEM_PROPERTIES)
	void configuredRootAndMissingRecordsRequireNoWrites() throws IOException {
		String previous = System.getProperty("aic.saves");
		try {
			System.clearProperty("aic.saves");
			assertEquals(Path.of(System.getProperty("user.home"), ".flywheel-aic", "saves", "rehearsal"),
					new StageStorage("rehearsal").directory());
			System.setProperty("aic.saves", root.resolve("玩家").toString());
			var storage = new StageStorage("test_2-demo");
			assertEquals(root.resolve("玩家/test_2-demo"), storage.directory());
			assertEquals(new StageStorage.Settings("zh-CN", 1), storage.settings());
			assertTrue(storage.slots().isEmpty());
			assertThrows(IOException.class, () -> storage.load(1));
			assertFalse(Files.exists(root.resolve("玩家")));
			storage.settings(new StageStorage.Settings("en-US", 1.15));
			assertEquals(new StageStorage.Settings("en-US", 1.15), new StageStorage("test_2-demo").settings());
			assertEquals(new StageStorage.Settings("zh-CN", 1), new StageStorage("other").settings());
		} finally {
			if (previous == null) System.clearProperty("aic.saves");
			else System.setProperty("aic.saves", previous);
		}
	}

	@Test
	void savesUtf8JsonAndImmutableHistoryAcrossRuns() throws IOException {
		var storage = new StageStorage(root, "day1");
		var answers = new ArrayList<>(List.of(-1, 0, 1, 2, 3));
		storage.save(3, "向阳 · 秋 🐴", answers);
		answers.clear();
		storage.save(1, "start", List.of());
		var fresh = new StageStorage(root, "day1");
		var slot = fresh.load(3);
		assertEquals("向阳 · 秋 🐴", slot.chapter());
		assertFalse(Instant.parse(slot.timestamp()).isBefore(Instant.EPOCH));
		assertEquals(List.of(-1, 0, 1, 2, 3), slot.answers());
		assertThrows(UnsupportedOperationException.class, () -> slot.answers().add(1));
		assertEquals(List.of(1, 3), List.copyOf(fresh.slots().keySet()));
		assertTrue(Files.readString(storage.directory().resolve("slot-3.json")).contains(slot.chapter()));
		assertTrue(new StageStorage(root, "day2").slots().isEmpty());
		storage.save(3, "new", Collections.nCopies(10_000, -1));
		assertEquals(10_000, fresh.load(3).answers().size());
		assertEquals("start", fresh.load(1).chapter());
		try (var files = Files.list(storage.directory())) {
			assertEquals(2, files.count(), "Leftover staging files");
		}
	}

	@Test
	void rejectsInvalidIdentifiersAndIndices() {
		for (var id : Arrays.asList(null, "", ".", "..", "../escape", "abc/def", "abc\\def", "x:1", "XX", "1b",
				"项目", "a".repeat(49))) assertThrows(IllegalArgumentException.class, () -> new StageStorage(root, id));
		var storage = new StageStorage(root, "a".repeat(48));
		for (int index : new int[]{-1, 0, 4, 100}) {
			assertThrows(IllegalArgumentException.class, () -> storage.save(index, "chapter", List.of()));
			assertThrows(IllegalArgumentException.class, () -> storage.load(index));
		}
		assertFalse(Files.exists(storage.directory()));
	}

	@Test
	void failedValidationDoesNotDamageExistingSave() throws IOException {
		var storage = new StageStorage(root, "game");
		storage.save(1, "chapter", List.of(-1));
		var before = storage.load(1);
		for (var answers : List.of(List.of(4), List.of(-2), Arrays.asList(0, null), Collections.nCopies(10_001, 3)))
			assertThrows(IllegalArgumentException.class, () -> storage.save(1, "chapter", answers));
		for (var name : Arrays.asList(null, " ", "too\nlong", "a".repeat(257), "\ud800"))
			assertThrows(IllegalArgumentException.class, () -> storage.save(1, name, List.of()));
		assertEquals(before, storage.load(1));
	}

	@Test
	void skipsCorruptSlotsWithoutLosingHealthyOnes() throws IOException {
		var storage = new StageStorage(root, "game");
		storage.save(2, "good", List.of(1));
		var file = storage.directory().resolve("slot-1.json");
		for (String body : List.of("[]", "{", "{}", "null", "/* hi */ {}", """
				{"chapter":"a","answers":[0],"timestamp":"yesterday"}
				""", """
				{"chapter":"a","chapter":"b","answers":[],"timestamp":"2026-12-28T00:00:00Z"}
				""", """
				{"chapter":"a","answers":[],"timestamp":"2026-12-28T00:00:00Z"} true
				""")) {
			Files.writeString(file, body);
			assertThrows(IOException.class, () -> storage.load(1));
			assertEquals(List.of(2), List.copyOf(storage.slots().keySet()));
		}
		for (String value : List.of("3.5", "4", "true", "\"2\"", "null", "-2", "[]", "999999999999999999")) {
			Files.writeString(file, """
					{"chapter":"a","answers":[%s],"timestamp":"2026-12-28T00:00:00Z"}
					""".formatted(value));
			assertThrows(IOException.class, () -> storage.load(1));
		}
		Files.write(file, new byte[] {(byte)0xf0, (byte)0x91});
		assertThrows(IOException.class, () -> storage.load(1));
		Files.write(file, new byte[256 * 1024 + 1]);
		assertThrows(IOException.class, () -> storage.load(1));
		assertEquals("good", storage.slots().get(2).chapter());
	}

	@Test
	void settingsValidateLocaleAndScaleAndRecoverAfterCorruption() throws IOException {
		var storage = new StageStorage(root, "game");
		for (String tag : List.of("zh-CN", "en-US", "fr", "zh-Hant-TW", "es-419", "ja-JP")) {
			var next = new StageStorage.Settings(tag, 1.15);
			storage.settings(next);
			assertEquals(next, storage.settings());
		}
		for (String locale : List.of("", "中文", "  ", "en_US", "../en", "zh-CN-"))
			assertThrows(IllegalArgumentException.class, () -> new StageStorage.Settings(locale, 1));
		for (double scale : new double[]{-1, 0, 1.01, 2, Double.NaN, Double.POSITIVE_INFINITY})
			assertThrows(IllegalArgumentException.class, () -> new StageStorage.Settings("en-US", scale));
		for (String bad : List.of("null", "{", "{\"locale\":\"en-US\",\"scale\":\"1.15\"}",
				"{\"locale\":\"en-US\",\"scale\":3}", "{\"locale\":\"en-US\"}")) {
			Files.writeString(storage.directory().resolve("settings.json"), bad);
			assertEquals(new StageStorage.Settings("zh-CN", 1), storage.settings());
		}
	}

	@Test
	void refusesUnexpectedFileTypes() throws IOException {
		var storage = new StageStorage(root, "game");
		Files.createDirectories(storage.directory().resolve("slot-2.json"));
		assertThrows(IOException.class, () -> storage.save(2, "chapter", List.of()));
		assertThrows(IOException.class, () -> storage.load(2));
		assertTrue(storage.slots().isEmpty());
	}

	@Test
	void atomicReplacementLeavesAnotherLinkToTheOldFileIntact() throws IOException {
		var storage = new StageStorage(root, "game");
		storage.save(1, "old", List.of(1));
		Path slot = storage.directory().resolve("slot-1.json");
		byte[] old = Files.readAllBytes(slot);
		Path previous;
		try {
			previous = Files.createLink(root.resolve("old.json"), slot);
		} catch (IOException | UnsupportedOperationException e) {
			Assumptions.abort("This filesystem does not support hard links: " + e.getMessage());
			return;
		}
		storage.save(1, "new", List.of(2));
		assertEquals("new", storage.load(1).chapter());
		assertArrayEquals(old, Files.readAllBytes(previous));
		assertFalse(Files.isSameFile(previous, slot));
	}

	@Test
	void refusesRedirectedSaveDirectoryAndSlot() throws IOException {
		var other = new StageStorage(root, "other");
		other.save(1, "unrelated", List.of());
		var storage = new StageStorage(root, "game");
		try {
			Files.createSymbolicLink(storage.directory(), other.directory());
		} catch (IOException | UnsupportedOperationException e) {
			Assumptions.abort("This environment cannot create symlinks: " + e.getMessage());
		}
		assertThrows(IOException.class, () -> storage.save(1, "new", List.of()));
		assertThrows(IOException.class, () -> storage.load(1));
		Files.delete(storage.directory());
		Files.createDirectory(storage.directory());
		Files.createSymbolicLink(storage.directory().resolve("slot-1.json"), other.directory().resolve("slot-1.json"));
		assertThrows(IOException.class, () -> storage.save(1, "new", List.of()));
		assertThrows(IOException.class, () -> storage.load(1));
		assertEquals("unrelated", other.load(1).chapter());
	}
}
