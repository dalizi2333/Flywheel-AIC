package dev.engine_room.flywheel.render.gl;

import static org.lwjgl.opengl.GL43C.*;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import dev.engine_room.flywheel.api.render.ModelData;
import dev.engine_room.flywheel.api.render.Renderer;

import dev.engine_room.flywheel.backend.pose.GpuPose;

/**
 * One rigid-bone cutout actor in an application-owned OpenGL 4.3 context.
 * The host owns the framebuffer, viewport, depth and blending state. Rebind the
 * program, VAO, UBO slot 0 or SSBO slot 5 and texture units 0–2 before drawing another pass.
 */
public final class ActorMesh implements Renderer.Model {
	private static final String VERTEX = """
			#version 430 core
			layout(location=0) in vec3 point;
			layout(location=1) in vec2 uv;
			layout(location=2) in uint meta;
			layout(location=3) in vec3 normal;
			struct Pose { mat4 model; vec4 nx, ny, nz; uvec4 info; };
			#ifdef STORAGE
			layout(std140, binding=5) readonly buffer Palette { Pose poses[]; };
			layout(location=7) uniform int poseBase;
			#else
			layout(std140, binding=0) uniform Palette { Pose poses[128]; };
			#endif
			layout(location=0) uniform mat4 viewProjection;
			layout(location=4) uniform int socketBone;
			layout(location=5) uniform mat4 socketMatrix;
			layout(location=6) uniform bool useVisibility;
			out vec2 tex;
			out float shade;
			out vec3 actorNormal;
			out vec3 litPosition;
			out vec3 litNormal;
			out vec3 restPoint;
			out vec3 restNormal;
			void main() {
			    restPoint = point;
			    restNormal = normal;
			    int index = socketBone < 0 ? int(meta & 65535u) : socketBone;
			    #ifdef STORAGE
			    index += poseBase;
			    #endif
			    Pose p = poses[index];
			    if (useVisibility && p.info.z == 0u) {
			        gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
			        tex = vec2(0);
			        shade = 0.0;
			        actorNormal = vec3(0,0,1);
			        litPosition = vec3(0);
			        litNormal = vec3(0,0,1);
			        return;
			    }
			    vec4 pos = vec4(point, 1.0);
			    vec3 dir = normal;
			    if (socketBone >= 0) {
			        pos = socketMatrix * pos;
			        dir = mat3(socketMatrix) * dir;
			    }
			    vec4 posed = p.model * pos;
			    gl_Position = viewProjection * posed;
			    vec3 n = normalize(mat3(p.nx.xyz,p.ny.xyz,p.nz.xyz) * dir);
			    actorNormal = n;
			    // Undo Stage's orthographic projection scale, retaining yaw and X mirroring.
			    // The shared lighting convention points +Z towards the viewer.
			    mat3 rows = transpose(mat3(viewProjection));
			    mat3 basis = transpose(mat3(normalize(rows[0]), normalize(rows[1]), -normalize(rows[2])));
			    litPosition = basis * posed.xyz;
			    litNormal = basis * n;
			    shade = 0.69 + 0.39 * max(0.0, dot(n, normalize(vec3(-0.3,0.55,-0.83))));
			    tex = uv;
			}
			""";
	private static final String FRAGMENT = """
			#version 430 core
			layout(binding=0) uniform sampler2D atlas;
			in vec2 tex;
			in float shade;
			out vec4 color;
			void main() {
			    vec4 pixel = texture(atlas, tex);
			    if (pixel.a < 0.5) discard;
			    color = vec4(pixel.rgb * shade, 1.0);
			}
			""";

	public enum Palette { UNIFORM, STORAGE }
	private final Palette path;
	private int program, vao, vbo, texture, normal, specular;
	private final Material shared;

	/** A host can share and replace one linked material across actors and attachments on the GL thread. */
	public static final class Material implements Renderer, AutoCloseable {
		private final Palette path = defaultPalette();
		private int handle;
		private int hasMaps, direction, radiance, ambient, enabled;
		private boolean closed;

		public void replace(String fragment) {
			if (closed) throw new IllegalStateException("Closed material");
			int next = link(path, fragment == null ? FRAGMENT : fragment);
			hasMaps = glGetUniformLocation(next, "hasMaterialMaps");
			direction = glGetUniformLocation(next, "lightDirection");
			radiance = glGetUniformLocation(next, "lightRadiance");
			ambient = glGetUniformLocation(next, "ambientIntensity");
			enabled = glGetUniformLocation(next, "pbrEnabled");
			glProgramUniform1i(next, glGetUniformLocation(next, "normalAtlas"), 1);
			glProgramUniform1i(next, glGetUniformLocation(next, "specularAtlas"), 2);
			release(handle);
			handle = next;
		}

		/** Set screen-space light direction (+Y up, +Z towards viewer) and linear RGB before drawing. */
		public void lighting(float x, float y, float z, float red, float green, float blue, float ambient, boolean pbr) {
			if (closed) throw new IllegalStateException("Closed material");
			if (handle == 0) return;
			if (direction >= 0) glProgramUniform3f(handle, direction, x, y, z);
			if (radiance >= 0) glProgramUniform3f(handle, radiance, red, green, blue);
			if (this.ambient >= 0) glProgramUniform1f(handle, this.ambient, ambient);
			if (enabled >= 0) glProgramUniform1i(handle, enabled, pbr ? 1 : 0);
		}

		@Override public ActorMesh upload(ModelData data) {
			if (handle == 0) replace(null);
			return new ActorMesh(data, path, this);
		}

		@Override public void close() {
			release(handle);
			handle = 0;
			closed = true;
		}
	}
	private final int count;
	private final ByteBuffer skeleton;
	private final ByteBuffer constraints;
	private int active;

	public ActorMesh(ModelData data) {
		this(data, defaultPalette());
	}

	private static Palette defaultPalette() {
		return switch (System.getProperty("aic.palette", "auto")) {
			case "auto" -> glGetInteger(GL_MAX_VERTEX_SHADER_STORAGE_BLOCKS) > 0 ? Palette.STORAGE : Palette.UNIFORM;
			case "ssbo" -> Palette.STORAGE;
			case "ubo" -> Palette.UNIFORM;
			default -> throw new IllegalArgumentException("Expected aic.palette=auto, ssbo or ubo");
		};
	}

	public ActorMesh(ModelData data, Palette path) {
		this(data, path, null);
	}

	private ActorMesh(ModelData data, Palette path, Material shared) {
		this.shared = shared;
		this.path = java.util.Objects.requireNonNull(path);
		if (path == Palette.STORAGE && glGetInteger(GL_MAX_VERTEX_SHADER_STORAGE_BLOCKS) < 1)
			throw new IllegalStateException("Storage palettes require vertex shader storage buffers");
		if (path == Palette.UNIFORM && data.skeleton().remaining() / ModelData.BONE_BYTES > GpuPose.MAX_BONES)
			throw new IllegalArgumentException("The uniform palette supports up to 128 bones. Select SSBO.");
		var triangles = data.triangles();
		count = triangles.remaining() / ModelData.VERTEX_BYTES;
		skeleton = ByteBuffer.allocateDirect(data.skeleton().remaining()).order(ByteOrder.nativeOrder());
		skeleton.put(data.skeleton().duplicate()).flip();
		constraints = data.constraints() == null ? null : ByteBuffer.allocateDirect(data.constraints().remaining())
				.order(ByteOrder.nativeOrder()).put(data.constraints().duplicate()).flip();
		try {
			if (shared == null) program = link(path, FRAGMENT);
			vao = glGenVertexArrays();
			glBindVertexArray(vao);
			vbo = glGenBuffers();
			glBindBuffer(GL_ARRAY_BUFFER, vbo);
			glBufferData(GL_ARRAY_BUFFER, triangles, GL_STATIC_DRAW);
			attribute(0, 3, 0);
			attribute(1, 2, 3);
			glEnableVertexAttribArray(2);
			glVertexAttribIPointer(2, 1, GL_UNSIGNED_INT, ModelData.VERTEX_BYTES, 32L);
			attribute(3, 3, 5);
			glBindVertexArray(0);
			glBindBuffer(GL_ARRAY_BUFFER, 0);
			glActiveTexture(GL_TEXTURE0);
			if (shared != null && data.hasMaterialMaps()) {
				normal = glGenTextures();
				uploadAtlas(normal, data, data.normal());
				specular = glGenTextures();
				uploadAtlas(specular, data, data.specular());
			}
			texture = glGenTextures();
			uploadAtlas(texture, data, data.rgba());
		} catch (RuntimeException | Error e) {
			close();
			throw e;
		}
	}

	private static void uploadAtlas(int name, ModelData data, ByteBuffer pixels) {
		glBindTexture(GL_TEXTURE_2D, name);
		glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
		glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
		glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
		glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
		glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, data.width(), data.height(), 0, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
	}

	private static int link(Palette path, String fragment) {
		int program = glCreateProgram();
		try {
			attach(program, GL_VERTEX_SHADER, path == Palette.STORAGE
					? VERTEX.replace("#version 430 core", "#version 430 core\n#define STORAGE") : VERTEX);
			attach(program, GL_FRAGMENT_SHADER, fragment);
			glLinkProgram(program);
			if (glGetProgrami(program, GL_LINK_STATUS) == GL_FALSE)
				throw new IllegalStateException(glGetProgramInfoLog(program));
			return program;
		} catch (RuntimeException | Error failure) {
			glDeleteProgram(program);
			throw failure;
		}
	}

	private static void release(int handle) {
		if (handle == 0) return;
		if (glGetInteger(GL_CURRENT_PROGRAM) == handle) glUseProgram(0);
		glDeleteProgram(handle);
	}

	private static void attach(int program, int type, String source) {
		int shader = glCreateShader(type);
		try {
			glShaderSource(shader, source);
			glCompileShader(shader);
			if (glGetShaderi(shader, GL_COMPILE_STATUS) == GL_FALSE)
				throw new IllegalStateException(glGetShaderInfoLog(shader));
			glAttachShader(program, shader);
		} finally {
			glDeleteShader(shader);
		}
	}

	private static void attribute(int index, int width, int offset) {
		glEnableVertexAttribArray(index);
		glVertexAttribPointer(index, width, GL_FLOAT, false, ModelData.VERTEX_BYTES, offset * 4L);
	}

	@Override
	public Renderer.Instance instantiate() {
		return instantiate(false);
	}

	/** Use 64-byte scale/visibility locals when scaled, otherwise 48-byte rigid locals. */
	public Renderer.Instance instantiate(boolean scaled) {
		if (vao == 0) throw new IllegalStateException("Model is closed");
		var instance = new Actor(scaled);
		active++;
		return instance;
	}

	private final class Actor implements Renderer.Instance {
		private final GpuPose pose;
		private final boolean scaled;

		private Actor(boolean scaled) {
			this.scaled = scaled;
			pose = constraints != null ? GpuPose.constrained(skeleton, constraints, scaled, path == Palette.STORAGE)
					: path == Palette.STORAGE ? GpuPose.storage(skeleton, scaled)
					: scaled ? GpuPose.scaled(skeleton, 1) : new GpuPose(skeleton);
		}
		private int palette;

		@Override
		public void update(ByteBuffer locals, float seconds, boolean reset) {
			update(locals, seconds, reset, true);
		}

		@Override
		public void update(ByteBuffer locals, float seconds, boolean reset, boolean physicsActive) {
			update(locals, seconds, reset, physicsActive, 0);
		}

		@Override
		public void update(ByteBuffer locals, float seconds, boolean reset, boolean physicsActive, float yawRadians) {
			if (palette == -1) throw new IllegalStateException("Actor is closed");
			palette = constraints == null ? pose.solve(locals, seconds, 0, 0, 0, yawRadians, reset || !physicsActive)
					: pose.solveConstrained(locals, seconds, 0, 0, 0, yawRadians, reset, physicsActive, true);
		}

		@Override
		public void draw(float[] viewProjection) {
			submit(palette, scaled, 0, -1, null, viewProjection);
		}

		@Override
		public void drawAttached(Renderer.Model prop, int bone, float[] socket, float[] viewProjection) {
			if (!(prop instanceof ActorMesh mesh) || mesh.path != path || bone < 0 || bone >= skeleton.remaining() / ModelData.BONE_BYTES
					|| socket.length != 16) throw new IllegalArgumentException("Invalid attachment");
			mesh.submit(palette, scaled, 0, bone, socket, viewProjection);
		}

		@Override
		public void close() {
			if (palette == -1) return;
			pose.close();
			palette = -1;
			active--;
		}
	}

	/**
	 * Draw one slot of a borrowed GpuPose result for this skeleton. The caller owns the
	 * solver and must supply a live slot with the same palette and visibility modes.
	 * Storage palettes use shader indexing because compact offsets may not meet range alignment.
	 */
	public void drawPalette(int palette, int slot, boolean scaled, float[] viewProjection) {
		if (slot < 0 || slot >= GpuPose.MAX_INSTANCES) throw new IllegalArgumentException("Invalid palette slot");
		submit(palette, scaled, slot, -1, null, viewProjection);
	}

	private void submit(int palette, boolean scaled, int slot, int bone, float[] socket, float[] viewProjection) {
		int linked = shared == null ? program : shared.handle;
		if (vao == 0 || linked == 0 || palette == 0 || palette == -1) throw new IllegalStateException("No live pose or mesh");
		if (viewProjection.length != 16) throw new IllegalArgumentException("Expected 4x4 matrix");
		glUseProgram(linked);
		glUniformMatrix4fv(0, false, viewProjection);
		glUniform1i(4, bone);
		glUniform1i(6, scaled ? 1 : 0);
		if (bone >= 0) glUniformMatrix4fv(5, false, socket);
		if (path == Palette.STORAGE) {
			glUniform1i(7, slot * (skeleton.remaining() / ModelData.BONE_BYTES));
			glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 5, palette);
		} else {
			glBindBufferRange(GL_UNIFORM_BUFFER, 0, palette, (long) slot * GpuPose.PALETTE_BYTES, GpuPose.PALETTE_BYTES);
		}
		if (shared != null && shared.hasMaps >= 0) {
			glUniform1i(shared.hasMaps, normal != 0 ? 1 : 0);
			if (normal != 0) {
				glActiveTexture(GL_TEXTURE1);
				glBindTexture(GL_TEXTURE_2D, normal);
				glActiveTexture(GL_TEXTURE2);
				glBindTexture(GL_TEXTURE_2D, specular);
			}
		}
		glActiveTexture(GL_TEXTURE0);
		glBindTexture(GL_TEXTURE_2D, texture);
		glBindVertexArray(vao);
		glDrawArrays(GL_TRIANGLES, 0, count);
	}

	@Override
	public void close() {
		if (active != 0) throw new IllegalStateException("Close the model instances first");
		glDeleteTextures(texture);
		glDeleteTextures(normal);
		glDeleteTextures(specular);
		glDeleteBuffers(vbo);
		glDeleteVertexArrays(vao);
		// A deleted current program remains bound only until the next glUseProgram.
		// A subsequent compute pass must not try to restore its invalidated name.
		release(program);
		texture = normal = specular = vbo = vao = program = 0;
	}
}
