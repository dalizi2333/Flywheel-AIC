package dev.engine_room.flywheel.backend.engine.uniform;

import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL32;

import com.mojang.blaze3d.buffers.GpuBufferSlice;

import dev.engine_room.flywheel.backend.mixin.GlBufferAccessor;

/**
 * C10 恢复：裸 GL OIT 路径的 fog 块绑定（从 R6 删除的 26.1.2 适配版恢复，仅 OIT 段使用）。
 * RenderPipeline 委托路径由 bindDefaultUniforms 的 Fog 块覆盖，不经此类。
 */
public final class FogUniforms extends UniformWriter {
	@Nullable
	private static volatile GpuBufferSlice currentFog;

	private FogUniforms() {
	}

	/**
	 * 26.1.2: fog 数据由 MC FogRenderer 管理为 GpuBufferSlice（vec4 FogColor + 6 floats，无 FogShape）。
	 * 不再自建 CPU buffer。
	 * <p>
	 * 注意：不能直接读 {@code RenderSystem.getShaderFog()} —— 26.1.2 的 setShaderFog(terrainFog)
	 * 发生在 framegraph 区块 pass 内（引擎渲染之后），渲染时读到的是上一帧的 NONE 空 buffer。
	 * 正确数据源是 renderLevel 签名自带的 terrainFog 参数，经 {@link #setFog} 传入。
	 */
	public static void setFog(@Nullable GpuBufferSlice fog) {
		currentFog = fog;
	}

	public static void update() {
		GpuBufferSlice fog = currentFog;
		if (fog != null) {
			GL32.glBindBufferRange(GL32.GL_UNIFORM_BUFFER, Uniforms.FOG_INDEX, ((GlBufferAccessor) fog.buffer()).flywheel$handle(), fog.offset(), fog.length());
		} else {
			// 解绑陈旧状态，避免引用已关闭的 buffer
			GL32.glBindBufferRange(GL32.GL_UNIFORM_BUFFER, Uniforms.FOG_INDEX, 0, 0, 0);
		}
	}
}
