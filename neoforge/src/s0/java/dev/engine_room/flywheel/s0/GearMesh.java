package dev.engine_room.flywheel.s0;

import java.util.ArrayList;
import java.util.List;

import org.joml.Vector3f;
import org.joml.Vector3fc;

import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.neoforged.neoforge.client.model.quad.BakedColors;
import net.neoforged.neoforge.client.model.quad.BakedNormals;

public final class GearMesh {
	private GearMesh() {
	}

	public static List<BakedQuad> subdivide(List<BakedQuad> input, int n) {
		if (n < 1) {
			throw new IllegalArgumentException("Subdivisions must be positive");
		}
		if (n == 1 || input.isEmpty()) {
			return List.copyOf(input);
		}

		var result = new ArrayList<BakedQuad>(Math.multiplyExact(input.size(), Math.multiplyExact(n, n)));
		for (var quad : input) {
			if (quad.bakedColors() instanceof BakedColors.PerVertex || quad.bakedNormals() instanceof BakedNormals.PerVertex) {
				throw new IllegalArgumentException("Gear subdivision requires uniform face colors and normals");
			}

			// Traverse 0 -> 1 across each row and 0 -> 3 down the face.
			var top = row(quad, n, 0);
			for (int y = 1; y <= n; y++) {
				var bottom = row(quad, n, y);
				for (int x = 0; x < n; x++) {
					result.add(new BakedQuad(
							top[x].position, top[x + 1].position, bottom[x + 1].position, bottom[x].position,
							top[x].uv, top[x + 1].uv, bottom[x + 1].uv, bottom[x].uv,
							quad.direction(), quad.materialInfo(), quad.bakedNormals(), quad.bakedColors()));
				}
				top = bottom;
			}
		}
		return List.copyOf(result);
	}

	private static Vertex[] row(BakedQuad quad, int n, int y) {
		float t = (float) y / n;
		var row = new Vertex[n + 1];
		row[0] = new Vertex(quad, 0).lerp(new Vertex(quad, 3), t);
		row[n] = new Vertex(quad, 1).lerp(new Vertex(quad, 2), t);
		for (int x = 1; x < n; x++) {
			row[x] = row[0].lerp(row[n], (float) x / n);
		}
		return row;
	}

	private record Vertex(Vector3fc position, long uv) {
		Vertex(BakedQuad quad, int index) {
			this(quad.position(index), quad.packedUV(index));
		}

		Vertex lerp(Vertex other, float t) {
			if (t == 0 || t == 1) {
				return t == 0 ? this : other;
			}
			float u = UVPair.unpackU(uv);
			float v = UVPair.unpackV(uv);
			long packed = UVPair.pack(u + (UVPair.unpackU(other.uv) - u) * t, v + (UVPair.unpackV(other.uv) - v) * t);
			return new Vertex(position.lerp(other.position, t, new Vector3f()), packed);
		}
	}
}
