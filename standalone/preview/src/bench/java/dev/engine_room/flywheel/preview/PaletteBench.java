package dev.engine_room.flywheel.preview;

import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL43C.*;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;

import org.joml.Matrix4f;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL;

import dev.engine_room.flywheel.api.render.Renderer;
import dev.engine_room.flywheel.render.gl.ActorMesh;
import dev.engine_room.flywheel.scene.OpenModel;

/** Paired offscreen timing. No swaps, CEF, screenshots or timer reads in the measured loop. */
public final class PaletteBench {
	private static final int WIDTH = 960, HEIGHT = 540, ROUNDS = 32, BLOCK = 64;
	private final Renderer.Instance[] actors;
	private final OpenModel.Motion[] motions;
	private final float[][] matrices;
	private final long[] gpu = new long[ROUNDS], cpu = new long[ROUNDS];

	private PaletteBench(ActorMesh mesh, OpenModel asset, int side) {
		actors = new Renderer.Instance[side * side];
		motions = new OpenModel.Motion[actors.length];
		matrices = new float[actors.length][16];
		for (int i = 0; i < actors.length; i++) {
			actors[i] = mesh.instantiate();
			motions[i] = asset.motion();
			float y = 1 - (2f * (i / side) + 1) / side;
			float x = (2f * (i % side) + 1) / side - 1;
			float scale = 1f / (19 * side);
			new Matrix4f().translation(x,y,0).scale(scale * HEIGHT / WIDTH, scale, .025f)
					.rotateY(-.13f).translate(0,-17,0)
					.scale(-16 * asset.widthScale, 16 * asset.heightScale, 16 * asset.widthScale).get(matrices[i]);
		}
	}

	private void frame(int index, boolean update) {
		glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
		for (int i = 0; i < actors.length; i++) {
			if (update) actors[i].update(motions[i].sample((index + i * 13) / 60f), 1f / 60, index == 0);
			actors[i].draw(matrices[i]);
		}
	}

	private void measure(int round, int query, boolean update) {
		glFinish();
		glBeginQuery(GL_TIME_ELAPSED, query);
		long start = System.nanoTime();
		for (int i = 0; i < BLOCK; i++) frame(round * BLOCK + i, update);
		cpu[round] = (System.nanoTime() - start) / BLOCK;
		glEndQuery(GL_TIME_ELAPSED);
		gpu[round] = glGetQueryObjectui64(query, GL_QUERY_RESULT) / BLOCK;
		if (glGetError() != GL_NO_ERROR || gpu[round] <= 0) throw new AssertionError("Invalid GL timing");
	}

	private void report(String mode, boolean update) {
		Arrays.sort(gpu);
		Arrays.sort(cpu);
		System.out.printf(Locale.ROOT, "%s actors=%d %s gpu_us=%.3f/%.3f cpu_submit_us=%.3f/%.3f%n",
				mode, actors.length, update ? "animated" : "draw-only",
				gpu[ROUNDS/2]/1e3, gpu[ROUNDS*95/100]/1e3, cpu[ROUNDS/2]/1e3, cpu[ROUNDS*95/100]/1e3);
	}

	private static void compare(OpenModel asset, ActorMesh uniform, ActorMesh storage, int side) {
		var a = new PaletteBench(uniform, asset, side);
		var b = new PaletteBench(storage, asset, side);
		int query = glGenQueries();
		try {
			var first = BufferUtils.createByteBuffer(WIDTH * HEIGHT * 4);
			var second = BufferUtils.createByteBuffer(first.capacity());
			for (int t : new int[]{0, 47, 114, 164}) {
				a.frame(t, true);
				glReadPixels(0,0,WIDTH,HEIGHT,GL_RGBA,GL_UNSIGNED_BYTE,first);
				b.frame(t, true);
				glReadPixels(0,0,WIDTH,HEIGHT,GL_RGBA,GL_UNSIGNED_BYTE,second);
				if (!first.equals(second)) throw new AssertionError("Different pixels at " + t);
				int pixels = 0;
				for (int i = 3; i < first.capacity(); i += 4) if (first.get(i) != 0) pixels++;
				if (pixels < 2000) throw new AssertionError("Missing actor");
			}
			System.out.println("RGBA_MATCH actors=" + side * side + " frames=4");
			for (boolean update : new boolean[]{true, false}) {
				for (int i = 0; i < 384; i++) {
					a.frame(i, update);
					b.frame(i, update);
				}
				for (int r = 0; r < ROUNDS; r++) {
					((r & 1) == 0 ? a : b).measure(r, query, update);
					((r & 1) == 0 ? b : a).measure(r, query, update);
				}
				a.report("UBO", update);
				b.report("SSBO", update);
			}
		} finally {
			glDeleteQueries(query);
			for (var actor : a.actors) actor.close();
			for (var actor : b.actors) actor.close();
		}
	}

	public static void main(String[] args) throws Exception {
		var asset = new OpenModel(Path.of(args[0]));
		if (!glfwInit()) throw new IllegalStateException("GLFW unavailable");
		try {
			glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
			glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 4);
			glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3);
			glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE);
			long window = glfwCreateWindow(WIDTH,HEIGHT,"Palette A/B",0,0);
			if (window == 0) throw new IllegalStateException("OpenGL 4.3 required");
			glfwMakeContextCurrent(window);
			GL.createCapabilities();
			System.out.println(glGetString(GL_RENDERER) + " / " + glGetString(GL_VERSION));
			glViewport(0,0,WIDTH,HEIGHT);
			glEnable(GL_DEPTH_TEST);
			try (var uniform = new ActorMesh(asset.data(), ActorMesh.Palette.UNIFORM);
					var storage = new ActorMesh(asset.data(), ActorMesh.Palette.STORAGE)) {
				compare(asset, uniform, storage, 1);
				compare(asset, uniform, storage, 4);
			}
		} finally {
			glfwTerminate();
		}
	}
}
