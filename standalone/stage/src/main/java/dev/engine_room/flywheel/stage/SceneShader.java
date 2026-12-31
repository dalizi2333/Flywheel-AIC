package dev.engine_room.flywheel.stage;

import static org.lwjgl.opengl.GL43C.GL_ACTIVE_TEXTURE;
import static org.lwjgl.opengl.GL43C.GL_ARRAY_SIZE;
import static org.lwjgl.opengl.GL43C.GL_BLEND;
import static org.lwjgl.opengl.GL43C.GL_CLAMP_TO_EDGE;
import static org.lwjgl.opengl.GL43C.GL_COLOR_ATTACHMENT0;
import static org.lwjgl.opengl.GL43C.GL_COLOR_BUFFER_BIT;
import static org.lwjgl.opengl.GL43C.GL_CULL_FACE;
import static org.lwjgl.opengl.GL43C.GL_CURRENT_PROGRAM;
import static org.lwjgl.opengl.GL43C.GL_DEPTH_ATTACHMENT;
import static org.lwjgl.opengl.GL43C.GL_DEPTH_COMPONENT24;
import static org.lwjgl.opengl.GL43C.GL_DEPTH_TEST;
import static org.lwjgl.opengl.GL43C.GL_DRAW_FRAMEBUFFER;
import static org.lwjgl.opengl.GL43C.GL_DRAW_FRAMEBUFFER_BINDING;
import static org.lwjgl.opengl.GL43C.GL_FLOAT;
import static org.lwjgl.opengl.GL43C.GL_FLOAT_VEC2;
import static org.lwjgl.opengl.GL43C.GL_FRAMEBUFFER_COMPLETE;
import static org.lwjgl.opengl.GL43C.GL_MAX_TEXTURE_SIZE;
import static org.lwjgl.opengl.GL43C.GL_NEAREST;
import static org.lwjgl.opengl.GL43C.GL_READ_FRAMEBUFFER;
import static org.lwjgl.opengl.GL43C.GL_READ_FRAMEBUFFER_BINDING;
import static org.lwjgl.opengl.GL43C.GL_RGBA8;
import static org.lwjgl.opengl.GL43C.GL_SAMPLER_2D;
import static org.lwjgl.opengl.GL43C.GL_SAMPLER_BINDING;
import static org.lwjgl.opengl.GL43C.GL_SCISSOR_TEST;
import static org.lwjgl.opengl.GL43C.GL_TEXTURE0;
import static org.lwjgl.opengl.GL43C.GL_TEXTURE1;
import static org.lwjgl.opengl.GL43C.GL_TEXTURE_2D;
import static org.lwjgl.opengl.GL43C.GL_TEXTURE_BINDING_2D;
import static org.lwjgl.opengl.GL43C.GL_TEXTURE_MAG_FILTER;
import static org.lwjgl.opengl.GL43C.GL_TEXTURE_MIN_FILTER;
import static org.lwjgl.opengl.GL43C.GL_TEXTURE_WRAP_S;
import static org.lwjgl.opengl.GL43C.GL_TEXTURE_WRAP_T;
import static org.lwjgl.opengl.GL43C.GL_TRIANGLES;
import static org.lwjgl.opengl.GL43C.GL_TYPE;
import static org.lwjgl.opengl.GL43C.GL_UNIFORM;
import static org.lwjgl.opengl.GL43C.GL_VERTEX_ARRAY_BINDING;
import static org.lwjgl.opengl.GL43C.GL_VIEWPORT;
import static org.lwjgl.opengl.GL43C.glActiveTexture;
import static org.lwjgl.opengl.GL43C.glBindFramebuffer;
import static org.lwjgl.opengl.GL43C.glBindSampler;
import static org.lwjgl.opengl.GL43C.glBindTexture;
import static org.lwjgl.opengl.GL43C.glBindVertexArray;
import static org.lwjgl.opengl.GL43C.glBlitFramebuffer;
import static org.lwjgl.opengl.GL43C.glCheckFramebufferStatus;
import static org.lwjgl.opengl.GL43C.glDeleteFramebuffers;
import static org.lwjgl.opengl.GL43C.glDeleteProgram;
import static org.lwjgl.opengl.GL43C.glDeleteTextures;
import static org.lwjgl.opengl.GL43C.glDeleteVertexArrays;
import static org.lwjgl.opengl.GL43C.glDisable;
import static org.lwjgl.opengl.GL43C.glDrawArrays;
import static org.lwjgl.opengl.GL43C.glEnable;
import static org.lwjgl.opengl.GL43C.glFramebufferTexture2D;
import static org.lwjgl.opengl.GL43C.glGenFramebuffers;
import static org.lwjgl.opengl.GL43C.glGenTextures;
import static org.lwjgl.opengl.GL43C.glGenVertexArrays;
import static org.lwjgl.opengl.GL43C.glGetInteger;
import static org.lwjgl.opengl.GL43C.glGetIntegerv;
import static org.lwjgl.opengl.GL43C.glGetProgramResourceIndex;
import static org.lwjgl.opengl.GL43C.glGetProgramResourceiv;
import static org.lwjgl.opengl.GL43C.glGetUniformLocation;
import static org.lwjgl.opengl.GL43C.glIsEnabled;
import static org.lwjgl.opengl.GL43C.glProgramUniform1i;
import static org.lwjgl.opengl.GL43C.glTexParameteri;
import static org.lwjgl.opengl.GL43C.glTexStorage2D;
import static org.lwjgl.opengl.GL43C.glUniform1f;
import static org.lwjgl.opengl.GL43C.glUniform2f;
import static org.lwjgl.opengl.GL43C.glUseProgram;
import static org.lwjgl.opengl.GL43C.glViewport;

import java.io.IOException;
import java.nio.file.Path;

/** One optional project-owned fullscreen pass. All GL work runs on the Stage context thread. */
final class SceneShader implements AutoCloseable {
	private static final String FILE = "shaders/scene.frag";
	private static final String VERTEX = """
			#version 430 core
			out vec2 uv;
			void main() {
			    uv = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
			    gl_Position = vec4(uv * 2.0 - 1.0, 0.0, 1.0);
			}
			""";

	private final Path root;
	private final int[] viewport = new int[4];
	private int program, vao, resolution, seconds;
	private int destination;
	private Target target;
	private boolean capturing;

	SceneShader(Path projectRoot) {
		root = projectRoot;
	}

	boolean active() {
		return program != 0;
	}

	/** Call between frames, including once after opening the project. Null means success. */
	String reload() {
		if (capturing) throw new IllegalStateException("Reload between scene passes");
		int candidate = 0;
		try {
			String source = StageProgram.source(root, FILE);
			if (source == null) {
				close();
				return null;
			}
			candidate = StageProgram.link(VERTEX, source);

			// Validate the new interface before retiring a working program or changing its locations.
			int size = uniform(candidate, "resolution", GL_FLOAT_VEC2);
			int time = uniform(candidate, "seconds", GL_FLOAT);
			glProgramUniform1i(candidate, uniform(candidate, "sceneColor", GL_SAMPLER_2D), 0);
			glProgramUniform1i(candidate, uniform(candidate, "sceneDepth", GL_SAMPLER_2D), 1);
			if (vao == 0) vao = glGenVertexArrays();
			if (active()) glDeleteProgram(program);
			program = candidate;
			candidate = 0;
			resolution = size;
			seconds = time;
			return null;
		} catch (IOException | RuntimeException failure) {
			return FILE + ": " + failure.getMessage();
		} finally {
			if (candidate != 0) glDeleteProgram(candidate);
		}
	}

	private static int uniform(int program, String name, int type) {
		int location = glGetUniformLocation(program, name);
		if (location != -1) {
			int index = glGetProgramResourceIndex(program, GL_UNIFORM, name);
			int[] info = new int[2];
			glGetProgramResourceiv(program, GL_UNIFORM, index, new int[]{GL_TYPE, GL_ARRAY_SIZE}, null, info);
			if (info[0] != type || info[1] != 1) throw new IllegalArgumentException("Wrong uniform type for " + name);
		}
		return location;
	}

	/** The host clears depth and draws its background and actors after begin(). */
	void begin(int width, int height) {
		begin(width, height, false);
	}

	void begin(int width, int height, boolean scaleOnly) {
		if (capturing) throw new IllegalStateException("Already capturing the scene");
		if (width <= 0 || height <= 0) return;
		if (!active() && !scaleOnly) {
			if (target != null) { target.close(); target = null; }
			return;
		}
		destination = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
		glGetIntegerv(GL_VIEWPORT, viewport);
		if (target == null || target.width != width || target.height != height) {
			try {
				Target next = Target.create(width, height);
				if (target != null) target.close();
				target = next;
			} catch (RuntimeException failure) {
				glBindFramebuffer(GL_DRAW_FRAMEBUFFER, destination);
				throw failure;
			}
		}
		glBindFramebuffer(GL_DRAW_FRAMEBUFFER, target.framebuffer);
		glViewport(0, 0, width, height);
		capturing = true;
	}

	private void restoreDestination() {
		glBindFramebuffer(GL_DRAW_FRAMEBUFFER, destination);
		glViewport(viewport[0], viewport[1], viewport[2], viewport[3]);
		capturing = false;
	}

	/** Resolve only the scene. The UI overlay draws on the original target afterwards. */
	void end(float time) {
		if (!capturing) return;
		restoreDestination();
		if (!active()) {
			// A project may pin a smaller scene resolution without a custom post-process.
			int read = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
			try {
				glBindFramebuffer(GL_READ_FRAMEBUFFER,target.framebuffer);
				glBlitFramebuffer(0,0,target.width,target.height,viewport[0],viewport[1],
						viewport[0]+viewport[2],viewport[1]+viewport[3],GL_COLOR_BUFFER_BIT,GL_NEAREST);
			} finally { glBindFramebuffer(GL_READ_FRAMEBUFFER,read); }
			return;
		}
		int previousProgram = glGetInteger(GL_CURRENT_PROGRAM);
		int previousVao = glGetInteger(GL_VERTEX_ARRAY_BINDING);
		int unit = glGetInteger(GL_ACTIVE_TEXTURE);
		boolean depth = glIsEnabled(GL_DEPTH_TEST);
		boolean blend = glIsEnabled(GL_BLEND);
		boolean cull = glIsEnabled(GL_CULL_FACE);
		boolean scissor = glIsEnabled(GL_SCISSOR_TEST);
		glActiveTexture(GL_TEXTURE0);
		int colorTexture = glGetInteger(GL_TEXTURE_BINDING_2D);
		int colorSampler = glGetInteger(GL_SAMPLER_BINDING);
		glActiveTexture(GL_TEXTURE1);
		int depthTexture = glGetInteger(GL_TEXTURE_BINDING_2D);
		int depthSampler = glGetInteger(GL_SAMPLER_BINDING);
		try {
			glDisable(GL_DEPTH_TEST);
			glDisable(GL_BLEND);
			glDisable(GL_CULL_FACE);
			glDisable(GL_SCISSOR_TEST);
			glBindSampler(1, 0);
			glBindTexture(GL_TEXTURE_2D, target.depth);
			glActiveTexture(GL_TEXTURE0);
			glBindSampler(0, 0);
			glBindTexture(GL_TEXTURE_2D, target.color);
			glUseProgram(program);
			glUniform2f(resolution, target.width, target.height);
			glUniform1f(seconds, time);
			glBindVertexArray(vao);
			glDrawArrays(GL_TRIANGLES, 0, 3);
		} finally {
			glBindVertexArray(previousVao);
			glUseProgram(previousProgram);
			glActiveTexture(GL_TEXTURE0);
			glBindTexture(GL_TEXTURE_2D, colorTexture);
			glBindSampler(0, colorSampler);
			glActiveTexture(GL_TEXTURE1);
			glBindTexture(GL_TEXTURE_2D, depthTexture);
			glBindSampler(1, depthSampler);
			glActiveTexture(unit);
			if (depth) glEnable(GL_DEPTH_TEST);
			if (blend) glEnable(GL_BLEND);
			if (cull) glEnable(GL_CULL_FACE);
			if (scissor) glEnable(GL_SCISSOR_TEST);
		}
	}

	@Override
	public void close() {
		if (capturing) restoreDestination();
		if (target != null) target.close();
		if (vao != 0) glDeleteVertexArrays(vao);
		if (active()) glDeleteProgram(program);
		target = null;
		program = vao = 0;
	}

	private record Target(int width, int height, int framebuffer, int color, int depth) implements AutoCloseable {
		static Target create(int width, int height) {
			if (Math.max(width, height) > glGetInteger(GL_MAX_TEXTURE_SIZE))
				throw new IllegalArgumentException("Scene exceeds the maximum texture size");
			int texture = glGetInteger(GL_TEXTURE_BINDING_2D);
			Target t = new Target(width, height, glGenFramebuffers(), glGenTextures(), glGenTextures());
			try {
				glBindFramebuffer(GL_DRAW_FRAMEBUFFER, t.framebuffer);
				t.attach(t.color, GL_COLOR_ATTACHMENT0, GL_RGBA8);
				t.attach(t.depth, GL_DEPTH_ATTACHMENT, GL_DEPTH_COMPONENT24);
				int status = glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER);
				if (status != GL_FRAMEBUFFER_COMPLETE)
					throw new IllegalStateException("Scene framebuffer status 0x" + Integer.toHexString(status));
				return t;
			} catch (RuntimeException failure) {
				t.close();
				throw failure;
			} finally {
				glBindTexture(GL_TEXTURE_2D, texture);
			}
		}

		private void attach(int texture, int attachment, int format) {
			glBindTexture(GL_TEXTURE_2D, texture);
			glTexStorage2D(GL_TEXTURE_2D, 1, format, width, height);
			glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
			glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
			glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
			glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
			glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER, attachment, GL_TEXTURE_2D, texture, 0);
		}

		@Override
		public void close() {
			glDeleteFramebuffers(framebuffer);
			glDeleteTextures(color);
			glDeleteTextures(depth);
		}
	}
}
