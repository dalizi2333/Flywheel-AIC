package dev.engine_room.flywheel.api.database;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Driver;
import java.sql.SQLException;
import java.util.Properties;

import dev.engine_room.flywheel.api.skin.SkinDatabase;

/** Local library for content explicitly imported by the owner. Never receives a network payload. */
public final class LocalAssetDatabase {
	private LocalAssetDatabase() {}

	public static Path file(Path gameDirectory) {
		return gameDirectory.resolve("flywheel-aic").resolve("skins.sqlite");
	}

	/** Blocking. Open on a worker or during setup. The caller owns the connection. */
	public static Connection open(Path file) throws IOException, SQLException {
		var db = connect(file, false);
		try {
			ensureSchema(db);
			// A damaged v1 library must not report success or be silently recreated.
			SkinDatabase.checkReader(db);
			return db;
		} catch (IOException | SQLException | RuntimeException | Error failure) {
			try {
				db.close();
			} catch (SQLException close) {
				failure.addSuppressed(close);
			}
			throw failure;
		}
	}

	static Connection connect(Path file, boolean readOnly) throws IOException, SQLException {
		var absolute = file.toAbsolutePath().normalize();
		if (!readOnly) Files.createDirectories(absolute.getParent());
		var options = new Properties();
		options.setProperty("foreign_keys", "true");
		options.setProperty("busy_timeout", "3000");
		Driver driver;
		try {
			driver = (Driver) Class.forName("org.sqlite.JDBC").getConstructor().newInstance();
		} catch (ReflectiveOperationException failure) {
			throw new SQLException("Missing bundled SQLite driver", failure);
		}
		// The index may disappear between a file check and opening SQLite. Readers must never recreate it.
		var uri = absolute.toUri().toASCIIString() + (readOnly ? "?mode=ro" : "");
		return driver.connect("jdbc:sqlite:" + uri, options);
	}

	private static void ensureSchema(Connection db) throws IOException, SQLException {
		try (var in = LocalAssetDatabase.class.getResourceAsStream("/flywheel/skin-sqlite.sql");
				var statement = db.createStatement()) {
			if (in == null) throw new IOException("Missing Flywheel SQLite schema");
			statement.execute("PRAGMA trusted_schema = OFF");
			try (var version = statement.executeQuery("PRAGMA user_version")) {
				if (!version.next() || version.getInt(1) < 0 || version.getInt(1) > 1)
					throw new SQLException("Unsupported asset schema version");
				if (version.getInt(1) == 1) return;
			}
			db.setAutoCommit(false);
			try {
				for (String query : new String(in.readAllBytes(), StandardCharsets.UTF_8).split(";"))
					if (!query.isBlank()) statement.execute(query);
				statement.execute("PRAGMA user_version = 1");
				db.commit();
			} catch (SQLException failure) {
				db.rollback();
				throw failure;
			}
			db.setAutoCommit(true);
		}
	}
}
