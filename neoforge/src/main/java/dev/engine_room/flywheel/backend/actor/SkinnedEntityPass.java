package dev.engine_room.flywheel.backend.actor;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.OptionalDouble;
import java.util.OptionalInt;

import org.joml.Matrix3fc;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL;
import org.lwjgl.system.MemoryStack;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.opengl.GlBuffer;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.vertex.VertexFormat;

import dev.engine_room.flywheel.backend.pose.GpuPose;
import dev.engine_room.flywheel.impl.compat.IrisCompat;
import dev.engine_room.flywheel.impl.mixin.neoforge.GlBufferAccessor;
import net.irisshaders.iris.pathways.HandRenderer;
import net.irisshaders.iris.uniforms.CapturedRenderingState;
import net.irisshaders.iris.vertices.ImmediateState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.util.ARGB;

import static org.lwjgl.opengl.GL43C.*;

/**
 * GPU bridge between the Flywheel pose ABI and an active Iris entity pass. Input is a triangle
 * list of position (3f), UV (2f), normal (3f), and bone | partition << 16. The 128-byte palette
 * is borrowed, never mapped back to the CPU. The output is scratch shared across consecutive
 * draws, not a cache of posed actors. Call on the render thread inside the host's entity stage.
 */
public final class SkinnedEntityPass implements AutoCloseable {
	private static final int STRIDE = 56;
	private static final List<String> ATTRIBUTES = List.of("Position", "Color", "UV0", "UV1", "UV2", "Normal",
			"iris_Entity", "mc_midTexCoord", "at_tangent");
	private static final int[] OFFSETS = {0, 12, 16, 24, 28, 32, 36, 44, 52};
	private static final Vector4f WHITE = new Vector4f(1);
	private static final Vector3f ZERO = new Vector3f();
	private static final Matrix4f IDENTITY = new Matrix4f();

	private final int[] oldBindings = new int[3];
	private final long[] starts = new long[3], sizes = new long[3];
	private final long limit;
	private final int maxGroups;
	private final int program;
	private GpuBuffer output;
	private int fallback;
	private int fallbackBytes;
	private boolean closed;

	public SkinnedEntityPass() {
		RenderSystem.assertOnRenderThread();
		if (!supported()) throw new IllegalStateException("Entity skinning needs compute shaders and three SSBO bindings");
		limit = glGetInteger64(GL_MAX_SHADER_STORAGE_BLOCK_SIZE);
		maxGroups = glGetIntegeri(GL_MAX_COMPUTE_WORK_GROUP_COUNT, 0);
		program = compile();
	}

	public static boolean supported() {
		return GpuPose.supported() && glGetInteger(GL_MAX_COMPUTE_SHADER_STORAGE_BLOCKS) >= 3;
	}

	/** Both a shadow render and the main world can submit the same actor in one game frame. */
	public static boolean inWorld() {
		return IrisCompat.isShaderPackInUse() && (IrisCompat.isRenderingShadowPass() || Pack.inWorld());
	}

	/** Only Iris' first-person stage owns a shader-pack arm. Menus and item previews do not. */
	public static boolean inHand() {
		return IrisCompat.isShaderPackInUse() && Pack.inHand();
	}

	/** Capture before Iris restores the host entity ID at the end of EntityRenderDispatcher.submit. */
	public static long entityIds() {
		return IrisCompat.ACTIVE ? Pack.ids() : 0L;
	}

	private static final class Pack {
		static boolean inWorld() {
			// Use the same guards as Iris' RenderPipeline vertex-format substitution.
			// safeToMultiply controls an optional framebuffer optimization, not world rendering.
			return ImmediateState.isRenderingLevel && ImmediateState.renderWithExtendedVertexFormat;
		}

		static boolean inHand() {
			return HandRenderer.INSTANCE.isActive() && inWorld();
		}

		static long ids() {
			var state = CapturedRenderingState.INSTANCE;
			return state.getCurrentRenderedEntity() & 65535L
					| (state.getCurrentRenderedBlockEntity() & 65535L) << 16
					| (state.getCurrentRenderedItem() & 65535L) << 32;
		}
	}

	/** Reject an unrecognized layout before taking ownership of a draw. */
	public static boolean accepts(VertexFormat format) {
		if (format.getVertexSize() != STRIDE || !format.getElementAttributeNames().equals(ATTRIBUTES)) return false;
		for (int i = 0; i < OFFSETS.length; i++)
			if (format.getOffset(format.getElements().get(i)) != OFFSETS[i]) return false;
		return true;
	}

	public boolean fits(int count) {
		return count > 0 && count % 3 == 0 && count * (long) STRIDE <= limit && count / 3 <= maxGroups * 64L;
	}

	public void draw(RenderPipeline pipeline, AbstractTexture texture, long ids, int source, int first, int count,
			int palette, ByteBuffer cpuPalette, Matrix4fc pose, Matrix3fc normal, int tint, int light, int overlay) {
		if (closed || !fits(count) || first < 0 || first % 3 != 0 || source == 0
				|| !accepts(pipeline.getVertexFormat())) throw new IllegalArgumentException("Invalid skinned entity draw");
		long bytes = count * (long) STRIDE;
		if (output == null || output.size() < bytes) {
			var next = RenderSystem.getDevice().createBuffer(() -> "Flywheel posed entity", GpuBuffer.USAGE_VERTEX, bytes);
			if (output != null) output.close();
			output = next;
		}
		expand(source, first, count, palette, cpuPalette, pose, normal, tint, light, overlay, ids);
		emit(pipeline, texture, count);
	}

	private void expand(int source, int first, int count, int palette, ByteBuffer cpuPalette, Matrix4fc pose,
			Matrix3fc normal, int tint, int light, int overlay, long ids) {
		int previousProgram = glGetInteger(GL_CURRENT_PROGRAM);
		int previous = glGetInteger(GL_SHADER_STORAGE_BUFFER_BINDING);
		for (int i = 0; i < oldBindings.length; i++) {
			oldBindings[i] = glGetIntegeri(GL_SHADER_STORAGE_BUFFER_BINDING, i);
			if (oldBindings[i] != 0) {
				starts[i] = glGetInteger64i(GL_SHADER_STORAGE_BUFFER_START, i);
				sizes[i] = glGetInteger64i(GL_SHADER_STORAGE_BUFFER_SIZE, i);
			}
		}
		try (var stack = MemoryStack.stackPush()) {
			if (palette == 0) {
				if (!cpuPalette.isDirect() || !cpuPalette.hasRemaining() || cpuPalette.remaining() % 128 != 0
						|| cpuPalette.remaining() > limit) throw new IllegalArgumentException("Invalid CPU palette");
				if (fallback == 0) fallback = glGenBuffers();
				glBindBuffer(GL_SHADER_STORAGE_BUFFER, fallback);
				if (cpuPalette.remaining() > fallbackBytes) {
					fallbackBytes = cpuPalette.remaining();
					glBufferData(GL_SHADER_STORAGE_BUFFER, fallbackBytes, GL_STREAM_DRAW);
				}
				glBufferSubData(GL_SHADER_STORAGE_BUFFER, 0, cpuPalette);
				palette = fallback;
			}
			glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, source);
			glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 1, palette);
			glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 2, ((GlBufferAccessor) (GlBuffer) output).flywheel_aic$handle());
			glUseProgram(program);
			glUniformMatrix4fv(0, false, pose.get(stack.mallocFloat(16)));
			glUniformMatrix3fv(4, false, normal.get(stack.mallocFloat(9)));
			glUniform4ui(7, first, count / 3, overlay, light);
			glUniform2ui(8, (int) ids, (int) (ids >>> 32));
			glUniform4f(9, ARGB.red(tint) / 255f, ARGB.green(tint) / 255f, ARGB.blue(tint) / 255f, ARGB.alpha(tint) / 255f);
			glDispatchCompute(Math.ceilDiv(count / 3, 64), 1, 1);
			glMemoryBarrier(GL_VERTEX_ATTRIB_ARRAY_BARRIER_BIT | GL_SHADER_STORAGE_BARRIER_BIT);
		} finally {
			glUseProgram(previousProgram);
			for (int i = 0; i < oldBindings.length; i++) {
				if (oldBindings[i] != 0 && sizes[i] > 0)
					glBindBufferRange(GL_SHADER_STORAGE_BUFFER, i, oldBindings[i], starts[i], sizes[i]);
				else glBindBufferBase(GL_SHADER_STORAGE_BUFFER, i, oldBindings[i]);
			}
			glBindBuffer(GL_SHADER_STORAGE_BUFFER, previous);
		}
	}

	private void emit(RenderPipeline pipeline, AbstractTexture texture, int count) {
		var mc = Minecraft.getInstance();
		var target = mc.getMainRenderTarget();
		var color = RenderSystem.outputColorTextureOverride != null ? RenderSystem.outputColorTextureOverride : target.getColorTextureView();
		var depth = RenderSystem.outputDepthTextureOverride != null ? RenderSystem.outputDepthTextureOverride : target.getDepthTextureView();
		var transform = RenderSystem.getDynamicUniforms().writeTransform(new Matrix4f(RenderSystem.getModelViewMatrix()), WHITE, ZERO, IDENTITY);
		var nearest = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
		var lightmap = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
		var encoder = RenderSystem.getDevice().createCommandEncoder();
		// Let Iris select the program, framebuffer, depth, blend state and projection. Never bind
		// the window framebuffer or clear the pack's depth in an entity or shadow pass.
		try (var pass = encoder.createRenderPass(() -> "Flywheel skinned entity", color, OptionalInt.empty(), depth, OptionalDouble.empty())) {
			pass.setPipeline(pipeline);
			var scissor = RenderSystem.getScissorStateForRenderTypeDraws();
			if (scissor.enabled()) pass.enableScissor(scissor.x(), scissor.y(), scissor.width(), scissor.height());
			RenderSystem.bindDefaultUniforms(pass);
			pass.setUniform("DynamicTransforms", transform);
			pass.bindTexture("Sampler0", texture.getTextureView(), texture.getSampler());
			pass.bindTexture("Sampler1", mc.gameRenderer.overlayTexture().getTextureView(), nearest);
			pass.bindTexture("Sampler2", mc.gameRenderer.levelLightmap(), lightmap);
			pass.setVertexBuffer(0, output);
			// Existing triangle list, no quad index expansion.
			pass.draw(0, count);
		}
	}

	private static int compile() {
		String source;
		try (var input = SkinnedEntityPass.class.getResourceAsStream("/assets/flywheel/pose/entity.comp")) {
			if (input == null) throw new IllegalStateException("Missing entity compute shader");
			source = new String(input.readAllBytes(), StandardCharsets.UTF_8);
		} catch (IOException failed) {
			throw new IllegalStateException("Cannot read entity compute shader", failed);
		}
		if (!GL.getCapabilities().OpenGL43) source = source.replace("#version 430 core", """
				#version 330 core
				#extension GL_ARB_compute_shader : require
				#extension GL_ARB_shader_storage_buffer_object : require
				#extension GL_ARB_shading_language_420pack : require
				#extension GL_ARB_explicit_uniform_location : require
				""");
		int shader = glCreateShader(GL_COMPUTE_SHADER);
		int program = glCreateProgram();
		try {
			glShaderSource(shader, source);
			glCompileShader(shader);
			if (glGetShaderi(shader, GL_COMPILE_STATUS) == GL_FALSE) throw new IllegalStateException(glGetShaderInfoLog(shader));
			glAttachShader(program, shader);
			glLinkProgram(program);
			if (glGetProgrami(program, GL_LINK_STATUS) == GL_FALSE) throw new IllegalStateException(glGetProgramInfoLog(program));
			return program;
		} catch (RuntimeException | Error failure) {
			glDeleteProgram(program);
			throw failure;
		} finally {
			glDeleteShader(shader);
		}
	}

	@Override
	public void close() {
		if (closed) return;
		closed = true;
		if (output != null) output.close();
		if (fallback != 0) glDeleteBuffers(fallback);
		glDeleteProgram(program);
	}
}
