package dev.engine_room.flywheel.legacy;

import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL43C.*;

import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import javax.imageio.ImageIO;

import com.elfmcys.ysm.natives.NativeRuntime;
import dev.engine_room.flywheel.api.render.ModelData;
import dev.engine_room.flywheel.backend.pose.GpuPose;
import dev.engine_room.flywheel.render.gl.ActorMesh;
import org.joml.Matrix4f;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL;

/** Local-only end-to-end smoke test. No embedded models or execution of model scripts. */
public final class LegacyCheck {
	private static final int W = 1480, H = 800;

	static LegacyModel.Rig read(Path model, Path library) throws Exception {
		NativeRuntime.load(library.toRealPath().toString());
		NativeRuntime.initialize(new NativeRuntime.JavaConfig(3));
		var stage = Files.createTempDirectory(library.toRealPath().getParent(), "staging-");
		try {
			return LegacyModel.read(model, stage);
		} finally {
			try (var files = Files.list(stage)) {
				for (var file : files.toList()) Files.delete(file);
			}
			Files.delete(stage);
		}
	}

	/** Optional bridge into the separate NeoForge dev probe. Only JDK types cross the loader boundary. */
	public static java.util.Map<String, Object> preview(Path model, Path library) throws Exception {
		var rig = read(model, library);
		var data = rig.data();
		java.util.function.ToDoubleFunction<ByteBuffer> verify = bytes -> compare(rig, bytes);
		return java.util.Map.of("skeleton", data.skeleton(), "triangles", data.triangles(),
				"rgba", data.rgba(), "width", data.width(), "height", data.height(), "locals", rig.locals(),
				"widthScale", rig.widthScale(), "heightScale", rig.heightScale(), "head", rig.names().indexOf("Head"),
				"verify", verify);
	}

	public static void main(String[] args) throws Exception {
		var rig = read(Path.of(args[0]), Path.of(args[1]));
		if (!glfwInit()) throw new IllegalStateException("GLFW unavailable");
		try {
			glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
			glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 4);
			glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3);
			glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE);
			long window = glfwCreateWindow(W, H, "Legacy import check", 0, 0);
			if (window == 0) throw new IllegalStateException("OpenGL 4.3 required");
			glfwMakeContextCurrent(window);
			GL.createCapabilities();
			System.out.println(glGetString(GL_RENDERER) + " / " + glGetString(GL_VERSION));
			glViewport(0,0,W,H);
			glEnable(GL_DEPTH_TEST);
			glClearColor(.10f,.15f,.23f,0);
			test(rig, args.length > 2 ? Path.of(args[2]) : null);
		} finally {
			glfwTerminate();
		}
	}

	private static void test(LegacyModel.Rig rig, Path output) throws Exception {
		if (output != null) Files.createDirectories(output);
		var data = rig.data();
		int count = rig.names().size(), highVertices = 0;
		for (int i = 32; i < data.triangles().limit(); i += ModelData.VERTEX_BYTES)
			if ((data.triangles().getInt(i) & 65535) >= 128) highVertices++;
		System.out.printf("bones=%d verticesAbove127=%d triangles=%d atlas=%dx%d%n", count, highVertices,
				data.triangles().remaining() / (3 * ModelData.VERTEX_BYTES), data.width(), data.height());
		if (count <= 128 || highVertices == 0) throw new AssertionError("Expected a large test model");
		int head = rig.names().indexOf("Head");
		if (head < 0) throw new AssertionError("No Head bone for pose check");
		int offset = head * LegacyModel.LOCAL_BYTES + 4;
		float rest = rig.locals().getFloat(offset);
		var matrix = new Matrix4f().scaling(-.80f * H/W,.80f,.10f)
				.rotateY(.13f).translate(-.08f,-1.04f,0).scale(rig.widthScale(),rig.heightScale(),rig.widthScale()).get(new float[16]);
		try (var rejected = new ActorMesh(data, ActorMesh.Palette.UNIFORM)) {
			throw new AssertionError("Large model accepted by fixed uniform palette");
		} catch (IllegalArgumentException expected) {
			if (!expected.getMessage().contains("128 bones")) throw expected;
		}
		try (var mesh = new ActorMesh(data); var actor = mesh.instantiate(true)) {
			int[] first = new int[W * H];
			for (int i = 0; i < 2; i++) {
				rig.locals().putFloat(offset, rest + .51f * i);
				glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
				actor.update(rig.locals(), 1f/60, i == 0);
				actor.draw(matrix);
				float error = compare(rig);
				var pixels = BufferUtils.createByteBuffer(W * H * 4);
				glReadPixels(0,0,W,H,GL_RGBA,GL_UNSIGNED_BYTE,pixels);
				int solid = 0, changed = 0;
				var image = output != null ? new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB) : null;
				for (int p = 0; p < W * H; p++) {
					int b = p * 4;
					int color = ((pixels.get(b)&255) << 16) | ((pixels.get(b+1)&255) << 8) | (pixels.get(b+2)&255);
					if (pixels.get(b+3) != 0) solid++;
					if (i == 0) first[p] = color;
					else if (color != first[p]) changed++;
					if (image != null) image.setRGB(p % W,H-1-p/W,color);
				}
				System.out.printf(Locale.ROOT,"pose=%d head=%d maxError=%g solid=%d changed=%d%n", i,head,error,solid,changed);
				if (image != null) ImageIO.write(image,"png",output.resolve("pose-"+i+".png").toFile());
				if (solid < 5000 || solid > W * H * .98 || (i == 1 && changed < 300))
					throw new AssertionError("Insufficient pose response");
			}
			if (glGetError() != GL_NO_ERROR) throw new AssertionError("GL error");
			System.out.println("LEGACY_SSBO_PASS");
		}
	}

	/** Compare every GPU world matrix with a CPU hierarchy traversal. No readback in the renderer. */
	private static float compare(LegacyModel.Rig rig) {
		int count = rig.names().size();
		glBindBuffer(GL_COPY_READ_BUFFER, glGetIntegeri(GL_SHADER_STORAGE_BUFFER_BINDING, 5));
		int bytes = glGetBufferParameteri(GL_COPY_READ_BUFFER,GL_BUFFER_SIZE);
		if (bytes != count * GpuPose.PALETTE_STRIDE) throw new AssertionError("Bad SSBO size " + bytes);
		var results = BufferUtils.createByteBuffer(bytes);
		glGetBufferSubData(GL_COPY_READ_BUFFER, 0, results);
		glBindBuffer(GL_COPY_READ_BUFFER, 0);
		return compare(rig, results);
	}

	private static float compare(LegacyModel.Rig rig, ByteBuffer results) {
		int count = rig.names().size();
		var s = rig.data().skeleton();
		var locals = rig.locals();
		var world = new Matrix4f[count];
		var hidden = new boolean[count];
		var expected = new float[16];
		float max = 0;
		for (int i = 0; i < count; i++) {
			int b = i * ModelData.BONE_BYTES, l = i * LegacyModel.LOCAL_BYTES;
			float x = s.getFloat(b), y = s.getFloat(b+4), z = s.getFloat(b+8);
			int parent = s.getInt(b+12);
			var m = world[i] = new Matrix4f();
			float sx = locals.getFloat(l+48), sy = locals.getFloat(l+52), sz = locals.getFloat(l+56);
			hidden[i] = (parent >= 0 && hidden[parent]) || sx*sy*sz == 0 || locals.getFloat(l+60) != 0;
			if (results.getInt(i * GpuPose.PALETTE_STRIDE + 120) != (hidden[i] ? 0 : 1))
				throw new AssertionError("Visibility mismatch at " + i);
			if (parent >= 0) m.set(world[parent]);
			m.translate(locals.getFloat(l+16),locals.getFloat(l+20),locals.getFloat(l+24))
					.translate(x,y,z).rotateZYX(locals.getFloat(l+8),locals.getFloat(l+4),locals.getFloat(l))
					.scale(sx,sy,sz).translate(-x,-y,-z);
			if (hidden[i]) m.identity();
			m.get(expected);
			for (int j = 0; j < 16; j++)
				max = Math.max(max, Math.abs(results.getFloat(i * GpuPose.PALETTE_STRIDE + j*4) - expected[j]));
		}
		if (!(max < .0001f)) throw new AssertionError("Matrix error: " + max);
		return max;
	}
}
