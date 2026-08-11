package dev.engine_room.flywheel.backend;

import dev.engine_room.flywheel.backend.compile.LightSmoothness;

public interface BackendConfig {
	BackendConfig INSTANCE = FlwBackend.config();

	/**
	 * 是否启用真 OIT（ORDER_INDEPENDENT 材质的裸 GL 四阶段渲染）。
	 *
	 * <p>默认 {@code false}（不支持 OIT）：ORDER_INDEPENDENT 材质降级为完全不透明，
	 * 走 RenderPipeline 委托路径（零额外 GPU 开销，无撕裂/同步问题；2026-08-10 定调：
	 * TRANSLUCENT 混合态排序必错且伪影重现，故按不透明渲染，契约见
	 * {@link dev.engine_room.flywheel.api.material.Transparency#ORDER_INDEPENDENT}）。
	 * OIT 实现（OitFramebuffer 四阶段）保留，配置开启时恢复真 OIT。</p>
	 *
	 * @return 当前 OIT 支持开关。
	 */
	boolean oitEnabled();

	/**
	 * 启用 OIT 后选择使用的 OIT 后端（仅 {@link #oitEnabled()} 为 true 时生效）。
	 *
	 * <ul>
	 * <li>{@link #AUTO}（默认）：按运行环境自动选择——无 Iris 用 NATIVE，Iris+shaderpack 用 EMBEDDED。</li>
	 * <li>{@link #NATIVE}：强制 Flywheel 原生 OitFramebuffer。Iris+shaderpack 下嵌入点
	 * 侧不启用，ORDER_INDEPENDENT 材质降级为完全不透明（"选了原生却无 OIT"是显式选择
	 * 的语义，非缺陷）。</li>
	 * <li>{@link #EMBEDDED}：强制嵌入点 OIT（Iris + 兼容 shaderpack 环境）。P3 实装：
	 * 嵌入点 OIT 四阶段（IrisOitFramebuffers，mellow 单秩 4 层 + Bliss 双秩扩展）；
	 * pack 未声明 oit 时嵌入点侧不启用，ORDER_INDEPENDENT 材质降级为完全不透明
	 * （与 {@link #oitEnabled()} 关闭时的契约一致）；无 Iris 时本项被原生路径忽略。</li>
	 * </ul>
	 * <p>三态均只控制 OIT 路径，非 OIT 渲染不受影响。</p>
	 *
	 * @return 当前 OIT 后端选择。
	 */
	OitBackend oitBackend();

	/**
	 * OIT 后端选择（见 {@link #oitBackend()}）。
	 */
	enum OitBackend {
		AUTO,
		NATIVE,
		EMBEDDED
	}

	/**
	 * How smooth/accurate our flw_light impl is.
	 *
	 * @return The current light smoothness setting.
	 */
	LightSmoothness lightSmoothness();

	/**
	 * How per-draw material blocks ({@code _FlwMaterialUniforms}) are uploaded.
	 *
	 * @return The current material upload mode.
	 */
	MaterialUploadMode materialUploadMode();

	/**
	 * How global UBOs (frame/options/player/level) are written.
	 *
	 * @return The current uniform writer mode.
	 */
	UniformWriterMode uniformWriterMode();

	/**
	 * C12: 实例数据上传时机。
	 *
	 * @return The current upload timing mode.
	 */
	UploadTiming uploadTiming();

	/**
	 * 26.1.2 C3: 材质块上传方式。
	 * <ul>
	 * <li>{@link #BUFFER}：单个持久 GpuBuffer + mapBuffer（无 fence 同步，low 帧更稳，默认）。</li>
	 * <li>{@link #RING_BUFFER}：MC {@code DynamicUniformStorage} 环形 UBO（复用 MC 原生机制，但每帧有 fence 同步点）。</li>
	 * </ul>
	 */
	enum MaterialUploadMode {
		BUFFER,
		RING_BUFFER
	}

	/**
	 * 26.1.2 C3: 全局 UBO 写入方式。
	 * <ul>
	 * <li>{@link #RAW}：raw 指针直写（无分配、无对齐算术，low 帧更稳，默认）。</li>
	 * <li>{@link #STD140}：MC {@code Std140Builder} 写入（复用 MC 原生 std140 机制）。</li>
	 * </ul>
	 */
	enum UniformWriterMode {
		RAW,
		STD140
	}

	/**
	 * C12: 实例数据上传时机。
	 * <ul>
	 * <li>{@link #AFTER_OPAQUE}：上传+绘制一起在 AfterOpaqueFeatures（默认，避开约 4% 劣化，等价 dev-aic 原样）。</li>
	 * <li>{@link #FRAME_START}：上传提前到 FrameGraphSetupEvent（frame.execute 前，C12 逻辑，有约 4% 劣化）。</li>
	 * </ul>
	 */
	enum UploadTiming {
		AFTER_OPAQUE,
		FRAME_START
	}
}
