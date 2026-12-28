package dev.engine_room.flywheel.preview;

import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL43C.*;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import javax.imageio.ImageIO;

import org.joml.Matrix4f;
import dev.engine_room.flywheel.scene.OpenModel;
import org.lwjgl.BufferUtils;
import org.lwjgl.glfw.GLFWErrorCallback;
import org.lwjgl.opengl.GL;

import dev.engine_room.flywheel.render.gl.ActorMesh;
import dev.engine_room.flywheel.api.render.Renderer;

public final class Preview {
	private static final int W = 512, H = 640;

	public static void main(String[] args) throws IOException {
		if (args.length < 1 || args.length > 2)
			throw new IllegalArgumentException("Provide unpacked model directory and optional smoke output directory");
		var asset = new OpenModel(Path.of(args[0]));
		var model = asset.motion();
		boolean smoke = args.length == 2;
		try (var callback = GLFWErrorCallback.createPrint(System.err)) {
			callback.set();
			if (!glfwInit()) throw new IllegalStateException("GLFW initialization failed");
			try {
				glfwWindowHint(GLFW_VISIBLE, smoke ? GLFW_FALSE : GLFW_TRUE);
				glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 4);
				glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3);
				glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE);
				glfwWindowHint(GLFW_DEPTH_BITS, 24);
				glfwWindowHint(GLFW_ALPHA_BITS, 8);
				long window = glfwCreateWindow(W, H, "Flywheel-AIC | Marigold", 0, 0);
				if (window == 0) throw new IllegalStateException("OpenGL 4.3 required");
				glfwMakeContextCurrent(window);
				GL.createCapabilities();
				System.out.println(glGetString(GL_RENDERER) + " / " + glGetString(GL_VERSION));
				glfwSwapInterval(1);
				glEnable(GL_DEPTH_TEST);
				if (!smoke) glClearColor(0.99f, 0.94f, 0.85f, 1);
				Renderer renderer = ActorMesh::new;
				try (var shared = renderer.upload(asset.data()); var actor = shared.instantiate()) {
					if (smoke) verify(model, actor, Path.of(args[1]));
					else play(window, model, actor);
				}
			} finally {
				glfwTerminate();
				glfwSetErrorCallback(null);
			}
		}
	}

	private static void play(long window, OpenModel.Motion model, Renderer.Instance actor) {
		int[] w = new int[1], h = new int[1];
		float[] matrix = new float[16];
		var transform = new Matrix4f();
		double start = glfwGetTime();
		float last = 0;
		while (!glfwWindowShouldClose(window) && glfwGetKey(window, GLFW_KEY_ESCAPE) != GLFW_PRESS) {
			glfwGetFramebufferSize(window, w, h);
			if (w[0] == 0 || h[0] == 0) {
				glfwWaitEvents();
				continue;
			}
			float t = (float) (glfwGetTime() - start);
			frame(model, actor, t, t - last, w[0], h[0], transform, matrix);
			glfwSwapBuffers(window);
			glfwPollEvents();
			last = t;
		}
	}

	private static void frame(OpenModel.Motion model, Renderer.Instance actor, float t, float elapsed, int w, int h,
			Matrix4f transform, float[] matrix) {
		float scale = Math.min(h / 19f, w / 15f);
		transform.scaling(scale / w, scale / h, 0.025f).rotateY(-0.13f).translate(0, -17, 0)
				.scale(-16 * model.widthScale, 16 * model.heightScale, 16 * model.widthScale).get(matrix);
		glViewport(0, 0, w, h);
		glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
		actor.update(model.sample(t), elapsed, t == 0);
		actor.draw(matrix);
	}

	private static void verify(OpenModel.Motion model, Renderer.Instance actor, Path output) throws IOException {
		Files.createDirectories(output);
		var pixels = BufferUtils.createByteBuffer(W * H * 4);
		var first = new int[W * H];
		int changed = 0;
		for (int i = 0; i < 2; i++) {
			frame(model, actor, 2.15f * i, 1f / 60, W, H, new Matrix4f(), new float[16]);
			glReadPixels(0, 0, W, H, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
			int error = glGetError();
			if (error != GL_NO_ERROR) throw new IllegalStateException("GL error " + error);
			var image = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
			int solid = 0;
			for (int k = 0; k < first.length; k++) {
				int b = k * 4;
				int argb = pixels.get(b+3) << 24 | (pixels.get(b) & 255) << 16
						| (pixels.get(b+1) & 255) << 8 | (pixels.get(b+2) & 255);
				if (argb < 0) solid++;
				if (i == 0) first[k] = argb;
				else if (argb != first[k]) changed++;
				image.setRGB(k % W, H - 1 - k / W, argb);
			}
			if (solid < 5000 || solid > W * H * 0.8) throw new AssertionError("Invalid alpha coverage " + solid);
			ImageIO.write(image, "png", output.resolve("pose-" + i + ".png").toFile());
		}
		if (changed < 1500) throw new AssertionError("Static image");
		System.out.println("STANDALONE_POSE_PASS changedPixels=" + changed);
	}
}
