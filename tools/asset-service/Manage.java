// Standalone JDK 25 operator utility. No Minecraft session or HTTP server required.
import dev.engine_room.flywheel.api.database.LocalAssetDatabase;
import dev.engine_room.flywheel.api.database.PackIndex;
import dev.engine_room.flywheel.api.skin.AvatarTarget;
import dev.engine_room.flywheel.api.skin.SkinAsset;
import dev.engine_room.flywheel.api.skin.SkinDatabase;
import dev.engine_room.flywheel.api.skin.SkinChoices;

import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.UUID;

class Manage {
    static String id(String name, int max, String fallback) {
        var id = System.getenv().getOrDefault(name, fallback);
        if (id == null || id.length() > max || !id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+"))
            throw new IllegalArgumentException(name);
        return id;
    }

    static Connection connect(Path local) throws Exception {
        return local == null ? SkinDatabase.connect() : LocalAssetDatabase.open(local);
    }

    public static void main(String[] args) throws Exception {
        if (args.length == 2 && args[0].equals("catalog")) {
            var game = Path.of(args[1]);
            if (!Files.isDirectory(game)) throw new IllegalArgumentException("Expected an existing server directory");
            PackIndex.Published published;
            try {
                published = PackIndex.published(game, "server_compiled");
            } catch (NoSuchFileException missing) {
                System.err.println("No server pack index yet. Start the server with local packs to build it. Use show for direct grants.");
                return;
            }
            published.handles().keySet().stream().sorted().forEach(id ->
                    System.out.println(id + " " + published.handles().get(id).digest()));
            return;
        }
        Path local = null;
        if (args.length > 0 && args[0].equals("--local")) {
            if (args.length < 3) throw new IllegalArgumentException("--local gameDirectory init|show|equip|equip-index|unbind|revoke ...");
            local = LocalAssetDatabase.file(Path.of(args[1]));
            args = Arrays.copyOfRange(args, 2, args.length);
        }
        if (args.length == 1 && args[0].equals("init")) {
            try (var db = connect(local)) { if (local == null) SkinDatabase.initialize(db); }
            System.out.println("Asset schema ready");
            return;
        }
        String label = null;
        if (args.length > 0 && args[0].equals("--choice")) {
            if (args.length < 4) throw new IllegalArgumentException("--choice label show|equip|equip-index|unbind|revoke ...");
            label = args[1];
            args = Arrays.copyOfRange(args, 2, args.length);
        }
        if (!((args.length == 2 && args[0].equals("show")) ||
              (args.length == 4 && args[0].equals("equip")) ||
              (args.length == 6 && args[0].equals("equip-index")) ||
              (args.length == 3 && (args[0].equals("revoke") || args[0].equals("unbind")))))
            throw new IllegalArgumentException("catalog serverDirectory | init | show UUID | equip UUID expectedRevision file | equip-index UUID expectedRevision serverDirectory id digest | unbind UUID expectedRevision | revoke UUID expectedRevision");
        boolean revoke = args[0].equals("revoke");
        var realm = local != null && System.getenv("FW_REALM") == null ? "default" : SkinDatabase.realm();
        var player = UUID.fromString(args[1]);
        Object subject = local != null ? player.toString() : player;
        boolean defaults = local != null && System.getenv("FW_ADAPTER") == null && System.getenv("FW_TARGET") == null;
        var adapter = id("FW_ADAPTER",128,defaults ? AvatarTarget.ADAPTER : null);
        var target = id("FW_TARGET",192,defaults ? "ysm:active" : null);
        boolean avatar = adapter.equals(AvatarTarget.ADAPTER);
        if (avatar && !AvatarTarget.validFor(player, target))
            throw new IllegalArgumentException("Use ysm:active for this viewer or ysm:player/<other player UUID>");
        if (label != null) {
            if (avatar && !target.equals("ysm:active"))
                throw new IllegalArgumentException("Only the player's own avatar offers a wardrobe");
            target = SkinChoices.key(target, label);
        }
        byte[] bytes = null;
        String digest = null;
        if (args[0].equals("equip") || args[0].equals("equip-index")) {
            if (args[0].equals("equip-index")) {
                var published = PackIndex.published(Path.of(args[3]), "server_compiled");
                var handle = published.handles().get(args[4]);
                if (handle == null || !handle.digest().equals(args[5]))
                    throw new IllegalArgumentException("Published product missing or changed, read catalog first");
                bytes = published.index().readBatch(java.util.List.of(handle), SkinAsset.MAX_BYTES).get(handle.id());
                if (bytes == null) throw new IllegalArgumentException("Stale or damaged product");
            } else {
                try (var in = Files.newInputStream(Path.of(args[3]))) {
                    bytes = in.readNBytes(SkinAsset.MAX_BYTES + 1);
                }
            }
            var asset = SkinAsset.decode(bytes);
            if (bytes.length < 5125) throw new IllegalArgumentException("Asset below the database minimum of 5125 bytes");
            if (asset.isAvatar() != avatar)
                throw new IllegalArgumentException("FWY1/FWY2 require ysm:avatar, other adapters require FWS1/FWS2");
            digest = asset.digest();
        }
        try (var db = connect(local)) {
            db.setAutoCommit(false);
            try {
                long revision = 0;
                String old = null;
                try (var query = db.prepareStatement("""
                        SELECT revision,digest FROM fw_binding
                        WHERE realm=? AND subject=? AND adapter=? AND target=?
                        """)) {
                    query.setString(1,realm);
                    query.setObject(2,subject);
                    query.setString(3,adapter);
                    query.setString(4,target);
                    try (var row = query.executeQuery()) {
                        if (row.next()) {
                            revision = row.getLong(1);
                            old = row.getString(2);
                        }
                    }
                }
                if (args[0].equals("show")) {
                    System.out.println("revision=" + revision + " digest=" + old);
                    db.commit();
                    return;
                }
                if (revision != Long.parseLong(args[2])) throw new SQLException("Stale revision, current=" + revision);
                if (bytes != null) {
                    update(db,"INSERT INTO fw_asset VALUES (?,?,?) ON CONFLICT DO NOTHING",realm,digest,bytes);
                    update(db,"INSERT INTO fw_entitlement VALUES (?,?,?) ON CONFLICT DO NOTHING",realm,subject,digest);
                    // SQLite already holds a writer lock for this transaction.
                    if (local == null) try (var lock = db.prepareStatement("""
                            SELECT 1 FROM fw_entitlement WHERE realm=? AND subject=? AND digest=? FOR KEY SHARE
                            """)) {
                        lock.setString(1,realm);
                        lock.setObject(2,player);
                        lock.setString(3,digest);
                        try (var rows = lock.executeQuery()) {
                            if (!rows.next()) throw new SQLException("Concurrent grant revocation");
                        }
                    }
                } else {
                    if (old == null) throw new SQLException("No active binding to remove");
                    // Unbind affects only the current target. Revoke also removes the viewer's grant for the digest.
                    if (revoke) update(db,"DELETE FROM fw_entitlement WHERE realm=? AND subject=? AND digest=?",realm,subject,old);
                }
                int changed = revision == 0 ?
                        update(db,"INSERT INTO fw_binding VALUES (?,?,?,?,1,?) ON CONFLICT DO NOTHING",
                                realm,subject,adapter,target,digest) :
                        update(db,"""
                            UPDATE fw_binding SET digest=?,revision=revision+1
                            WHERE realm=? AND subject=? AND adapter=? AND target=? AND revision=?
                            """,digest,realm,subject,adapter,target,revision);
                if (changed != 1) throw new SQLException("Concurrent edit, read current revision first");
                if (revoke)
                    update(db,"UPDATE fw_binding SET digest=NULL,revision=revision+1 WHERE realm=? AND subject=? AND digest=?",
                            realm,subject,old);
                db.commit();
                System.out.println("revision=" + (revision+1) + " digest=" + digest);
            } catch (Exception error) {
                db.rollback();
                throw error;
            }
        }
    }

    static int update(Connection db, String sql, Object... parameters) throws SQLException {
        try (var cmd = db.prepareStatement(sql)) {
            for (int i = 0; i < parameters.length; i++) cmd.setObject(i+1, parameters[i]);
            return cmd.executeUpdate();
        }
    }
}
