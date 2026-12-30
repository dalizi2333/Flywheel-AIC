package dev.engine_room.flywheel.stage;

import static org.lwjgl.opengl.GL43C.*;

import java.io.IOException;
import java.nio.file.Path;

/** The filter receives top-left coordinates from both CPU and framebuffer-backed overlays. */
final class UiShader implements AutoCloseable {
	private static final String FILE = "shaders/ui.glsl";
	private static final String HEADER = """
			#version 430 core
			layout(binding=0) uniform sampler2D uiTexture;
			uniform vec2 resolution;
			uniform float seconds;
			uniform int mode;
			uniform float strength;
			uniform bool stageUiBottomUp;
			in vec2 uv;
			layout(location=0) out vec4 uiOutput;

			vec4 straightColor(vec4 c) {
			    return vec4(c.rgb / max(c.a, 1e-6), c.a);
			}
			vec2 stageUiCoordinate(vec2 coord) {
			    return stageUiBottomUp ? vec2(coord.x, 1.0 - coord.y) : coord;
			}
			vec4 sampleUi(vec2 coord) {
			    return straightColor(textureLod(uiTexture, stageUiCoordinate(coord), 0.0));
			}
			#line 1 1
			""";
	private static final String MAIN = """

			#line 1 0
			void main() {
			    vec4 src = texture(uiTexture, stageUiCoordinate(uv));
			    if (src.a <= 0.0) { uiOutput = vec4(0); return; }
			    vec3 rgb = straightColor(src).rgb;
			    vec3 fx = filterUi(rgb, uv);
			    if (any(isnan(fx)) || any(isinf(fx))) fx = rgb;
			    uiOutput = vec4(mix(rgb, clamp(fx, 0.0, 1.0), strength) * src.a, src.a);
			}
			""";

	private final Path root;
	private int program, modeLocation, timeLocation, strengthLocation, resolutionLocation, orientationLocation;

	UiShader(Path root) { this.root = root; }
	boolean active() { return program != 0; }

	String reload() {
		int candidate = 0;
		try {
			String source = StageProgram.source(root, FILE);
			if (source == null) {
				close();
				return null;
			}
			candidate = StageProgram.link(Screen.VERTEX, HEADER + source + MAIN);
			resolutionLocation = glGetUniformLocation(candidate, "resolution");
			modeLocation = glGetUniformLocation(candidate, "mode");
			strengthLocation = glGetUniformLocation(candidate, "strength");
			timeLocation = glGetUniformLocation(candidate, "seconds");
			orientationLocation = glGetUniformLocation(candidate, "stageUiBottomUp");
			close();
			program = candidate;
			candidate = 0;
			return null;
		} catch (IOException | RuntimeException failure) {
			return FILE + ": " + failure.getMessage();
		} finally {
			if (candidate != 0) glDeleteProgram(candidate);
		}
	}

	void bind(int mode, float strength, float seconds, int width, int height, boolean bottomUp) {
		glUseProgram(program);
		glUniform2f(resolutionLocation, width, height);
		glUniform1i(modeLocation, mode);
		glUniform1f(strengthLocation, strength);
		glUniform1f(timeLocation, seconds);
		glUniform1i(orientationLocation, bottomUp ? 1 : 0);
	}

	@Override public void close() {
		if (program != 0) {
			if (glGetInteger(GL_CURRENT_PROGRAM) == program) glUseProgram(0);
			glDeleteProgram(program);
			program = 0;
		}
	}
}
