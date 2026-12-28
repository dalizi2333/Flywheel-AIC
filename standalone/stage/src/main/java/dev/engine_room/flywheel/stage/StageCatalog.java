package dev.engine_room.flywheel.stage;

import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

/** A disposable, per-game SQLite index of the project's UTF-8 dialogue sources. */
final class StageCatalog implements AutoCloseable {
	record Line(String chapter, String id, String locale, String speaker, String text, String voice) {}

	private static final Pattern ID = Pattern.compile("[a-zA-Z0-9_.-]{1,128}");
	private static final String SELECT = """
			SELECT l.chapter, l.id, l.speaker, l.text, v.path
			FROM catalog_lines l LEFT JOIN catalog_voices v
			  ON v.chapter=l.chapter AND v.id=l.id AND v.locale=?
			""";
	private final Path root;
	private final List<String> locales;
	private final Connection connection;
	private final int translations;
	private final PreparedStatement lookup;
	private boolean committed;

	StageCatalog(Path root, Path directory, Map<String, String> files, List<String> locales) throws IOException {
		this.root = root.toRealPath();
		this.locales = List.copyOf(locales);
		if (locales.isEmpty() || new HashSet<>(locales).size() != locales.size()
				|| locales.stream().anyMatch(s -> !s.matches("[a-zA-Z0-9-]{1,35}")))
			throw new IllegalArgumentException("Invalid catalog languages");
		Files.createDirectories(directory);
		if (!Files.isDirectory(directory, NOFOLLOW_LINKS)) throw new IOException("Invalid catalog directory");
		for (String suffix : List.of("", "-journal", "-wal", "-shm")) {
			Path file = directory.resolve("catalog.sqlite3" + suffix);
			if (Files.exists(file, NOFOLLOW_LINKS) && !Files.isRegularFile(file, NOFOLLOW_LINKS))
				throw new IOException("Invalid catalog file: " + file);
		}
		try {
			connection = DriverManager.getConnection("jdbc:sqlite:" + directory.resolve("catalog.sqlite3").toUri().toASCIIString());
			try {
				// Keep reads cheap while a second catalog validates the next revision.
				try (var sql = connection.createStatement()) {
					sql.execute("PRAGMA journal_mode = WAL");
				}
				connection.setAutoCommit(false);
				index(files);
				try (var sql = connection.createStatement(); var row = sql.executeQuery("SELECT count(*) FROM catalog_lines")) {
					row.next();
					translations = row.getInt(1);
				}
				lookup = connection.prepareStatement("""
						SELECT base.chapter, base.id, base.speaker, coalesce(translated.text,base.text), voice.path
						FROM catalog_lines base
						LEFT JOIN catalog_lines translated ON translated.chapter=base.chapter AND translated.id=base.id AND translated.locale=?1
						LEFT JOIN catalog_voices voice ON voice.chapter=base.chapter AND voice.id=base.id AND voice.locale=?1
						WHERE base.chapter=?2 AND base.id=?3 AND base.locale=?4""");
			} catch (IOException | SQLException | RuntimeException failure) {
				try {
					close();
				} catch (RuntimeException close) {
					failure.addSuppressed(close);
				}
				throw failure;
			}
		} catch (SQLException failure) {
			throw new IOException("Cannot open dialogue index", failure);
		}
	}

	private void index(Map<String, String> files) throws IOException, SQLException {
		try (var sql = connection.createStatement()) {
			sql.execute("CREATE TABLE IF NOT EXISTS catalog_sources (chapter TEXT PRIMARY KEY, digest BLOB NOT NULL) STRICT");
			sql.execute("""
					CREATE TABLE IF NOT EXISTS catalog_lines (
						chapter TEXT NOT NULL, id TEXT NOT NULL, locale TEXT NOT NULL, speaker TEXT NOT NULL, text TEXT NOT NULL,
						PRIMARY KEY (chapter, id, locale)
					) STRICT""");
			sql.execute("""
					CREATE TABLE IF NOT EXISTS catalog_voices (
						chapter TEXT NOT NULL, id TEXT NOT NULL, locale TEXT NOT NULL, path TEXT NOT NULL,
						PRIMARY KEY (chapter, id, locale)
					) STRICT""");
			sql.execute("""
					CREATE VIRTUAL TABLE IF NOT EXISTS catalog_fts USING fts5(
						text, tokenize='trigram', content='', contentless_delete=1
					)""");
		}
		var known = new HashMap<String, byte[]>();
		try (var sql = connection.createStatement(); var rows = sql.executeQuery("SELECT chapter, digest FROM catalog_sources")) {
			while (rows.next()) known.put(rows.getString(1), rows.getBytes(2));
		}
		for (var entry : files.entrySet()) {
			String chapter = entry.getKey();
			if (!ID.matcher(chapter).matches()) throw new IOException("Invalid chapter ID");
			String name = entry.getValue();
			if (!relative(name) || !name.endsWith(".jsonl")) throw new IOException("Invalid dialogue path");
			Path file = root.resolve(name).toRealPath();
			if (!file.startsWith(root) || !Files.isRegularFile(file)) throw new IOException("Invalid dialogue file: " + name);
			byte[] digest = fingerprint(file);
			byte[] old = known.remove(chapter);
			if (Arrays.equals(digest, old)) continue;
			if (old != null) remove(chapter);
			importChapter(chapter, file, digest);
		}
		for (String obsolete : known.keySet()) remove(obsolete);
	}

	private static boolean relative(String path) {
		return path != null && !path.isBlank() && !path.contains("\\") && !path.contains(":")
				&& path.codePoints().noneMatch(Character::isISOControl)
				&& Arrays.stream(path.split("/", -1)).noneMatch(s -> s.isBlank() || s.equals("..") || s.equals("."));
	}

	private MessageDigest digest() {
		try {
			var hash = MessageDigest.getInstance("SHA-256");
			hash.update((String.join(",", locales) + "\n").getBytes(StandardCharsets.UTF_8));
			return hash;
		} catch (NoSuchAlgorithmException impossible) {
			throw new AssertionError(impossible);
		}
	}

	private byte[] fingerprint(Path file) throws IOException {
		var hash = digest();
		try (var stream = new DigestInputStream(Files.newInputStream(file), hash)) {
			stream.transferTo(OutputStream.nullOutputStream());
		}
		return hash.digest();
	}

	private void remove(String chapter) throws SQLException {
		for (String query : List.of("DELETE FROM catalog_fts WHERE rowid IN (SELECT rowid FROM catalog_lines WHERE chapter=?)",
				"DELETE FROM catalog_lines WHERE chapter=?", "DELETE FROM catalog_voices WHERE chapter=?",
				"DELETE FROM catalog_sources WHERE chapter=?")) {
			try (var sql = connection.prepareStatement(query)) {
				sql.setString(1, chapter);
				sql.executeUpdate();
			}
		}
	}

	private void importChapter(String chapter, Path file, byte[] expected) throws SQLException, IOException {
		var hash = digest();
		try (var stream = new DigestInputStream(Files.newInputStream(file), hash);
			 var input = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8.newDecoder()));
			 var lines = connection.prepareStatement("INSERT INTO catalog_lines(chapter,id,locale,speaker,text) VALUES(?,?,?,?,?)");
			 var voices = connection.prepareStatement("INSERT INTO catalog_voices(chapter,id,locale,path) VALUES(?,?,?,?)")) {
			int number = 0, pending = 0;
			try {
				String raw;
				while ((raw = readRow(input)) != null) {
					number++;
					if (number == 1 && raw.startsWith("\uFEFF")) raw = raw.substring(1);
					if (raw.isBlank()) continue;
					parse(chapter, raw, lines, voices);
					if (++pending == 256) {
						lines.executeBatch();
						voices.executeBatch();
						pending = 0;
					}
				}
				lines.executeBatch();
				voices.executeBatch();
			} catch (IOException | SQLException | RuntimeException invalid) {
				throw new IOException("Invalid dialogue in " + file.getFileName() + " near line " + number, invalid);
			}
		}
		if (!Arrays.equals(expected, hash.digest())) throw new IOException("Changed while indexing: " + file);
		try (var fts = connection.prepareStatement("INSERT INTO catalog_fts(rowid,text) SELECT rowid,text FROM catalog_lines WHERE chapter=?");
			 var source = connection.prepareStatement("INSERT INTO catalog_sources(chapter,digest) VALUES(?,?)")) {
			fts.setString(1, chapter);
			fts.executeUpdate();
			source.setString(1, chapter);
			source.setBytes(2, expected);
			source.executeUpdate();
		}
	}

	// Bound even a malformed source with no newlines before allocating an entire chapter.
	private static String readRow(BufferedReader input) throws IOException {
		var line = new StringBuilder(128);
		for (int c; (c = input.read()) != -1;) {
			if (c == '\n') return line.toString();
			if (line.length() == 262_144) throw new IOException("Dialogue row too long");
			line.append((char) c);
		}
		return line.isEmpty() ? null : line.toString();
	}

	private void parse(String chapter, String raw, PreparedStatement lines, PreparedStatement voices) throws IOException, SQLException {
		String id = null, speaker = null;
		Map<String, String> text = Map.of(), voice = Map.of();
		try (var row = new JsonReader(new StringReader(raw))) {
			row.setStrictness(Strictness.STRICT);
			row.beginObject();
			var fields = new HashSet<String>();
			while (row.hasNext()) {
				String field = row.nextName();
				if (!fields.add(field)) throw new IOException("Duplicate dialogue field: " + field);
				switch (field) {
					case "id" -> id = string(row, 128);
					case "speaker" -> speaker = string(row, 256);
					case "text" -> text = translations(row, 4096);
					case "voice" -> voice = translations(row, 512);
					default -> throw new IOException("Unknown dialogue field: " + field);
				}
			}
			row.endObject();
			if (row.peek() != JsonToken.END_DOCUMENT || id == null || !ID.matcher(id).matches() || speaker == null
					|| speaker.codePoints().anyMatch(Character::isISOControl) || !text.containsKey(locales.getFirst()))
				throw new IOException("Expected ID, speaker, and default translation");
		}
		for (var entry : text.entrySet()) {
			lines.setString(1, chapter);
			lines.setString(2, id);
			lines.setString(3, entry.getKey());
			lines.setString(4, speaker);
			lines.setString(5, entry.getValue());
			lines.addBatch();
		}
		for (var entry : voice.entrySet()) {
			validateVoice(entry.getValue());
			voices.setString(1, chapter);
			voices.setString(2, id);
			voices.setString(3, entry.getKey());
			voices.setString(4, entry.getValue());
			voices.addBatch();
		}
	}

	private static String string(JsonReader row, int max) throws IOException {
		if (row.peek() != JsonToken.STRING) throw new IOException("Expected a string");
		var value = row.nextString();
		if (value.length() > max || value.codePoints().anyMatch(c -> Character.getType(c) == Character.SURROGATE
				|| (Character.isISOControl(c) && c != '\n' && c != '\r' && c != '\t')))
			throw new IOException("Invalid dialogue string");
		return value;
	}

	private Map<String, String> translations(JsonReader row, int max) throws IOException {
		var values = new HashMap<String, String>();
		row.beginObject();
		while (row.hasNext()) {
			String locale = row.nextName();
			String value = string(row, max);
			if (!locales.contains(locale) || value.isBlank() || values.put(locale, value) != null)
				throw new IOException("Invalid translation for " + locale);
		}
		row.endObject();
		return values;
	}

	private void validateVoice(String voice) throws IOException {
		if (!relative(voice) || !voice.startsWith("voices/") || !voice.toLowerCase(java.util.Locale.ROOT).endsWith(".wav"))
			throw new IOException("Expected a WAV file under voices/");
		Path path = root.resolve(voice);
		Path existing = path;
		while (Files.notExists(existing, NOFOLLOW_LINKS)) existing = existing.getParent();
		if (!existing.toRealPath().startsWith(root.resolve("voices")) && !existing.equals(root)
				|| (existing.equals(path) ? !Files.isRegularFile(existing) : !Files.isDirectory(existing)))
			throw new IOException("Invalid voice path: " + voice);
	}

	private Line result(ResultSet row, String locale) throws SQLException {
		String voice = row.getString(5);
		if (voice != null) {
			try {
				validateVoice(voice);
			} catch (IOException invalid) {
				throw new IllegalArgumentException("Invalid voice path", invalid);
			}
		}
		return new Line(row.getString(1), row.getString(2), locale, row.getString(3), row.getString(4), voice);
	}

	Line line(String chapter, String id, String locale) {
		if (!locales.contains(locale)) throw new IllegalArgumentException("Unknown language: " + locale);
		try {
			lookup.setString(1, locale);
			lookup.setString(2, chapter);
			lookup.setString(3, id);
			lookup.setString(4, locales.getFirst());
			try (var row = lookup.executeQuery()) {
				if (row.next()) return result(row, locale);
				throw new IllegalArgumentException("Unknown dialogue " + chapter + "/" + id);
			}
		} catch (SQLException failure) {
			throw new IllegalStateException("Cannot read dialogue", failure);
		}
	}

	List<Line> search(String locale, String query, int limit, int offset) {
		if (!locales.contains(locale) || query == null || query.length() > 512 || query.contains("\0")
				|| limit < 1 || limit > 200 || offset < 0) throw new IllegalArgumentException("Invalid search");
		boolean trigram = query.codePointCount(0, query.length()) >= 3;
		String filter = trigram ? "l.rowid IN (SELECT rowid FROM catalog_fts WHERE catalog_fts MATCH ?)"
				: "instr(lower(l.text),lower(?))>0";
		try (var sql = connection.prepareStatement(SELECT + " WHERE " + filter + """
				 AND (l.locale=? OR (l.locale=? AND NOT EXISTS (
					SELECT 1 FROM catalog_lines t WHERE t.chapter=l.chapter AND t.id=l.id AND t.locale=?)))
				ORDER BY l.chapter, l.rowid LIMIT ? OFFSET ?""")) {
			sql.setString(1, locale);
			sql.setString(2, trigram ? "\"" + query.replace("\"", "\"\"") + "\"" : query);
			sql.setString(3, locale);
			sql.setString(4, locales.getFirst());
			sql.setString(5, locale);
			sql.setInt(6, limit);
			sql.setInt(7, offset);
			try (var rows = sql.executeQuery()) {
				var results = new ArrayList<Line>();
				while (rows.next()) results.add(result(rows, locale));
				return List.copyOf(results);
			}
		} catch (SQLException failure) {
			throw new IllegalStateException("Cannot search dialogue", failure);
		}
	}

	int count() { return translations; }

	void commit() throws IOException {
		if (committed) return;
		try {
			// Leave subsequent reads in one transaction for this revision, until close().
			connection.commit();
			committed = true;
		} catch (SQLException failure) {
			throw new IOException("Cannot commit dialogue index", failure);
		}
	}

	@Override
	public void close() {
		try (connection; lookup) {
			if (!committed && !connection.isClosed()) connection.rollback();
		} catch (SQLException failure) {
			throw new IllegalStateException("Cannot close dialogue index", failure);
		}
	}
}
