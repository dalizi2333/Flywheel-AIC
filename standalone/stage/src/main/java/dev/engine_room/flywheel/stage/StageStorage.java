package dev.engine_room.flywheel.stage;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;

import java.io.IOException;
import java.io.StringReader;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IllformedLocaleException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;
import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;
import static java.nio.file.StandardOpenOption.WRITE;

/** Per-game user data. Only fixed filenames under the configured save root are accessed. */
final class StageStorage {
	private static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Settings DEFAULTS = new Settings("zh-CN", 1.0);
	static final int MAX_ANSWERS = 100_000;
	private static final int MAX_JSON_ANSWERS = 10_000;
	private static final int MAX_FILE = 256 * 1024;
	private final Path root;
	private final Path directory;

	record Settings(String locale, double scale) {
		Settings {
			if (locale == null || locale.isBlank() || locale.length() > 64)
				throw new IllegalArgumentException("Invalid locale");
			try {
				new Locale.Builder().setLanguageTag(locale).build();
			} catch (IllformedLocaleException e) {
				throw new IllegalArgumentException("Invalid locale", e);
			}
			if (scale != 1 && scale != 1.15) throw new IllegalArgumentException("Expected scale 1 or 1.15");
		}
	}

	record Slot(String chapter, List<Integer> answers, String timestamp) {
		Slot {
			if (chapter == null || chapter.isBlank() || chapter.length() > 256
					|| chapter.codePoints().anyMatch(c -> Character.isISOControl(c) || Character.getType(c) == Character.SURROGATE))
				throw new IllegalArgumentException("Invalid chapter");
			if (answers == null || answers.size() > MAX_ANSWERS)
				throw new IllegalArgumentException("Expected up to " + MAX_ANSWERS + " answers");
			for (var answer : answers) {
				if (answer == null || answer < -1 || answer > 3) throw new IllegalArgumentException("Invalid answer");
			}
			answers = List.copyOf(answers);
			if (timestamp == null) throw new IllegalArgumentException("Missing timestamp");
			try {
				Instant.parse(timestamp);
			} catch (DateTimeParseException e) {
				throw new IllegalArgumentException("Invalid timestamp", e);
			}
		}
	}

	StageStorage(String gameId) {
		this(Path.of(System.getProperty("aic.saves", Path.of(System.getProperty("user.home"), ".flywheel-aic", "saves").toString())), gameId);
	}

	StageStorage(Path root, String gameId) {
		if (gameId == null || !gameId.matches("[a-z][a-z0-9_-]{0,47}")) throw new IllegalArgumentException("Invalid game ID");
		this.root = root.toAbsolutePath().normalize();
		directory = this.root.resolve(gameId);
	}

	Path directory() { return directory; }

	Settings settings() {
		try {
			return read("settings.json", Settings.class);
		} catch (IOException unavailable) {
			return DEFAULTS;
		}
	}

	void settings(Settings settings) throws IOException {
		if (settings == null) throw new IllegalArgumentException("Missing settings");
		write("settings.json", settings);
	}

	void save(int index, String chapter, List<Integer> answers) throws IOException {
		if (answers != null && answers.size() > MAX_JSON_ANSWERS)
			throw new IllegalArgumentException("Expected up to " + MAX_JSON_ANSWERS + " answers in JSON");
		write(fileName(index), new Slot(chapter, answers, Instant.now().toString()));
	}

	Slot load(int index) throws IOException {
		return read(fileName(index), Slot.class);
	}

	Map<Integer, Slot> slots() {
		var found = new LinkedHashMap<Integer, Slot>();
		for (int i = 1; i <= 3; i++) {
			try {
				found.put(i, load(i));
			} catch (IOException unavailable) {
				// Missing or damaged saves must not hide the other slots.
			}
		}
		return Collections.unmodifiableMap(found);
	}

	private static String fileName(int index) {
		if (index < 1 || index > 3) throw new IllegalArgumentException("Expected a save slot from 1 to 3");
		return "slot-" + index + ".json";
	}

	private Path file(String name, boolean create) throws IOException {
		if (create) Files.createDirectories(root);
		if (!Files.isDirectory(root, NOFOLLOW_LINKS)) throw new IOException("Invalid save root");
		if (create) {
			try {
				Files.createDirectory(directory);
			} catch (FileAlreadyExistsException existing) {
				// Validate the existing entry below, including a concurrent creator's directory.
			}
		}
		if (!Files.isDirectory(directory, NOFOLLOW_LINKS) || !directory.toRealPath().equals(root.toRealPath().resolve(directory.getFileName())))
			throw new IOException("Invalid game save directory");
		Path path = directory.resolve(name);
		if ((!create || Files.exists(path, NOFOLLOW_LINKS)) && !Files.isRegularFile(path, NOFOLLOW_LINKS))
			throw new IOException("Missing or invalid " + name);
		return path;
	}

	private void write(String name, Object value) throws IOException {
		var bytes = StandardCharsets.UTF_8.encode(JSON.toJson(value) + "\n");
		if (bytes.remaining() > MAX_FILE) throw new IOException("Oversize " + name);
		Path target = file(name, true);
		Path temp = Files.createTempFile(directory, ".stage-", ".tmp");
		try {
			try (var out = FileChannel.open(temp, WRITE, NOFOLLOW_LINKS)) {
				while (bytes.hasRemaining()) out.write(bytes);
				out.force(true);
			}
			// If atomic replacement is unavailable, fail and leave the previous save in place.
			Files.move(temp, target, ATOMIC_MOVE, REPLACE_EXISTING);
		} finally {
			Files.deleteIfExists(temp);
		}
	}

	private <T> T read(String name, Class<T> type) throws IOException {
		byte[] bytes;
		try (var in = Files.newInputStream(file(name, false), NOFOLLOW_LINKS)) {
			bytes = in.readNBytes(MAX_FILE + 1);
		}
		if (bytes.length > MAX_FILE) throw new IOException("Oversize " + name);
		var source = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes));
		// Parse exact field types so a damaged file cannot turn quoted values or nulls into valid choices.
		try (var json = new JsonReader(new StringReader(source.toString()))) {
			json.setStrictness(Strictness.STRICT);
			json.beginObject();
			String chapter = null, timestamp = null, locale = null;
			Double scale = null;
			List<Integer> answers = null;
			while (json.hasNext()) {
				String key = json.nextName();
				var token = json.peek();
				if (type == Settings.class) {
					if (key.equals("locale") && locale == null && token == JsonToken.STRING) locale = json.nextString();
					else if (key.equals("scale") && scale == null && token == JsonToken.NUMBER) scale = json.nextDouble();
					else throw new IOException("Invalid settings field " + key);
				} else if (key.equals("chapter") && chapter == null && token == JsonToken.STRING) chapter = json.nextString();
				else if (key.equals("timestamp") && timestamp == null && token == JsonToken.STRING) timestamp = json.nextString();
				else if (key.equals("answers") && answers == null && token == JsonToken.BEGIN_ARRAY) {
					json.beginArray();
					answers = new ArrayList<>();
					while (json.hasNext()) {
						if (answers.size() == MAX_JSON_ANSWERS || json.peek() != JsonToken.NUMBER)
							throw new IOException("Invalid answer list");
						answers.add(Integer.parseInt(json.nextString()));
					}
					json.endArray();
				} else throw new IOException("Invalid save field " + key);
			}
			json.endObject();
			if (json.peek() != JsonToken.END_DOCUMENT) throw new IOException("Unexpected trailing content");
			if (type == Settings.class) {
				if (scale == null) throw new IOException("Missing scale");
				return type.cast(new Settings(locale, scale));
			}
			return type.cast(new Slot(chapter, answers, timestamp));
		} catch (IllegalArgumentException | IllegalStateException invalid) {
			throw new IOException("Invalid " + name, invalid);
		}
	}
}
