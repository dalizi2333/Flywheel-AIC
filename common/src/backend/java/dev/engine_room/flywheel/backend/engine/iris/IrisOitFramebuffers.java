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
 * 双 FBO（对齐 Colorwheel {@code ClrwlOitFramebuffers}，OIT_EMBED_FIX_PLAN F1）：
 * <ul>
 * <li>{@code mainFbo}：ATTACHMENT0=depthBounds（RG32F），ATTACHMENT1+i=accumulate[i]
 * （每 drawBuffer 一张，格式按 pack override：Bliss colortex2/7 RGBA16F + colortex11/14
 * RGBA16 frontmost）。depthRange/accumulate 阶段绑本 FBO。</li>
 * <li>{@code coeffsFbo}：ATTACHMENT0+i=系数（每秩一张 RGBA16F 2D_ARRAY，逐层挂 attachment，
 * mellow 1×4 层 / Bliss 2×4 层）。renderTransmittance 阶段绑本 FBO。</li>
 * </ul>
 * 深度附件挂 Iris gbuffers 深度纹理（经 {@link IrisEmbedBridge}），两个 FBO 各挂一次
 * （Colorwheel {@code prepare()} 即如此）；composite 目标为 Iris 的 translucent framebuffer
 * （pack colortex）。四阶段编排与 Colorwheel {@code ClrwlInstancedDrawManager} 同款
 * （prepare → depthRange → transmittance → accumulate → composite）。
 * <p>
 * 附件容量判定前移至 {@code IrisInstancedDrawManager.embeddedOitEnabled()}（F2）——
 * mainFbo=1+drawBuffers.length、coeffsFbo=coefficientCount()，取最大值与
 * {@code GL_MAX_COLOR_ATTACHMENTS} 比较，超限时嵌入 OIT 整体降级（不透明），
 * 本类构造不再抛异常。
 */
public class IrisOitFramebuffers {
	public static final float[] CLEAR_TO_ZERO = {0, 0, 0, 0};
	public static final int[] DEPTH_RANGE_DRAW_BUFFERS = {GL46.GL_COLOR_ATTACHMENT0};

	private final IrisOitPrograms programs;
	private final IrisOitInfo info;
	private final int vao;

	public int mainFbo = -1;
	public int coeffsFbo = -1;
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

		if (GlCompat.SUPPORTS_DSA) {
			vao = GL46.glCreateVertexArrays();
		} else {
			vao = GL32.glGenVertexArrays();
		}
	}

	/**
	 * 两个 FBO 是否均已建立（{@link #prepare()} 成功拿到 Iris 深度纹理后）。
	 * 无深度纹理（resize 窗口期等）→ 本帧跳过。
	 */
	public boolean isReady() {
		return mainFbo != -1;
	}

	/**
	 * Set up the framebuffer（尺寸变更时重建；绑 OIT 纹理到采样单元 + 两个 FBO 各挂 Iris 深度纹理）。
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

		// 深度附件在两个 FBO 各挂一次（Colorwheel prepare 同款）；最终绑 mainFbo
		GlStateManager._glBindFramebuffer(GL32.GL_FRAMEBUFFER, coeffsFbo);
		GL32.glFramebufferTexture(GL32.GL_FRAMEBUFFER, GL32.GL_DEPTH_ATTACHMENT, depthTexture, 0);

		GlStateManager._glBindFramebuffer(GL32.GL_FRAMEBUFFER, mainFbo);
		GL32.glFramebufferTexture(GL32.GL_FRAMEBUFFER, GL32.GL_DEPTH_ATTACHMENT, depthTexture, 0);
	}

	/**
	 * Render out the min and max depth per fragment（blend MAX，绑 mainFbo）。
	 */
	public void depthRange() {
		GlStateManager._glBindFramebuffer(GL32.GL_FRAMEBUFFER, mainFbo);

		GlStateManager._depthMask(false);
		GlStateManager._colorMask(ColorTargetState.WRITE_ALL);
		GlStateManager._enableBlend();
		GlStateManager._blendFuncSeparate(GL11.GL_ONE, GL11.GL_ONE, GL11.GL_ONE, GL11.GL_ONE);
		GL14.glBlendEquation(GL14.GL_MAX);

		var far = Minecraft.getInstance().gameRenderer.getGameRenderState().levelRenderState.cameraRenderState.depthFar;

		if (GlCompat.SUPPORTS_DSA) {
			GL46.glNamedFramebufferDrawBuffers(mainFbo, DEPTH_RANGE_DRAW_BUFFERS);
			GL46.glClearNamedFramebufferfv(mainFbo, GL46.GL_COLOR, 0, new float[] {-far, -far, 0, 0});
		} else {
			GL32.glDrawBuffers(DEPTH_RANGE_DRAW_BUFFERS);
			GL11.glClearColor(-far, -far, 0, 0);
			GlStateManager._clear(GL32.GL_COLOR_BUFFER_BIT);
		}
	}

	/**
	 * Generate the coefficients to the transmittance function（blend ADD，绑 coeffsFbo）。
	 * <p>
	 * 恒需执行：进入 OIT 路径时 ranks 必非空（embeddedOitEnabled 前置校验），系数纹理
	 * 总是存在；原 javadoc 的 false 分支（仅 frontmost）不可达，故为 void（S5）。
	 */
	public void renderTransmittance() {
		GlStateManager._glBindFramebuffer(GL32.GL_FRAMEBUFFER, coeffsFbo);

		GlStateManager._depthMask(false);
		GlStateManager._colorMask(ColorTargetState.WRITE_ALL);
		GlStateManager._enableBlend();
		GlStateManager._blendFuncSeparate(GL11.GL_ONE, GL11.GL_ONE, GL11.GL_ONE, GL11.GL_ONE);
		GL14.glBlendEquation(GL14.GL_FUNC_ADD);

		if (GlCompat.SUPPORTS_DSA) {
			GL46.glNamedFramebufferDrawBuffers(coeffsFbo, renderTransmittanceDrawBuffers);

			for (int i = 0; i < renderTransmittanceDrawBuffers.length; i++) {
				GL46.glClearNamedFramebufferfv(coeffsFbo, GL46.GL_COLOR, i, CLEAR_TO_ZERO);
			}
		} else {
			GL32.glDrawBuffers(renderTransmittanceDrawBuffers);
			GL11.glClearColor(0, 0, 0, 0);
			GlStateManager._clear(GL32.GL_COLOR_BUFFER_BIT);
		}
	}

	/**
	 * Sample the transmittance function and accumulate（blend ADD，绑 mainFbo）。
	 */
	public void accumulate() {
		GlStateManager._glBindFramebuffer(GL32.GL_FRAMEBUFFER, mainFbo);

		GlStateManager._depthMask(false);
		GlStateManager._colorMask(ColorTargetState.WRITE_ALL);
		GlStateManager._enableBlend();
		GlStateManager._blendFuncSeparate(GL11.GL_ONE, GL11.GL_ONE, GL11.GL_ONE, GL11.GL_ONE);
		GL14.glBlendEquation(GL14.GL_FUNC_ADD);

		if (GlCompat.SUPPORTS_DSA) {
			GL46.glNamedFramebufferDrawBuffers(mainFbo, accumulateDrawBuffers);

			for (int i = 0; i < accumulateDrawBuffers.length; i++) {
				GL46.glClearNamedFramebufferfv(mainFbo, GL46.GL_COLOR, i, CLEAR_TO_ZERO);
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

		resizeMainFBO(width, height);
		resizeCoeffsFBO(width, height);
	}

	/**
	 * mainFbo：ATTACHMENT0=depthBounds，ATTACHMENT1+i=accumulate[i]（每 drawBuffer 一张）。
	 */
	private void resizeMainFBO(int width, int height) {
		int[] drawBuffers = info.drawBuffers();
		int accumulateCnt = drawBuffers.length;

		accumulate = new int[accumulateCnt];
		accumulateDrawBuffers = new int[accumulateCnt];

		if (GlCompat.SUPPORTS_DSA) {
			mainFbo = GL46.glCreateFramebuffers();

			depthBounds = GL46.glCreateTextures(GL46.GL_TEXTURE_2D);
			GL46.glTextureStorage2D(depthBounds, 1, GL32.GL_RG32F, width, height);

			for (int i = 0; i < accumulateCnt; i++) {
				var format = formatFor(drawBuffers[i]);
				accumulate[i] = GL46.glCreateTextures(GL46.GL_TEXTURE_2D);
				GL46.glTextureStorage2D(accumulate[i], 1, format.getGlFormat(), width, height);
			}

			GL46.glNamedFramebufferTexture(mainFbo, GL32.GL_COLOR_ATTACHMENT0, depthBounds, 0);

			for (int i = 0; i < accumulateCnt; i++) {
				GL46.glNamedFramebufferTexture(mainFbo, GL32.GL_COLOR_ATTACHMENT1 + i, accumulate[i], 0);
				accumulateDrawBuffers[i] = GL32.GL_COLOR_ATTACHMENT1 + i;
			}
		} else {
			mainFbo = GL46.glGenFramebuffers();

			depthBounds = GL32.glGenTextures();
			GL32.glBindTexture(GL32.GL_TEXTURE_2D, depthBounds);
			GL32.glTexImage2D(GL32.GL_TEXTURE_2D, 0, GL32.GL_RG32F, width, height, 0, GL32.GL_RG, GL32.GL_FLOAT, 0);
			setup2DParams();

			for (int i = 0; i < accumulateCnt; i++) {
				var format = formatFor(drawBuffers[i]);
				accumulate[i] = GL32.glGenTextures();
				GL32.glBindTexture(GL32.GL_TEXTURE_2D, accumulate[i]);
				GL32.glTexImage2D(GL32.GL_TEXTURE_2D, 0, format.getGlFormat(), width, height, 0, format.getPixelFormat()
						.getGlFormat(), GL32.GL_FLOAT, 0);
				setup2DParams();
			}

			GlStateManager._glBindFramebuffer(GL32.GL_FRAMEBUFFER, mainFbo);

			GL46.glFramebufferTexture(GL32.GL_FRAMEBUFFER, GL32.GL_COLOR_ATTACHMENT0, depthBounds, 0);

			for (int i = 0; i < accumulateCnt; i++) {
				GL46.glFramebufferTexture(GL32.GL_FRAMEBUFFER, GL32.GL_COLOR_ATTACHMENT1 + i, accumulate[i], 0);
				accumulateDrawBuffers[i] = GL32.GL_COLOR_ATTACHMENT1 + i;
			}
		}
	}

	/**
	 * coeffsFbo：ATTACHMENT0+i=系数层（每秩一张 2D_ARRAY，层数 = ceilingDiv(1 << (rank + 1), 4)，
	 * 逐层挂 attachment，扁平化为 0..coefficientCount-1）。
	 */
	private void resizeCoeffsFBO(int width, int height) {
		int[] ranks = info.ranks();
		int coeffCnt = ranks.length;

		coefficients = new int[coeffCnt];

		if (GlCompat.SUPPORTS_DSA) {
			coeffsFbo = GL46.glCreateFramebuffers();

			int coeffsSum = 0;
			for (int i = 0; i < coeffCnt; i++) {
				int rank = ranks[i];
				int depth = (1 << (rank + 1)) / 4;
				coefficients[i] = GL46.glCreateTextures(GL46.GL_TEXTURE_2D_ARRAY);
				GL46.glTextureStorage3D(coefficients[i], 1, GL32.GL_RGBA16F, width, height, depth);
				coeffsSum += depth;
			}

			renderTransmittanceDrawBuffers = new int[coeffsSum];
			int idx = 0;
			for (int i = 0; i < coeffCnt; i++) {
				int depth = (1 << (ranks[i] + 1)) / 4;
				for (int j = 0; j < depth; j++) {
					GL46.glNamedFramebufferTextureLayer(coeffsFbo, GL32.GL_COLOR_ATTACHMENT0 + idx, coefficients[i], 0, j);
					renderTransmittanceDrawBuffers[idx] = GL32.GL_COLOR_ATTACHMENT0 + idx;
					idx++;
				}
			}
		} else {
			coeffsFbo = GL46.glGenFramebuffers();

			for (int i = 0; i < coeffCnt; i++) {
				int depth = (1 << (ranks[i] + 1)) / 4;
				coefficients[i] = GL32.glGenTextures();
				GL32.glBindTexture(GL32.GL_TEXTURE_2D_ARRAY, coefficients[i]);
				GL32.glTexImage3D(GL32.GL_TEXTURE_2D_ARRAY, 0, GL32.GL_RGBA16F, width, height, depth, 0, GL46.GL_RGBA, GL46.GL_BYTE, 0);
				setup2DArrayParams();
			}

			GlStateManager._glBindFramebuffer(GL32.GL_FRAMEBUFFER, coeffsFbo);

			int coeffsSum = 0;
			for (int i = 0; i < coeffCnt; i++) {
				coeffsSum += (1 << (ranks[i] + 1)) / 4;
			}

			renderTransmittanceDrawBuffers = new int[coeffsSum];
			int idx = 0;
			for (int i = 0; i < coeffCnt; i++) {
				int depth = (1 << (ranks[i] + 1)) / 4;
				for (int j = 0; j < depth; j++) {
					GL46.glFramebufferTextureLayer(GL32.GL_FRAMEBUFFER, GL32.GL_COLOR_ATTACHMENT0 + idx, coefficients[i], 0, j);
					renderTransmittanceDrawBuffers[idx] = GL32.GL_COLOR_ATTACHMENT0 + idx;
					idx++;
				}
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

		if (mainFbo != -1) {
			GL32.glDeleteFramebuffers(mainFbo);
			mainFbo = -1;
		}

		if (coeffsFbo != -1) {
			GL32.glDeleteFramebuffers(coeffsFbo);
			coeffsFbo = -1;
		}

		Samplers.DEPTH_RANGE.makeActive();
		GlStateManager._bindTexture(0);
	}
}
