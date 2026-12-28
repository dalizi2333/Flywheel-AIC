package dev.engine_room.flywheel.scene;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;

import org.joml.Matrix4f;
import dev.engine_room.flywheel.api.render.ModelData;
import dev.engine_room.flywheel.api.skin.SkinAsset;

/** Static display adapter for the same FWS1 asset used in the TaCZ integration fixture.
 * Restores the three demo part origins from tools/skin-service/make-mare.mjs. */
final class MareIoProp implements SkinAsset.VertexWriter {
	private static final int[] ORDER = {0,1,2,2,3,0};
	private final float[][] quad = new float[4][5];
	private final ByteBuffer triangles;
	private float pivot;
	private int next;

	private MareIoProp(SkinAsset asset) {
		if (asset.partCount() != 3) throw new IllegalArgumentException("Expected three Mare-io parts");
		triangles = buffer(asset.vertexCount() / 4 * 6 * ModelData.VERTEX_BYTES);
		for (String part : new String[]{"rim","plate","axle"}) {
			if (asset.part(part) == null) throw new IllegalArgumentException("Missing Mare-io part " + part);
			asset.part(part).write(this);
			pivot += .5f / 16;
		}
	}

	private static ByteBuffer buffer(int bytes) {
		return ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder());
	}

	@Override
	public void vertex(float x, float y, float z, float u, float v) {
		float[] point = quad[next++];
		point[0] = x - 4.58f / 16;
		point[1] = -y + 3.23f / 16;
		point[2] = z + pivot;
		point[3] = u;
		point[4] = v;
		if (next < 4) return;
		next = 0;
		for (int index : ORDER) {
			for (float f : quad[index]) triangles.putFloat(f);
			triangles.putFloat(0).putFloat(0).putFloat(-1).putInt(0);
		}
	}

	static Scene.Prop load(Path path) throws IOException {
		if (Files.size(path) > SkinAsset.MAX_BYTES) throw new IOException("Oversize prop");
		var asset = SkinAsset.decode(Files.readAllBytes(path));
		var pixels = asset.palette();
		var atlas = buffer(pixels.width() * pixels.height() * 4);
		for (int y = 0; y < pixels.height(); y++) {
			for (int x = 0; x < pixels.width(); x++) {
				int c = pixels.argb(x, y);
				atlas.put((byte)(c >> 16)).put((byte)(c >> 8)).put((byte)c).put((byte)(c >> 24));
			}
		}
		var data = new ModelData(buffer(ModelData.BONE_BYTES).putInt(12, -1), new MareIoProp(asset).triangles.flip(),
				pixels.width(), pixels.height(), atlas.flip());
		float quarter = (float) (Math.PI / 2);
		var grip = new Matrix4f().rotateX(-quarter).rotateY(-quarter).rotateZ(.17f).scale(.63f);
		return new Scene.Prop(data, grip.get(new float[16]));
	}
}
