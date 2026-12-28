package dev.engine_room.flywheel.api.skin;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.Driver;
import java.sql.SQLException;
import java.util.Properties;

/** PostgreSQL connection settings shared by the server worker and the offline operator CLI. */
public final class SkinDatabase {
	private SkinDatabase() {}

	public static String realm() {
		return setting("FW_REALM", "[a-z0-9_.-]{1,64}");
	}

	public static void initialize(Connection db) throws IOException, SQLException {
		try (var in = SkinDatabase.class.getResourceAsStream("/flywheel/skin-schema.sql");
				var statement = db.createStatement()) {
			if (in == null) throw new IOException("Missing Flywheel asset schema");
			statement.execute(new String(in.readAllBytes(), StandardCharsets.UTF_8));
		}
	}

	private static String setting(String key, String pattern) {
		String value = System.getenv(key);
		if (value == null || !value.matches(pattern)) throw new IllegalArgumentException("Missing or invalid " + key);
		return value;
	}

	public static Connection connect() throws SQLException {
		String host = setting("FW_PG_HOST", "[a-zA-Z0-9_.-]{1,253}");
		String database = setting("FW_PG_DATABASE", "[a-zA-Z0-9_-]{1,63}");
		int port = System.getenv("FW_PG_PORT") == null ? 5432 : Integer.parseInt(setting("FW_PG_PORT", "[0-9]{1,5}"));
		if (port < 1 || port > 65535) throw new IllegalArgumentException("Invalid FW_PG_PORT");
		var options = new Properties();
		options.setProperty("user", setting("FW_PG_USER", ".+"));
		options.setProperty("password", setting("FW_PG_PASSWORD", ".+"));
		options.setProperty("sslmode", host.equals("127.0.0.1") ? "disable" : "verify-full");
		if (System.getenv("FW_PG_ROOT_CERT") != null) options.setProperty("sslrootcert", System.getenv("FW_PG_ROOT_CERT"));
		options.setProperty("connectTimeout", "3");
		options.setProperty("loginTimeout", "5");
		options.setProperty("socketTimeout", "5");
		options.setProperty("ApplicationName", "Flywheel-AIC");
		try {
			// Do not rely on DriverManager discovering a nested driver through the system loader.
			var driver = (Driver) Class.forName("org.postgresql.Driver").getConstructor().newInstance();
			return driver.connect("jdbc:postgresql://" + host + ":" + port + "/" + database, options);
		} catch (ReflectiveOperationException ex) {
			throw new IllegalStateException("Use the Flywheel-AIC build with -PwithPostgres", ex);
		}
	}
}
