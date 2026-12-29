package dev.engine_room.flywheel.impl;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Map;
import java.util.function.Consumer;

import com.electronwill.nightconfig.core.UnmodifiableConfig;
import com.electronwill.nightconfig.toml.TomlParser;

import dev.engine_room.flywheel.api.database.LocalAssetDatabase;
import dev.engine_room.flywheel.api.skin.SkinDatabase;
import dev.engine_room.flywheel.api.skin.SkinRegistry;

/** Read once per logical server. Client/integrated launches never load remote credentials. */
final class AssetDatabaseConfig {
	private static final String DEFAULTS = """
			[database]
			# Without an explicit switch the default is SQLite. Legacy FW_PG_HOST enables PostgreSQL.
			# Uncomment enabled to override this. Prefer FW_PG_PASSWORD over a plaintext password.
			# enabled = false
			host = ""
			port = 5432
			database = ""
			username = ""
			password = ""
			realm = "default"
			# rootCert = "C:/path/to/root.crt"
			""";

	private static final String WARNING = """
			[Flywheel-AIC] !!! PostgreSQL unavailable. Using local SQLite until restart. !!!
			远端资产、绑定和授权暂不可用。已降级到本地 SQLite，不继承云端授权。
			本次运行不会切回 PostgreSQL。降级期间的本地改动不会自动同步，重启切回远端后可能缺失数据。""";

	private AssetDatabaseConfig() {}

	static SkinRegistry start(Path game, Path config, boolean dedicated, Map<String, String> env,
			Consumer<String> warning) {
		Path local = LocalAssetDatabase.file(game);
		if (!dedicated) return SkinRegistry.open(local, "default", null, false);
		String realm = "default";
		try {
			var table = read(config.resolve("flywheel-aic.toml"), warning);
			String selected = value(env, "FW_REALM", table, "realm", "default");
			if (!selected.matches("[a-z0-9_.-]{1,64}")) throw new IllegalArgumentException("Invalid asset realm");
			realm = selected;
			if (!enabled(table, env)) return SkinRegistry.open(local, realm, null, false);

			var remote = new SkinDatabase.Postgres(
					value(env, "FW_PG_HOST", table, "host", ""),
					value(env, "FW_PG_PORT", table, "port", "5432"),
					value(env, "FW_PG_DATABASE", table, "database", ""),
					value(env, "FW_PG_USER", table, "username", ""),
					value(env, "FW_PG_PASSWORD", table, "password", ""),
					value(env, "FW_PG_ROOT_CERT", table, "rootCert", ""));
			var registry = SkinRegistry.open(local, realm, remote, Boolean.parseBoolean(env.get("FW_PG_INIT")));
			registry.startup().whenComplete((startup, failure) -> {
				if (failure != null)
					warning.accept(WARNING + " (SQLite also unavailable, check the local library)");
				else if (startup.backend() == SkinRegistry.Backend.SQLITE_FALLBACK)
					warning.accept(WARNING + " (" + startup.reason() + ")");
			});
			return registry;
		} catch (IOException | RuntimeException failure) {
			// Parser errors can contain a source line or even a password. Report the category only.
			warning.accept(WARNING + " (flywheel-aic.toml / FW_PG_*, " + failure.getClass().getSimpleName() + ")");
			return SkinRegistry.invalidConfigurationFallback(local, realm);
		}
	}

	private static UnmodifiableConfig read(Path file, Consumer<String> warning) throws IOException {
		var parser = new TomlParser();
		if (Files.notExists(file)) {
			try {
				Files.createDirectories(file.getParent());
				Files.writeString(file, DEFAULTS, StandardOpenOption.CREATE_NEW);
			} catch (IOException failure) {
				// Read-only config directory with environment-only settings is still supported.
				warning.accept("[Flywheel-AIC] Could not write the flywheel-aic.toml template");
			}
			return parser.parse(DEFAULTS).get("database");
		}
		try (var reader = Files.newBufferedReader(file)) {
			var config = parser.parse(reader);
			if (!config.contains("database")) return parser.parse(DEFAULTS).get("database");
			return config.get("database");
		}
	}

	private static boolean enabled(UnmodifiableConfig table, Map<String, String> env) {
		if (env.containsKey("FW_PG_ENABLED")) {
			return switch (env.get("FW_PG_ENABLED")) {
			case "true" -> true;
			case "false" -> false;
			default -> throw new IllegalArgumentException("Invalid FW_PG_ENABLED");
			};
		}
		if (!table.contains("enabled")) return env.containsKey("FW_PG_HOST");
		if (table.get("enabled") instanceof Boolean enabled) return enabled;
		throw new IllegalArgumentException("Invalid database.enabled");
	}

	private static String value(Map<String, String> env, String key, UnmodifiableConfig table, String field, String fallback) {
		if (env.containsKey(key)) return env.get(key);
		if (!table.contains(field)) return fallback;
		Object value = table.get(field);
		if (value instanceof String text) return text;
		if (field.equals("port") && value instanceof Number) return value.toString();
		throw new IllegalArgumentException("Invalid database option");
	}
}
