package dev.engine_room.flywheel.api.skin;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** SQLite uses canonical UUID text and bounded VALUES tables in place of PostgreSQL arrays. */
final class SqliteSkinQueries {
	private SqliteSkinQueries() {}

	private static String values(int count, String tuple) {
		if (count < 1 || count > SkinRegistry.PAGE) throw new IllegalArgumentException("Invalid asset page");
		return String.join(",", Collections.nCopies(count, tuple));
	}

	static SkinRegistry.Row[] lookup(Connection db, String realm, SkinRegistry.Query query) throws SQLException {
		// The binding and both grants must come from the same snapshot, including during an avatar swap.
		try (var statement = db.prepareStatement("""
				WITH ids(id,target,previous_digest) AS (VALUES %s)
				SELECT ids.id, ids.target, coalesce(b.revision,0), e.digest,
				       CASE WHEN e.digest <> ids.previous_digest THEN prior.digest END
				FROM ids
				LEFT JOIN fw_binding b ON b.realm=? AND b.subject=ids.id AND b.adapter=? AND b.target=ids.target
				LEFT JOIN fw_entitlement e ON e.realm=b.realm AND e.subject=b.subject AND e.digest=b.digest
				LEFT JOIN fw_entitlement prior ON prior.realm=e.realm AND prior.subject=e.subject AND prior.digest=ids.previous_digest
				""".formatted(values(query.keys().size(), "(?,?,?)")))) {
			int parameter = 0;
			for (var key : query.keys()) {
				statement.setString(++parameter, key.subject().toString());
				statement.setString(++parameter, key.target());
				statement.setString(++parameter, query.previous(key));
			}
			statement.setString(++parameter, realm);
			statement.setString(++parameter, query.adapter());
			var rows = new ArrayList<SkinRegistry.Row>(query.keys().size());
			try (var result = statement.executeQuery()) {
				while (result.next()) {
					var key = new SkinRegistry.Target(UUID.fromString(result.getString(1)), result.getString(2));
					rows.add(new SkinRegistry.Row(key, result.getLong(3), result.getString(4), result.getString(5)));
				}
			}
			return rows.toArray(SkinRegistry.Row[]::new);
		}
	}

	static Map<String, SkinAsset> load(Connection db, String realm, Map<String, UUID> items) throws SQLException {
		try (var statement = db.prepareStatement("""
				WITH wanted(hash,id) AS (VALUES %s)
				SELECT a.digest,a.body FROM wanted
				JOIN fw_entitlement e ON e.realm=? AND e.subject=wanted.id AND e.digest=wanted.hash
				JOIN fw_asset a ON a.realm=e.realm AND a.digest=e.digest
				WHERE length(a.body) <= ? AND EXISTS (
				    SELECT 1 FROM fw_binding b WHERE b.realm=e.realm AND b.subject=e.subject AND b.digest=e.digest
				)
				""".formatted(values(items.size(), "(?,?)")))) {
			int parameter = 0;
			for (var item : items.entrySet()) {
				statement.setString(++parameter, item.getKey());
				statement.setString(++parameter, item.getValue().toString());
			}
			statement.setString(++parameter, realm);
			statement.setInt(++parameter, SkinAsset.MAX_BYTES);
			var assets = new HashMap<String, SkinAsset>();
			try (var result = statement.executeQuery()) {
				while (result.next()) {
					String digest = result.getString(1);
					assets.put(digest, SkinAsset.verified(result.getBytes(2), digest));
				}
			}
			return assets;
		}
	}
}
