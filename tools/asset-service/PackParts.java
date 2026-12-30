import dev.engine_room.flywheel.api.skin.SkinAsset;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;

/**
 * Local operator tool for author-owned, pre-rigged display meshes. Does not load OBJ material
 * libraries or third-party archives. Each group must already be in the named host's coordinates.
 */
public final class PackParts {
    private record Point(double x, double y, double z) {}
    private record UV(double u, double v) {}
    private record Vertex(Point point, UV uv) {}

    private final double scale;
    private final List<Point> points = new ArrayList<>();
    private final List<UV> uvs = new ArrayList<>();
    private final Map<String, List<Vertex>> groups = new LinkedHashMap<>();
    private String group;
    private int line, quads;

    private PackParts(String host) {
        scale = switch (host) {
            case "doki" -> 1;
            case "maid" -> 16;
            case "blade" -> 160;
            default -> throw new IllegalArgumentException("Unknown host: " + host);
        };
    }

    public static void main(String[] args) throws IOException {
        if (args.length != 3)
            throw new IllegalArgumentException("Usage: PackParts.java doki|maid|blade input-directory new-file.fwskin");
        var root = Path.of(args[1]).toRealPath();
        var bytes = new PackParts(args[0]).compile(root);
        var model = SkinAsset.decode(bytes);
        Files.write(Path.of(args[2]), bytes, StandardOpenOption.CREATE_NEW);
        System.out.printf("%s groups=%d quads=%d bytes=%d sha256=%s%n",
                model.material() == null ? "FWS1" : "FWS2", model.partCount(), model.vertexCount() / 4,
                bytes.length, model.digest());
    }

    private static Path file(Path root, String name, long maximum) throws IOException {
        var path = root.resolve(name).toRealPath();
        if (!root.equals(path.getParent()) || !Files.isRegularFile(path) || Files.size(path) > maximum)
            throw new IOException("Invalid or oversized local input: " + name);
        return path;
    }

    private static void pixels(Path root, DataOutputStream out, String name, int size) throws IOException {
        try (var input = Files.newInputStream(file(root, name, 1 << 20));
             var stream = new MemoryCacheImageInputStream(input)) {
            var png = ImageIO.getImageReadersByFormatName("PNG").next();
            try {
                png.setInput(stream, true, true);
                if (png.getWidth(0) != size || png.getHeight(0) != size)
                    throw new IOException("Expected " + size + "x" + size + " " + name);
                var image = png.read(0);
                for (int y = 0; y < size; y++)
                    for (int x = 0; x < size; x++) out.writeInt(image.getRGB(x, y));
            } finally {
                png.dispose();
            }
        }
    }

    private byte[] compile(Path root) throws IOException {
        boolean pbr = Files.exists(root.resolve("normal.png"));
        if (pbr != Files.exists(root.resolve("specular.png")))
            throw new IOException("Supply normal.png and specular.png together");
        try (var reader = Files.newBufferedReader(file(root, "model.obj", 4 << 20), StandardCharsets.UTF_8)) {
            for (String input; (input = reader.readLine()) != null;) {
                line++;
                if (line == 1 && input.startsWith("\ufeff")) input = input.substring(1);
                int comment = input.indexOf('#');
                String text = (comment >= 0 ? input.substring(0, comment) : input).strip();
                if (text.isEmpty()) continue;
                require(text.length() <= 1024, "Line too long");
                parse(text.split("\\s+"));
            }
        }
        require(!groups.isEmpty(), "No named faces");
        var bytes = new ByteArrayOutputStream();
        try (var out = new DataOutputStream(bytes)) {
            out.writeInt(pbr ? 0x46575332 : 0x46575331);
            pixels(root, out, "palette.png", 16);
            pixels(root, out, "icon.png", 32);
            out.writeByte(groups.size());
            for (var part : groups.entrySet()) {
                out.writeByte(part.getKey().length());
                out.writeBytes(part.getKey());
                out.writeShort(part.getValue().size() / 4);
                for (Vertex v : part.getValue()) {
                    out.writeShort((int) Math.round(v.point.x * 1024));
                    out.writeShort((int) Math.round(v.point.y * 1024));
                    out.writeShort((int) Math.round(v.point.z * 1024));
                    out.writeShort((int) Math.round(v.uv.u * 65535));
                    out.writeShort((int) Math.round(v.uv.v * 65535));
                }
            }
            if (pbr) {
                pixels(root, out, "normal.png", 16);
                pixels(root, out, "specular.png", 16);
            }
        }
        return bytes.toByteArray();
    }

    private void parse(String[] fields) throws IOException {
        try {
            switch (fields[0]) {
                case "v" -> {
                    require(fields.length == 4 && points.size() < 65536, "Expected a 3D position (up to 65536)");
                    points.add(new Point(axis(fields[1]), axis(fields[2]), axis(fields[3])));
                }
                case "vt" -> {
                    require(fields.length == 3 && uvs.size() < 65536, "Expected a 2D UV (up to 65536)");
                    uvs.add(new UV(uv(fields[1]), 1 - uv(fields[2])));
                }
                case "g", "o" -> {
                    require(fields.length == 2, "Expected a single group or object name");
                    group = fields[1];
                }
                case "f" -> {
                    require(group != null && group.matches("[A-Za-z0-9_.-]{1,64}"), "Missing or invalid face group");
                    require(fields.length == 4 || fields.length == 5, "Only triangles and quads are supported");
                    require(++quads <= 4096, "Too many faces");
                    var output = groups.computeIfAbsent(group, ignored -> new ArrayList<>());
                    require(groups.size() <= 32, "Too many groups");
                    for (int i = 1; i <= 4; i++) {
                        String[] refs = fields[Math.min(i, fields.length - 1)].split("/", -1);
                        require(refs.length == 2 || refs.length == 3, "Expected position/uv[/normal]");
                        output.add(new Vertex(at(points, refs[0]), at(uvs, refs[1])));
                    }
                }
                // Only one texture atlas is accepted. Normals are derived from the final faces.
                case "s", "vn", "usemtl", "mtllib" -> {}
                default -> throw new IOException("model.obj line " + line + ": unsupported " + fields[0]);
            }
        } catch (NumberFormatException bad) {
            throw new IOException("model.obj line " + line + ": invalid number or index", bad);
        }
    }

    private double axis(String text) throws IOException {
        double value = Double.parseDouble(text) / scale;
        require(Math.abs(value) <= 2, "Position outside host bounds");
        return value;
    }

    private double uv(String text) throws IOException {
        double value = Double.parseDouble(text);
        require(value >= 0 && value <= 1, "UV outside [0,1]");
        return value;
    }

    private <T> T at(List<T> list, String index) throws IOException {
        int n = Integer.parseInt(index);
        int offset = n < 0 ? list.size() + n : n - 1;
        require(offset >= 0 && offset < list.size(), "Missing position or UV");
        return list.get(offset);
    }

    private void require(boolean condition, String message) throws IOException {
        if (!condition) throw new IOException("model.obj line " + line + ": " + message);
    }
}
