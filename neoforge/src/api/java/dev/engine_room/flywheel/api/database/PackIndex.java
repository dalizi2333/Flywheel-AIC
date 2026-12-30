package dev.engine_room.flywheel.api.database;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Rebuildable, machine-local render products. One complete, authoritative scan per scope.
 * This file has no grants, player IDs, bindings, connection strings or remote asset inputs.
 * All operations are blocking and must run off the render, tick and networking threads.
 */
public final class PackIndex {
	private static final int MAX_ENTRIES = 65_536;
	private static final int IO = 4;
	private static final int CPU = Math.clamp(Runtime.getRuntime().availableProcessors() / 2, 1, 2);
	private static final Semaphore READERS = new Semaphore(IO, true);
	private static final Semaphore COMPILERS = new Semaphore(CPU, true);
	private static final ReentrantLock[] LOCKS = new ReentrantLock[32];

	static {
		for (int i = 0; i < LOCKS.length; i++) LOCKS[i] = new ReentrantLock();
	}

	public enum Status { HIT, MISSING, CHANGED, EXPIRED, CORRUPT }

	/** No source closures, decoded structures or GPU resources escape in an index result. */
	public record Handle(String id, String format, String digest) {}

	/**
	 * A source could not be read or compiled. The transaction rolled back. Only unchanged
	 * products verified in the same scan may be reused by a local, optional model selector.
	 * A server must keep its previously published snapshot, including items absent from this scan.
	 */
	public static final class EntryFailure extends IOException {
		private final String id;
		private final Map<String, Handle> verified;

		private EntryFailure(String id, Map<String, Handle> verified, Throwable cause) {
			super("Failed to read or compile a local asset", cause);
			this.id = id;
			this.verified = Map.copyOf(verified);
		}

		public String id() { return id; }
		public Map<String, Handle> verified() { return verified; }
	}

	public record Check(Map<String, Status> entries, Set<String> removed) {
		public Check {
			entries = Map.copyOf(entries);
			removed = Set.copyOf(removed);
		}

		public long hits() {
			return entries.values().stream().filter(s -> s == Status.HIT).count();
		}
	}

	public record Snapshot(Check check, Map<String, Handle> handles) {
		public Snapshot {
			handles = Map.copyOf(handles);
		}

		public String summary() {
			long hits = check.hits();
			return "total=" + handles.size() + " hits=" + hits + " compiled=" + (handles.size() - hits)
					+ " removed=" + check.removed.size();
		}
	}

	@FunctionalInterface
	public interface Decoder<T> {
		/** Pure CPU work. A decoded value may be shared under several IDs with the same content. */
		T decode(byte[] product) throws IOException;
	}

	/** Immutable CPU products used on demand by hosts that cannot wait for I/O during model creation. */
	public record Library<T>(Snapshot snapshot, Map<String, T> products, long encodedBytes) {
		public Library {
			products = Map.copyOf(products);
		}
	}

	private static final class Staging<T> {
		private final long budget;
		private final Decoder<T> decoder;
		private final Map<String, T> unique = new HashMap<>();
		private final Map<String, T> values = new HashMap<>();
		private long bytes;

		Staging(long budget, Decoder<T> decoder) {
			this.budget = budget;
			this.decoder = decoder;
		}

		void accept(Handle handle, byte[] body) throws IOException {
			var value = unique.get(handle.digest);
			if (value == null) {
				if ((bytes += body.length) > budget) throw new IOException("Local render library exceeds its byte budget");
				value = java.util.Objects.requireNonNull(decoder.decode(body));
				unique.put(handle.digest, value);
			}
			values.put(handle.id, value);
		}

		void reset() {
			unique.clear();
			values.clear();
			bytes = 0;
		}
	}

	private record Scan(Map<String, PackSource> sources, Map<String, String> hashes) {}
	private final Path file;
	private final String generation;
	private final ReentrantLock lock;

	/** A different selected library or realm invalidates this scope on its next successful sync. */
	public PackIndex(Path game, String scope, String generation) {
		if (!scope.matches("[a-z][a-z0-9_-]{0,62}")) throw new IllegalArgumentException("Invalid pack scope");
		PackSource.checkName(generation);
		this.file = game.toAbsolutePath().normalize().resolve(".cache/flywheel-aic").resolve(scope + ".sqlite");
		this.generation = generation;
		lock = LOCKS[Math.floorMod(file.hashCode(), LOCKS.length)];
	}

	public Path file() {
		return file;
	}

	/** Last committed non-live view for operator tools. Handles are still checked on each read. */
	public record Published(PackIndex index, Map<String, Handle> handles) {
		public Published {
			handles = Map.copyOf(handles);
		}
	}

	/** Read metadata only. Never creates a missing catalog or compiles source files. */
	public static Published published(Path game, String scope) throws IOException {
		var index = new PackIndex(game, scope, "unpublished");
		try (var db = index.open(true); var sql = db.createStatement()) {
			var handles = new LinkedHashMap<String, Handle>();
			String generation = null;
			try (var result = sql.executeQuery("SELECT id,format,digest,generation FROM product ORDER BY id")) {
				while (result.next()) {
					if (generation == null) generation = result.getString(4);
					if (!generation.equals(result.getString(4))) throw new IOException("Inconsistent pack generation");
					var handle = new Handle(result.getString(1), result.getString(2), result.getString(3));
					handles.put(handle.id, handle);
				}
			}
			return new Published(new PackIndex(game, scope, generation == null ? "empty" : generation), handles);
		} catch (SQLException failure) {
			throw new IOException("Cannot read published pack metadata", failure);
		}
	}

	/** Dry run. Never invokes an adapter compiler or retires a removed entry. */
	public Check inspect(Collection<PackSource> sources) throws IOException {
		return update(sources, false, null).check;
	}

	/**
	 * The supplied list must include every enabled, effective entry, even for an empty scan.
	 * A failed discovery must not call this method with a partial list. Discovery, validation
	 * and compilation failures leave the previous published snapshot usable.
	 */
	public Snapshot synchronize(Collection<PackSource> sources) throws IOException {
		return update(sources, true, null);
	}

	/** Decode each unique product once in the same pass. No per-entry SQL, file I/O or parsing at draw time. */
	public <T> Library<T> prepare(Collection<PackSource> sources, long budget, Decoder<T> decoder) throws IOException {
		if (budget <= 0) throw new IllegalArgumentException("Expected a positive render library budget");
		var staging = new Staging<>(budget, decoder);
		var snapshot = update(sources, true, staging);
		return new Library<>(snapshot, staging.values, staging.bytes);
	}

	private Snapshot update(Collection<PackSource> sources, boolean publish, Staging<?> staging) throws IOException {
		lock.lock();
		try {
			Scan scan = scan(sources);
			try {
				return refresh(scan, publish, staging);
			} catch (SQLException failure) {
				// Only quarantine structurally damaged cache files. Never move a busy, read-only
				// or newer database, and never touch the operator's authority database.
				if (!publish || (failure.getErrorCode() != 11 && failure.getErrorCode() != 26)
						|| Files.isSymbolicLink(file)) throw failure;
				Files.move(file, file.resolveSibling(file.getFileName() + ".damaged-" + UUID.randomUUID()));
				if (staging != null) staging.reset();
				return refresh(scan, true, staging);
			}
		} catch (SQLException failure) {
			throw new IOException("Cannot update local pack index", failure);
		} finally {
			lock.unlock();
		}
	}

	private static Scan scan(Collection<PackSource> sources) throws IOException, SQLException {
		var inputs = new LinkedHashMap<String, PackSource>();
		for (var source : sources)
			if (inputs.putIfAbsent(source.id(), source) != null || inputs.size() > MAX_ENTRIES)
				throw new IOException("Duplicate or excessive local pack entries");
		Map<String, String> hashes = new HashMap<>();
		window(new ArrayList<>(inputs.values()), IO, READERS, PackSource::fingerprint,
				(source, hash) -> hashes.put(source.id(), hash));
		return new Scan(inputs, hashes);
	}

	private Snapshot refresh(Scan scan, boolean publish, Staging<?> staging) throws SQLException, IOException {
		try (var db = open(false)) {
			db.setAutoCommit(false);
			try {
				var handles = new LinkedHashMap<String, Handle>();
				var check = compare(db, scan, handles, staging);
				if (publish) {
					var pending = scan.sources.values().stream().filter(s -> !handles.containsKey(s.id())).toList();
					if (!pending.isEmpty()) {
						try {
							compile(db, scan, pending, handles, staging);
						} catch (EntryFailure failed) {
							// Rollback also discards handles created in earlier SQL batches.
							handles.keySet().removeIf(id -> check.entries.get(id) != Status.HIT);
							throw new EntryFailure(failed.id, handles, failed.getCause());
						}
					}
					if (!check.removed.isEmpty()) {
						try (var remove = db.prepareStatement("DELETE FROM product WHERE id=?")) {
							for (var id : check.removed) {
								remove.setString(1, id);
								remove.addBatch();
							}
							remove.executeBatch();
						}
					}
				}
				db.commit();
				return new Snapshot(check, handles);
			} catch (SQLException | IOException | RuntimeException | Error failure) {
				try {
					db.rollback();
				} catch (SQLException rollback) {
					failure.addSuppressed(rollback);
				}
				throw failure;
			}
		}
	}

	private Check compare(Connection db, Scan scan, Map<String, Handle> handles, Staging<?> staging) throws SQLException, IOException {
		var removed = new LinkedHashSet<String>();
		Map<String, Status> entries = new LinkedHashMap<>();
		scan.sources.keySet().forEach(id -> entries.put(id, Status.MISSING));
		try (var query = db.createStatement();
				var rows = query.executeQuery("SELECT id, generation, source, parser, format, digest, length(body), body FROM product")) {
			while (rows.next()) {
				String key = rows.getString(1);
				var input = scan.sources.get(key);
				if (input == null) {
					removed.add(key);
					continue;
				}
				if (!generation.equals(rows.getString(2)) || !input.parser().equals(rows.getString(4))
						|| !input.format().equals(rows.getString(5))) {
					entries.put(key, Status.EXPIRED);
				} else if (!scan.hashes.get(key).equals(rows.getString(3))) {
					entries.put(key, Status.CHANGED);
				} else {
					var digest = rows.getString(6);
					var bytes = checked(rows, digest);
					if (bytes == null) {
						entries.put(key, Status.CORRUPT);
					} else {
						entries.put(key, Status.HIT);
						var handle = new Handle(key, input.format(), digest);
						handles.put(key, handle);
						if (staging != null) staging.accept(handle, bytes);
					}
				}
			}
		}
		return new Check(entries, removed);
	}

	private static byte[] checked(ResultSet rows, String digest) throws SQLException {
		if (rows.getLong(7) < 1 || rows.getLong(7) > PackSource.MAX_BYTES) return null;
		var bytes = rows.getBytes(8);
		return PackSource.hash(bytes).equals(digest) ? bytes : null;
	}

	private void compile(Connection db, Scan scan, List<PackSource> pending, Map<String, Handle> handles, Staging<?> staging)
			throws SQLException, IOException {
		try (var batch = db.prepareStatement("""
				INSERT OR REPLACE INTO product (id,generation,source,parser,format,digest,body) VALUES (?,?,?,?,?,?,?)
				""")) {
			var writer = new Batch(batch, scan, handles, staging);
			window(pending, CPU, COMPILERS, source -> source.build(scan.hashes.get(source.id())), writer::add);
			writer.flush();
		}
	}

	private final class Batch {
		private final PreparedStatement sql;
		private final Scan scan;
		private final Map<String, Handle> handles;

		private final Staging<?> staging;

		Batch(PreparedStatement sql, Scan scan, Map<String, Handle> handles, Staging<?> staging) {
			this.staging = staging;
			this.sql = sql;
			this.scan = scan;
			this.handles = handles;
		}

		private int count;
		private int bytes;

		void add(PackSource source, byte[] body) throws SQLException, IOException {
			String key = source.id();
			String digest = PackSource.hash(body);
			sql.setString(1, key);
			sql.setString(2, generation);
			sql.setString(3, scan.hashes.get(key));
			sql.setString(4, source.parser());
			sql.setString(5, source.format());
			sql.setString(6, digest);
			sql.setBytes(7, body);
			sql.addBatch();
			var handle = new Handle(key, source.format(), digest);
			handles.put(key, handle);
			if (staging != null) staging.accept(handle, body);
			bytes += body.length;
			if (++count >= 32 || bytes >= 4 << 20) flush();
		}

		void flush() throws SQLException {
			if (count == 0) return;
			sql.executeBatch();
			sql.clearBatch();
			sql.clearParameters();
			bytes = count = 0;
		}
	}

	/** A stale handle cannot accidentally load a new version or a different output format. */
	public byte[] read(Handle handle) throws IOException {
		try (var db = open(true);
				var query = db.prepareStatement("""
						SELECT id,generation,source,parser,format,digest,length(body),body FROM product
						WHERE id=? AND generation=? AND format=? AND digest=?
						""")) {
			query.setString(1, handle.id);
			query.setString(2, generation);
			query.setString(3, handle.format);
			query.setString(4, handle.digest);
			try (var row = query.executeQuery()) {
				if (row.next()) {
					var bytes = checked(row, handle.digest);
					if (bytes != null) return bytes;
				}
			}
			throw new IOException("Missing, stale or damaged local asset handle");
		} catch (SQLException failure) {
			throw new IOException("Cannot read compiled pack entry", failure);
		}
	}

	/**
	 * Resolve a bounded group of immutable handles in one SQL statement. Changed, corrupt and
	 * oversized products are misses. The caller may fall back to its authoritative store.
	 */
	public Map<String, byte[]> readBatch(Collection<Handle> handles, int maxBytesEach) throws IOException {
		if (handles.isEmpty()) return Map.of();
		if (handles.size() > 128 || maxBytesEach < 1 || (long) maxBytesEach * handles.size() > PackSource.MAX_BYTES)
			throw new IllegalArgumentException("Invalid pack read budget");
		var expected = new LinkedHashMap<String, Handle>();
		for (var handle : handles) {
			if (expected.putIfAbsent(handle.id, handle) != null) throw new IllegalArgumentException("Duplicate product id");
		}
		var result = new HashMap<String, byte[]>();
		var sql = """
				SELECT id,generation,source,parser,format,digest,length(body),body FROM product
				WHERE generation=? AND length(body) BETWEEN 1 AND ? AND id IN (
				""" + String.join(",", java.util.Collections.nCopies(expected.size(), "?")) + ")";
		try (var db = open(true); var query = db.prepareStatement(sql)) {
			query.setString(1, generation);
			query.setInt(2, maxBytesEach);
			int i = 3;
			for (var key : expected.keySet()) query.setString(i++, key);
			try (var rows = query.executeQuery()) {
				while (rows.next()) {
					var handle = expected.get(rows.getString(1));
					if (handle == null || !handle.format.equals(rows.getString(5)) || !handle.digest.equals(rows.getString(6))) continue;
					var body = checked(rows, handle.digest);
					if (body != null) result.put(handle.id, body);
				}
			}
			return Map.copyOf(result);
		} catch (NoSuchFileException missing) {
			return Map.of();
		} catch (SQLException failure) {
			throw new IOException("Cannot read compiled pack group", failure);
		}
	}

	private Connection open(boolean readOnly) throws SQLException, IOException {
		if (readOnly) {
			if (!Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS).isRegularFile())
				throw new IOException("Expected a regular pack index");
		} else if (Files.isSymbolicLink(file)) {
			throw new IOException("Refusing a redirected pack index");
		}
		var db = LocalAssetDatabase.connect(file, readOnly);
		try (var sql = db.createStatement()) {
			if (readOnly) sql.execute("PRAGMA query_only=ON");
			sql.execute("PRAGMA trusted_schema=OFF");
			try (var version = sql.executeQuery("PRAGMA user_version")) {
				if (!version.next() || version.getInt(1) > 1) throw new IOException("Unknown pack index format");
				if (version.getInt(1) == 1) return db;
				if (readOnly) throw new IOException("Unknown pack index format");
			}
			sql.execute("""
					CREATE TABLE IF NOT EXISTS product (
						id TEXT PRIMARY KEY, generation TEXT NOT NULL, source TEXT NOT NULL,
						parser TEXT NOT NULL, format TEXT NOT NULL, digest TEXT NOT NULL, body BLOB NOT NULL
					) STRICT
					""");
			sql.execute("PRAGMA user_version=1");
			return db;
		} catch (SQLException | IOException | RuntimeException failure) {
			db.close();
			throw failure;
		}
	}

	@FunctionalInterface
	private interface Work<T> {
		T run(PackSource source) throws IOException;
	}

	@FunctionalInterface
	private interface Sink<T> {
		void accept(PackSource source, T result) throws SQLException, IOException;
	}

	// Submit just one bounded window at a time. The same permits cover concurrent reload
	// listeners. Only this caller touches JDBC. Exceptions cancel the rest of the window.
	private static <T> void window(List<PackSource> sources, int width, Semaphore limit,
			Work<T> task, Sink<T> sink) throws IOException, SQLException {
		if (sources.isEmpty()) return;
		try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
			for (int i = 0; i < sources.size(); i += width) {
				var jobs = new ArrayList<Future<T>>(width);
				try {
					for (int k = i; k < Math.min(i + width, sources.size()); k++) {
						var source = sources.get(k);
						jobs.add(executor.submit(() -> {
							limit.acquire();
							try {
								return task.run(source);
							} catch (IOException | RuntimeException failed) {
								throw new EntryFailure(source.id(), Map.of(), failed);
							} finally {
								limit.release();
							}
						}));
					}
					for (int j = 0; j < jobs.size(); j++)
						sink.accept(sources.get(i + j), jobs.get(j).get());
				} finally {
					for (var job : jobs) job.cancel(true);
				}
			}
		} catch (InterruptedException interrupted) {
			Thread.currentThread().interrupt();
			throw new IOException("Interrupted local pack scan", interrupted);
		} catch (ExecutionException failure) {
			if (failure.getCause() instanceof Error error) throw error;
			if (failure.getCause() instanceof IOException io) throw io;
			throw new IOException("Cannot prepare local render asset", failure.getCause());
		}
	}
}
