package dev.engine_room.flywheel.probe;

import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL43C.*;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;

import org.lwjgl.opengl.GL;
import com.tacz.guns.compat.meshloader.core.PartModel;
import dev.engine_room.flywheel.api.render.ModelData;
import dev.engine_room.flywheel.api.render.ModelLibrary;
import dev.engine_room.flywheel.api.render.Renderer;
import dev.engine_room.flywheel.render.gl.ActorMesh;

/** Exercises the TaCZ synthetic gear through the public renderer interface, without Minecraft. */
public final class PartProbe {
	private static ByteBuffer buffer(int size) {
		return ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder());
	}

	private static final float[] VIEW = {1.2f,0,0,0, 0,1.2f,0,0, 0,0,0.5f,0, 0,0.3f,0,1};

	private static ByteBuffer frame(Renderer.Instance instance) {
		glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
		instance.draw(VIEW);
		var pixels = buffer(256 * 256 * 4);
		glReadPixels(0, 0, 256, 256, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
		if (glGetError() != GL_NO_ERROR) throw new AssertionError("GL error");
		int visible = 0;
		for (int i = 3; i < pixels.capacity(); i += 4) if (pixels.get(i) != 0) visible++;
		if (visible < 500) throw new AssertionError("Missing geometry " + visible);
		return pixels;
	}

	public static void main(String[] args) throws Exception {
		var base = Path.of(args[0]);
		PartModel model;
		try (var in = Files.newBufferedReader(base.resolve("geo_models/gear.json"))) {
			model = PartModel.read(in);
		}
		var image = ImageIO.read(base.resolve("textures/gear.png").toFile());
		var pixels = buffer(image.getWidth() * image.getHeight() * 4);
		for (int y = 0; y < image.getHeight(); y++)
			for (int x = 0; x < image.getWidth(); x++) {
				int argb = image.getRGB(x,y);
				pixels.put((byte)(argb >> 16)).put((byte)(argb >> 8)).put((byte)argb).put((byte)(argb >> 24));
			}

		int count = model.parts().size();
		int vertices = model.parts().stream().mapToInt(p -> p.mesh().getVertexCount() / 4 * 6).sum();
		var triangles = buffer(vertices * ModelData.VERTEX_BYTES);
		var rig = buffer(count * ModelData.BONE_BYTES);
		var locals = buffer(count * ModelData.LOCAL_BYTES);
		for (int i = 0; i < count; i++) {
			var part = model.parts().get(i);
			part.mesh().writeTriangles(triangles, i);
			rig.putInt(i * ModelData.BONE_BYTES + 12, -1);
			int offset = i * ModelData.LOCAL_BYTES + 16;
			locals.putFloat(offset, part.x()).putFloat(offset + 4, part.y()).putFloat(offset + 8, part.z());
		}
		var data = new ModelData(rig, triangles.flip(), image.getWidth(), image.getHeight(), pixels.flip());
		if (!glfwInit()) throw new AssertionError("GLFW");
		try {
			glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
			glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 4);
			glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3);
			glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE);
			long window = glfwCreateWindow(256,256,"TaCZ",0,0);
			if (window == 0) throw new AssertionError("Window");
			glfwMakeContextCurrent(window);
			GL.createCapabilities();
			glEnable(GL_DEPTH_TEST);
			try (var library = new ModelLibrary<String>(ActorMesh::new)) {
				library.publish("gear", data);
				try (var a = library.instantiate("gear"); var b = library.instantiate("gear")) {
					a.update(locals, 0, true);
					var original = frame(a);
					locals.putFloat(16, 0.4f);
					b.update(locals, 0, true);
					if (frame(b).equals(original)) throw new AssertionError("No independent movement");
					library.publish("gear", data);
					try (var next = library.instantiate("gear")) {
						next.update(locals, 0, true);
						library.remove("gear");
						if (!frame(next).equals(frame(b)) || !frame(a).equals(original))
							throw new AssertionError("A live generation was overwritten");
					}
				}
			}
			System.out.printf("TACZ_SHARED_MODEL_PASS parts=%d vertices=%d%n", count, vertices);
		} finally {
			glfwTerminate();
		}
	}
}
