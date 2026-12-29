package dev.engine_room.flywheel.protectedprobe;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.cert.CertPathBuilderException;
import java.sql.Connection;
import java.sql.SQLException;

import dev.engine_room.flywheel.api.skin.SkinDatabase;

/** No Minecraft dependencies. The operator exercises the same connection code as the game worker. */
final class ClusterDatabase {
	static final boolean TLS = Files.isRegularFile(Path.of("..", "tls"));
	static final String HOST = TLS ? "localhost" : "127.0.0.1";

	static boolean local() throws UnknownHostException {
		if (!HOST.equals(System.getenv("FW_PG_HOST")) || TLS != (System.getenv("FW_PG_ROOT_CERT") != null))
			return false;
		for (var address : InetAddress.getAllByName(HOST))
			if (!address.isLoopbackAddress()) return false;
		return true;
	}

	static void rejectCertificate(boolean wrongAuthority) throws SQLException {
		if (!TLS) throw new AssertionError("Missing TLS fixture");
		try (var unexpected = SkinDatabase.connect()) {
			throw new AssertionError("Connected despite an invalid server certificate");
		} catch (SQLException failure) {
			if (!"08006".equals(failure.getSQLState())) throw failure;
			if (wrongAuthority) {
				Throwable cause = failure;
				while (cause != null && !(cause instanceof CertPathBuilderException)) cause = cause.getCause();
				if (cause == null) throw failure;
			} else if (!failure.getMessage().contains("hostname localhost could not be verified")) {
				throw failure;
			}
			System.out.println("CLUSTER_TLS_REJECT " + (wrongAuthority ? "authority" : "hostname"));
		}
	}

	static String transport(Connection db) throws SQLException {
		try (var sql = db.createStatement();
				var rows = sql.executeQuery("SELECT ssl,version FROM pg_stat_ssl WHERE pid=pg_backend_pid()")) {
			if (!rows.next() || rows.getBoolean(1) != TLS) throw new AssertionError("Unexpected PostgreSQL transport");
			return TLS ? rows.getString(2) : "loopback";
		}
	}
}
