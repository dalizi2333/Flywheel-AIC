// Run only against a disposable local PostgreSQL database with FW_REALM=bench-*.
// Seeds synthetic data. Only the 782 sequential metadata queries are timed.
import dev.engine_room.flywheel.api.skin.SkinDatabase;
import dev.engine_room.flywheel.api.skin.SkinRegistry;
import dev.engine_room.flywheel.api.skin.SkinAsset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

class JavaScale {
    public static void main(String[] args) throws Exception {
        String realm = SkinDatabase.realm();
        if (!realm.startsWith("bench-") || !"127.0.0.1".equals(System.getenv("FW_PG_HOST")))
            throw new IllegalArgumentException("Disposable local bench-* database required");
        byte[] bytes = Files.readAllBytes(Path.of(args[0]));
        SkinAsset.decode(bytes);
        String target = "bench:" + UUID.randomUUID();
        String adapter = "bench:display";
        String item = "flywheel:instance/" + UUID.randomUUID();
        var ids = new UUID[100000];
        var hashes = new String[500];
        Arrays.setAll(ids, i -> UUID.randomUUID());
        try (var db = SkinDatabase.connect()) {
            db.setAutoCommit(false);
            try (var stmt = db.prepareStatement("""
                    WITH variants AS (
                        SELECT i, set_byte(set_byte(?::bytea,6,i%256),7,i/256) AS body
                        FROM generate_series(0,499) AS i
                    ), saved AS (
                        INSERT INTO fw_asset
                        SELECT ?,encode(sha256(body),'hex'),body FROM variants ON CONFLICT DO NOTHING
                    )
                    SELECT i,encode(sha256(body),'hex') FROM variants
                    """)) {
                stmt.setBytes(1,bytes);
                stmt.setString(2,realm);
                try (var rs = stmt.executeQuery()) {
                    while (rs.next()) hashes[rs.getInt(1)] = rs.getString(2);
                }
            }
            for (String sql : new String[]{
                    "INSERT INTO fw_entitlement SELECT ?,id,hash FROM unnest(?::uuid[],?::text[]) AS t(id,hash)",
                    "INSERT INTO fw_binding SELECT ?,id,?,?,1,hash FROM unnest(?::uuid[],?::text[]) AS t(id,hash)"}) {
                var all = new String[ids.length];
                Arrays.setAll(all,i -> hashes[i%hashes.length]);
                try (var stmt = db.prepareStatement(sql)) {
                    int p = 1;
                    stmt.setString(p++,realm);
                    if (sql.contains("fw_binding")) {
                        stmt.setString(p++,adapter);
                        stmt.setString(p++,target);
                    }
                    stmt.setArray(p++,db.createArrayOf("uuid",ids));
                    stmt.setArray(p,db.createArrayOf("text",all));
                    if (stmt.executeUpdate() != ids.length) throw new AssertionError();
                }
            }
            // Both players have a binding for the same item, only the first has its grant.
            try (var stmt = db.prepareStatement("INSERT INTO fw_binding VALUES (?,?,?,?,1,?)")) {
                for (int i=0; i<2; i++) {
                    stmt.setString(1,realm);
                    stmt.setObject(2,ids[i]);
                    stmt.setString(3,adapter);
                    stmt.setString(4,item);
                    stmt.setString(5,hashes[0]);
                    stmt.executeUpdate();
                }
            }
            db.commit();
        }
        try (var registry = SkinRegistry.postgres()) {
            var cold = new HashMap<UUID,String>();
            for (int i=0;i<4;i++) cold.put(ids[i],"");
            for (var row : registry.resolve(adapter,target,cold).get(12,TimeUnit.SECONDS))
                if (row.asset()==null || row.asset().vertexCount()!=5784) throw new AssertionError("Cold asset");
            var a = new SkinRegistry.Target(ids[0],item);
            var b = new SkinRegistry.Target(ids[1],item);
            var plain = new SkinRegistry.Target(ids[0],"flywheel:instance/" + UUID.randomUUID());
            var mixed = registry.resolveTargets(adapter, Map.of(a,"",b,"",plain,"")).get(12,TimeUnit.SECONDS);
            if (mixed.size()!=3 || mixed.get(a).asset()==null || !hashes[0].equals(mixed.get(a).digest())
                    || mixed.get(b).revision()!=1 || mixed.get(b).asset()!=null || mixed.get(b).digest()!=null
                    || mixed.get(plain).revision()!=0 || mixed.get(plain).asset()!=null || mixed.get(plain).digest()!=null)
                throw new AssertionError("Mixed player and item page leaked an asset");
            System.out.println("PASS mixed page with shared digest, denied carrier and unbound second item");
            long[] nanos = new long[(ids.length+127)/128];
            long start = System.nanoTime();
            for (int first=0;first<ids.length;first+=128) {
                var page = new HashMap<UUID,String>();
                for (int i=first;i<Math.min(first+128,ids.length);i++) page.put(ids[i],hashes[i%500]);
                long tick = System.nanoTime();
                var rows = registry.resolve(adapter,target,page).get(12,TimeUnit.SECONDS);
                if (rows.size()!=page.size()) throw new AssertionError("Incomplete page");
                for (var row : rows) {
                    if (row.asset()!=null || row.revision()!=1 || !page.get(row.subject()).equals(row.digest()))
                        throw new AssertionError("Mismatched binding");
                }
                nanos[first/128] = System.nanoTime()-tick;
            }
            long took = System.nanoTime()-start;
            Arrays.sort(nanos);
            System.out.printf(Locale.ROOT,"PASS %d subjects %d pages %.1f ms p50 %.2f p95 %.2f p99 %.2f ms%n",
                    ids.length,nanos.length,took/1e6,nanos[390]/1e6,nanos[742]/1e6,nanos[774]/1e6);
        }
    }
}
