package dev.engine_room.flywheel.stage;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

/** One game, one connection owned by the stage host thread. */
final class StageDatabase implements AutoCloseable {
	private static final StageStorage.Settings DEFAULTS = new StageStorage.Settings("zh-CN", 1);
	private final Path directory;
	private final Connection connection;

	record HistoryLine(long id, String chapter, int step, String key, String speaker, String text, String locale, String timestamp) {}

	StageDatabase(String gameId) throws IOException {
		this(new StageStorage(gameId));
	}

	StageDatabase(StageStorage legacy) throws IOException {
		directory = legacy.directory();
		prepareDirectory();
		try {
			connection = DriverManager.getConnection("jdbc:sqlite:" + file().toUri().toASCIIString());
			try {
				initialize(legacy);
			} catch (SQLException | RuntimeException failure) {
				try {
					connection.close();
				} catch (SQLException close) {
					failure.addSuppressed(close);
				}
				throw failure;
			}
		} catch (SQLException failure) {
			throw new IOException("Cannot open " + file(), failure);
		}
	}

	Path directory() { return directory; }
	Path file() { return directory.resolve("player.sqlite3"); }
	Connection connection() { return connection; }

	private void prepareDirectory() throws IOException {
		var root = directory.getParent();
		Files.createDirectories(root);
		if (!Files.isDirectory(root, NOFOLLOW_LINKS)) throw new IOException("Invalid save root");
		try {
			if (directory.getFileSystem().supportedFileAttributeViews().contains("posix"))
				Files.createDirectory(directory, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")));
			else Files.createDirectory(directory);
		} catch (FileAlreadyExistsException existing) {
			// Validate an existing directory before opening any database files.
		}
		if (!Files.isDirectory(directory, NOFOLLOW_LINKS) || !directory.toRealPath().equals(root.toRealPath().resolve(directory.getFileName())))
			throw new IOException("Invalid game save directory");
		for (String suffix : List.of("", "-journal", "-wal", "-shm")) {
			Path path = directory.resolve("player.sqlite3" + suffix);
			if (Files.exists(path, NOFOLLOW_LINKS) && !Files.isRegularFile(path, NOFOLLOW_LINKS))
				throw new IOException("Invalid database file " + path);
		}
	}

	private void initialize(StageStorage legacy) throws SQLException {
		try (var sql = connection.createStatement()) {
			sql.execute("PRAGMA foreign_keys = ON");
			sql.execute("PRAGMA trusted_schema = OFF");
			sql.execute("PRAGMA busy_timeout = 3000");
			connection.setAutoCommit(false);
			sql.execute("CREATE TABLE IF NOT EXISTS player_voice (id INTEGER PRIMARY KEY CHECK(id=1), enabled INTEGER NOT NULL) STRICT");
			sql.execute("""
					CREATE TABLE IF NOT EXISTS player_display (
						id INTEGER PRIMARY KEY CHECK (id = 1), sync TEXT NOT NULL,
						fps INTEGER NOT NULL, background_fps INTEGER NOT NULL
					) STRICT""");
			sql.execute("""
					CREATE TABLE IF NOT EXISTS player_window (
						id INTEGER PRIMARY KEY CHECK (id = 1), fullscreen INTEGER NOT NULL, resolution TEXT NOT NULL
					) STRICT""");
			sql.execute("CREATE TABLE IF NOT EXISTS player_migrations (name TEXT PRIMARY KEY) STRICT");
			sql.execute("""
					CREATE TABLE IF NOT EXISTS player_settings (
						id INTEGER PRIMARY KEY CHECK (id = 1), locale TEXT NOT NULL, scale REAL NOT NULL
					) STRICT""");
			sql.execute("""
					CREATE TABLE IF NOT EXISTS player_slots (
						slot INTEGER PRIMARY KEY CHECK (slot BETWEEN 1 AND 3),
						chapter TEXT NOT NULL, answers BLOB NOT NULL, timestamp TEXT NOT NULL
					) STRICT""");
			sql.execute("""
					CREATE TABLE IF NOT EXISTS player_history (
						id INTEGER PRIMARY KEY, chapter TEXT NOT NULL, step INTEGER NOT NULL, message_key TEXT NOT NULL,
						speaker TEXT NOT NULL, text TEXT NOT NULL, locale TEXT NOT NULL, timestamp TEXT NOT NULL
					) STRICT""");
			sql.execute("""
					CREATE TABLE IF NOT EXISTS player_achievements (
						seq INTEGER PRIMARY KEY, id TEXT NOT NULL UNIQUE, timestamp TEXT NOT NULL
					) STRICT""");
			// Commit the import marker with the rows. A failed import may safely run again.
			if (sql.executeUpdate("INSERT INTO player_migrations VALUES ('v4-json') ON CONFLICT DO NOTHING") == 1) {
				if (Files.isRegularFile(directory.resolve("settings.json"), NOFOLLOW_LINKS))
					writeSettings(legacy.settings(), false);
				for (var entry : legacy.slots().entrySet())
					writeSlot(entry.getKey(), entry.getValue(), false);
			}
			connection.commit();
		} catch (SQLException | RuntimeException failure) {
			try {
				if (!connection.getAutoCommit()) connection.rollback();
			} catch (SQLException rollback) {
				failure.addSuppressed(rollback);
			}
			throw failure;
		}
		connection.setAutoCommit(true);
	}

	boolean voiceEnabled() {
		try (var sql = connection.createStatement(); var row = sql.executeQuery("SELECT enabled FROM player_voice WHERE id=1")) {
			return !row.next() || row.getBoolean(1);
		} catch (SQLException e) { throw new IllegalStateException("Cannot read voice settings", e); }
	}

	void voiceEnabled(boolean enabled) {
		try (var sql = connection.prepareStatement("INSERT OR REPLACE INTO player_voice VALUES(1, ?)")) {
			sql.setBoolean(1,enabled);
			sql.executeUpdate();
		} catch (SQLException e) { throw new IllegalStateException("Cannot write voice settings", e); }
	}

	DisplaySettings display() {
		try (var sql = connection.createStatement();
			 var row = sql.executeQuery("SELECT sync, fps, background_fps FROM player_display WHERE id=1")) {
			if (!row.next()) return DisplaySettings.DEFAULTS;
			return new DisplaySettings(row.getString(1), Math.toIntExact(row.getLong(2)), Math.toIntExact(row.getLong(3)));
		} catch (IllegalArgumentException | ArithmeticException invalid) {
			return DisplaySettings.DEFAULTS;
		} catch (SQLException failure) {
			throw new IllegalStateException("Cannot read display settings", failure);
		}
	}

	void display(DisplaySettings display) throws IOException {
		try (var sql = connection.prepareStatement("""
				INSERT INTO player_display(id, sync, fps, background_fps) VALUES(1, ?, ?, ?)
				ON CONFLICT(id) DO UPDATE SET sync=excluded.sync, fps=excluded.fps, background_fps=excluded.background_fps""")) {
			sql.setString(1, display.sync());
			sql.setInt(2, display.fps());
			sql.setInt(3, display.backgroundFps());
			sql.executeUpdate();
		} catch (SQLException failure) {
			throw new IOException("Cannot save display settings", failure);
		}
	}

	WindowSettings windowSettings() {
		try (var sql = connection.createStatement();
			 var row = sql.executeQuery("SELECT fullscreen, resolution FROM player_window WHERE id=1")) {
			if (!row.next()) return WindowSettings.DEFAULTS;
			long mode = row.getLong(1);
			if (mode != 0 && mode != 1) return WindowSettings.DEFAULTS;
			return new WindowSettings(mode == 1, row.getString(2));
		} catch (IllegalArgumentException invalid) {
			return WindowSettings.DEFAULTS;
		} catch (SQLException failure) {
			throw new IllegalStateException("Cannot read window settings", failure);
		}
	}

	void windowSettings(WindowSettings settings) throws IOException {
		try (var sql = connection.prepareStatement("""
				INSERT INTO player_window(id, fullscreen, resolution) VALUES(1, ?, ?)
				ON CONFLICT(id) DO UPDATE SET fullscreen=excluded.fullscreen, resolution=excluded.resolution""")) {
			sql.setBoolean(1, settings.fullscreen());
			sql.setString(2, settings.resolution());
			sql.executeUpdate();
		} catch (SQLException failure) {
			throw new IOException("Cannot save window settings", failure);
		}
	}

	StageStorage.Settings settings() {
		try (var sql = connection.createStatement();
			 var row = sql.executeQuery("SELECT locale, scale FROM player_settings WHERE id = 1")) {
			return row.next() ? new StageStorage.Settings(row.getString(1), row.getDouble(2)) : DEFAULTS;
		} catch (IllegalArgumentException invalid) {
			return DEFAULTS;
		} catch (SQLException failure) {
			throw new IllegalStateException("Cannot read settings", failure);
		}
	}

	void settings(StageStorage.Settings settings) throws IOException {
		if (settings == null) throw new IllegalArgumentException("Missing settings");
		try {
			writeSettings(settings, true);
		} catch (SQLException failure) {
			throw new IOException("Cannot save settings", failure);
		}
	}

	private void writeSettings(StageStorage.Settings settings, boolean replace) throws SQLException {
		try (var sql = connection.prepareStatement("INSERT INTO player_settings(id, locale, scale) VALUES(1, ?, ?) ON CONFLICT(id) "
				+ (replace ? "DO UPDATE SET locale=excluded.locale, scale=excluded.scale" : "DO NOTHING"))) {
			sql.setString(1, settings.locale());
			sql.setDouble(2, settings.scale());
			sql.executeUpdate();
		}
	}

	private static void checkIndex(int index) {
		if (index < 1 || index > 3) throw new IllegalArgumentException("Expected a save slot from 1 to 3");
	}

	void save(int index, String chapter, List<Integer> answers) throws IOException {
		checkIndex(index);
		var slot = new StageStorage.Slot(chapter, answers, Instant.now().toString());
		try {
			writeSlot(index, slot, true);
		} catch (SQLException failure) {
			throw new IOException("Cannot save slot " + index, failure);
		}
	}

	private void writeSlot(int index, StageStorage.Slot slot, boolean replace) throws SQLException {
		// One signed byte per advance (-1) or choice (0..3). No JSON parsing on replay.
		byte[] answers = new byte[slot.answers().size()];
		for (int i = 0; i < answers.length; i++) answers[i] = slot.answers().get(i).byteValue();
		try (var sql = connection.prepareStatement("""
				INSERT INTO player_slots(slot, chapter, answers, timestamp) VALUES(?, ?, ?, ?) ON CONFLICT(slot)
				""" + (replace ? "DO UPDATE SET chapter=excluded.chapter, answers=excluded.answers, timestamp=excluded.timestamp" : "DO NOTHING"))) {
			sql.setInt(1, index);
			sql.setString(2, slot.chapter());
			sql.setBytes(3, answers);
			sql.setString(4, slot.timestamp());
			sql.executeUpdate();
		}
	}

	StageStorage.Slot load(int index) throws IOException {
		checkIndex(index);
		try (var sql = connection.prepareStatement("SELECT chapter, answers, timestamp FROM player_slots WHERE slot=? AND length(answers)<=?")) {
			sql.setInt(1, index);
			sql.setInt(2, StageStorage.MAX_ANSWERS);
			try (var row = sql.executeQuery()) {
				if (!row.next()) throw new IOException("Missing or oversized save slot " + index);
				byte[] data = row.getBytes(2);
				var answers = new ArrayList<Integer>(data.length);
				for (byte value : data) answers.add((int) value);
				return new StageStorage.Slot(row.getString(1), answers, row.getString(3));
			}
		} catch (IllegalArgumentException | SQLException failure) {
			throw new IOException("Cannot load slot " + index, failure);
		}
	}

	record SlotSummary(String chapter, int step, String timestamp) {}

	// Menu scripts only need the cursor and the caption. Keep full choice histories on disk.
	Map<Integer,SlotSummary> summaries() {
		var result = new LinkedHashMap<Integer,SlotSummary>();
		try (var sql = connection.prepareStatement("""
				SELECT slot, chapter, length(answers) + 1, timestamp FROM player_slots
				WHERE length(answers) <= ? ORDER BY slot""")) {
			sql.setInt(1, StageStorage.MAX_ANSWERS);
			try (var rows = sql.executeQuery()) {
				while (rows.next())
					result.put(rows.getInt(1), new SlotSummary(rows.getString(2),rows.getInt(3),rows.getString(4)));
			}
			return result;
		} catch (SQLException failure) {
			throw new IllegalStateException("Cannot read save summaries",failure);
		}
	}

	Map<Integer, StageStorage.Slot> slots() {
		var found = new LinkedHashMap<Integer, StageStorage.Slot>();
		for (int i = 1; i <= 3; i++) {
			try {
				found.put(i, load(i));
			} catch (IOException unavailable) {
				// Missing or damaged saves must not hide other slots.
			}
		}
		return Collections.unmodifiableMap(found);
	}

	private static void checkText(String value, int max, boolean empty, boolean multiline) {
		if (value == null || value.length() > max || (!empty && value.isBlank())
				|| value.codePoints().anyMatch(c -> Character.getType(c) == Character.SURROGATE
				|| (Character.isISOControl(c) && !(multiline && (c == '\n' || c == '\r' || c == '\t')))))
			throw new IllegalArgumentException("Invalid player data text");
	}

	void recordLine(String chapter, int step, String key, String speaker, String text, String locale) {
		if (step < 0 || step > StageStorage.MAX_ANSWERS + 1) throw new IllegalArgumentException("Invalid story step");
		checkText(chapter, 256, false, false);
		checkText(key, 256, true, false);
		checkText(speaker, 256, true, false);
		checkText(text, 4096, false, true);
		new StageStorage.Settings(locale, 1);
		try (var sql = connection.prepareStatement("""
				INSERT INTO player_history(chapter, step, message_key, speaker, text, locale, timestamp)
				VALUES (?, ?, ?, ?, ?, ?, ?)""")) {
			sql.setString(1, chapter);
			sql.setInt(2, step);
			sql.setString(3, key);
			sql.setString(4, speaker);
			sql.setString(5, text);
			sql.setString(6, locale);
			sql.setString(7, Instant.now().toString());
			sql.executeUpdate();
		} catch (SQLException failure) {
			throw new IllegalStateException("Cannot save dialogue history", failure);
		}
	}

	List<HistoryLine> history(int limit, int offset) {
		if (limit < 1 || limit > 200 || offset < 0) throw new IllegalArgumentException("Invalid history page");
		try (var sql = connection.prepareStatement("""
				SELECT id, chapter, step, message_key, speaker, text, locale, timestamp
				FROM player_history ORDER BY id DESC LIMIT ? OFFSET ?""")) {
			sql.setInt(1, limit);
			sql.setInt(2, offset);
			var lines = new ArrayList<HistoryLine>(limit);
			try (var row = sql.executeQuery()) {
				while (row.next()) lines.add(new HistoryLine(row.getLong(1), row.getString(2), row.getInt(3), row.getString(4),
						row.getString(5), row.getString(6), row.getString(7), row.getString(8)));
			}
			return List.copyOf(lines);
		} catch (SQLException failure) {
			throw new IllegalStateException("Cannot read dialogue history", failure);
		}
	}

	void unlock(String id) {
		checkText(id, 128, false, false);
		try (var sql = connection.prepareStatement("INSERT INTO player_achievements(id, timestamp) VALUES(?, ?) ON CONFLICT(id) DO NOTHING")) {
			sql.setString(1, id);
			sql.setString(2, Instant.now().toString());
			sql.executeUpdate();
		} catch (SQLException failure) {
			throw new IllegalStateException("Cannot unlock achievement", failure);
		}
	}

	List<String> achievements() {
		try (var sql = connection.createStatement();
			 var row = sql.executeQuery("SELECT id FROM player_achievements ORDER BY seq")) {
			var ids = new ArrayList<String>();
			while (row.next()) ids.add(row.getString(1));
			return List.copyOf(ids);
		} catch (SQLException failure) {
			throw new IllegalStateException("Cannot read achievements", failure);
		}
	}

	@Override
	public void close() {
		try {
			connection.close();
		} catch (SQLException failure) {
			throw new IllegalStateException("Cannot close " + file(), failure);
		}
	}
}
