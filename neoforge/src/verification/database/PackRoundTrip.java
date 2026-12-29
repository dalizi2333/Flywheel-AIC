// JDK 25 source launcher. Use the compiled mod jars, Gson and SQLite JDBC. No game or player data.
import dev.engine_room.flywheel.api.asset.ServerAssetPacks;
import dev.engine_room.flywheel.api.database.PackIndex;
import dev.engine_room.flywheel.api.database.PackSource;
import dev.engine_room.flywheel.api.skin.SkinAsset;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;
import java.util.TreeMap;

class PackRoundTrip {
    static byte[] avatar(Map<String, PackSource.Input> inputs) throws IOException {
        try {
            var type = Class.forName("com.elfmcys.ysm.server.AvatarCompiler");
            var create = type.getDeclaredConstructor(Map.class);
            var compile = type.getDeclaredMethod("compile");
            create.setAccessible(true);
            compile.setAccessible(true);
            return (byte[]) compile.invoke(create.newInstance(inputs));
        } catch (ReflectiveOperationException failure) {
            throw new IOException(failure);
        }
    }

    static void require(boolean condition) {
        if (!condition) throw new AssertionError("Pack check failed");
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 4) throw new IllegalArgumentException("Empty test root, sources, FWS2 and FWY2 required");
        var game = Path.of(args[0]);
        var root = Path.of(args[1]).toRealPath();
        Files.createDirectory(game);
        ServerAssetPacks.register("ysm", "ysm.json", "ysm-cubes-1", true, PackRoundTrip::avatar);
        Class.forName("com.tacz.guns.compat.meshloader.core.ServerSkinCompiler").getMethod("install").invoke(null);
        var selected = new TreeMap<String, PackSource.Input>();
        try (var paths = Files.walk(root)) {
            for (var file : paths.filter(Files::isRegularFile).toList()) {
                require(file.toRealPath().startsWith(root));
                selected.put("test:" + root.relativize(file).toString().replace('\\', '/'), () -> Files.newInputStream(file));
            }
        }
        var index = new PackIndex(game, "server_compiled", "source-test");
        var sources = ServerAssetPacks.sources(selected);
        var cold = index.synchronize(sources);
        require(cold.handles().size() == 2 && cold.check().hits() == 0);
        var published = PackIndex.published(game, "server_compiled");
        var actual = published.index().readBatch(published.handles().values(), SkinAsset.MAX_BYTES);
        require(Arrays.equals(Files.readAllBytes(Path.of(args[2])), actual.get("test:tacz/mare")));
        require(Arrays.equals(Files.readAllBytes(Path.of(args[3])), actual.get("test:ysm/mare")));
        require(index.synchronize(sources).check().hits() == 2);

        var copy = new TreeMap<>(selected);
        copy.put("test:tacz/mare/dependency", () -> new ByteArrayInputStream(new byte[]{1}));
        require(index.synchronize(ServerAssetPacks.sources(copy)).check().hits() == 1);
        copy.remove("test:tacz/mare/skin.json");
        var deleted = index.synchronize(ServerAssetPacks.sources(copy));
        require(deleted.check().removed().contains("test:tacz/mare") && deleted.check().hits() == 1);
        require(index.synchronize(sources).check().hits() == 1);
        var swapped = new PackIndex(game, "server_compiled", "another-library");
        require(swapped.synchronize(sources).check().hits() == 0);
        require(index.readBatch(cold.handles().values(), SkinAsset.MAX_BYTES).isEmpty());
        require(!Files.exists(game.resolve("flywheel-aic/skins.sqlite")));
        System.out.println("PACK_ROUND_TRIP_PASS exact=FWS2+FWY2 cold=2 warm=2 dependency=1 deletion=1 swap=2");
    }
}
