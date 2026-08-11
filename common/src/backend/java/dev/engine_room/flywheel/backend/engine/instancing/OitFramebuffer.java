package dev.engine_room.flywheel.backend.engine.instancing;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.OptionalDouble;
import java.util.OptionalInt;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL32;
import org.lwjgl.opengl.GL46;

import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.opengl.DirectStateAccess;
import com.mojang.blaze3d.opengl.GlStateManager;
import com.mojang.blaze3d.opengl.GlTexture;
import com.mojang.blaze3d.opengl.GlTextureView;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;

import dev.engine_room.flywheel.backend.NoiseTextures;
import dev.engine_room.flywheel.backend.Samplers;
import dev.engine_room.flywheel.backend.compile.FlwOitPipelines;
import dev.engine_room.flywheel.backend.compile.OitPrograms;
import dev.engine_room.flywheel.backend.engine.uniform.Uniforms;
import dev.engine_room.flywheel.backend.gl.GlCompat;
import dev.engine_room.flywheel.backend.gl.GlTextureUnit;
import dev.engine_room.flywheel.backend.gl.OitTexture;
import net.minecraft.client.Minecraft;

public class OitFramebuffer {
	public static final float[] CLEAR_TO_ZERO = {0, 0, 0, 0};
	public static final int[] DEPTH_RANGE_DRAW_BUFFERS = {GL46.GL_COLOR_ATTACHMENT0};
	public static final int[] RENDER_TRANSMITTANCE_DRAW_BUFFERS = {GL46.GL_COLOR_ATTACHMENT1, GL46.GL_COLOR_ATTACHMENT2, GL46.GL_COLOR_ATTACHMENT3, GL46.GL_COLOR_ATTACHMENT4};
	public static final int[] ACCUMULATE_DRAW_BUFFERS = {GL46.GL_COLOR_ATTACHMENT5};
	public static final int[] DEPTH_ONLY_DRAW_BUFFERS = {};

	private final OitPrograms programs;
	private final int vao;

	public int fbo = -1;
	public int depthBounds = -1;
	/** 4×2D 系数纹理（替代 2D_ARRAY：RenderPass 采样前置，见 Samplers 注记）。 */
	private final int[] coefficients = {-1, -1, -1, -1};
	public int accumulate = -1;
	// OitTexture 桥包装（RenderPass 委托用 view；GL 生命周期仍归 deleteTextures，包装 close 为 no-op）
	public OitTexture depthBoundsTexture;
	public final OitTexture[] coefficientTextures = new OitTexture[4];
	public OitTexture accumulateTexture;

	private int lastWidth = -1;
	private int lastHeight = -1;

	public OitFramebuffer(OitPrograms programs) {
		this.programs = programs;
		if (GlCompat.SUPPORTS_DSA) {
			vao = GL46.glCreateVertexArrays();
		} else {
			vao = GL32.glGenVertexArrays();
		}
	}

	/**
	 * Set up the framebuffer.
	 */
	public void prepare() {
		RenderTarget renderTarget;

		if (Minecraft.useShaderTransparency()) {
			renderTarget = Minecraft.getInstance().levelRenderer.getItemEntityTarget();
			if (renderTarget == null) {
				// 26.1.2: itemEntity target 可能尚在重建（分辨率/资源重载窗口），回退主目标（与 DrawManager.renderTargetForFrame 一致）
				renderTarget = Minecraft.getInstance()
						.getMainRenderTarget();
			} else {
				renderTarget.copyDepthFrom(Minecraft.getInstance()
						.getMainRenderTarget());
			}
		} else {
			renderTarget = Minecraft.getInstance()
					.getMainRenderTarget();
		}

		maybeResizeFBO(renderTarget.width, renderTarget.height);

		Samplers.COEFFICIENTS0.makeActive();
		GlStateManager._bindTexture(0);
		GL32.glBindTexture(GL32.GL_TEXTURE_2D, coefficients[0]);
		Samplers.COEFFICIENTS1.makeActive();
		GlStateManager._bindTexture(0);
		GL32.glBindTexture(GL32.GL_TEXTURE_2D, coefficients[1]);
		Samplers.COEFFICIENTS2.makeActive();
		GlStateManager._bindTexture(0);
		GL32.glBindTexture(GL32.GL_TEXTURE_2D, coefficients[2]);
		Samplers.COEFFICIENTS3.makeActive();
		GlStateManager._bindTexture(0);
		GL32.glBindTexture(GL32.GL_TEXTURE_2D, coefficients[3]);

		Samplers.DEPTH_RANGE.makeActive();
		GlStateManager._bindTexture(depthBounds);

		// NOISE 在 T12：MC GlStateManager 仅缓存 T0-T11（TEXTURES[0..11]），
		// 经缓存访问 T12 会 ArrayIndexOutOfBoundsException——绑定走裸 GL 通路
		// （postLink 的 sampler 单元绑定不受影响）
		GL13.glActiveTexture(GL13.GL_TEXTURE12);
		GL11.glBindTexture(GL11.GL_TEXTURE_2D, ((GlTexture) NoiseTextures.getBlueNoise()
				.getTexture()).glId());

		GlStateManager._glBindFramebuffer(GL32.GL_FRAMEBUFFER, fbo);
		GL32.glFramebufferTexture(GL32.GL_FRAMEBUFFER, GL32.GL_DEPTH_ATTACHMENT, ((GlTextureView) renderTarget.getDepthTextureView()).texture().glId(), 0);
	}

	/**
	 * Render out the min and max depth per fragment.
	 */
	public void depthRange() {
		// No depth writes, but we'll still use the depth test.
		GlStateManager._depthMask(false);
		GlStateManager._colorMask(ColorTargetState.WRITE_ALL);
		GlStateManager._enableBlend();
		GlStateManager._blendFuncSeparate(GL11.GL_ONE, GL11.GL_ONE, GL11.GL_ONE, GL11.GL_ONE);
		GL14.glBlendEquation(GL14.GL_MAX);

		var far = Minecraft.getInstance().gameRenderer.getGameRenderState().levelRenderState.cameraRenderState.depthFar;

		if (GlCompat.SUPPORTS_DSA) {
			GL46.glNamedFramebufferDrawBuffers(fbo, DEPTH_RANGE_DRAW_BUFFERS);
			GL46.glClearNamedFramebufferfv(fbo, GL46.GL_COLOR, 0, new float[]{-far, -far, 0, 0});
		} else {
			GL32.glDrawBuffers(DEPTH_RANGE_DRAW_BUFFERS);
			GL11.glClearColor(-far, -far, 0, 0);
			GlStateManager._clear(GL32.GL_COLOR_BUFFER_BIT);
		}
	}

	/**
	 * Generate the coefficients to the transmittance function.
	 */
	public void renderTransmittance() {
		// No depth writes, but we'll still use the depth test
		GlStateManager._depthMask(false);
		GlStateManager._colorMask(ColorTargetState.WRITE_ALL);
		GlStateManager._enableBlend();
		GlStateManager._blendFuncSeparate(GL11.GL_ONE, GL11.GL_ONE, GL11.GL_ONE, GL11.GL_ONE);
		GL14.glBlendEquation(GL14.GL_FUNC_ADD);

		if (GlCompat.SUPPORTS_DSA) {
			GL46.glNamedFramebufferDrawBuffers(fbo, RENDER_TRANSMITTANCE_DRAW_BUFFERS);

			GL46.glClearNamedFramebufferfv(fbo, GL46.GL_COLOR, 0, CLEAR_TO_ZERO);
			GL46.glClearNamedFramebufferfv(fbo, GL46.GL_COLOR, 1, CLEAR_TO_ZERO);
			GL46.glClearNamedFramebufferfv(fbo, GL46.GL_COLOR, 2, CLEAR_TO_ZERO);
			GL46.glClearNamedFramebufferfv(fbo, GL46.GL_COLOR, 3, CLEAR_TO_ZERO);
		} else {
			GL32.glDrawBuffers(RENDER_TRANSMITTANCE_DRAW_BUFFERS);
			GL11.glClearColor(0, 0, 0, 0);
			GlStateManager._clear(GL32.GL_COLOR_BUFFER_BIT);
		}
	}

	/**
	 * If any fragment has its transmittance fall off to zero, search the transmittance
	 * function to determine at what depth that occurs and write out to the depth buffer.
	 */
	public void renderDepthFromTransmittance() {
		// Only write to depth, not color.
		GlStateManager._depthMask(true);
		GlStateManager._colorMask(ColorTargetState.WRITE_NONE);
		GlStateManager._disableBlend();
		GlStateManager._depthFunc(GL32.GL_ALWAYS);

		if (GlCompat.SUPPORTS_DSA) {
			GL46.glNamedFramebufferDrawBuffers(fbo, DEPTH_ONLY_DRAW_BUFFERS);
		} else {
			GL32.glDrawBuffers(DEPTH_ONLY_DRAW_BUFFERS);
		}

		programs.getOitDepthProgram()
				.bind();

		drawFullscreenQuad();
	}

	/**
	 * Sample the transmittance function and accumulate.
	 */
	public void accumulate() {
		// No depth writes, but we'll still use the depth test
		GlStateManager._depthMask(false);
		GlStateManager._colorMask(ColorTargetState.WRITE_ALL);
		GlStateManager._enableBlend();
		GlStateManager._blendFuncSeparate(GL11.GL_ONE, GL11.GL_ONE, GL11.GL_ONE, GL11.GL_ONE);
		GL14.glBlendEquation(GL14.GL_FUNC_ADD);

		if (GlCompat.SUPPORTS_DSA) {
			GL46.glNamedFramebufferDrawBuffers(fbo, ACCUMULATE_DRAW_BUFFERS);

			GL46.glClearNamedFramebufferfv(fbo, GL46.GL_COLOR, 0, CLEAR_TO_ZERO);
		} else {
			GL32.glDrawBuffers(ACCUMULATE_DRAW_BUFFERS);
			GL11.glClearColor(0, 0, 0, 0);
			GlStateManager._clear(GL32.GL_COLOR_BUFFER_BIT);
		}
	}

	/**
	 * Composite the accumulated luminance onto the main framebuffer
	 * （RenderPipeline 委托：全屏 quad 经 MC RenderPass 绘制，脱离裸 GL 状态机）。
	 *
	 * @param uboSlices 帧 UBO slice（frame/options/player/level），经 Uniforms.bindToPass 绑定
	 */
	public void composite(GpuBufferSlice[] uboSlices) {
		RenderTarget compositeTarget;
		if (Minecraft.useShaderTransparency()) {
			compositeTarget = Minecraft.getInstance().levelRenderer.getItemEntityTarget();
			if (compositeTarget == null) {
				// 与 prepare() 一致：itemEntity target 重建窗口回退主目标
				compositeTarget = Minecraft.getInstance().getMainRenderTarget();
			}
		} else {
			compositeTarget = Minecraft.getInstance().getMainRenderTarget();
		}

		var sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST, false);
		var encoder = RenderSystem.getDevice().createCommandEncoder();
		try (var pass = encoder.createRenderPass(() -> "flywheel OIT composite",
				compositeTarget.getColorTextureView(), OptionalInt.empty(),
				compositeTarget.getDepthTextureView(), OptionalDouble.empty())) {
			pass.setPipeline(FlwOitPipelines.composite());
			RenderSystem.bindDefaultUniforms(pass);
			Uniforms.bindToPass(pass, uboSlices);
			pass.bindTexture("_flw_accumulate", accumulateTexture.view(), sampler);
			pass.bindTexture("_flw_depthRange", depthBoundsTexture.view(), sampler);
			for (int i = 0; i < 4; i++) {
				pass.bindTexture("_flw_coefficients" + i, coefficientTextures[i].view(), sampler);
			}
			pass.setViewport(0, 0, compositeTarget.width, compositeTarget.height);
			pass.draw(0, 3);
		}

		// Q1 修复（2026-08-10）：fabulous（improvedTransparency）开启时 OIT composite 写到
		// itemEntity 合成目标，其深度缓冲含 OIT 最浅片元深度；但后续 MC translucent pass
		// （玻璃/云）画主渲染目标、深度测试找不到 OIT 深度 → 透过 OIT 方块可见。
		// 把合成目标深度拷回主目标，让主目标透射 pass 的深度测试能找到 OIT 遮挡。
		// （等价于 MC 原生 translucent/itemEntity 目标的 copyDepthFrom 反向——后者把主目标
		// opaque 深度灌给分目标，这里把 OIT 深度还回主目标。）
		if (Minecraft.useShaderTransparency() && compositeTarget != Minecraft.getInstance().getMainRenderTarget()) {
			Minecraft.getInstance().getMainRenderTarget().copyDepthFrom(compositeTarget);
		}
	}

	/**
	 * 26.1.2: RenderTarget 不再暴露 FBO id，通过 GlTextureView.getFbo 获取。
	 * 26.1.2 的 GpuDevice 是 wrapper 类（持有 GpuDeviceBackend backend），DirectStateAccess
	 * 在 backend 实现 GlDevice（package-private）上，需两级反射（惰性缓存 Field/Method + setAccessible）。
	 */
	private static Field backendField;
	private static Method directStateAccess;

	private static DirectStateAccess directStateAccess() {
		try {
			if (backendField == null) {
				backendField = GpuDevice.class.getDeclaredField("backend");
				backendField.setAccessible(true);

				var backend = backendField.get(RenderSystem.getDevice());
				directStateAccess = backend.getClass()
						.getDeclaredMethod("directStateAccess");
				directStateAccess.setAccessible(true);
			}
			return (DirectStateAccess) directStateAccess.invoke(backendField.get(RenderSystem.getDevice()));
		} catch (ReflectiveOperationException e) {
			throw new RuntimeException("Failed to access DirectStateAccess", e);
		}
	}

	private static int targetFbo(RenderTarget target) {
		return ((GlTextureView) target.getColorTextureView()).getFbo(directStateAccess(), target.getDepthTexture());
	}

	/**
	 * C10: 把 MC RenderTarget 绑回 GL_FRAMEBUFFER（OIT 段异常路径状态恢复用）。
	 */
	public static void bindRenderTarget(RenderTarget target) {
		GlStateManager._glBindFramebuffer(GL32.GL_FRAMEBUFFER, targetFbo(target));
	}

	public void delete() {
		deleteTextures();
		GL32.glDeleteVertexArrays(vao);
	}

	private void drawFullscreenQuad() {
		// Empty VAO, the actual full screen triangle is generated in the vertex shader
		GlStateManager._glBindVertexArray(vao);

		GL32.glDrawArrays(GL32.GL_TRIANGLES, 0, 3);
	}

	private void deleteTextures() {
		if (depthBounds != -1) {
			GL32.glDeleteTextures(depthBounds);
			depthBoundsTexture = null;
		}
		if (coefficients[0] != -1) {
			for (int i = 0; i < 4; i++) {
				GL32.glDeleteTextures(coefficients[i]);
				coefficientTextures[i] = null;
			}
		}
		if (accumulate != -1) {
			GL32.glDeleteTextures(accumulate);
			accumulateTexture = null;
		}
		if (fbo != -1) {
			GL32.glDeleteFramebuffers(fbo);
		}

		// We sometimes get the same texture ID back when creating new textures,
		// so bind zero to clear the GlStateManager（统一解绑 T0-T11 + T12 裸 GL——
		// 防新纹理复用旧 id 时缓存短路跳过 GL 调用）
		Samplers.DIFFUSE.makeActive();
		GlStateManager._bindTexture(0);
		Samplers.OVERLAY.makeActive();
		GlStateManager._bindTexture(0);
		Samplers.LIGHT.makeActive();
		GlStateManager._bindTexture(0);
		Samplers.CRUMBLING.makeActive();
		GlStateManager._bindTexture(0);
		Samplers.INSTANCE_BUFFER.makeActive();
		GlStateManager._bindTexture(0);
		Samplers.LIGHT_LUT.makeActive();
		GlStateManager._bindTexture(0);
		Samplers.LIGHT_SECTIONS.makeActive();
		GlStateManager._bindTexture(0);
		Samplers.DEPTH_RANGE.makeActive();
		GlStateManager._bindTexture(0);
		Samplers.COEFFICIENTS0.makeActive();
		GlStateManager._bindTexture(0);
		Samplers.COEFFICIENTS1.makeActive();
		GlStateManager._bindTexture(0);
		Samplers.COEFFICIENTS2.makeActive();
		GlStateManager._bindTexture(0);
		Samplers.COEFFICIENTS3.makeActive();
		GlStateManager._bindTexture(0);
		GL13.glActiveTexture(GL13.GL_TEXTURE12);
		GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
	}

	private void maybeResizeFBO(int width, int height) {
		if (lastWidth == width && lastHeight == height) {
			return;
		}

		lastWidth = width;
		lastHeight = height;

		deleteTextures();

		if (GlCompat.SUPPORTS_DSA) {
			fbo = GL46.glCreateFramebuffers();

			depthBounds = GL46.glCreateTextures(GL46.GL_TEXTURE_2D);
			for (int i = 0; i < 4; i++) {
				coefficients[i] = GL46.glCreateTextures(GL46.GL_TEXTURE_2D);
			}
			accumulate = GL46.glCreateTextures(GL46.GL_TEXTURE_2D);
			
			GL46.glTextureStorage2D(depthBounds, 1, GL32.GL_RG32F, width, height);
			for (int i = 0; i < 4; i++) {
				GL46.glTextureStorage2D(coefficients[i], 1, GL32.GL_RGBA16F, width, height);
			}
			GL46.glTextureStorage2D(accumulate, 1, GL32.GL_RGBA16F, width, height);
			depthBoundsTexture = new OitTexture("flw_oit_depthBounds", width, height, depthBounds);
			for (int i = 0; i < 4; i++) {
				coefficientTextures[i] = new OitTexture("flw_oit_coefficients" + i, width, height, coefficients[i]);
			}
			accumulateTexture = new OitTexture("flw_oit_accumulate", width, height, accumulate);
			
			GL46.glNamedFramebufferTexture(fbo, GL32.GL_COLOR_ATTACHMENT0, depthBounds, 0);
			for (int i = 0; i < 4; i++) {
				GL46.glNamedFramebufferTexture(fbo, GL32.GL_COLOR_ATTACHMENT1 + i, coefficients[i], 0);
			}
			GL46.glNamedFramebufferTexture(fbo, GL32.GL_COLOR_ATTACHMENT5, accumulate, 0);
		} else {
			fbo = GL46.glGenFramebuffers();

			depthBounds = GL32.glGenTextures();
			for (int i = 0; i < 4; i++) {
				coefficients[i] = GL32.glGenTextures();
			}
			accumulate = GL32.glGenTextures();

			GlTextureUnit.T0.makeActive();
			GlStateManager._bindTexture(0);

			GL32.glBindTexture(GL32.GL_TEXTURE_2D, depthBounds);
			GL32.glTexImage2D(GL32.GL_TEXTURE_2D, 0, GL32.GL_RG32F, width, height, 0, GL46.GL_RGBA, GL46.GL_BYTE, 0);
			
			GL32.glTexParameteri(GL32.GL_TEXTURE_2D, GL32.GL_TEXTURE_MIN_FILTER, GL32.GL_NEAREST);
			GL32.glTexParameteri(GL32.GL_TEXTURE_2D, GL32.GL_TEXTURE_MAG_FILTER, GL32.GL_NEAREST);
			GL32.glTexParameteri(GL32.GL_TEXTURE_2D, GL32.GL_TEXTURE_WRAP_S, GL32.GL_CLAMP_TO_EDGE);
			GL32.glTexParameteri(GL32.GL_TEXTURE_2D, GL32.GL_TEXTURE_WRAP_T, GL32.GL_CLAMP_TO_EDGE);
			
			for (int i = 0; i < 4; i++) {
				GL32.glBindTexture(GL32.GL_TEXTURE_2D, coefficients[i]);
				GL32.glTexImage2D(GL32.GL_TEXTURE_2D, 0, GL32.GL_RGBA16F, width, height, 0, GL46.GL_RGBA, GL46.GL_BYTE, 0);
			
				GL32.glTexParameteri(GL32.GL_TEXTURE_2D, GL32.GL_TEXTURE_MIN_FILTER, GL32.GL_NEAREST);
				GL32.glTexParameteri(GL32.GL_TEXTURE_2D, GL32.GL_TEXTURE_MAG_FILTER, GL32.GL_NEAREST);
				GL32.glTexParameteri(GL32.GL_TEXTURE_2D, GL32.GL_TEXTURE_WRAP_S, GL32.GL_CLAMP_TO_EDGE);
				GL32.glTexParameteri(GL32.GL_TEXTURE_2D, GL32.GL_TEXTURE_WRAP_T, GL32.GL_CLAMP_TO_EDGE);
			}
			
			GL32.glBindTexture(GL32.GL_TEXTURE_2D, accumulate);
			GL32.glTexImage2D(GL32.GL_TEXTURE_2D, 0, GL32.GL_RGBA16F, width, height, 0, GL46.GL_RGBA, GL46.GL_BYTE, 0);
			
			GL32.glTexParameteri(GL32.GL_TEXTURE_2D, GL32.GL_TEXTURE_MIN_FILTER, GL32.GL_NEAREST);
			GL32.glTexParameteri(GL32.GL_TEXTURE_2D, GL32.GL_TEXTURE_MAG_FILTER, GL32.GL_NEAREST);
			GL32.glTexParameteri(GL32.GL_TEXTURE_2D, GL32.GL_TEXTURE_WRAP_S, GL32.GL_CLAMP_TO_EDGE);
			GL32.glTexParameteri(GL32.GL_TEXTURE_2D, GL32.GL_TEXTURE_WRAP_T, GL32.GL_CLAMP_TO_EDGE);
			depthBoundsTexture = new OitTexture("flw_oit_depthBounds", width, height, depthBounds);
			for (int i = 0; i < 4; i++) {
				coefficientTextures[i] = new OitTexture("flw_oit_coefficients" + i, width, height, coefficients[i]);
			}
			accumulateTexture = new OitTexture("flw_oit_accumulate", width, height, accumulate);

			GlStateManager._glBindFramebuffer(GL32.GL_FRAMEBUFFER, fbo);
			
			GL46.glFramebufferTexture(GL32.GL_FRAMEBUFFER, GL32.GL_COLOR_ATTACHMENT0, depthBounds, 0);
			for (int i = 0; i < 4; i++) {
				GL46.glFramebufferTexture(GL32.GL_FRAMEBUFFER, GL32.GL_COLOR_ATTACHMENT1 + i, coefficients[i], 0);
			}
			GL46.glFramebufferTexture(GL32.GL_FRAMEBUFFER, GL32.GL_COLOR_ATTACHMENT5, accumulate, 0);
		}
	}
}