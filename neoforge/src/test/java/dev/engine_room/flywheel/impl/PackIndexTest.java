package dev.engine_room.flywheel.impl;

import static dev.engine_room.flywheel.api.database.PackIndex.Status.*;
import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.sql.Driver;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.engine_room.flywheel.api.database.LocalAssetDatabase;
import dev.engine_room.flywheel.api.database.PackIndex;
import dev.engine_room.flywheel.api.database.PackSource;

class PackIndexTest {
	@TempDir Path game;
	private final AtomicInteger calls = new AtomicInteger();

	private PackIndex index() {
		return new PackIndex(game, "demo", "db-a");
	}

	private PackSource source(String id, int data, int dependency) {
		var files = new LinkedHashMap<String, PackSource.Input>();
		files.put("mesh", () -> new ByteArrayInputStream(new byte[] { (byte) data }));
		files.put("material", () -> new ByteArrayInputStream(new byte[] { (byte) dependency }));
		return new PackSource(id, "reader-v1", "render-v1", files, () -> {
			calls.incrementAndGet();
			return new byte[] { (byte) data, (byte) dependency };
		});
	}

	@Test
	void catalogAndStaleHandlesNeverInitializeOrRepairAnIndex() throws Exception {
		var path = index().file();
		assertThrows(NoSuchFileException.class, () -> PackIndex.published(game, "demo"));
		assertTrue(Files.notExists(path.getParent()));
		var handle = index().synchronize(List.of(source("a", 1, 2))).handles().get("a");
		var published = PackIndex.published(game, "demo");
		assertEquals(handle, published.handles().get("a"));
		assertArrayEquals(new byte[] {1, 2}, published.index().readBatch(List.of(handle), 16).get("a"));
		Files.delete(path);
		assertTrue(published.index().readBatch(List.of(handle), 16).isEmpty());
		assertThrows(NoSuchFileException.class, () -> published.index().read(handle));
		assertTrue(Files.notExists(path));
		Files.createFile(path);
		assertThrows(IOException.class, () -> PackIndex.published(game, "demo"));
		assertThrows(IOException.class, () -> published.index().readBatch(List.of(handle), 16));
		assertEquals(0, Files.size(path));
		Files.delete(path);
		Files.createDirectory(path);
		assertThrowsExactly(IOException.class, () -> PackIndex.published(game, "demo"));
	}

	@Test
	void rebuildsOnlyChangedProductsAndExpiresOnFormatOrParserChange() throws Exception {
		var a = source("a", 1, 2);
		var b = source("b", 3, 4);
		var c = source("c", 5, 6);
		var original = List.of(a, b, c);
		assertEquals(Map.of("a", MISSING, "b", MISSING, "c", MISSING), index().inspect(original).entries());
		assertEquals(0, calls.get());
		var cold = index().synchronize(original);
		assertEquals(3, calls.get());
		var warm = index().synchronize(List.of(b, c, a));
		assertEquals(cold.handles(), warm.handles());
		assertEquals(3, warm.check().hits());
		assertEquals(3, calls.get());
		var change = index().synchronize(List.of(a, source("b", 3, 7), c));
		assertEquals(Map.of("a", HIT, "b", CHANGED, "c", HIT), change.check().entries());
		assertEquals(4, calls.get());
		assertThrows(IOException.class, () -> index().read(cold.handles().get("b")));
		assertArrayEquals(new byte[] {3, 7}, index().read(change.handles().get("b")));
		var version = index().synchronize(List.of(
				new PackSource("a", "reader-v2", a.format(), a.files(), a.compiler()),
				new PackSource("c", c.parser(), "render-v2", c.files(), c.compiler())));
		assertEquals(Map.of("a", EXPIRED, "c", EXPIRED), version.check().entries());
		assertEquals(6, calls.get());
		assertEquals(Set.of("b"), version.check().removed());
		assertThrows(IOException.class, () -> index().read(change.handles().get("b")));
		assertThrows(IOException.class, () -> index().read(change.handles().get("c")));
		assertEquals(Set.of("a", "c"), index().synchronize(List.of()).check().removed());
	}

	@Test
	void independentScopesDatabaseSwapAndEmptyCacheCannotCreateGrants() throws Exception {
		var local = LocalAssetDatabase.file(game);
		try (var ignored = LocalAssetDatabase.open(local)) {}
		byte[] before = Files.readAllBytes(local);
		var inputs = List.of(source("asset", 1, 0));
		var first = index().synchronize(inputs);
		var other = new PackIndex(game, "second", "db-a");
		assertEquals(MISSING, other.synchronize(inputs).check().entries().get("asset"));
		var swapped = new PackIndex(game, "demo", "db-b");
		assertEquals(EXPIRED, swapped.synchronize(inputs).check().entries().get("asset"));
		assertThrows(IOException.class, () -> index().read(first.handles().get("asset")));
		Files.delete(swapped.file());
		assertEquals(MISSING, swapped.synchronize(inputs).check().entries().get("asset"));
		assertEquals(4, calls.get());
		assertArrayEquals(before, Files.readAllBytes(local));
	}

	@Test
	void changedDuringBakeOrFailedPublicationCannotRetireLastSnapshot() throws Exception {
		var old = source("old", 1, 2);
		var previous = index().synchronize(List.of(old));
		assertThrows(IOException.class, () -> index().synchronize(List.of(old, old)));
		var many = new ArrayList<PackSource>();
		for (int i = 0; i < 40; i++) many.add(source("asset-" + i, i, 0));
		var revision = new AtomicInteger();
		many.add(new PackSource("race", "v1", "v1",
				Map.of("model", () -> new ByteArrayInputStream(new byte[] { (byte) revision.get() })),
				() -> new byte[] { (byte) revision.incrementAndGet() }));
		assertThrows(IOException.class, () -> index().synchronize(many));
		assertEquals(41, calls.get()); // Includes one flushed SQL batch before rollback.
		var restored = index().synchronize(List.of(old));
		assertEquals(previous.handles(), restored.handles());
		assertTrue(restored.check().removed().isEmpty());
		assertEquals(1, restored.check().hits());
		assertArrayEquals(new byte[] { 1, 2 }, index().read(restored.handles().get("old")));
	}

	@Test
	void badOptionalModelCanOnlyReuseVerifiedHitsFromBeforeTheRollback() throws Exception {
		var good = source("keep", 1, 2);
		var old = source("change", 1, 3);
		var removed = source("remove", 2, 3);
		var initial = index().synchronize(List.of(good, old, removed));
		var sources = new ArrayList<>(List.of(good, source("change", 4, 4)));
		for (int i = 0; i < 36; i++) sources.add(source("new-" + i, i, 2));
		sources.add(new PackSource("broken", "v1", "v1", good.files(), () -> {
			throw new IllegalArgumentException("untrusted model message");
		}));
		var failure = assertThrows(PackIndex.EntryFailure.class, () -> index().synchronize(sources));
		assertEquals("broken", failure.id());
		assertFalse(failure.getMessage().contains("untrusted"));
		assertEquals(Map.of("keep", initial.handles().get("keep")), failure.verified());
		assertArrayEquals(new byte[]{1, 2}, index().read(failure.verified().get("keep")));
		assertEquals(initial.handles(), PackIndex.published(game, "demo").handles());

		var unreadable = new PackSource("missing", "v1", "v1",
				Map.of("a", () -> { throw new IOException("private path"); }), () -> new byte[]{1});
		var io = assertThrows(PackIndex.EntryFailure.class, () -> index().synchronize(List.of(good, unreadable)));
		assertEquals("missing", io.id());
		assertTrue(io.verified().isEmpty());
		assertEquals(initial.handles(), PackIndex.published(game, "demo").handles());
	}

	@Test
	void corruptBlobAndInvalidDatabaseAreRebuiltOnlyInDisposableIndex() throws Exception {
		var inputs = List.of(source("a", 1, 2), source("b", 2, 3));
		var first = index().synchronize(inputs);
		var driver = (Driver) Class.forName("org.sqlite.JDBC").getConstructor().newInstance();
		try (var db = driver.connect("jdbc:sqlite:" + index().file().toUri().toASCIIString(), new Properties());
				var cmd = db.createStatement()) {
			cmd.execute("UPDATE product SET body=X'0F0F' WHERE id='a'");
		}
		assertThrows(IOException.class, () -> index().read(first.handles().get("a")));
		assertEquals(Map.of("a", CORRUPT, "b", HIT), index().synchronize(inputs).check().entries());
		assertEquals(3, calls.get());
		Files.writeString(index().file(), "broken cache only");
		assertEquals(0, index().synchronize(inputs).check().hits());
		assertEquals(5, calls.get());
		assertFalse(Files.exists(LocalAssetDatabase.file(game)));
	}

	@Test
	void batchedProductsDeduplicateAndBudgetFailureDoesNotPublish() throws Exception {
		var inputs = List.of(source("a", 1, 2), source("b", 1, 2), source("c", 3, 4));
		var decoded = new AtomicInteger();
		var first = index().prepare(inputs, 4, bytes -> {
			decoded.incrementAndGet();
			return bytes;
		});
		assertEquals(2, decoded.get());
		assertEquals(4, first.encodedBytes());
		assertSame(first.products().get("a"), first.products().get("b"));
		var bad = List.of(source("a", 7, 8), source("b", 2, 1));
		assertThrows(IOException.class, () -> index().prepare(bad, 3, bytes -> bytes));
		var warm = index().prepare(inputs, 4, bytes -> bytes);
		assertEquals(3, warm.snapshot().check().hits());
		assertArrayEquals(new byte[]{3, 4}, warm.products().get("c"));
	}

	@Test
	void discoveryAndCompilationUseBoundedWindows() throws Exception {
		var sources = new ArrayList<PackSource>();
		var active = new AtomicInteger();
		var high = new AtomicInteger();
		for (int i = 0; i < 71; i++) {
			var source = source("test-" + i, i, 1);
			sources.add(new PackSource(source.id(), source.parser(), source.format(), source.files(), () -> {
				assertTrue(Thread.currentThread().isVirtual());
				high.accumulateAndGet(active.incrementAndGet(), Math::max);
				try {
					return source.compiler().compile();
				} finally {
					active.decrementAndGet();
				}
			}));
		}
		index().synchronize(sources);
		Collections.reverse(sources);
		assertEquals(71, index().synchronize(sources).check().hits());
		assertEquals(71, calls.get());
		assertTrue(high.get() >= 1 && high.get() <= 2);
		assertEquals(0, active.get());
		assertThrows(IllegalArgumentException.class, () -> new PackIndex(game, "../escape", "db-a"));
	}
}
