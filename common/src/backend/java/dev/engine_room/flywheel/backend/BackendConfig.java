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
}
