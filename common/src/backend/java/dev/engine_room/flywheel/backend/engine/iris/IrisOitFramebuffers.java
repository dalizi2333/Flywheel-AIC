package dev.engine_room.flywheel.backend.engine.iris;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL32;
import org.lwjgl.opengl.GL46;

import com.mojang.blaze3d.opengl.GlStateManager;
import com.mojang.blaze3d.opengl.GlTexture;
import com.mojang.blaze3d.pipeline.ColorTargetState;

import dev.engine_room.flywheel.backend.NoiseTextures;
import dev.engine_room.flywheel.backend.Samplers;
import dev.engine_room.flywheel.backend.compile.iris.IrisOitPrograms;
import dev.engine_room.flywheel.backend.gl.GlCompat;
import dev.engine_room.flywheel.backend.gl.GlTextureUnit;
import dev.engine_room.flywheel.backend.gl.shader.GlProgram;
import dev.engine_room.flywheel.backend.iris.IrisEmbedBridge;
import net.irisshaders.iris.gl.framebuffer.GlFramebuffer;
import net.minecraft.client.Minecraft;

/**
 * PLAN_IRIS_EMBEDDING.md P3：嵌入点 OIT 帧缓冲（Colorwheel 式配置驱动，mellow 单秩首期）。
 * <p>
 * 单 FBO：ATTACHMENT0=depthBounds（RG32F）、1..N=系数（RGBA16F 2D）、N+1..=accumulate
 * （RGBA16F）；系数纹理数 = sum(ceilingDiv(1<<(rank+1), 4))——mellow rank=3 → 4 张，
 * 与嵌入点 common.frag 静态 _FLW_OIT 段（4 个 vec4 out）匹配。双秩（>4 张）需参数化
 * shader 段（扩展路径，见 HANDOFF P3 步骤 7），本类构造时校验并拒绝。
 * <p>
 * 深度附件挂 Iris gbuffers 深度纹理（经 {@link IrisEmbedBridge}）；composite 目标为
 * Iris 的 translucent framebuffer（pack colortex）。四阶段编排与 Colorwheel
 * {@code ClrwlInstancedDrawManager} 同款（prepare → depthRange → transmittance →
 * accumulate → composite；renderDepthFromTransmittance 已注释弃用，跳过）。
 */
public class IrisOitFramebuffers {
	public static final float[] CLEAR_TO_ZERO = {0, 0, 0, 0};
	public static final int[] DEPTH_RANGE_DRAW_BUFFERS = {GL46.GL_COLOR_ATTACHMENT0};

	private final IrisOitPrograms programs;
	private final int vao;

	public int fbo = -1;
	public int depthBounds = -1;
	public int[] coefficients;
	public int[] accumulate;

	private int[] renderTransmittanceDrawBuffers;
	private int[] accumulateDrawBuffers;

	private int lastWidth = -1;
	private int lastHeight = -1;

	/**
	 * @param ranks pack 声明的系数阶数（首期要求总层数 = 4，即 mellow 的 [3]）
	 */
	public IrisOitFramebuffers(IrisOitPrograms programs, int[] ranks) {
		this.programs = programs;

		int coefficientCount = 0;
		for (int rank : ranks) {
			coefficientCount += (1 << (rank + 1)) / 4;
		}

		if (coefficientCount != 4) {
			// 双秩（Bliss 等 8 张）需参数化 shader 输出段（扩展路径），首期拒绝走降级
			throw new IllegalArgumentException("Unsupported OIT coefficient count: " + coefficientCount + " (P3 首期仅支持单秩 4 层，如 mellow)");
		}

		if (GlCompat.SUPPORTS_DSA) {
			vao = GL46.glCreateVertexArrays();
		} else {
			vao = GL32.glGenVertexArrays();
		}
	}

	/**
	 * Set up the framebuffer（尺寸变更时重建；绑 OIT 纹理到采样单元 + 挂 Iris 深度纹理）。
	 */
	public void prepare() {
		int[] size = IrisEmbedBridge.INSTANCE.getGbuffersSize();
		int depthTexture = IrisEmbedBridge.INSTANCE.getGbuffersDepthTexture();

		if (size == null || depthTexture == -1) {
			return;
		}

		maybeResizeFBO(size[0], size[1]);

		Samplers.DEPTH_RANGE.makeActive();
		GlStateManager._bindTexture(0);
		GL32.glBindTexture(GL32.GL_TEXTURE_2D, depthBounds);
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

		// NOISE 在 T12：MC GlStateManager 仅缓存 T0-T11，经缓存访问 T12 越界——裸 GL 通路
		GL13.glActiveTexture(GL13.GL_TEXTURE12);
		GL11.glBindTexture(GL11.GL_TEXTURE_2D, ((GlTexture) NoiseTextures.getBlueNoise()
				.getTexture()).glId());

		GlStateManager._glBindFramebuffer(GL32.GL_FRAMEBUFFER, fbo);
		GL32.glFramebufferTexture(GL32.GL_FRAMEBUFFER, GL32.GL_DEPTH_ATTACHMENT, depthTexture, 0);
	}

	/**
	 * Render out the min and max depth per fragment（blend MAX）。
	 */
	public void depthRange() {
		GlStateManager._depthMask(false);
		GlStateManager._colorMask(ColorTargetState.WRITE_ALL);
		GlStateManager._enableBlend();
		GlStateManager._blendFuncSeparate(GL11.GL_ONE, GL11.GL_ONE, GL11.GL_ONE, GL11.GL_ONE);
		GL14.glBlendEquation(GL14.GL_MAX);

		var far = Minecraft.getInstance().gameRenderer.getGameRenderState().levelRenderState.cameraRenderState.depthFar;

		if (GlCompat.SUPPORTS_DSA) {
			GL46.glNamedFramebufferDrawBuffers(fbo, DEPTH_RANGE_DRAW_BUFFERS);
			GL46.glClearNamedFramebufferfv(fbo, GL46.GL_COLOR, 0, new float[] {-far, -far, 0, 0});
		} else {
			GL32.glDrawBuffers(DEPTH_RANGE_DRAW_BUFFERS);
			GL11.glClearColor(-far, -far, 0, 0);
			GlStateManager._clear(GL32.GL_COLOR_BUFFER_BIT);
		}
	}

	/**
	 * Generate the coefficients to the transmittance function（blend ADD）。
	 */
	public void renderTransmittance() {
		GlStateManager._depthMask(false);
		GlStateManager._colorMask(ColorTargetState.WRITE_ALL);
		GlStateManager._enableBlend();
		GlStateManager._blendFuncSeparate(GL11.GL_ONE, GL11.GL_ONE, GL11.GL_ONE, GL11.GL_ONE);
		GL14.glBlendEquation(GL14.GL_FUNC_ADD);

		if (GlCompat.SUPPORTS_DSA) {
			GL46.glNamedFramebufferDrawBuffers(fbo, renderTransmittanceDrawBuffers);

			for (int i = 0; i < renderTransmittanceDrawBuffers.length; i++) {
				GL46.glClearNamedFramebufferfv(fbo, GL46.GL_COLOR, i, CLEAR_TO_ZERO);
			}
		} else {
			GL32.glDrawBuffers(renderTransmittanceDrawBuffers);
			GL11.glClearColor(0, 0, 0, 0);
			GlStateManager._clear(GL32.GL_COLOR_BUFFER_BIT);
		}
	}

	/**
	 * Sample the transmittance function and accumulate（blend ADD）。
	 */
	public void accumulate() {
		GlStateManager._depthMask(false);
		GlStateManager._colorMask(ColorTargetState.WRITE_ALL);
		GlStateManager._enableBlend();
		GlStateManager._blendFuncSeparate(GL11.GL_ONE, GL11.GL_ONE, GL11.GL_ONE, GL11.GL_ONE);
		GL14.glBlendEquation(GL14.GL_FUNC_ADD);

		if (GlCompat.SUPPORTS_DSA) {
			GL46.glNamedFramebufferDrawBuffers(fbo, accumulateDrawBuffers);

			for (int i = 0; i < accumulateDrawBuffers.length; i++) {
				GL46.glClearNamedFramebufferfv(fbo, GL46.GL_COLOR, i, CLEAR_TO_ZERO);
			}
		} else {
			GL32.glDrawBuffers(accumulateDrawBuffers);
			GL11.glClearColor(0, 0, 0, 0);
			GlStateManager._clear(GL32.GL_COLOR_BUFFER_BIT);
		}
	}

	/**
	 * Composite the accumulated luminance onto the pack framebuffer（Iris translucent
	 * framebuffer，mellow 的 colortex0）。blend 沿用 AIC FlwOitPipelines 委托路径注释
	 * 中的等价混合：final = (1 - T) * sum(c*a*T)/sum(a*T) + dst * T。
	 */
	public void composite(GlFramebuffer target) {
		target.bind();

		// composite 输出最近深度到 gl_FragDepth；depthMask=true 使 OIT 内容叠在其他透明之上
		GlStateManager._depthMask(true);
		GlStateManager._colorMask(ColorTargetState.WRITE_ALL);
		GlStateManager._enableBlend();
		GlStateManager._blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
		GL14.glBlendEquation(GL14.GL_FUNC_ADD);
		GlStateManager._depthFunc(GL32.GL_ALWAYS);

		GlTextureUnit.T0.makeActive();
		GlStateManager._bindTexture(accumulate[0]);
		Samplers.DEPTH_RANGE.makeActive();
		GlStateManager._bindTexture(depthBounds);
		Samplers.COEFFICIENTS0.makeActive();
		GlStateManager._bindTexture(coefficients[0]);
		Samplers.COEFFICIENTS1.makeActive();
		GlStateManager._bindTexture(coefficients[1]);
		Samplers.COEFFICIENTS2.makeActive();
		GlStateManager._bindTexture(coefficients[2]);
		Samplers.COEFFICIENTS3.makeActive();
		GlStateManager._bindTexture(coefficients[3]);

		GlProgram compositeProgram = programs.getCompositeProgram();
		compositeProgram.bind();

		drawFullscreenQuad();

		compositeProgram.unbind();
	}

	private void drawFullscreenQuad() {
		// Empty VAO, the actual full screen triangle is generated in the vertex shader
		GlStateManager._glBindVertexArray(vao);
		GL32.glDrawArrays(GL32.GL_TRIANGLES, 0, 3);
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
			GL46.glTextureStorage2D(depthBounds, 1, GL32.GL_RG32F, width, height);

			coefficients = new int[4];
			for (int i = 0; i < 4; i++) {
				coefficients[i] = GL46.glCreateTextures(GL46.GL_TEXTURE_2D);
				GL46.glTextureStorage2D(coefficients[i], 1, GL32.GL_RGBA16F, width, height);
			}

			accumulate = new int[1];
			accumulate[0] = GL46.glCreateTextures(GL46.GL_TEXTURE_2D);
			GL46.glTextureStorage2D(accumulate[0], 1, GL32.GL_RGBA16F, width, height);

			GL46.glNamedFramebufferTexture(fbo, GL32.GL_COLOR_ATTACHMENT0, depthBounds, 0);
			for (int i = 0; i < 4; i++) {
				GL46.glNamedFramebufferTexture(fbo, GL32.GL_COLOR_ATTACHMENT1 + i, coefficients[i], 0);
			}
			GL46.glNamedFramebufferTexture(fbo, GL32.GL_COLOR_ATTACHMENT5, accumulate[0], 0);

			renderTransmittanceDrawBuffers = new int[] {GL46.GL_COLOR_ATTACHMENT1, GL46.GL_COLOR_ATTACHMENT2, GL46.GL_COLOR_ATTACHMENT3, GL46.GL_COLOR_ATTACHMENT4};
			accumulateDrawBuffers = new int[] {GL46.GL_COLOR_ATTACHMENT5};
		} else {
			fbo = GL46.glGenFramebuffers();

			depthBounds = GL32.glGenTextures();
			GL32.glBindTexture(GL32.GL_TEXTURE_2D, depthBounds);
			GL32.glTexImage2D(GL32.GL_TEXTURE_2D, 0, GL32.GL_RG32F, width, height, 0, GL46.GL_RGBA, GL46.GL_BYTE, 0);
			setup2DParams();

			coefficients = new int[4];
			for (int i = 0; i < 4; i++) {
				coefficients[i] = GL32.glGenTextures();
				GL32.glBindTexture(GL32.GL_TEXTURE_2D, coefficients[i]);
				GL32.glTexImage2D(GL32.GL_TEXTURE_2D, 0, GL32.GL_RGBA16F, width, height, 0, GL46.GL_RGBA, GL46.GL_BYTE, 0);
				setup2DParams();
			}

			accumulate = new int[1];
			accumulate[0] = GL32.glGenTextures();
			GL32.glBindTexture(GL32.GL_TEXTURE_2D, accumulate[0]);
			GL32.glTexImage2D(GL32.GL_TEXTURE_2D, 0, GL32.GL_RGBA16F, width, height, 0, GL46.GL_RGBA, GL46.GL_BYTE, 0);
			setup2DParams();

			GlStateManager._glBindFramebuffer(GL32.GL_FRAMEBUFFER, fbo);

			GL46.glFramebufferTexture(GL32.GL_FRAMEBUFFER, GL32.GL_COLOR_ATTACHMENT0, depthBounds, 0);
			for (int i = 0; i < 4; i++) {
				GL46.glFramebufferTexture(GL32.GL_FRAMEBUFFER, GL32.GL_COLOR_ATTACHMENT1 + i, coefficients[i], 0);
			}
			GL46.glFramebufferTexture(GL32.GL_FRAMEBUFFER, GL32.GL_COLOR_ATTACHMENT5, accumulate[0], 0);

			renderTransmittanceDrawBuffers = new int[] {GL46.GL_COLOR_ATTACHMENT1, GL46.GL_COLOR_ATTACHMENT2, GL46.GL_COLOR_ATTACHMENT3, GL46.GL_COLOR_ATTACHMENT4};
			accumulateDrawBuffers = new int[] {GL46.GL_COLOR_ATTACHMENT5};
		}
	}

	private static void setup2DParams() {
		GL32.glTexParameteri(GL32.GL_TEXTURE_2D, GL32.GL_TEXTURE_MIN_FILTER, GL32.GL_NEAREST);
		GL32.glTexParameteri(GL32.GL_TEXTURE_2D, GL32.GL_TEXTURE_MAG_FILTER, GL32.GL_NEAREST);
		GL32.glTexParameteri(GL32.GL_TEXTURE_2D, GL32.GL_TEXTURE_WRAP_S, GL32.GL_CLAMP_TO_EDGE);
		GL32.glTexParameteri(GL32.GL_TEXTURE_2D, GL32.GL_TEXTURE_WRAP_T, GL32.GL_CLAMP_TO_EDGE);
	}

	public void delete() {
		deleteTextures();
		GL32.glDeleteVertexArrays(vao);
	}

	private void deleteTextures() {
		if (depthBounds != -1) {
			GL32.glDeleteTextures(depthBounds);
			depthBounds = -1;
		}

		if (coefficients != null) {
			Samplers.COEFFICIENTS0.makeActive();
			GlStateManager._bindTexture(0);
			Samplers.COEFFICIENTS1.makeActive();
			GlStateManager._bindTexture(0);
			Samplers.COEFFICIENTS2.makeActive();
			GlStateManager._bindTexture(0);
			Samplers.COEFFICIENTS3.makeActive();
			GlStateManager._bindTexture(0);

			GL32.glDeleteTextures(coefficients);
			coefficients = null;
		}

		if (accumulate != null) {
			GL32.glDeleteTextures(accumulate);
			accumulate = null;
		}

		if (fbo != -1) {
			GL32.glDeleteFramebuffers(fbo);
			fbo = -1;
		}

		Samplers.DEPTH_RANGE.makeActive();
		GlStateManager._bindTexture(0);
	}
}
