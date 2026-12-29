package dev.engine_room.flywheel.impl;

import static dev.engine_room.flywheel.api.skin.SkinRegistry.Backend.*;
import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.engine_room.flywheel.api.asset.ServerAssetPacks;
import dev.engine_room.flywheel.api.database.LocalAssetDatabase;
import dev.engine_room.flywheel.api.database.PackIndex;
import dev.engine_room.flywheel.api.database.PackSource;
import dev.engine_room.flywheel.api.skin.AvatarTarget;
import dev.engine_room.flywheel.api.skin.SkinAsset;
import dev.engine_room.flywheel.api.skin.SkinChoices;
import dev.engine_room.flywheel.api.skin.SkinRegistry;
import dev.engine_room.flywheel.api.skin.SkinRegistry.Target;

class AssetDatabaseTest {
	private static final UUID A = UUID.randomUUID(), B = UUID.randomUUID();
	private static final String TARGET = AvatarTarget.remote(B);
	private static final Target VIEW = new Target(A, TARGET);
	private static final Map<String, String> LEGACY = Map.of("FW_PG_HOST", "127.0.0.1", "FW_PG_PORT", "0",
			"FW_PG_USER", "reader", "FW_PG_PASSWORD", "never-log-me", "FW_PG_DATABASE", "test");
	private final LinkedBlockingQueue<String> warnings = new LinkedBlockingQueue<>();
	@TempDir Path root;

	private Path game() {
		return root.resolve("单人 game");
	}

	private Path config() {
		return game().resolve("config/flywheel-aic.toml");
	}

	private SkinRegistry start(boolean dedicated, Map<String, String> env) {
		return AssetDatabaseConfig.start(game(), config().getParent(), dedicated, env, warnings::add);
	}

	@Test
	void createsEmptyLibraryAndKeepsOriginalConfig() throws Exception {
		try (var registry = start(true, Map.of())) {
			assertEquals(SQLITE, registry.startup().get().backend());
			assertTrue(Files.isRegularFile(LocalAssetDatabase.file(game())));
			assertTrue(Files.readString(config()).contains("[database]"));
			var row = registry.resolveTargets(AvatarTarget.ADAPTER, Map.of(VIEW, "")).get().get(VIEW);
			assertEquals(0, row.revision());
			assertNull(row.asset());
		}
		String disabled = "[database]\nenabled = false\n# leave this alone\n";
		Files.writeString(config(), disabled);
		try (var registry = start(true, LEGACY)) {
			assertEquals(SQLITE, registry.startup().get().backend());
			assertEquals(disabled, Files.readString(config()));
		}
		assertTrue(warnings.isEmpty());
	}

	@Test
	void unsupportedOrIncompleteLocalLibrariesAreNotRewritten() throws Exception {
		for (String change : new String[]{"PRAGMA user_version = 2", "DROP TABLE fw_entitlement"}) {
			Path file = LocalAssetDatabase.file(game().resolve(Integer.toString(change.hashCode())));
			try (var db = LocalAssetDatabase.open(file); var sql = db.createStatement()) {
				sql.execute(change);
			}
			byte[] before = Files.readAllBytes(file);
			assertThrows(SQLException.class, () -> {
				try (var ignored = LocalAssetDatabase.open(file)) {
					fail("Unexpectedly accepted a broken library");
				}
			});
			assertArrayEquals(before, Files.readAllBytes(file));
		}
	}

	@Test
	void integratedServerNeverReadsPostgresSettings() throws Exception {
		Files.createDirectories(config().getParent());
		Files.writeString(config(), "[database]\nenabled = true\npassword = broken-secret");
		try (var registry = start(false, LEGACY)) {
			assertEquals(SQLITE, registry.startup().get().backend());
			assertTrue(warnings.isEmpty());
		}
		try (var registry = start(true, LEGACY)) {
			assertEquals(SQLITE_FALLBACK, registry.startup().get().backend());
			assertFalse(registry.startup().get().reason().contains("broken-secret"));
			assertWarning();
		}
	}

	@Test
	void legacyHostOptsInWithoutPersistingSecrets() throws Exception {
		try (var registry = start(true, LEGACY)) {
			assertEquals(SQLITE_FALLBACK, registry.startup().get().backend());
			assertWarning();
			assertFalse(Files.readString(config()).contains("never-log-me"));
		}
	}

	@Test
	void externalSwitchOverridesTomlAndDoesNotEchoCredentials() throws Exception {
		Files.createDirectories(config().getParent());
		Files.writeString(config(), "[database]\nenabled = true\nport = 0\npassword = \"never-log-me\"");
		try (var registry = start(true, Map.of("FW_PG_ENABLED", "false"))) {
			assertEquals(SQLITE, registry.startup().get().backend());
			assertTrue(warnings.isEmpty());
		}
		Files.writeString(config(), "[database]\nenabled = false\nport = 0");
		try (var registry = start(true, Map.of("FW_PG_ENABLED", "true"))) {
			assertEquals(SQLITE_FALLBACK, registry.startup().get().backend());
			assertWarning();
		}
	}

	@Test
	void connectionFailureKeepsServingLocalQueries() throws Exception {
		Files.createDirectories(config().getParent());
		// A bound, non-listening local socket cannot connect to a real administrator's database.
		try (var socket = new java.net.Socket()) {
			socket.bind(new java.net.InetSocketAddress("127.0.0.1", 0));
			Files.writeString(config(), """
					[database]
					enabled = true
					host = "127.0.0.1"
					port = %d
					username = "reader"
					password = "never-log-me"
					database = "test"
					""".formatted(socket.getLocalPort()));
			try (var registry = start(true, Map.of())) {
				assertEquals(SQLITE_FALLBACK, registry.startup().get(12, TimeUnit.SECONDS).backend());
				assertWarning();
				Files.writeString(config(), "[database]\nenabled=false");
				for (int i = 0; i < 2; i++)
					assertNull(registry.resolveTargets(AvatarTarget.ADAPTER, Map.of(VIEW, "")).get().get(VIEW).asset());
				assertEquals(SQLITE_FALLBACK, registry.startup().get().backend());
				assertTrue(warnings.isEmpty());
			}
		}
	}

	private void assertWarning() throws InterruptedException {
		String warning = warnings.poll(2, TimeUnit.SECONDS);
		assertNotNull(warning);
		for (String token : new String[]{"SQLite", "远端", "暂不可用", "不会自动同步", "重启", "缺失"})
			assertTrue(warning.contains(token), token);
		assertFalse(warning.contains("never-log-me"));
		assertFalse(warning.contains("broken-secret"));
	}

	@Test
	void selectorIsReadOnlyScopedAndSubordinateToForcedBindings() throws Exception {
		var a = new Target(A, "ysm:active");
		var b = new Target(B, "ysm:active");
		var offered = fixture(1);
		var forced = fixture(2);
		String option = SkinChoices.key(a.target(), "sunset");
		var file = LocalAssetDatabase.file(game());
		try (var db = LocalAssetDatabase.open(file); var registry = start(true, Map.of())) {
			for (var body : new SkinAsset[]{offered, forced}) {
				insert(db, "INSERT INTO fw_asset VALUES ('default',?,?)", body.digest(), body.encoded());
				insert(db, "INSERT INTO fw_entitlement VALUES ('default',?,?)", A.toString(), body.digest());
			}
			for (var id : new UUID[]{A, B})
				insert(db, "INSERT INTO fw_binding VALUES ('default',?,'ysm:avatar',?,7,?)", id.toString(), option, offered.digest());
			assertThrows(IllegalArgumentException.class, () -> SkinChoices.key("ysm:active", "one/two"));
			assertTrue(registry.choices(AvatarTarget.ADAPTER, b, null).get().options().isEmpty());
			var menu = registry.choices(AvatarTarget.ADAPTER, a, null).get();
			assertFalse(menu.locked());
			assertEquals(1, menu.options().size());
			var choice = menu.options().getFirst();
			assertEquals("sunset", choice.label());
			var options = Map.of(a, choice);
			var page = new LinkedHashMap<Target, String>();
			page.put(a, "");
			page.put(b, "");
			while (page.size() < SkinRegistry.PAGE) page.put(new Target(UUID.randomUUID(), a.target()), "");
			assertNull(registry.resolveTargets(AvatarTarget.ADAPTER, page).get().get(a).asset());
			var rows = registry.resolveTargets(AvatarTarget.ADAPTER, page, options).get();
			assertArrayEquals(offered.encoded(), rows.get(a).asset().encoded());
			assertEquals(1, rows.values().stream().filter(row -> row.asset() != null).count());
			assertThrows(ExecutionException.class, () -> registry.resolveTargets(AvatarTarget.ADAPTER, page, Map.of(b, choice)).get());
			insert(db, "INSERT INTO fw_binding VALUES ('default',?,'ysm:avatar',?,1,?)", A.toString(), a.target(), forced.digest());
			assertTrue(registry.choices(AvatarTarget.ADAPTER, a, null).get().locked());
			assertEquals(forced.digest(), registry.resolveTargets(AvatarTarget.ADAPTER, page, options).get().get(a).asset().digest());
			insert(db, "DELETE FROM fw_entitlement WHERE digest=?", forced.digest());
			assertNull(registry.resolveTargets(AvatarTarget.ADAPTER, page, options).get().get(a).digest());
			insert(db, "UPDATE fw_binding SET revision=2, digest=NULL WHERE target=?", a.target());
			assertEquals(offered.digest(), registry.resolveTargets(AvatarTarget.ADAPTER, page, options).get().get(a).digest());
			insert(db, "UPDATE fw_binding SET revision=8 WHERE target=? AND subject=?", option, A.toString());
			assertNull(registry.resolveTargets(AvatarTarget.ADAPTER, page, options).get().get(a).digest());
			var next = registry.choices(AvatarTarget.ADAPTER, a, null).get().options().getFirst();
			assertNotEquals(choice, next);
			insert(db, "DELETE FROM fw_entitlement WHERE digest=?", offered.digest());
			assertNull(registry.resolveTargets(AvatarTarget.ADAPTER, page, Map.of(a, next)).get().get(a).asset());
			assertTrue(registry.choices(AvatarTarget.ADAPTER, a, null).get().options().isEmpty());
		}
	}

	@Test
	void sharedGunMenuDoesNotGrantAccessOrSelectAnAdjacentInstance() throws Exception {
		var one = new Target(A, "flywheel:instance/" + UUID.randomUUID());
		var two = new Target(A, "flywheel:instance/" + UUID.randomUUID());
		var otherViewer = new Target(B, one.target());
		var variant = fixture(3);
		String content = "probe:test_gun";
		String family = SkinChoices.key(content, "common");
		String exact = SkinChoices.key(one.target(), "common");
		try (var db = LocalAssetDatabase.open(LocalAssetDatabase.file(game())); var registry = start(true, Map.of())) {
			insert(db, "INSERT INTO fw_asset VALUES ('default',?,?)", variant.digest(), variant.encoded());
			for (var id : new UUID[]{A, B}) {
				for (var path : new String[]{family, exact, SkinChoices.key("probe:testxgun", "other"),
						SkinChoices.key(content + "/inner", "sub")})
					insert(db, "INSERT INTO fw_binding VALUES ('default',?,'tacz:display',?,1,?)",
							id.toString(), path, variant.digest());
			}
			insert(db, "INSERT INTO fw_entitlement VALUES ('default',?,?)", A.toString(), variant.digest());
			var first = registry.choices("tacz:display", one, content).get();
			var second = registry.choices("tacz:display", two, content).get();
			assertEquals(1, first.options().size());
			assertEquals(1, second.options().size());
			assertEquals(exact, first.options().getFirst().key());
			assertEquals(family, second.options().getFirst().key());
			assertTrue(registry.choices("tacz:display", otherViewer, content).get().options().isEmpty());
			var page = Map.of(one, "", two, "", otherViewer, "");
			var choices = Map.of(two, second.options().getFirst());
			var result = registry.resolveTargets("tacz:display", page, choices).get();
			assertNull(result.get(one).digest());
			assertNull(result.get(otherViewer).digest());
			assertEquals(variant.digest(), result.get(two).asset().digest());
			insert(db, "UPDATE fw_binding SET revision=2, digest=NULL WHERE target=? AND subject=?", family, A.toString());
			assertNull(registry.resolveTargets("tacz:display", page, choices).get().get(two).digest());
		}
	}

	@Test
	void pageAuthorizationSwapRevocationAndRealmIsolation() throws Exception {
		var asset = fixture(1);
		var prior = fixture(2);
		var file = LocalAssetDatabase.file(game());
		try (var db = LocalAssetDatabase.open(file)) {
			for (var body : new SkinAsset[]{asset, prior}) {
				insert(db, "INSERT INTO fw_asset VALUES ('default',?,?)", body.digest(), body.encoded());
				insert(db, "INSERT INTO fw_entitlement VALUES ('default',?,?)", A.toString(), body.digest());
			}
			for (var id : new UUID[]{A, B})
				insert(db, "INSERT INTO fw_binding VALUES ('default',?,'ysm:avatar',?,7,?)", id.toString(), TARGET, asset.digest());
			assertThrows(SQLException.class, () -> insert(db, "INSERT INTO fw_entitlement VALUES ('other',?,?)", A.toString(), asset.digest()));
		}
		try (var registry = start(true, Map.of())) {
			var page = new LinkedHashMap<Target, String>();
			page.put(VIEW, prior.digest());
			Target denied = new Target(B, TARGET);
			page.put(denied, "");
			while (page.size() < SkinRegistry.PAGE) page.put(new Target(UUID.randomUUID(), TARGET), "");
			var rows = registry.resolveTargets(AvatarTarget.ADAPTER, page).get();
			assertEquals(SkinRegistry.PAGE, rows.size());
			assertEquals(7, rows.get(VIEW).revision());
			assertArrayEquals(asset.encoded(), rows.get(VIEW).asset().encoded());
			assertEquals(prior.digest(), rows.get(VIEW).previousDigest());
			assertEquals(7, rows.get(denied).revision());
			assertEquals(1, rows.values().stream().filter(row -> row.digest() != null || row.asset() != null).count());
			assertNull(registry.resolveTargets(AvatarTarget.ADAPTER, Map.of(VIEW, asset.digest())).get().get(VIEW).asset());
			try (var db = LocalAssetDatabase.open(file)) {
				insert(db, "DELETE FROM fw_entitlement WHERE digest=?", prior.digest());
				assertNull(registry.resolveTargets(AvatarTarget.ADAPTER, page).get().get(VIEW).previousDigest());
				insert(db, "DELETE FROM fw_entitlement WHERE digest=?", asset.digest());
			}
			var revoked = registry.resolveTargets(AvatarTarget.ADAPTER, page).get().get(VIEW);
			assertNull(revoked.digest());
			assertNull(revoked.asset());
		}
		try (var registry = start(true, Map.of("FW_REALM", "other"))) {
			assertEquals(0, registry.resolveTargets(AvatarTarget.ADAPTER, Map.of(VIEW, "")).get().get(VIEW).revision());
		}
	}

	@Test
	void localProductHitsRequireAuthorizationAndNeverResurrectGrants() throws Exception {
		var file = LocalAssetDatabase.file(game());
		var body = fixture(3);
		var page = Map.of(VIEW, "", new Target(B, TARGET), "");
		String id = "test:ready/actor.fwavatar";
		var sources = ServerAssetPacks.sources(Map.of(id, () -> new ByteArrayInputStream(body.encoded())));
		String generation;
		try (var registry = start(true, Map.of())) {
			generation = registry.productGeneration().get();
			var index = new PackIndex(game(), "server_compiled", generation);
			var cold = index.synchronize(sources);
			assertEquals(0, cold.check().hits());
			registry.products(index, cold);
			assertNull(registry.resolveTargets(AvatarTarget.ADAPTER, page).get().get(VIEW).asset());
			assertEquals(0, registry.productLoads());
			try (var db = LocalAssetDatabase.open(file)) {
				insert(db, "INSERT INTO fw_asset VALUES ('default',?,?)", body.digest(), body.encoded());
				insert(db, "INSERT INTO fw_entitlement VALUES ('default',?,?)", A.toString(), body.digest());
				for (var player : new UUID[]{A, B})
					insert(db, "INSERT INTO fw_binding VALUES ('default',?,'ysm:avatar',?,7,?)", player.toString(), TARGET, body.digest());
			}
			var rows = registry.resolveTargets(AvatarTarget.ADAPTER, page).get();
			assertEquals(body.digest(), rows.get(VIEW).asset().digest());
			assertNull(rows.get(new Target(B, TARGET)).asset());
			assertEquals(1, registry.productLoads());
		}
		try (var registry = start(true, Map.of())) {
			assertEquals(generation, registry.productGeneration().get());
			var index = new PackIndex(game(), "server_compiled", generation);
			var warm = index.synchronize(sources);
			assertEquals(1, warm.check().hits());
			registry.products(index, warm);
			assertEquals(1, index.synchronize(java.util.List.of()).check().removed().size());
			assertTrue(index.readBatch(warm.handles().values(), SkinAsset.MAX_BYTES).isEmpty());
			assertEquals(body.digest(), registry.resolveTargets(AvatarTarget.ADAPTER, page).get().get(VIEW).asset().digest());
			assertEquals(0, registry.productLoads());
			registry.products(index, index.synchronize(sources));
			try (var db = LocalAssetDatabase.open(file)) {
				insert(db, "DELETE FROM fw_entitlement WHERE digest=?", body.digest());
			}
			assertNull(registry.resolveTargets(AvatarTarget.ADAPTER, page).get().get(VIEW).asset());
		}
		Files.move(file, file.resolveSibling("backup.sqlite"));
		try (var registry = start(true, Map.of())) {
			var changed = registry.productGeneration().get();
			assertNotEquals(generation, changed);
			var index = new PackIndex(game(), "server_compiled", changed);
			var rebuilt = index.synchronize(sources);
			assertEquals(PackIndex.Status.EXPIRED, rebuilt.check().entries().get(id));
			registry.products(index, rebuilt);
			assertNull(registry.resolveTargets(AvatarTarget.ADAPTER, page).get().get(VIEW).asset());
			assertEquals(0, registry.productLoads());
		}
	}

	@Test
	void registeredCodecsSeeOnlyTheirLocalTreeAndMustMatchTheirOutputType() throws Exception {
		var calls = new java.util.concurrent.atomic.AtomicInteger();
		ServerAssetPacks.register("test_codec", "skin.json", "test-v1", true, inputs -> {
			calls.incrementAndGet();
			assertEquals(java.util.Set.of("skin.json", "art/texture"), inputs.keySet());
			return fixture(9).encoded();
		});
		var index = new PackIndex(game(), "server_compiled", "first");
		PackSource.Input one = () -> new ByteArrayInputStream(new byte[]{1});
		var inputs = new java.util.HashMap<String, PackSource.Input>();
		inputs.put("test:test_codec/a/skin.json", one);
		inputs.put("test:test_codec/a/art/texture", one);
		inputs.put("test:test_codec/b/not-the-manifest", one);
		inputs.put("test:unknown/a/skin.json", one);
		var sources = ServerAssetPacks.sources(inputs);
		assertEquals(1, sources.size());
		index.synchronize(sources);
		assertEquals(1, index.synchronize(sources).check().hits());
		inputs.put("test:test_codec/a/art/texture", () -> new ByteArrayInputStream(new byte[]{2}));
		assertEquals(0, index.synchronize(ServerAssetPacks.sources(inputs)).check().hits());
		assertEquals(2, calls.get());
		inputs.put("test:ready/wrong.fwskin", () -> new ByteArrayInputStream(fixture(8).encoded()));
		assertThrows(IOException.class, () -> index.synchronize(ServerAssetPacks.sources(inputs)));
		inputs.remove("test:ready/wrong.fwskin");
		inputs.remove("test:test_codec/a/skin.json");
		assertEquals(java.util.Set.of("test:test_codec/a"), index.synchronize(ServerAssetPacks.sources(inputs)).check().removed());
	}

	@Test
	void rejectsMismatchedBlobBeforeCaching() throws Exception {
		var file = LocalAssetDatabase.file(game());
		String digest = fixture(1).digest();
		try (var db = LocalAssetDatabase.open(file)) {
			insert(db, "INSERT INTO fw_asset VALUES ('default',?,?)", digest, fixture(2).encoded());
			insert(db, "INSERT INTO fw_entitlement VALUES ('default',?,?)", A.toString(), digest);
			insert(db, "INSERT INTO fw_binding VALUES ('default',?,'ysm:avatar',?,1,?)", A.toString(), TARGET, digest);
		}
		try (var registry = start(true, Map.of())) {
			var failed = assertThrows(ExecutionException.class,
					() -> registry.resolveTargets(AvatarTarget.ADAPTER, Map.of(VIEW, "")).get());
			assertInstanceOf(IllegalArgumentException.class, failed.getCause());
		}
	}

	private static void insert(Connection db, String sql, Object... params) throws SQLException {
		try (var statement = db.prepareStatement(sql)) {
			for (int i = 0; i < params.length; ++i) statement.setObject(i + 1, params[i]);
			assertEquals(1, statement.executeUpdate());
		}
	}

	// A minimal 64x32 FWY1 with one flat face per mesh, entirely synthetic.
	private static SkinAsset fixture(int color) {
		var bytes = ByteBuffer.allocate(9000);
		bytes.putInt(0x46575931).putShort((short) 64).putShort((short) 32);
		for (int i = 0; i < 64 * 32; i++) bytes.putInt(0xff000000 | color);
		bytes.putFloat(1).putFloat(1);
		for (int i = 0; i < 2; i++) {
			bytes.putShort((short) 1).put((byte) 1).put((byte) 'b').putShort((short) 0);
			bytes.putFloat(0).putFloat(0).putFloat(0).putShort((short) 1);
			bytes.putFloat(-1).putFloat(0).putFloat(0).putFloat(2).putFloat(3).putFloat(0);
			bytes.put((byte) 1).putShort((short) 0).putShort((short) 0).putShort((short) 1).putShort((short) 1);
		}
		return SkinAsset.decode(Arrays.copyOf(bytes.array(), bytes.position()));
	}
}
