package dev.engine_room.flywheel.stage;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;

final class StageDatabaseTest {
	@TempDir Path root;

	@Test
	@ResourceLock(Resources.SYSTEM_PROPERTIES)
	void createsGameSpecificDatabaseAndClosesHostConnection() throws Exception {
		String previous = System.getProperty("aic.saves");
		var saves = root.resolve("玩家 #1 100%");
		try {
			System.setProperty("aic.saves", saves.toString());
			assertThrows(IllegalArgumentException.class, () -> new StageDatabase("../bad"));
			Connection host;
			try (var one = new StageDatabase("day1"); var two = new StageDatabase("day2")) {
				assertEquals(saves.resolve("day1"), one.directory());
				assertEquals(one.directory().resolve("player.sqlite3"), one.file());
				assertTrue(Files.isRegularFile(one.file()));
				assertEquals(new StageStorage.Settings("zh-CN", 1), one.settings());
				assertTrue(one.slots().isEmpty());
				assertThrows(IOException.class, () -> one.load(1));
				assertTrue(one.history(200, 0).isEmpty());
				assertTrue(one.achievements().isEmpty());

				host = one.connection();
				assertTrue(host.getAutoCommit());
				assertNotSame(host, two.connection());
				try (var stmt = host.createStatement()) {
					stmt.execute("CREATE TABLE content_chapters(id TEXT PRIMARY KEY)");
				}
				one.settings(new StageStorage.Settings("en-US", 1.15));
				one.save(2, "第一章 🐴", List.of());
				one.unlock("open");
				assertEquals(new StageStorage.Settings("zh-CN", 1), two.settings());
				assertTrue(two.slots().isEmpty());
				assertTrue(two.achievements().isEmpty());
			}
			assertTrue(host.isClosed());
			try (var fresh = new StageDatabase("day1"); var stmt = fresh.connection().createStatement()) {
				assertEquals(new StageStorage.Settings("en-US", 1.15), fresh.settings());
				assertEquals("第一章 🐴", fresh.load(2).chapter());
				assertEquals(List.of(), fresh.load(2).answers());
				assertEquals(List.of("open"), fresh.achievements());
				assertTrue(stmt.execute("SELECT * FROM content_chapters"));
			}
		} finally {
			if (previous == null) System.clearProperty("aic.saves");
			else System.setProperty("aic.saves", previous);
		}
	}

	@Test
	void windowPreferencesAreIndependentOfV8AndSurviveFailedWrites() throws Exception {
		var legacy = new StageStorage(root, "story");
		var display = new DisplaySettings("off",144,15);
		var fullscreen = new WindowSettings(true,"1920x1080");
		try (var db = new StageDatabase(legacy); var sql = db.connection().createStatement()) {
			db.display(display);
			db.save(2,"intro",List.of(1));
			sql.execute("DROP TABLE player_window");
		}
		try (var db = new StageDatabase(legacy)) {
			assertEquals(new WindowSettings(false,"auto"), db.windowSettings());
			db.windowSettings(fullscreen);
		}
		try (var db = new StageDatabase(legacy); var sql = db.connection().createStatement()) {
			assertEquals(fullscreen, db.windowSettings());
			sql.execute("CREATE TRIGGER block_resize BEFORE UPDATE ON player_window BEGIN SELECT RAISE(ABORT,'failed'); END");
			assertThrows(IOException.class, () -> db.windowSettings(WindowSettings.DEFAULTS));
			assertEquals(fullscreen, db.windowSettings());
			sql.execute("DROP TRIGGER block_resize");
			sql.execute("UPDATE player_window SET fullscreen=4294967297");
			assertEquals(WindowSettings.DEFAULTS, db.windowSettings());
			sql.execute("UPDATE player_window SET fullscreen=1, resolution='8k'");
			assertEquals(WindowSettings.DEFAULTS, db.windowSettings());
			assertEquals(display, db.display());
			assertEquals(List.of(1), db.load(2).answers());
		}
	}

	@Test
	void addsDisplayToOldDatabasesWithoutChangingOtherPreferencesOrSlots() throws Exception {
		var legacy = new StageStorage(root, "story");
		var text = new StageStorage.Settings("en-US", 1.15);
		var highRefresh = new DisplaySettings("vrr", 0, 30);
		try (var db = new StageDatabase(legacy); var stmt = db.connection().createStatement()) {
			db.settings(text);
			db.voiceEnabled(false);
			db.save(1, "one", List.of(0,-1));
			stmt.execute("DROP TABLE player_display");
		}
		try (var db = new StageDatabase(legacy)) {
			assertEquals(new DisplaySettings("vsync", 60, 15), db.display());
			db.display(highRefresh);
		}
		try (var db = new StageDatabase(legacy); var stmt = db.connection().createStatement()) {
			assertEquals(highRefresh, db.display());
			stmt.execute("UPDATE player_display SET fps=4294967296");
			assertEquals(DisplaySettings.DEFAULTS, db.display());
			stmt.execute("UPDATE player_display SET fps=60, sync='unknown'");
			assertEquals(DisplaySettings.DEFAULTS, db.display());
			db.display(highRefresh);
			assertEquals(highRefresh, db.display());
			assertEquals(text, db.settings());
			assertFalse(db.voiceEnabled());
			assertEquals(List.of(0,-1), db.load(1).answers());
		}
	}

	@Test
	void importsLegacyDataOnceWithoutModifyingFiles() throws IOException {
		var legacy = new StageStorage(root, "story");
		legacy.settings(new StageStorage.Settings("zh-Hant-TW", 1.15));
		legacy.save(1, "first", List.of(-1, 0, 1, 2, 3));
		legacy.save(3, "third", List.of());
		var original = legacy.slots();
		Files.writeString(legacy.directory().resolve("slot-2.json"), "{");
		try (var db = new StageDatabase(legacy)) {
			assertEquals(legacy.settings(), db.settings());
			assertEquals(original, db.slots());
			db.save(1, "revised", List.of(2));
			db.settings(new StageStorage.Settings("ja-JP", 1));
		}
		assertEquals(original, legacy.slots());
		assertEquals(new StageStorage.Settings("zh-Hant-TW", 1.15), legacy.settings());
		legacy.save(2, "too late", List.of());
		try (var db = new StageDatabase(legacy)) {
			assertEquals(new StageStorage.Settings("ja-JP", 1), db.settings());
			assertEquals("revised", db.load(1).chapter());
			assertThrows(IOException.class, () -> db.load(2));
			assertEquals(original.get(3), db.load(3));
		}
	}

	@Test
	void failedImportRollsBackMarkerAndRowsAndRetryRespectsExistingData() throws Exception {
		var legacy = new StageStorage(root, "story");
		String url;
		try (var db = new StageDatabase(legacy); var stmt = db.connection().createStatement()) {
			url = db.connection().getMetaData().getURL();
			db.save(3, "keep", List.of(2));
			stmt.execute("DELETE FROM player_migrations");
			stmt.execute("""
					CREATE TRIGGER reject_import BEFORE INSERT ON player_slots WHEN NEW.slot = 2
					BEGIN SELECT RAISE(ABORT, 'interrupted import'); END""");
		}
		legacy.settings(new StageStorage.Settings("en-US", 1.15));
		legacy.save(1, "before failure", List.of());
		legacy.save(2, "two", List.of(-1));
		legacy.save(3, "older", List.of());
		assertThrows(IOException.class, () -> new StageDatabase(legacy));
		try (var connection = DriverManager.getConnection(url); var stmt = connection.createStatement()) {
			try (var row = stmt.executeQuery("""
					SELECT (SELECT count(*) FROM player_migrations), (SELECT count(*) FROM player_settings),
					       (SELECT count(*) FROM player_slots)""")) {
				assertTrue(row.next());
				assertEquals(0, row.getInt(1));
				assertEquals(0, row.getInt(2));
				assertEquals(1, row.getInt(3));
			}
			stmt.execute("DROP TRIGGER reject_import");
			stmt.execute("INSERT INTO player_settings VALUES(1, 'fr', 1.0)");
		}
		legacy.save(1, "retry", List.of(1));
		try (var db = new StageDatabase(legacy)) {
			assertEquals(new StageStorage.Settings("fr", 1), db.settings());
			assertEquals(legacy.load(1), db.load(1));
			assertEquals(legacy.load(2), db.load(2));
			assertEquals("keep", db.load(3).chapter());
		}
	}

	@Test
	void storesLongReplayAsSignedBytesAndRejectsBadReplacements() throws Exception {
		var legacy = new StageStorage(root, "story");
		var expected = new ArrayList<Integer>(100_000);
		for (int i = 0; i < 100_000; i++) expected.add(i % 5 - 1);
		try (var db = new StageDatabase(legacy)) {
			db.save(1, "old", List.of(-1));
			db.save(1, "new", expected);
			db.save(3, "good", List.of(1));
			assertThrows(IllegalArgumentException.class, () -> db.save(0, "bad", List.of()));
			assertThrows(IllegalArgumentException.class, () -> db.load(4));
			assertThrows(IllegalArgumentException.class, () -> db.save(1, "bad", Collections.nCopies(100_001, 2)));
			assertThrows(IllegalArgumentException.class, () -> db.save(1, "bad", List.of(4)));
			assertThrows(IllegalArgumentException.class, () -> db.save(1, "", List.of(2)));
		}
		try (var db = new StageDatabase(legacy); var stmt = db.connection().createStatement()) {
			var loaded = db.load(1);
			assertEquals("new", loaded.chapter());
			assertEquals(expected, loaded.answers());
			assertThrows(UnsupportedOperationException.class, () -> loaded.answers().add(0));
			assertEquals(List.of(1, 3), List.copyOf(db.slots().keySet()));
			stmt.execute("UPDATE player_slots SET answers=x'7f' WHERE slot=1");
			assertThrows(IOException.class, () -> db.load(1));
			assertEquals(List.of(3), List.copyOf(db.slots().keySet()));
			stmt.execute("UPDATE player_slots SET answers=zeroblob(100001) WHERE slot=1");
			assertThrows(IOException.class, () -> db.load(1));
			stmt.execute("INSERT INTO player_settings VALUES (1, 'bad-tag-', 42.0)");
			assertEquals(new StageStorage.Settings("zh-CN", 1), db.settings());
		}
	}

	@Test
	void returnsLatestLinesFirstAndDistinctAchievementsInUnlockOrder() throws IOException {
		var legacy = new StageStorage(root, "story");
		String dialogue = "There's a horse.\n🐴 '); DROP TABLE player_history; --";
		try (var db = new StageDatabase(legacy)) {
			db.recordLine("one", 0, "", "", "序言", "zh-CN");
			db.recordLine("one", 1, "one.start", "Mare-io", dialogue, "en-US");
			db.unlock("z-first");
			db.recordLine("two", 0, "next", "", "下一章", "zh-CN");
			db.unlock("a-'second");
			db.unlock("z-first");
		}
		try (var db = new StageDatabase(legacy)) {
			var lines = db.history(2, 0);
			assertEquals(2, lines.size());
			assertEquals("two", lines.getFirst().chapter());
			var middle = lines.getLast();
			assertEquals("one", middle.chapter());
			assertEquals(1, middle.step());
			assertEquals("one.start", middle.key());
			assertEquals("Mare-io", middle.speaker());
			assertEquals(dialogue, middle.text());
			assertEquals("en-US", middle.locale());
			assertTrue(Instant.parse(middle.timestamp()).isAfter(Instant.EPOCH));
			assertTrue(lines.getFirst().id() > middle.id());
			assertEquals("序言", db.history(2, 2).getFirst().text());
			assertTrue(db.history(1, 3).isEmpty());
			assertEquals(List.of("z-first", "a-'second"), db.achievements());
			assertThrows(UnsupportedOperationException.class, lines::clear);
		}
	}

	@Test
	void validatesHistoryAndAchievementInputsBeforeWriting() throws IOException {
		try (var db = new StageDatabase(new StageStorage(root, "story"))) {
			assertThrows(IllegalArgumentException.class, () -> db.history(0, 0));
			assertThrows(IllegalArgumentException.class, () -> db.history(201, 0));
			assertThrows(IllegalArgumentException.class, () -> db.history(2, -1));
			for (String invalid : List.of("", " ", "\ud800", "\0", "a".repeat(4097))) {
				assertThrows(IllegalArgumentException.class, () -> db.recordLine("one", 0, "", "", invalid, "en"));
				assertThrows(IllegalArgumentException.class, () -> db.unlock(invalid));
			}
			assertThrows(IllegalArgumentException.class, () -> db.unlock("a".repeat(129)));
			assertThrows(IllegalArgumentException.class, () -> db.recordLine("one", -1, "", "", "ok", "en"));
			assertThrows(IllegalArgumentException.class, () -> db.recordLine("one", 100_002, "", "", "ok", "en"));
			assertThrows(IllegalArgumentException.class, () -> db.recordLine("one", 0, "", "", "ok", "bad-"));
			assertThrows(IllegalArgumentException.class, () -> db.recordLine("one", 0, "k".repeat(257), "", "ok", "en"));
			assertTrue(db.history(1, 0).isEmpty());
			assertTrue(db.achievements().isEmpty());
		}
	}

	@Test
	void rejectsUnexpectedFilesAndLeavesCorruptDatabasesIntact() throws IOException {
		var occupied = new StageStorage(root, "occupied");
		Files.writeString(occupied.directory(), "unrelated");
		assertThrows(IOException.class, () -> new StageDatabase(occupied));
		var invalid = new StageStorage(root, "invalid");
		Files.createDirectories(invalid.directory().resolve("player.sqlite3-journal"));
		assertThrows(IOException.class, () -> new StageDatabase(invalid));
		var corrupt = new StageStorage(root, "corrupt");
		Files.createDirectories(corrupt.directory());
		Path file = corrupt.directory().resolve("player.sqlite3");
		Files.writeString(file, "This is a damaged database file");
		assertThrows(IOException.class, () -> new StageDatabase(corrupt));
		assertEquals("This is a damaged database file", Files.readString(file));
	}
}
