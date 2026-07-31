package dev.engine_room.flywheel.backend.engine.uniform;

import com.mojang.blaze3d.systems.RenderSystem;

public final class FogUniforms extends UniformWriter {
	private static final int SIZE = 4 * 7;
	static final UniformBuffer BUFFER = new UniformBuffer(Uniforms.FOG_INDEX, SIZE);

	public static void update() {
		// TODO(运行时): 26.1.2 fog 由 MC FogRenderer 管理为 GpuBufferSlice（vec4 color + 6 floats，无 FogShape），
		// 布局与 Flywheel shader 的 _FlwFogUniforms (color+range+shape) 不兼容。
		// 计划：flywheel 的 fog.glsl 改为直接声明 MC 的 Fog UBO 布局，本类废弃。
	}
}
