package dev.flywheelui.gl;

import static org.lwjgl.opengl.GL43C.GL_COMPILE_STATUS;
import static org.lwjgl.opengl.GL43C.GL_FALSE;
import static org.lwjgl.opengl.GL43C.GL_FRAGMENT_SHADER;
import static org.lwjgl.opengl.GL43C.GL_LINK_STATUS;
import static org.lwjgl.opengl.GL43C.GL_VERTEX_SHADER;
import static org.lwjgl.opengl.GL43C.glAttachShader;
import static org.lwjgl.opengl.GL43C.glCompileShader;
import static org.lwjgl.opengl.GL43C.glCreateProgram;
import static org.lwjgl.opengl.GL43C.glCreateShader;
import static org.lwjgl.opengl.GL43C.glDeleteProgram;
import static org.lwjgl.opengl.GL43C.glDeleteShader;
import static org.lwjgl.opengl.GL43C.glDetachShader;
import static org.lwjgl.opengl.GL43C.glGetProgramInfoLog;
import static org.lwjgl.opengl.GL43C.glGetProgrami;
import static org.lwjgl.opengl.GL43C.glGetShaderInfoLog;
import static org.lwjgl.opengl.GL43C.glGetShaderi;
import static org.lwjgl.opengl.GL43C.glLinkProgram;
import static org.lwjgl.opengl.GL43C.glShaderSource;

final class BoxProgram {
	private static final String VERTEX = """
			#version 430 core
			uniform vec3 target; // physical extent, scale
			layout(location = 0) in vec4 box;
			layout(location = 1) in vec2 corner;
			layout(location = 2) in uint argb;
			#ifdef PAGE
			uniform vec3 transformX, transformY;
			layout(location = 3) in vec4 clip;
			layout(location = 4) in ivec2 mask;
			noperspective out vec2 positionPx;
			flat out vec4 clipPx;
			flat out ivec2 maskOrigin;
			#endif

			noperspective out vec2 local;
			flat out vec2 halfSize;
			flat out float radius;
			flat out float exponent;
			flat out vec4 color;

			void main() {
				// Expand the unit quad by half a physical pixel to include the outer AA fringe.
				vec2 unit = vec2(gl_VertexID & 1, gl_VertexID >> 1);
				halfSize = box.zw * target.z * 0.5;
				local = (unit * 2.0 - 1.0) * (halfSize + 0.5);
				vec2 pixel = box.xy * target.z + halfSize + local;
				#ifdef PAGE
				pixel = vec2(dot(transformX, vec3(pixel, 1)), dot(transformY, vec3(pixel, 1)));
				positionPx = pixel;
				clipPx = clip * target.z;
				maskOrigin = mask;
				#endif
				vec2 ndc = pixel * 2.0 / target.xy - 1.0;
				gl_Position = vec4(ndc.x, -ndc.y, 0.0, 1.0);

				radius = corner.x * target.z;
				exponent = corner.y;
				#if __VERSION__ >= 420
				vec4 straight = unpackUnorm4x8(argb).bgra;
				#else
				vec4 straight = vec4((argb >> 16u) & 255u, (argb >> 8u) & 255u, argb & 255u, argb >> 24u) / 255.0;
				#endif
				color = vec4(straight.rgb * straight.a, straight.a);
			}
			""";

	private static final String FRAGMENT = """
			#version 430 core
			noperspective in vec2 local;
			flat in vec2 halfSize;
			flat in float radius;
			flat in float exponent;
			flat in vec4 color;
			layout(location = 0) out vec4 result;
			#ifdef PAGE
			uniform vec3 target;
			uniform sampler2D atlas; // sampler uniforms default to texture unit zero
			noperspective in vec2 positionPx;
			flat in vec4 clipPx;
			flat in ivec2 maskOrigin;
			#endif

			float cornerNorm(vec2 d) {
				// Normalize before exponentiation so large CSS exponents cannot overflow.
				float major = max(d.x, d.y);
				float t = min(d.x, d.y) / max(major, 1e-8);
				if (exponent == 2.0) return major * sqrt(1.0 + t * t);
				if (exponent == 4.0) return major * sqrt(sqrt(1.0 + t * t * t * t));
				return major * pow(1.0 + pow(t, exponent), 1.0 / exponent);
			}

			void main() {
				vec2 edge = abs(local) - halfSize;
				// Exact axis-aligned coverage, including boxes narrower than a pixel.
				vec2 area = clamp(min(2.0 * halfSize, 0.5 - edge), 0.0, 1.0);
				float coverage = area.x * area.y;
				if (radius > 0.0) {
					vec2 d = edge + radius;
					float field = cornerNorm(max(d, 0.0)) - radius + min(max(d.x, d.y), 0.0);
					// This field has the right zero contour, but is not a Euclidean distance.
					float aa = max(fwidth(field), 1e-5);
					if (min(d.x, d.y) > 0.0) {
						coverage = min(coverage, clamp(0.5 - field / aa, 0.0, 1.0));
					}
				}
				#ifdef PAGE
				if (any(lessThan(positionPx, clipPx.xy)) || any(greaterThanEqual(positionPx, clipPx.zw))) discard;
				if (maskOrigin.x == -1 && maskOrigin.y != 0) {
					float thickness = intBitsToFloat(maskOrigin.y) * target.z;
					float inner = max(radius - thickness, 0.0);
					vec2 d = edge + thickness + inner;
					float field = cornerNorm(max(d, 0.0)) - inner + min(max(d.x, d.y), 0.0);
					coverage *= clamp(0.5 + field / max(fwidth(field), 1e-5), 0.0, 1.0);
				}
				if (maskOrigin.x != -1) {
					vec2 p = local + halfSize;
					if (any(lessThan(p, vec2(0))) || any(greaterThanEqual(p, 2.0 * halfSize))) discard;
					if (maskOrigin.x < -1) {
						ivec2 origin = ivec2(-2 - maskOrigin.x, maskOrigin.y);
						result = texelFetch(atlas, origin + ivec2(p), 0) * color * coverage;
						return;
					}
					coverage *= texelFetch(atlas, maskOrigin + ivec2(p), 0).r;
				}
				#endif
				result = color * coverage;
			}
			""";

	private BoxProgram() {
	}

	static int create(boolean page, boolean modern) {
		String header = "#version 430 core";
		String variant = (modern ? header : "#version 330 core") + (page ? "\n#define PAGE" : "");
		int vertex = compile(GL_VERTEX_SHADER, VERTEX.replace(header, variant));
		int fragment = 0;
		int program = 0;
		try {
			fragment = compile(GL_FRAGMENT_SHADER, FRAGMENT.replace(header, variant));
			program = glCreateProgram();
			if (program == 0) {
				throw new IllegalStateException("Could not create UI box program");
			}
			glAttachShader(program, vertex);
			glAttachShader(program, fragment);
			glLinkProgram(program);
			glDetachShader(program, vertex);
			glDetachShader(program, fragment);
			if (glGetProgrami(program, GL_LINK_STATUS) == GL_FALSE) {
				throw new IllegalStateException("UI box program link failed: " + glGetProgramInfoLog(program));
			}
			return program;
		} catch (RuntimeException | Error failure) {
			glDeleteProgram(program);
			throw failure;
		} finally {
			glDeleteShader(vertex);
			glDeleteShader(fragment);
		}
	}

	private static int compile(int type, String source) {
		int shader = glCreateShader(type);
		if (shader == 0) {
			throw new IllegalStateException("Could not create UI box shader");
		}
		try {
			glShaderSource(shader, source);
			glCompileShader(shader);
			if (glGetShaderi(shader, GL_COMPILE_STATUS) == GL_FALSE) {
				String stage = type == GL_VERTEX_SHADER ? "vertex" : "fragment";
				throw new IllegalStateException("UI box " + stage + " compile failed: " + glGetShaderInfoLog(shader));
			}
			return shader;
		} catch (RuntimeException | Error failure) {
			glDeleteShader(shader);
			throw failure;
		}
	}
}
