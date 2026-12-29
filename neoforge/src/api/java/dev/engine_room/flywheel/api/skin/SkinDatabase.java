package dev.engine_room.flywheel.api.skin;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.Driver;
import java.sql.SQLException;
import java.util.Properties;

/** Asset schema checks and PostgreSQL settings shared by the server and the operator CLI. */
public final class SkinDatabase {
	private SkinDatabase() {}

	/** Verify all columns used by both readers without fetching any rows or asset data. */
	public static void checkReader(Connection db) throws SQLException {
		try (var statement = db.createStatement()) {
			statement.executeQuery("""
					SELECT a.realm,a.digest,a.body,e.realm,e.subject,e.digest,
					       b.realm,b.subject,b.adapter,b.target,b.revision,b.digest
					FROM fw_asset a, fw_entitlement e, fw_binding b WHERE 1=0
					""").close();
		}
	}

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

	/** Explicit PostgreSQL connections (operator tools) never silently write to a fallback database. */
	public static Connection connect() throws SQLException {
		return new Postgres(System.getenv("FW_PG_HOST"), System.getenv().getOrDefault("FW_PG_PORT", "5432"),
				System.getenv("FW_PG_DATABASE"), System.getenv("FW_PG_USER"), System.getenv("FW_PG_PASSWORD"),
				System.getenv("FW_PG_ROOT_CERT")).connect();
	}

	/** Immutable credentials for one launch. Avoid record-generated toString exposing the password. */
	public static final class Postgres {
		private final String url;
		private final Properties options = new Properties();

		public Postgres(String host, String port, String database, String username, String password, String rootCert) {
			if (host == null || !host.matches("[a-zA-Z0-9_.-]{1,253}") ||
					database == null || !database.matches("[a-zA-Z0-9_-]{1,63}") ||
					port == null || !port.matches("[0-9]{1,5}") || Integer.parseInt(port) < 1 || Integer.parseInt(port) > 65535 ||
					username == null || username.isBlank() || password == null || password.isEmpty())
				throw new IllegalArgumentException("Missing or invalid PostgreSQL settings");
			url = "jdbc:postgresql://" + host + ":" + Integer.parseInt(port) + "/" + database;
			options.setProperty("user", username);
			options.setProperty("password", password);
			options.setProperty("sslmode", host.equals("127.0.0.1") ? "disable" : "verify-full");
			if (rootCert != null && !rootCert.isBlank()) options.setProperty("sslrootcert", rootCert);
			options.setProperty("connectTimeout", "3");
			options.setProperty("loginTimeout", "5");
			options.setProperty("socketTimeout", "5");
			options.setProperty("ApplicationName", "Flywheel-AIC");
		}

		Connection connect() throws SQLException {
			try {
				// Do not rely on DriverManager discovering a nested driver through the system loader.
				var driver = (Driver) Class.forName("org.postgresql.Driver").getConstructor().newInstance();
				return driver.connect(url, (Properties) options.clone());
			} catch (ReflectiveOperationException failure) {
				throw new SQLException("Missing bundled PostgreSQL driver", failure);
			}
		}
	}
}
