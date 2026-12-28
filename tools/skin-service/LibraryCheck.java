// Standalone check. Java 25, with the companion Flywheel JAR on the class path.
import com.sun.net.httpserver.HttpServer;
import dev.engine_room.flywheel.api.skin.LocalSkinLibrary;
import dev.engine_room.flywheel.api.skin.SkinAsset;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

class LibraryCheck {
    static void rejected(LocalSkinLibrary library, String digest, String reason) throws Exception {
        try {
            library.load(digest).get(10, TimeUnit.SECONDS);
            throw new AssertionError("Accepted " + reason);
        } catch (ExecutionException rejected) {
            System.out.println(reason + " rejected: " + rejected.getCause());
        }
    }

    public static void main(String[] args) throws Exception {
        byte[] data = Files.readAllBytes(Path.of(args[0]));
        String id = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 4);
        String root = "/v1/assets/";
        server.createContext(root, exchange -> {
            try (exchange) {
                String query = exchange.getRequestURI().getPath().substring(root.length());
                byte[] result = query.equals("1".repeat(64)) ? new byte[SkinAsset.MAX_BYTES + 1] : data;
                exchange.sendResponseHeaders(200, result.length);
                exchange.getResponseBody().write(result);
            }
        });
        int port = server.getAddress().getPort();
        server.start();
        try (var library = new LocalSkinLibrary(port)) {
            if (library.load(id).get(10, TimeUnit.SECONDS).vertexCount() != 5784) throw new AssertionError();
            rejected(library, "0".repeat(64), "digest mismatch");
            rejected(library, "1".repeat(64), "oversize response");
        } finally {
            server.stop(0);
        }
        try (var library = new LocalSkinLibrary(port)) {
            rejected(library, id, "offline library");
        }
    }
}
