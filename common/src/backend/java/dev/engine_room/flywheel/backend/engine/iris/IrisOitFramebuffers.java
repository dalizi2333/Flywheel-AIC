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
import dev.engine_room.flywheel.backend.compile.iris.IrisOitInfo;
import dev.engine_room.flywheel.backend.compile.iris.IrisOitPrograms;
import dev.engine_room.flywheel.backend.gl.GlCompat;
import dev.engine_room.flywheel.backend.gl.GlTextureUnit;
import dev.engine_room.flywheel.backend.gl.shader.GlProgram;
import dev.engine_room.flywheel.backend.iris.IrisEmbedBridge;
import net.irisshaders.iris.gl.framebuffer.GlFramebuffer;
import net.irisshaders.iris.gl.texture.InternalTextureFormat;
import net.minecraft.client.Minecraft;

/**
 * PLAN_IRIS_EMBEDDING.md P3：嵌入点 OIT 帧缓冲（Colorwheel 式配置驱动，双秩扩展）。
 * <p>
 * 单 FBO：ATTACHMENT0=depthBounds（RG32F）、1..N=系数（每秩一张 RGBA16F 2D_ARRAY，
 * 逐层挂 attachment，mellow 1×4 层 / Bliss 2×4 层）、N+1..=accumulate（每 drawBuffer
 * 一张，格式按 pack override：Bliss colortex2/7 RGBA16F + colortex11/14 RGBA16 frontmost）。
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
	private final IrisOitInfo info;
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
	 * @param programs composite 程序（按 info key 化）
	 * @param info     pack 声明的 OIT 配置（ranks/drawBuffers/overrides）
	 */
	public IrisOitFramebuffers(IrisOitPrograms programs, IrisOitInfo info) {
		this.programs = programs;
		this.info = info;

		// 附件数 = depthRange + 系数层数 + accumulate 数；Bliss 双秩需 12 个，
		// llvmpipe 等软渲染 GL_MAX_COLOR_ATTACHMENTS 仅 8——超限降级（构造抛异常
		// → renderOitIris catch → oitDisabled），而非每帧 GL_INVALID_OPERATION 噪声
		int required = 1 + info.coefficientCount() + info.drawBuffers().length;
		int max = GL11.glGetInteger(GL32.GL_MAX_COLOR_ATTACHMENTS);
		if (required > max) {
			throw new IllegalArgumentException("OIT requires " + required + " color attachments but GL_MAX_COLOR_ATTACHMENTS is " + max + " (Bliss dual-rank needs 13; llvmpipe typically 8)");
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
		for (int i = 0; i < info.rankCount(); i++) {
			Samplers.getCoefficient(i).makeActive();
			GlStateManager._bindTexture(0);
			GL32.glBindTexture(GL32.GL_TEXTURE_2D_ARRAY, coefficients[i]);
		}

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
	 * framebuffer，mellow 的 colortex0 / Bliss 的 colortex2/7/11/14）。blend 沿用 AIC
	 * FlwOitPipelines 委托路径注释中的等价混合：final = (1 - T) * sum(c*a*T)/sum(a*T) + dst * T。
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

		for (int i = 0; i < accumulate.length; i++) {
			GlTextureUnit.fromGlEnum(GlTextureUnit.T0.glEnum + i).makeActive();
			GlStateManager._bindTexture(accumulate[i]);
		}
		Samplers.DEPTH_RANGE.makeActive();
		GlStateManager._bindTexture(depthBounds);
		for (int i = 0; i < info.rankCount(); i++) {
			Samplers.getCoefficient(i).makeActive();
			// 系数是 2D_ARRAY——MC GlStateManager 只跟踪 GL_TEXTURE_2D，经 _bindTexture 会把
			// 2D_ARRAY id 绑到 2D 目标（GL_INVALID_OPERATION）；裸 GL 通路绑定到正确目标
			GlStateManager._bindTexture(0);
			GL32.glBindTexture(GL32.GL_TEXTURE_2D_ARRAY, coefficients[i]);
		}

		GlProgram compositeProgram = programs.getCompositeProgram(info);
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

		int[] ranks = info.ranks();
		int[] drawBuffers = info.drawBuffers();
		int coeffCount = info.coefficientCount();
		int attachIdx;

		if (GlCompat.SUPPORTS_DSA) {
			fbo = GL46.glCreateFramebuffers();

			depthBounds = GL46.glCreateTextures(GL46.GL_TEXTURE_2D);
			GL46.glTextureStorage2D(depthBounds, 1, GL32.GL_RG32F, width, height);

			// 系数：每秩一张 2D_ARRAY（层数 = ceilingDiv(1 << (rank + 1), 4)），逐层挂 attachment
			coefficients = new int[ranks.length];
			attachIdx = 1;
			for (int i = 0; i < ranks.length; i++) {
				int depth = (1 << (ranks[i] + 1)) / 4;
				coefficients[i] = GL46.glCreateTextures(GL46.GL_TEXTURE_2D_ARRAY);
				GL46.glTextureStorage3D(coefficients[i], 1, GL32.GL_RGBA16F, width, height, depth);
				for (int j = 0; j < depth; j++) {
					GL46.glNamedFramebufferTextureLayer(fbo, GL32.GL_COLOR_ATTACHMENT0 + attachIdx, coefficients[i], 0, j);
					attachIdx++;
				}
			}

			// accumulate：每 drawBuffer 一张（格式按 pack override，缺省 RGBA16F）
			accumulate = new int[drawBuffers.length];
			for (int i = 0; i < drawBuffers.length; i++) {
				var format = formatFor(drawBuffers[i]);
				accumulate[i] = GL46.glCreateTextures(GL46.GL_TEXTURE_2D);
				GL46.glTextureStorage2D(accumulate[i], 1, format.getGlFormat(), width, height);
				GL46.glNamedFramebufferTexture(fbo, GL32.GL_COLOR_ATTACHMENT0 + attachIdx, accumulate[i], 0);
				attachIdx++;
			}

			GL46.glNamedFramebufferTexture(fbo, GL32.GL_COLOR_ATTACHMENT0, depthBounds, 0);

			renderTransmittanceDrawBuffers = new int[coeffCount];
			for (int i = 0; i < coeffCount; i++) {
				renderTransmittanceDrawBuffers[i] = GL46.GL_COLOR_ATTACHMENT1 + i;
			}
			accumulateDrawBuffers = new int[drawBuffers.length];
			for (int i = 0; i < drawBuffers.length; i++) {
				accumulateDrawBuffers[i] = GL46.GL_COLOR_ATTACHMENT1 + coeffCount + i;
			}
		} else {
			fbo = GL46.glGenFramebuffers();

			depthBounds = GL32.glGenTextures();
			GL32.glBindTexture(GL32.GL_TEXTURE_2D, depthBounds);
			GL32.glTexImage2D(GL32.GL_TEXTURE_2D, 0, GL32.GL_RG32F, width, height, 0, GL46.GL_RGBA, GL46.GL_BYTE, 0);
			setup2DParams();

			coefficients = new int[ranks.length];
			attachIdx = 1;
			for (int i = 0; i < ranks.length; i++) {
				int depth = (1 << (ranks[i] + 1)) / 4;
				coefficients[i] = GL32.glGenTextures();
				GL32.glBindTexture(GL32.GL_TEXTURE_2D_ARRAY, coefficients[i]);
				GL32.glTexImage3D(GL32.GL_TEXTURE_2D_ARRAY, 0, GL32.GL_RGBA16F, width, height, depth, 0, GL46.GL_RGBA, GL46.GL_BYTE, 0);
				setup2DArrayParams();
			}

			accumulate = new int[drawBuffers.length];
			for (int i = 0; i < drawBuffers.length; i++) {
				var format = formatFor(drawBuffers[i]);
				accumulate[i] = GL32.glGenTextures();
				GL32.glBindTexture(GL32.GL_TEXTURE_2D, accumulate[i]);
				GL32.glTexImage2D(GL32.GL_TEXTURE_2D, 0, format.getGlFormat(), width, height, 0, format.getPixelFormat().getGlFormat(), GL32.GL_BACK, 0);
				setup2DParams();
			}

			GlStateManager._glBindFramebuffer(GL32.GL_FRAMEBUFFER, fbo);

			GL46.glFramebufferTexture(GL32.GL_FRAMEBUFFER, GL32.GL_COLOR_ATTACHMENT0, depthBounds, 0);
			attachIdx = 1;
			for (int i = 0; i < ranks.length; i++) {
				int depth = (1 << (ranks[i] + 1)) / 4;
				for (int j = 0; j < depth; j++) {
					GL46.glFramebufferTextureLayer(GL32.GL_FRAMEBUFFER, GL32.GL_COLOR_ATTACHMENT0 + attachIdx, coefficients[i], 0, j);
					attachIdx++;
				}
			}
			for (int i = 0; i < drawBuffers.length; i++) {
				GL46.glFramebufferTexture(GL32.GL_FRAMEBUFFER, GL32.GL_COLOR_ATTACHMENT0 + attachIdx, accumulate[i], 0);
				attachIdx++;
			}

			renderTransmittanceDrawBuffers = new int[coeffCount];
			for (int i = 0; i < coeffCount; i++) {
				renderTransmittanceDrawBuffers[i] = GL46.GL_COLOR_ATTACHMENT1 + i;
			}
			accumulateDrawBuffers = new int[drawBuffers.length];
			for (int i = 0; i < drawBuffers.length; i++) {
				accumulateDrawBuffers[i] = GL46.GL_COLOR_ATTACHMENT1 + coeffCount + i;
			}
		}
	}

	private InternalTextureFormat formatFor(int drawBuffer) {
		var override = info.overrideFor(drawBuffer);
		return override.format() != null ? override.format() : InternalTextureFormat.RGBA16F;
	}

	private static void setup2DParams() {
		GL32.glTexParameteri(GL32.GL_TEXTURE_2D, GL32.GL_TEXTURE_MIN_FILTER, GL32.GL_NEAREST);
		GL32.glTexParameteri(GL32.GL_TEXTURE_2D, GL32.GL_TEXTURE_MAG_FILTER, GL32.GL_NEAREST);
		GL32.glTexParameteri(GL32.GL_TEXTURE_2D, GL32.GL_TEXTURE_WRAP_S, GL32.GL_CLAMP_TO_EDGE);
		GL32.glTexParameteri(GL32.GL_TEXTURE_2D, GL32.GL_TEXTURE_WRAP_T, GL32.GL_CLAMP_TO_EDGE);
	}

	private static void setup2DArrayParams() {
		GL32.glTexParameteri(GL32.GL_TEXTURE_2D_ARRAY, GL32.GL_TEXTURE_MIN_FILTER, GL32.GL_NEAREST);
		GL32.glTexParameteri(GL32.GL_TEXTURE_2D_ARRAY, GL32.GL_TEXTURE_MAG_FILTER, GL32.GL_NEAREST);
		GL32.glTexParameteri(GL32.GL_TEXTURE_2D_ARRAY, GL32.GL_TEXTURE_WRAP_S, GL32.GL_CLAMP_TO_EDGE);
		GL32.glTexParameteri(GL32.GL_TEXTURE_2D_ARRAY, GL32.GL_TEXTURE_WRAP_T, GL32.GL_CLAMP_TO_EDGE);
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
			for (int i = 0; i < coefficients.length; i++) {
				Samplers.getCoefficient(i).makeActive();
				GlStateManager._bindTexture(0);
			}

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
