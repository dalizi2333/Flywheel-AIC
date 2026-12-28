// SPDX-License-Identifier: MIT
// Compile alongside tools/asset-service/PackAvatar.java. Run RobotFixture <output.fwavatar>.
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;

/** Original, deterministic FWY1 test fixture. The client only gets the packed session asset. */
public final class RobotFixture {
    private static final int TEAL = 0, SKY = 1, COPPER = 2, IRON = 3, GLASS = 4, LAMP = 5, DIAL = 6, BOOT = 7;
    private static final int[] COLORS = {
        0x258d98, 0x45c9e1, 0xd57842, 0x425969, 0x123044, 0x5fffee, 0xeda451, 0x27384c
    };

    // Eight materials, each with a front plate, back grille, side and cap. All texels are opaque.
    private static int pixel(int u, int v) {
        int material = u / 16, face = v / 16, x = u % 16, y = v % 16;
        int edge = Math.min(Math.min(x, 15 - x), Math.min(y, 15 - y));
        if (material == LAMP && edge >= 2) return y < 7 ? 0xf5fffc : 0x99fff5;
        if (material == DIAL && face == 0 && edge >= 2) {
            int radius = Math.abs(2 * x - 15) + Math.abs(2 * y - 15);
            return radius < 6 ? 0xcfffff : radius < 12 ? 0x32d6d8 : 0x172e43;
        }
        if ((x == 2 || x == 13) && (y == 2 || y == 13)) return 0xffc887;
        int shine = edge == 0 ? (x == 0 || y == 0 ? 36 : -32) : 12 - 2 * y;
        if (face == 1 && edge >= 3 && y % 3 == 1) shine -= 40;
        if (face == 2 && x >= 6 && x <= 9) shine -= 22;
        shine += ((x * 11 + y * 7 + material * 5) & 15) - 7;
        int tint = COLORS[material];
        return channel(tint >> 16, shine) << 16 | channel(tint >> 8, shine) << 8 | channel(tint, shine);
    }

    private static int channel(int c, int shade) {
        return Math.clamp((c & 255) + shade, 0, 255);
    }

    private static JsonArray vector(int... components) {
        var result = new JsonArray();
        for (int component : components) result.add(component);
        return result;
    }

    private static JsonObject box(int material, int x, int y, int z, int w, int h, int d) {
        var cube = new JsonObject();
        cube.add("origin", vector(x, y, z));
        cube.add("size", vector(w, h, d));
        var uv = new JsonObject();
        for (String face : List.of("north", "south", "west", "east", "up", "down")) {
            int row = switch (face) {
                case "north" -> 0;
                case "south" -> 1;
                case "west", "east" -> 2;
                default -> 3;
            };
            var tile = new JsonObject();
            tile.add("uv", vector(16 * material, 16 * row));
            tile.add("uv_size", vector(16, 16));
            uv.add(face, tile);
        }
        cube.add("uv", uv);
        return cube;
    }

    private static void bone(JsonArray bones, String name, String parent, int x, int y, JsonObject... boxes) {
        var bone = new JsonObject();
        bone.addProperty("name", name);
        if (parent != null) bone.addProperty("parent", parent);
        bone.add("pivot", vector(x, y, 0));
        var cubes = new JsonArray();
        for (var box : boxes) cubes.add(box);
        bone.add("cubes", cubes);
        bones.add(bone);
    }

    private static String geometry(boolean armsOnly) {
        var bones = new JsonArray();
        if (!armsOnly) {
            bone(bones, "Root", null, 0, 0);
            bone(bones, "Body", "Root", 0, 12,
                box(TEAL, -4, 15, -2, 8, 8, 4), box(IRON, -3, 12, -2, 6, 3, 4),
                box(COPPER, -2, 23, -1, 4, 1, 2), box(DIAL, -2, 17, -3, 4, 4, 1));
            bone(bones, "Head", "Body", 0, 24,
                box(SKY, -5, 24, -4, 10, 7, 8), box(GLASS, -4, 25, -5, 8, 5, 1),
                box(COPPER, -6, 26, -2, 1, 3, 4), box(COPPER, 5, 26, -2, 1, 3, 4),
                box(IRON, 2, 31, 0, 1, 3, 1));
            bone(bones, "ysmGlowSignal", "Head", 0, 24,
                box(LAMP, -3, 26, -6, 2, 3, 1), box(LAMP, 1, 26, -6, 2, 3, 1),
                box(LAMP, 1, 34, -1, 3, 2, 3));
        }
        for (int side : new int[]{1, -1}) {
            String prefix = side > 0 ? "Left" : "Right";
            int x = side * 6;
            bone(bones, prefix + "Arm", armsOnly ? null : "Body", x, 22,
                box(COPPER, x - 2, 20, -2, 4, 4, 4), box(TEAL, x - 2, 15, -2, 4, 5, 4),
                box(IRON, x - 2, 12, -2, 4, 3, 4));
            if (!armsOnly) {
                x = side * 2;
                bone(bones, prefix + "Leg", "Root", x, 12,
                    box(IRON, x - 2, 7, -2, 4, 5, 4), box(SKY, x - 2, 3, -2, 4, 4, 4),
                    box(BOOT, x - 2, 0, -3, 4, 3, 5));
            }
        }
        return """
            {"format_version":"1.12.0","minecraft:geometry":[{"description":{
            "texture_width":128,"texture_height":64},"bones":%s}]}
            """.formatted(bones);
    }

    public static void main(String[] args) throws IOException {
        if (args.length != 1) throw new IllegalArgumentException("Expected an output .fwavatar path");
        var root = Files.createTempDirectory("fw-robot-");
        try {
            Files.writeString(root.resolve("ysm.json"), """
                {"files":{"player":{"model":{"main":"body.json","arm":"arms.json"},"texture":[{"uv":"metal.png"}]}}}
                """);
            Files.writeString(root.resolve("body.json"), geometry(false));
            Files.writeString(root.resolve("arms.json"), geometry(true));
            var image = new BufferedImage(128, 64, BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < 64; y++)
                for (int x = 0; x < 128; x++) image.setRGB(x, y, 0xff000000 | pixel(x, y));
            ImageIO.write(image, "PNG", root.resolve("metal.png").toFile());
            PackAvatar.main(new String[]{root.toString(), args[0]});
        } finally {
            for (String file : List.of("ysm.json", "body.json", "arms.json", "metal.png"))
                Files.deleteIfExists(root.resolve(file));
            Files.delete(root);
        }
    }
}
