// Offline source launcher. java -cp "<compiled API>;<gson.jar>" tools/asset-service/PackAvatar.java <model-dir> <output.fwavatar>
import dev.engine_room.flywheel.api.skin.AvatarEffects;
import dev.engine_room.flywheel.api.skin.SkinAsset;
import dev.engine_room.flywheel.api.skin.SkinPixels;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import javax.imageio.ImageIO;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Offline conversion of local YSM cubes with opt-in material and body effects. */
class PackAvatar {
    private static final List<String> FACES = List.of("north", "south", "west", "east", "up", "down");
    private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    private final DataOutputStream out = new DataOutputStream(bytes);
    private int width, height, cubes, faces;

    public static void main(String[] args) throws IOException {
        boolean advanced = args.length == 3 && args[2].equals("--advanced");
        require(args.length == 2 || advanced, "Expected <model-dir> <output.fwavatar> [--advanced]");
        new PackAvatar().pack(Path.of(args[0]), Path.of(args[1]), advanced);
    }

    private void pack(Path root, Path destination, boolean advanced) throws IOException {
        root = root.toRealPath();
        var manifest = json(local(root, "ysm.json", ".json"));
        var properties = manifest.getAsJsonObject("properties");
        var player = manifest.getAsJsonObject("files").getAsJsonObject("player");
        var model = player.getAsJsonObject("model");
        var main = local(root, model.get("main").getAsString(), ".json");
        var arm = local(root, model.get("arm").getAsString(), ".json");
        var material = player.getAsJsonArray("texture").get(0).getAsJsonObject();
        var uv = material.get("uv");
        var texture = local(root, uv.getAsString(), ".png");
        try (var source = ImageIO.createImageInputStream(texture.toFile())) {
            var reader = ImageIO.getImageReadersByFormatName("PNG").next();
            try {
                reader.setInput(source, true, true);
                width = reader.getWidth(0);
                height = reader.getHeight(0);
                require(4 * SkinPixels.pixelCount(width, height) < SkinAsset.MAX_BYTES, "Oversized texture");
                var image = reader.read(0);
                out.writeInt(advanced ? 0x46575932 : 0x46575931);
                out.writeShort(width);
                out.writeShort(height);
                for (int y = 0; y < height; y++)
                    for (int x = 0; x < width; x++) out.writeInt(image.getRGB(x, y));
            } finally {
                reader.dispose();
            }
        }
        for (String scale : List.of("width_scale", "height_scale"))
            out.writeFloat(properties != null && properties.has(scale) ? number(properties.get(scale)) : 1);
        skeleton(main);
        skeleton(arm);
        if (advanced) {
            require(!player.has("physics"), "Manifest physics cannot be exported as visual springs");
            effects(root, material);
        }
        // Run the same validation as a network receiver before writing a single output byte.
        require(bytes.size() >= 5125, "Avatar is too small for PostgreSQL fw_asset (minimum 5125 bytes)");
        var asset = SkinAsset.decode(bytes.toByteArray());
        var avatar = asset.avatar();
        JsonParser.parseString(avatar.bodyJson());
        JsonParser.parseString(avatar.armJson());
        Files.createDirectories(destination.toAbsolutePath().getParent());
        Files.write(destination, asset.encoded());
        System.out.printf("%s %dx%d cubes=%d quads=%d bytes=%d sha256=%s%n", advanced ? "FWY2" : "FWY1",
                width, height, cubes, faces, asset.encodedSize(), asset.digest());
    }

    private void effects(Path root, JsonObject material) throws IOException {
        require(material.has("normal") == material.has("specular"), "PBR needs both normal and specular");
        int flags = (material.has("normal") ? 1 : 0)
                | (Files.exists(root.resolve("flywheel.physics.json")) ? 2 : 0)
                | (Files.exists(root.resolve("flywheel.motion.json")) ? 4 : 0);
        require(flags != 0, "No advanced fields found");
        out.writeByte(flags);
        if ((flags & 1) != 0) {
            require(bytes.size() + 8L * width * height <= SkinAsset.MAX_BYTES, "Material exceeds avatar budget");
            for (String key : List.of("normal", "specular")) {
                var file = local(root, material.get(key).getAsString(), ".png");
                try (var source = ImageIO.createImageInputStream(file.toFile())) {
                    var reader = ImageIO.getImageReadersByFormatName("PNG").next();
                    try {
                        reader.setInput(source, true, true);
                        require(reader.getWidth(0) == width && reader.getHeight(0) == height,
                                "Mismatched " + key + " dimensions");
                        var image = reader.read(0);
                        for (int y = 0; y < height; y++)
                            for (int x = 0; x < width; x++) out.writeInt(image.getRGB(x, y));
                    } finally {
                        reader.dispose();
                    }
                }
            }
        }
        if ((flags & 2) != 0) tracks(root, "flywheel.physics.json", "springs");
        if ((flags & 4) != 0) tracks(root, "flywheel.motion.json", "motions");
    }

    private void tracks(Path root, String file, String key) throws IOException {
        var config = json(local(root, file, ".json"));
        only(config, "version", key);
        var entries = config.getAsJsonArray(key);
        require(integer(config.get("version")) == 1 && entries.size() >= 1 && entries.size() <= 32,
                "Expected version 1 with 1..32 " + key);
        out.writeByte(entries.size());
        for (var entry : entries) {
            var track = entry.getAsJsonObject();
            String bone = name(track.get("bone"));
            out.writeByte(bone.length());
            out.write(bone.getBytes(StandardCharsets.US_ASCII));
            if (key.equals("springs")) {
                only(track, "bone", "tip", "limit", "stiffness", "drag", "gravity");
                vector(track, "tip");
                for (String field : List.of("limit", "stiffness", "drag", "gravity"))
                    out.writeFloat(number(track.get(field)));
            } else {
                only(track, "bone", "trigger", "period_ticks", "phase", "degrees");
                out.writeByte(AvatarEffects.Trigger.valueOf(track.get("trigger").getAsString()).ordinal());
                out.writeShort(integer(track.get("period_ticks")));
                out.writeFloat(number(track.get("phase")));
                vector(track, "degrees");
            }
        }
    }

    private static Path local(Path root, String name, String suffix) throws IOException {
        var relative = Path.of(name.replace('\\', '/'));
        require(relative.getRoot() == null && !name.contains(":") && !relative.normalize().startsWith("..")
                && name.toLowerCase(Locale.ROOT).endsWith(suffix), "Expected a relative " + suffix + " path");
        var file = root.resolve(relative).toRealPath();
        require(file.startsWith(root) && Files.isRegularFile(file)
                && file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(suffix),
                "Expected a local " + suffix + " file inside the model directory");
        return file;
    }

    private void skeleton(Path file) throws IOException {
        var root = json(file);
        var geometries = root.getAsJsonArray("minecraft:geometry");
        require("1.12.0".equals(root.get("format_version").getAsString()) && geometries.size() == 1,
                "Expected one Bedrock 1.12.0 geometry");
        var model = geometries.get(0).getAsJsonObject();
        only(model, "description", "bones");
        var desc = model.getAsJsonObject("description");
        require(integer(desc.get("texture_width")) == width && integer(desc.get("texture_height")) == height,
                "Geometry and texture dimensions differ");
        var bones = model.getAsJsonArray("bones");
        require(bones.size() <= 256, "Too many bones");
        out.writeShort(bones.size());
        var names = new HashMap<String, Integer>();
        for (var entry : bones) {
            var bone = entry.getAsJsonObject();
            only(bone, "name", "parent", "pivot", "cubes");
            String name = name(bone.get("name"));
            int parent = bone.has("parent") ? names.getOrDefault(name(bone.get("parent")), -1) : 0;
            require(parent >= 0 && names.put(name, names.size() + 1) == null, "Invalid bone order or duplicate: " + name);
            out.writeByte(name.length());
            out.write(name.getBytes(StandardCharsets.US_ASCII));
            out.writeShort(parent);
            vector(bone, "pivot");
            var boxes = bone.getAsJsonArray("cubes");
            if (boxes == null) {
                out.writeShort(0);
                continue;
            }
            cubes += boxes.size();
            require(cubes <= 680, "Too many cubes");
            out.writeShort(boxes.size());
            for (var box : boxes) cube(box.getAsJsonObject());
        }
    }

    private void cube(JsonObject cube) throws IOException {
        only(cube, "origin", "size", "uv", "pivot", "rotation");
        vector(cube, "origin");
        vector(cube, "size");
        boolean rotated = cube.has("rotation");
        require(rotated == cube.has("pivot"), "Cube rotation requires a pivot");
        var uv = cube.getAsJsonObject("uv");
        require(FACES.containsAll(uv.keySet()), "Unknown cube face");
        int flags = rotated ? 64 : 0;
        for (int i = 0; i < FACES.size(); i++) if (uv.has(FACES.get(i))) flags |= 1 << i;
        out.writeByte(flags);
        if (rotated) {
            vector(cube, "pivot");
            vector(cube, "rotation");
        }
        for (var face : FACES) {
            if (!uv.has(face)) continue;
            var rect = uv.getAsJsonObject(face);
            only(rect, "uv", "uv_size");
            for (String pair : List.of("uv", "uv_size")) {
                var values = rect.getAsJsonArray(pair);
                require(values.size() == 2, "Expected two UV components");
                for (var value : values) out.writeShort(integer(value));
            }
            faces++;
        }
    }

    private void vector(JsonObject parent, String key) throws IOException {
        var values = parent.getAsJsonArray(key);
        require(values.size() == 3, "Expected three components for " + key);
        for (var value : values) out.writeFloat(number(value));
    }

    private static JsonObject json(Path file) throws IOException {
        try (var input = Files.newBufferedReader(file)) {
            return JsonParser.parseReader(input).getAsJsonObject();
        }
    }

    private static String name(JsonElement element) {
        require(element.getAsJsonPrimitive().isString(), "Expected a bone name");
        String name = element.getAsString();
        require(name.matches("[A-Za-z_][A-Za-z0-9_]{0,63}"), "Invalid bone name");
        return name;
    }

    private static float number(JsonElement element) {
        require(element.getAsJsonPrimitive().isNumber(), "Expected a number");
        return element.getAsFloat();
    }

    private static int integer(JsonElement element) {
        require(element.getAsJsonPrimitive().isNumber(), "Expected an integer");
        int n = element.getAsBigDecimal().intValueExact();
        require(n >= 0 && n <= 65535, "Expected unsigned 16-bit value");
        return n;
    }

    private static void only(JsonObject object, String... keys) {
        require(Set.of(keys).containsAll(object.keySet()), "Unsupported fields: " + object.keySet());
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalArgumentException(message);
    }
}
