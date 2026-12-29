package dev.engine_room.flywheel.api.skin;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

import org.jetbrains.annotations.Nullable;

import dev.engine_room.flywheel.api.skin.SkinRegistry.Query;
import dev.engine_room.flywheel.api.skin.SkinRegistry.Row;
import dev.engine_room.flywheel.api.skin.SkinRegistry.Target;

/**
 * A menu lists labels, never digests or bodies. The reader needs SELECT only. Exact bindings
 * override options, including when the owner's grant has been revoked. A preference is only
 * a lookup key: recheck the option revision, current assignment and entitlement in one query.
 */
public final class SkinChoices {
	public static final int LIMIT = 48;
	private static final Pattern LABEL = Pattern.compile("[a-z0-9][a-z0-9._-]{0,39}");

	private SkinChoices() {}

	/** Use the exact target, or explicitly use an item content ID to offer a finish on that gun type. */
	public static String key(String target, String label) {
		if (!LABEL.matcher(label).matches()) throw new IllegalArgumentException("Invalid appearance name");
		return prefix(target) + label;
	}

	private static String prefix(String target) {
		if (!target.matches("[a-z0-9_.-]+:[a-z0-9_./-]+") || target.length() > 192)
			throw new IllegalArgumentException("Invalid choice target");
		return "flywheel:choice/" + target.replace(':', '/') + "/";
	}

	/** Server memory only. A player cannot supply a key or reuse another viewer's selection. */
	public record Option(String adapter, Target target, String key, String label, long revision) {
		public Option {
			if (!key.startsWith("flywheel:choice/") || !key.endsWith("/" + label) || revision <= 0 ||
					!LABEL.matcher(label).matches()) throw new IllegalArgumentException("Invalid appearance option");
		}
	}

	public record Menu(long revision, boolean locked, List<Option> options) {
		public Menu {
			options = List.copyOf(options);
		}
	}

	static Menu list(Connection db, boolean sqlite, String realm, String adapter, Target target,
			@Nullable String content) throws SQLException {
		String exact = prefix(target.target());
		String family = content == null ? exact : prefix(content);
		// Do not use LIKE: underscores and percent escapes would change the allowed scope.
		try (var sql = db.prepareStatement("""
				SELECT b.target, b.revision, b.digest IS NOT NULL
				FROM fw_binding b
				LEFT JOIN fw_entitlement e ON e.realm=b.realm AND e.subject=b.subject AND e.digest=b.digest
				WHERE b.realm=? AND b.subject=? AND b.adapter=? AND
					(b.target=? OR (e.digest IS NOT NULL AND
					(substr(b.target,1,?)=? OR substr(b.target,1,?)=?)))
				ORDER BY CASE WHEN b.target=? THEN 0 WHEN substr(b.target,1,?)=? THEN 1 ELSE 2 END, b.target
				LIMIT ?
				""")) {
			sql.setString(1, realm);
			subject(sql, 2, target.subject(), sqlite);
			sql.setString(3, adapter);
			sql.setString(4, target.target());
			sql.setInt(5, exact.length());
			sql.setString(6, exact);
			sql.setInt(7, family.length());
			sql.setString(8, family);
			sql.setString(9, target.target());
			sql.setInt(10, exact.length());
			sql.setString(11, exact);
			sql.setInt(12, LIMIT * 2 + 1);
			var options = new ArrayList<Option>();
			var labels = new HashSet<String>();
			long revision = 0;
			try (var result = sql.executeQuery()) {
				while (result.next() && options.size() < LIMIT) {
					String path = result.getString(1);
					if (path.equals(target.target())) {
						revision = result.getLong(2);
						if (result.getBoolean(3)) return new Menu(revision, true, List.of());
						continue;
					}
					String label = path.substring(path.startsWith(exact) ? exact.length() : family.length());
					if (LABEL.matcher(label).matches() && labels.add(label))
						options.add(new Option(adapter, target, path, label, result.getLong(2)));
				}
			}
			return new Menu(revision, false, options);
		}
	}

	private static void subject(PreparedStatement sql, int parameter, UUID id, boolean sqlite) throws SQLException {
		if (sqlite) sql.setString(parameter, id.toString());
		else sql.setObject(parameter, id);
	}

	/** Only used for pages with a selected option. Keep the original array fast path for ordinary pages. */
	static Row[] lookup(Connection db, boolean sqlite, String realm, Query query) throws SQLException {
		int count = query.keys().size();
		if (count < 1 || count > SkinRegistry.PAGE) throw new IllegalArgumentException("Invalid page size");
		String values = String.join(",", Collections.nCopies(count, "(?,?,?,?,?)"));
		try (var sql = db.prepareStatement("""
				WITH ids(id,target,previous_digest,option_key,option_revision) AS (VALUES %s)
				SELECT ids.id, ids.target, coalesce(b.revision, CASE WHEN ids.option_key IS NULL THEN 0 ELSE 1 END),
				    e.digest, CASE WHEN e.digest <> ids.previous_digest THEN prior.digest END
				FROM ids
				LEFT JOIN fw_binding b ON b.realm=? AND b.subject=ids.id AND b.adapter=? AND b.target=ids.target
				LEFT JOIN fw_binding o ON b.digest IS NULL AND o.realm=? AND o.subject=ids.id AND o.adapter=?
				    AND o.target=ids.option_key AND o.revision=ids.option_revision
				LEFT JOIN fw_entitlement e ON e.realm=? AND e.subject=ids.id AND e.digest=coalesce(b.digest,o.digest)
				LEFT JOIN fw_entitlement prior ON prior.realm=e.realm AND prior.subject=e.subject AND prior.digest=ids.previous_digest
				""".formatted(values))) {
			int i = 0;
			for (var target : query.keys()) {
				var option = query.options().get(target);
				if (option != null && (!Objects.equals(target, option.target()) || !query.adapter().equals(option.adapter())))
					throw new IllegalArgumentException("Wrong appearance target");
				subject(sql, ++i, target.subject(), sqlite);
				sql.setString(++i, target.target());
				sql.setString(++i, query.previous(target));
				sql.setString(++i, option == null ? null : option.key());
				sql.setLong(++i, option == null ? 0 : option.revision());
			}
			sql.setString(++i, realm);
			sql.setString(++i, query.adapter());
			sql.setString(++i, realm);
			sql.setString(++i, query.adapter());
			sql.setString(++i, realm);
			var rows = new ArrayList<Row>(count);
			try (var result = sql.executeQuery()) {
				while (result.next()) {
					var target = new Target(UUID.fromString(result.getString(1)), result.getString(2));
					rows.add(new Row(target, result.getLong(3), result.getString(4), result.getString(5)));
				}
			}
			return rows.toArray(Row[]::new);
		}
	}
}
