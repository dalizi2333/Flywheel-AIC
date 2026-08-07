package dev.engine_room.flywheel.backend.iris;

import org.jetbrains.annotations.Nullable;

import dev.engine_room.flywheel.api.internal.DependencyInjection;

/**
 * PLAN_IRIS_EMBEDDING.md S2：Iris 嵌入点能力桥（backend → main 跨 sourceSet 桥）。
 * <p>
 * backend sourceSet 的编译 classpath 不含 main（依赖方向 api→lib→backend→main），
 * 而 Iris 相关状态（当前 shaderpack、ProgramSet、兼容性判定）在 main 侧。本接口由
 * main 侧 {@code IrisEmbedBridgeImpl} 实现并经 {@link DependencyInjection} 静态注入；
 * 无 Iris 或未激活时方法返回安全默认值（false/null），不抛异常。
 * <p>
 * 实现方不得在字段/构造器中直接引用 Iris 类（runTest 无 Iris 环境类加载安全性），
 * 所有 Iris 类型交互收敛在方法体内。
 */
public interface IrisEmbedBridge {
	IrisEmbedBridge INSTANCE = DependencyInjection.load(IrisEmbedBridge.class, "dev.engine_room.flywheel.impl.compat.iris.IrisEmbedBridgeImpl");

	/**
	 * Iris 已加载且正在使用 shaderpack。
	 *
	 * @return 嵌入点后端 {@code supported()} 的判定输入之一。
	 */
	boolean isShaderPackInUse();

	/**
	 * 当前 shaderpack 是否提供嵌入点 program（存在 clrwl_gbuffers）。
	 *
	 * @return true 表示 pack 原生支持嵌入点标准。
	 */
	boolean hasClrwlSupport();

	/**
	 * 当前 shaderpack 是否处于 fallback 模式（无 clrwl_gbuffers，经 Iris 标准 program
	 * 链渲染嵌入内容）。
	 *
	 * @return fallback 模式标志。
	 */
	boolean isFallbackMode();

	/**
	 * 当前 Iris {@code ProgramSet}（无则 null）。
	 * <p>
	 * 调用方自行 cast 到 {@code net.irisshaders.iris.shaderpack.programs.ProgramSet}，
	 * 并配合 {@code ProgramSetAccessor} 取嵌入点 program 源。
	 *
	 * @return 当前维度的 ProgramSet，或 null。
	 */
	@Nullable
	Object getProgramSet();

	/**
	 * 当前 Iris {@code ShaderPack}（无则 null）。
	 *
	 * @return 当前 shaderpack，或 null。
	 */
	@Nullable
	Object getShaderPack();

	/**
	 * 当前 Iris {@code IrisRenderingPipeline}（无则 null）。
	 * <p>
	 * S4 编译管线消费：uniforms/samplers 绑定、flipped 状态、gbuffers framebuffer 创建。
	 *
	 * @return 当前渲染管线，或 null。
	 */
	@Nullable
	Object getPipeline();

	/**
	 * 取当前 shaderpack 某嵌入点 program 的顶点源（经 ProgramSetAccessor，Iris 已
	 * include 展开 + JCPP 预处理）。
	 *
	 * @return 顶点源文本，program 缺失或未激活时 null。
	 */
	@Nullable
	String getProgramVertexSource(EmbedProgram program);

	/**
	 * 取当前 shaderpack 某嵌入点 program 的片元源（同 {@link #getProgramVertexSource}）。
	 */
	@Nullable
	String getProgramFragmentSource(EmbedProgram program);

	/**
	 * 经 Iris 渲染管线创建某嵌入点 program 的 gbuffers framebuffer（solid 或
	 * translucent 由 program 的 afterTranslucent 决定）。
	 *
	 * @return Iris {@code GlFramebuffer}（Object 避免 Iris 类型泄漏），失败 null。
	 */
	@Nullable
	Object createGbuffersFramebuffer(EmbedProgram program);

	/**
	 * P2：经 Iris 渲染管线创建某嵌入点 program 的 shadow framebuffer
	 * （写入 Iris shadow render targets，drawBuffers 来自 program 实际源）。
	 *
	 * @return Iris {@code GlFramebuffer}（Object 避免 Iris 类型泄漏），失败 null。
	 */
	@Nullable
	Object createShadowFramebuffer(EmbedProgram program);

	/**
	 * 销毁经 {@link #createGbuffersFramebuffer} 创建的 framebuffer。
	 */
	void destroyGbuffersFramebuffer(Object framebuffer);

	/**
	 * P2：销毁经 {@link #createShadowFramebuffer} 创建的 framebuffer。
	 */
	void destroyShadowFramebuffer(Object framebuffer);

	/**
	 * 消费 Iris 管线的 framebuffer 变更信号（窗口 resize 后为 true）。
	 */
	boolean consumeFramebufferChanged();

	/**
	 * P3：当前 Iris gbuffers 深度纹理的 GL id（无 Iris/未激活时 -1）。
	 * <p>
	 * 返回 int 而非 Iris 类型（backend sourceSet 编译 classpath 无 Iris）——
	 * 取值与尺寸转换在 main 侧完成。
	 */
	int getGbuffersDepthTexture();

	/**
	 * P3：当前 Iris gbuffers 深度纹理尺寸 {@code [width, height]}（不可用返回 null）。
	 */
	@Nullable
	int[] getGbuffersSize();

	/**
	 * P3：当前 shaderpack 是否声明 gbuffers OIT（colorwheel.properties 的 oit 键）。
	 */
	boolean isOitEnabled();

	/**
	 * P3：当前 shaderpack 的 gbuffers 系数阶数（{@code oit.gbuffers.coefficientRanks}，
	 * 未声明/未启用时返回空数组）。
	 */
	int[] getGbuffersCoeffRanks();

	/**
	 * P3：当前 shaderpack 嵌入点 translucent 程序的输出 attachment（drawBuffers，
	 * 如 mellow 的 [0] / Bliss 的 [2,7,11,14]；不可用返回空数组）。
	 */
	int[] getGbuffersDrawBuffers();

	/**
	 * P3：当前 shaderpack 的 gbuffers accumulate 目标配置
	 * （{@code oit.gbuffers.colortexN = idx|frontmost}，未声明返回空列表）。
	 */
	java.util.List<dev.engine_room.flywheel.backend.engine.iris.IrisOitAccumulateOverride> getGbuffersOitOverrides();

	/**
	 * Iris 渲染管线销毁回调（切换/关闭 shaderpack 时触发）。S5 引擎接线前为 no-op。
	 */
	void onIrisPipelineDestroy();

	final class Noop implements IrisEmbedBridge {
		public static final Noop INSTANCE = new Noop();

		private Noop() {
		}

		@Override
		public boolean isShaderPackInUse() {
			return false;
		}

		@Override
		public boolean hasClrwlSupport() {
			return false;
		}

		@Override
		public boolean isFallbackMode() {
			return false;
		}

		@Override
		public Object getProgramSet() {
			return null;
		}

		@Override
		public Object getShaderPack() {
			return null;
		}

		@Override
		public Object getPipeline() {
			return null;
		}

		@Override
		public String getProgramVertexSource(EmbedProgram program) {
			return null;
		}

		@Override
		public String getProgramFragmentSource(EmbedProgram program) {
			return null;
		}

		@Override
		public Object createGbuffersFramebuffer(EmbedProgram program) {
			return null;
		}

		@Override
		public Object createShadowFramebuffer(EmbedProgram program) {
			return null;
		}

		@Override
		public void destroyGbuffersFramebuffer(Object framebuffer) {
		}

		@Override
		public void destroyShadowFramebuffer(Object framebuffer) {
		}

		@Override
		public boolean consumeFramebufferChanged() {
			return false;
		}

		@Override
		public int getGbuffersDepthTexture() {
			return -1;
		}

		@Override
		public int[] getGbuffersSize() {
			return null;
		}

		@Override
		public boolean isOitEnabled() {
			return false;
		}

		@Override
		public int[] getGbuffersCoeffRanks() {
			return new int[0];
		}

		@Override
		public int[] getGbuffersDrawBuffers() {
			return new int[0];
		}

		@Override
		public java.util.List<dev.engine_room.flywheel.backend.engine.iris.IrisOitAccumulateOverride> getGbuffersOitOverrides() {
			return java.util.List.of();
		}

		@Override
		public void onIrisPipelineDestroy() {
		}
	}
}
