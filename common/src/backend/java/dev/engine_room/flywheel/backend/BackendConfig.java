package dev.engine_room.flywheel.backend;

import dev.engine_room.flywheel.backend.compile.LightSmoothness;

public interface BackendConfig {
	BackendConfig INSTANCE = FlwBackend.config();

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
}
