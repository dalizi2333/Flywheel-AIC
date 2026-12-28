package dev.engine_room.flywheel.scene;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.joml.Matrix4f;
import com.google.gson.Gson;
import dev.engine_room.flywheel.api.render.ModelData;
import dev.engine_room.flywheel.api.render.Renderer;

/**
 * A small, text-defined cutout overlay for a single Bedrock quad. The original mesh and atlas
 * stay shared. Each instance draws its selected patch with the parent bone's existing palette.
 */
final class ExpressionSet implements AutoCloseable {
	private record Sheet(String bone, int u, int v, int width, int height, Map<String,String> colors,
			Map<String,List<String>> expressions) {}

	static final ExpressionSet EMPTY = new ExpressionSet(-1, Map.of(), List.of("neutral"));
	private static final float[] IDENTITY = new Matrix4f().get(new float[16]);
	private static final int STRIDE = ModelData.VERTEX_BYTES;
	private final int bone;
	private final Map<String, Renderer.Model> patches;
	private final List<String> names;

	private ExpressionSet(int bone, Map<String, Renderer.Model> patches, List<String> names) {
		this.bone = bone;
		this.patches = patches;
		this.names = names;
	}

	List<String> names() { return names; }

	void draw(Renderer.Instance instance, String name, float[] matrix) {
		var patch = patches.get(name);
		if (patch != null) instance.drawAttached(patch, bone, IDENTITY, matrix);
	}

	@Override
	public void close() {
		patches.values().forEach(Renderer.Model::close);
	}

	static ExpressionSet load(Renderer renderer, OpenModel source, Path path) throws IOException {
		if (!Files.isRegularFile(path) || Files.size(path) > 1024 * 1024)
			throw new IOException("Expected a small expression sheet: " + path.getFileName());
		Sheet sheet;
		try (var reader = Files.newBufferedReader(path)) {
			sheet = new Gson().fromJson(reader, Sheet.class);
		}
		var data = source.data();
		if (sheet == null || sheet.colors == null || sheet.expressions == null || sheet.expressions.isEmpty()
				|| sheet.u < 0 || sheet.v < 0 || sheet.width <= 0 || sheet.height <= 0
				|| sheet.u > data.width() - sheet.width || sheet.v > data.height() - sheet.height)
			throw new IllegalArgumentException("Invalid expression sheet");
		int bone = source.bone(sheet.bone);
		var vertices = quad(data, bone, sheet);
		var skeleton = buffer(ModelData.BONE_BYTES).putInt(12, -1);
		var colors = new HashMap<Character, Integer>();
		sheet.colors.forEach((symbol, color) -> {
			if (symbol.length() != 1 || symbol.equals(".") || color == null || !color.matches("[0-9A-Fa-f]{6}"))
				throw new IllegalArgumentException("Expected one symbol and six RGB digits");
			colors.put(symbol.charAt(0), Integer.parseInt(color, 16));
		});
		var names = new ArrayList<>(List.of("neutral"));
		var patches = new HashMap<String, Renderer.Model>();
		try {
			for (var entry : sheet.expressions.entrySet()) {
				String name = entry.getKey();
				if (name == null || name.isBlank() || name.equals("neutral"))
					throw new IllegalArgumentException("Invalid expression name");
				var rows = entry.getValue();
				if (rows == null || rows.size() != sheet.height) throw new IllegalArgumentException("Bad height for " + name);
				var pixels = buffer(sheet.width * sheet.height * 4);
				boolean visible = false;
				for (var row : rows) {
					if (row == null || row.length() != sheet.width) throw new IllegalArgumentException("Bad width for " + name);
					for (int x = 0; x < row.length(); x++) {
						char symbol = row.charAt(x);
						if (symbol == '.') pixels.putInt(0);
						else {
							var rgb = colors.get(symbol);
							if (rgb == null) throw new IllegalArgumentException("Missing expression color " + symbol);
							pixels.put((byte)(rgb >> 16)).put((byte)(rgb >> 8)).put(rgb.byteValue()).put((byte)255);
							visible = true;
						}
					}
				}
				if (!visible) throw new IllegalArgumentException("Empty expression " + name);
				patches.put(name, renderer.upload(new ModelData(skeleton.slice().order(ByteOrder.nativeOrder()),
						vertices.slice().order(ByteOrder.nativeOrder()), sheet.width, sheet.height, pixels.flip())));
				names.add(name);
			}
			return new ExpressionSet(bone, patches, List.copyOf(names));
		} catch (RuntimeException | Error failure) {
			patches.values().forEach(Renderer.Model::close);
			throw failure;
		}
	}

	private static ByteBuffer buffer(int bytes) {
		return ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder());
	}

	private static ByteBuffer quad(ModelData data, int bone, Sheet sheet) {
		var mesh = data.triangles();
		int selected = -1;
		for (int base = mesh.position(); base < mesh.limit(); base += 6 * STRIDE) {
			if ((mesh.getInt(base + 32) & 0xffff) != bone) continue;
			int u0 = data.width(), v0 = data.height(), u1 = 0, v1 = 0;
			for (int i = base; i < base + 6 * STRIDE; i += STRIDE) {
				int u = Math.round(mesh.getFloat(i+12) * data.width());
				int v = Math.round(mesh.getFloat(i+16) * data.height());
				u0 = Math.min(u0, u);
				v0 = Math.min(v0, v);
				u1 = Math.max(u1, u);
				v1 = Math.max(v1, v);
			}
			if (u0 != sheet.u || v0 != sheet.v || u1 - u0 != sheet.width || v1 - v0 != sheet.height) continue;
			if (selected >= 0) throw new IllegalArgumentException("Ambiguous expression UV on " + sheet.bone);
			selected = base;
		}
		if (selected < 0) throw new IllegalArgumentException("Missing expression UV on " + sheet.bone);
		var out = buffer(6 * STRIDE);
		for (int i = selected; i < selected + 6 * STRIDE; i += STRIDE) {
			// Lift the patch a fraction of a texel along the existing normal to avoid Z fighting.
			for (int c = 0; c < 12; c += 4) out.putFloat(mesh.getFloat(i+c) + mesh.getFloat(i+20+c) / 2048);
			out.putFloat((mesh.getFloat(i+12) * data.width() - sheet.u) / sheet.width);
			out.putFloat((mesh.getFloat(i+16) * data.height() - sheet.v) / sheet.height);
			for (int c = 0; c < 12; c += 4) out.putFloat(mesh.getFloat(i+20+c));
			out.putInt(0);
		}
		return out.flip();
	}
}
