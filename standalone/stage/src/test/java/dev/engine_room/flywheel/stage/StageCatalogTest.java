package dev.engine_room.flywheel.stage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

final class StageCatalogTest {
	private static final List<String> LANGUAGES = List.of("zh-CN", "en-US");
	private static final Map<String, String> FILES = Map.of("day1", "first.jsonl");
	private static final String FIRST = """
			{"id":"stable.id-1","speaker":"partner","text":{"zh-CN":"骑手登场","en-US":"The Rider arrived."},"voice":{"zh-CN":"voices/zh-CN/intro.wav"}}
			{"id":"fallback","speaker":"","text":{"zh-CN":"未译对白"},"voice":{"zh-CN":"voices/zh-CN/missing.wav"}}
			""";
	@TempDir Path root;

	private Path directory() {
		return root.resolve("本地存档 #1");
	}

	private StageCatalog open() throws IOException {
		return new StageCatalog(root, directory(), FILES, LANGUAGES);
	}

	@Test
	void returnsOnlyRequestedVoicesAndSearchesRenderedText() throws Exception {
		Files.writeString(root.resolve("first.jsonl"), "\uFEFF" + FIRST);
		try (var catalog = open()) {
			assertEquals(3, catalog.count());
			var chinese = catalog.line("day1", "stable.id-1", "zh-CN");
			assertEquals(new StageCatalog.Line("day1", "stable.id-1", "zh-CN", "partner", "骑手登场", "voices/zh-CN/intro.wav"), chinese);
			var english = catalog.line("day1", "stable.id-1", "en-US");
			assertEquals("The Rider arrived.", english.text());
			assertNull(english.voice());
			var fallback = catalog.line("day1", "fallback", "en-US");
			assertEquals("未译对白", fallback.text());
			assertEquals("en-US", fallback.locale());
			assertNull(fallback.voice());
			assertEquals(List.of(fallback), catalog.search("en-US", "未译对", 1, 0));
			assertEquals(List.of(english), catalog.search("en-US", "RIDer", 1, 0));
			assertEquals(List.of(english), catalog.search("en-US", "Ri", 1, 0));
			assertEquals(List.of(chinese), catalog.search("zh-CN", "手", 1, 0));
			assertEquals(List.of(english, fallback), catalog.search("en-US", "", 20, 0));
			assertTrue(catalog.search("en-US", "骑手登", 20, 0).isEmpty());
			assertThrows(IllegalArgumentException.class, () -> catalog.line("day1", "unknown", "en-US"));
			assertThrows(IllegalArgumentException.class, () -> catalog.line("other", "fallback", "en-US"));
			assertThrows(IllegalArgumentException.class, () -> catalog.line("day1", "fallback", "fr"));
			assertThrows(IllegalArgumentException.class, () -> catalog.search("en-US", "", 201, 0));
			assertThrows(IllegalArgumentException.class, () -> catalog.search("en-US", "", 1, -1));
			catalog.commit();
			assertEquals(english, catalog.line("day1", "stable.id-1", "en-US"));
		}
		assertTrue(Files.isRegularFile(directory().resolve("catalog.sqlite3")));
		assertFalse(Files.exists(directory().resolve("player.sqlite3")));
	}

	@Test
	void preservesLiteralFtsPunctuationAndEmoji() throws Exception {
		Files.writeString(root.resolve("first.jsonl"), """
				{"id":"a","speaker":"narrator","text":{"zh-CN":"100%_🦄 说 \\"开跑！\\" NOW."}}
				{"id":"b","speaker":"narrator","text":{"zh-CN":"有段完全不同的台词"}}
				""");
		try (var catalog = open()) {
			for (String term : List.of("_", "%_", "%_🦄", "🦄", "🦄 说", "\"开跑！\"", "now.")) {
				var results = catalog.search("zh-CN", term, 50, 0);
				assertEquals(1, results.size(), term);
				assertEquals("a", results.getFirst().id());
			}
			assertTrue(catalog.search("zh-CN", "\" OR text:* --", 50, 0).isEmpty());
			catalog.commit();
		}
	}

	@Test
	void refreshesOnlyChangedChaptersAndRollsBackRejectedPages() throws Exception {
		var files = Map.of("day1", "first.jsonl", "day2", "second.jsonl");
		var first = root.resolve("first.jsonl");
		Files.writeString(first, FIRST);
		var timestamp = Files.getLastModifiedTime(first);
		Files.writeString(root.resolve("second.jsonl"), FIRST.replace("骑手登场", "第二幕"));
		try (var initial = new StageCatalog(root, directory(), files, LANGUAGES)) {
			assertEquals(6, initial.count());
			initial.commit();
		}
		String url = "jdbc:sqlite:" + directory().resolve("catalog.sqlite3").toUri().toASCIIString();
		try (var connection = DriverManager.getConnection(url); var sql = connection.createStatement()) {
			sql.execute("""
					CREATE TRIGGER unchanged BEFORE DELETE ON catalog_lines WHEN OLD.chapter = 'day2'
					BEGIN SELECT RAISE(ABORT, 'unchanged chapter reindexed'); END""");
		}
		Files.writeString(first, FIRST.replace("骑手登场", "起跑信号"));
		Files.setLastModifiedTime(first, timestamp);
		try (var preview = new StageCatalog(root, directory(), files, LANGUAGES)) {
			assertEquals(1, preview.search("zh-CN", "起跑信号", 3, 0).size());
			assertTrue(preview.search("zh-CN", "骑手登场", 3, 0).isEmpty());
			// Simulate a later page validation failure. Do not publish this revision.
		}
		try (var connection = DriverManager.getConnection(url); var sql = connection.createStatement();
			 var row = sql.executeQuery("SELECT count(*) FROM catalog_fts WHERE catalog_fts MATCH '骑手登场'")) {
			assertTrue(row.next());
			assertEquals(1, row.getInt(1));
		}
		try (var current = new StageCatalog(root, directory(), files, LANGUAGES)) {
			assertEquals("起跑信号", current.line("day1", "stable.id-1", "zh-CN").text());
			assertEquals("第二幕", current.line("day2", "stable.id-1", "zh-CN").text());
			current.commit();
		}
		Files.writeString(first, FIRST + FIRST);
		assertThrows(IOException.class, () -> new StageCatalog(root, directory(), files, LANGUAGES));
		try (var connection = DriverManager.getConnection(url); var sql = connection.createStatement()) {
			try (var row = sql.executeQuery("SELECT count(*) FROM catalog_fts WHERE catalog_fts MATCH '起跑信号'")) {
				assertTrue(row.next());
				assertEquals(1, row.getInt(1));
			}
			sql.execute("DROP TRIGGER unchanged");
		}
		try (var empty = new StageCatalog(root, directory(), Map.of(), LANGUAGES)) {
			assertEquals(0, empty.count());
			assertTrue(empty.search("zh-CN", "第二幕", 20, 0).isEmpty());
			empty.commit();
		}
	}

	@Test
	void hostCanReadPublishedRevisionWhileValidatingTheNextOne() throws Exception {
		Files.writeString(root.resolve("first.jsonl"), FIRST);
		try (var current = open()) {
			current.commit();
			assertEquals("骑手登场", current.line("day1", "stable.id-1", "zh-CN").text());
			Files.writeString(root.resolve("first.jsonl"), FIRST.replace("骑手登场", "训练场见"));
			try (var next = open()) {
				assertEquals("训练场见", next.line("day1", "stable.id-1", "zh-CN").text());
				assertEquals("骑手登场", current.line("day1", "stable.id-1", "zh-CN").text());
				next.commit();
				assertEquals("训练场见", next.line("day1", "stable.id-1", "zh-CN").text());
				assertEquals("骑手登场", current.line("day1", "stable.id-1", "zh-CN").text());
			}
		}
		try (var fresh = open()) {
			assertEquals("训练场见", fresh.line("day1", "stable.id-1", "zh-CN").text());
			fresh.commit();
		}
	}

	@Test
	void requiresDefaultLanguageAndRechecksLocalesWhenSourceUnchanged() throws Exception {
		Files.writeString(root.resolve("first.jsonl"), FIRST);
		try (var initial = open()) {
			initial.commit();
		}
		assertThrows(IOException.class, () -> new StageCatalog(root, directory(), FILES, List.of("en-US", "zh-CN")));
		try (var fresh = open()) {
			assertEquals(3, fresh.count());
			fresh.commit();
		}
	}

	@Test
	void rejectsMalformedSourcesAndEscapingPaths() throws IOException {
		var first = root.resolve("first.jsonl");
		for (var bad : List.of("../first.jsonl", "/tmp/first.jsonl", "C:/other.jsonl", "a/../first.jsonl", "first.json"))
			assertThrows(IOException.class, () -> new StageCatalog(root, directory(), Map.of("day1", bad), LANGUAGES));
		for (var bad : List.of("../escape.wav", "/voices/name.wav", "voices/../test.wav", "voices/dir/../../test.wav",
				"voices/zh-CN/intro.ogg", "voices/http://x.wav", "voices/C:/file.wav", "voices/..\\file.wav", "other/test.wav")) {
			Files.writeString(first, FIRST.replace("voices/zh-CN/intro.wav", bad.replace("\\", "\\\\")));
			assertThrows(IOException.class, this::open, bad);
		}
		for (var bad : List.of("{}", " ".repeat(262_145), FIRST.replace("stable.id-1", "a b"), FIRST.replace("\"partner\"", "7"),
				FIRST.replace("\"partner\"", "\"p\",\"speaker\":\"again\""), FIRST.replace("骑手登场", ""),
				FIRST.replace("未译对白", "a".repeat(4097)), FIRST + FIRST, FIRST + "true")) {
			Files.writeString(first, bad);
			assertThrows(IOException.class, this::open);
		}
		Files.write(first, new byte[]{(byte) 0xe0, (byte) 0x91});
		assertThrows(IOException.class, this::open);
	}

	@Test
	void indexesTenThousandBilingualLinesAndMeasuresColdAndWarmReads() throws Exception {
		try (var out = Files.newBufferedWriter(root.resolve("first.jsonl"))) {
			for (int i = 0; i < 10_000; i++) {
				out.write("{\"id\":\"line." + i + "\",\"speaker\":\"partner\",\"text\":{\"zh-CN\":\"训练员，第"
						+ i + "次出发。\",\"en-US\":\"Trainer, start number " + i + ".\"}}\n");
			}
		}
		long start = System.nanoTime();
		try (var cold = open()) {
			assertEquals(20_000, cold.count());
			cold.commit();
		}
		long coldDone = System.nanoTime();
		try (var warm = open()) {
			warm.commit();
			long openDone = System.nanoTime();
			for (int i = 0; i < 1000; i++)
				assertEquals("Trainer, start number " + i + ".", warm.line("day1", "line." + i, "en-US").text());
			long lookupDone = System.nanoTime();
			assertEquals("line.9987", warm.search("zh-CN", "第9987次出发", 5, 0).getFirst().id());
			assertEquals("line.9999", warm.search("en-US", "NUMBER 9999", 5, 0).getFirst().id());
			long searchDone = System.nanoTime();
			assertEquals("line.9990", warm.search("zh-CN", "训练", 10, 9990).getFirst().id());
			assertEquals("line.500", warm.search("en-US", "tr", 5, 500).getFirst().id());
			System.out.printf("20,000 translations: cold %.2f ms, warm %.2f ms, 1,000 ID lookups %.2f ms, "
					+ "2 FTS searches %.2f ms, 2 paged short searches %.2f ms%n",
					(coldDone - start) / 1e6, (openDone - coldDone) / 1e6, (lookupDone - openDone) / 1e6,
					(searchDone - lookupDone) / 1e6, (System.nanoTime() - searchDone) / 1e6);
		}
	}
}
