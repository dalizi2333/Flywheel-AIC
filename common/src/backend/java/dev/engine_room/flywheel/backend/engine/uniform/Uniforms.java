package dev.engine_room.flywheel.backend.engine.uniform;

import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderPass;

import dev.engine_room.flywheel.api.backend.RenderContext;
import dev.engine_room.flywheel.backend.gl.shader.GlProgram;

public final class Uniforms {
	public static final int FRAME_INDEX = 0;
	public static final int FOG_INDEX = 1;
	public static final int OPTIONS_INDEX = 2;
	public static final int PLAYER_INDEX = 3;
	public static final int LEVEL_INDEX = 4;

	public static final String FRAME_BLOCK_NAME = "_FlwFrameUniforms";
	// 26.1.2: fog block 与 MC FogRenderer 同名同布局，数据直接绑 MC 的 GpuBufferSlice
	public static final String FOG_BLOCK_NAME = "Fog";
	public static final String OPTIONS_BLOCK_NAME = "_FlwOptionsUniforms";
	public static final String PLAYER_BLOCK_NAME = "_FlwPlayerUniforms";
	public static final String LEVEL_BLOCK_NAME = "_FlwLevelUniforms";

	private static final UniformBuffer[] ALL_BUFFERS = { FrameUniforms.BUFFER, OptionsUniforms.BUFFER, PlayerUniforms.BUFFER, LevelUniforms.BUFFER };

	private Uniforms() {
	}

	public static void update(RenderContext context) {
		FrameUniforms.update(context);
		PlayerUniforms.update(context);
		LevelUniforms.update(context);
	}

	/**
	 * C10: 裸 GL OIT 路径的 UBO 绑定（glBindBufferBase 绑 frame/options/player/level 到 0/2/3/4）。
	 * 需在 {@link #uploadAll} 之后调用（各 buffer 的 gpuBuffer 已就绪）；fog 数据来自 MC
	 * FogRenderer（GpuBufferSlice），每帧重新绑定。RenderPipeline 委托路径经 {@link #bindToPass}，不经此方法。
	 */
	public static void bindAll() {
		for (UniformBuffer buffer : ALL_BUFFERS) {
			buffer.bind();
		}
		// fog 数据来自 MC FogRenderer（GPU 侧 GpuBufferSlice），每帧重新绑定
		FogUniforms.update();
	}

	/**
	 * 26.1.2 C 组: RenderPipeline 委托路径的 UBO 上传。
	 * 必须在 encoder.createRenderPass() 之前调用（MC 禁止 pass 内 writeToBuffer）。
	 * fog 由 RenderSystem.bindDefaultUniforms 的 Fog 块覆盖（同名同布局）。
	 *
	 * @return 4 个 slice（frame/options/player/level），供 {@link #bindToPass} 绑定
	 */
	public static GpuBufferSlice[] uploadAll(CommandEncoder encoder) {
		return new GpuBufferSlice[] {
				FrameUniforms.BUFFER.uploadGpu(encoder),
				OptionsUniforms.BUFFER.uploadGpu(encoder),
				PlayerUniforms.BUFFER.uploadGpu(encoder),
				LevelUniforms.BUFFER.uploadGpu(encoder),
		};
	}

	/**
	 * 26.1.2 C 组: RenderPipeline 委托路径的 UBO 绑定（纯 setUniform，无 encoder 写操作，pass 内安全）。
	 *
	 * @param slices {@link #uploadAll} 的返回值
	 */
	public static void bindToPass(RenderPass pass, GpuBufferSlice[] slices) {
		pass.setUniform(FRAME_BLOCK_NAME, slices[0]);
		pass.setUniform(OPTIONS_BLOCK_NAME, slices[1]);
		pass.setUniform(PLAYER_BLOCK_NAME, slices[2]);
		pass.setUniform(LEVEL_BLOCK_NAME, slices[3]);
	}

	private static void deleteAll() {
		for (UniformBuffer buffer : ALL_BUFFERS) {
			buffer.deleteGpu();
		}
	}

	public static void setUniformBlockBindings(GlProgram program) {
		program.setUniformBlockBinding(FRAME_BLOCK_NAME, FRAME_INDEX);
		program.setUniformBlockBinding(FOG_BLOCK_NAME, FOG_INDEX);
		program.setUniformBlockBinding(OPTIONS_BLOCK_NAME, OPTIONS_INDEX);
		program.setUniformBlockBinding(PLAYER_BLOCK_NAME, PLAYER_INDEX);
		program.setUniformBlockBinding(LEVEL_BLOCK_NAME, LEVEL_INDEX);
	}

	public static void onReloadLevelRenderer() {
		deleteAll();
	}
}
