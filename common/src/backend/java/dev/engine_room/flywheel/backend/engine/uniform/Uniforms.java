package dev.engine_room.flywheel.backend.engine.uniform;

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

	public static void bindAll() {
		for (UniformBuffer buffer : ALL_BUFFERS) {
			buffer.bind();
		}
		// fog 数据来自 MC FogRenderer（GPU 侧 GpuBufferSlice），每帧重新绑定
		FogUniforms.update();
	}

	/**
	 * 26.1.2 C 组: RenderPipeline 委托路径的 UBO 绑定（上传 + setUniform）。
	 * fog 由 RenderSystem.bindDefaultUniforms 的 Fog 块覆盖（同名同布局）。
	 */
	public static void bindToPass(RenderPass pass, CommandEncoder encoder) {
		pass.setUniform(FRAME_BLOCK_NAME, FrameUniforms.BUFFER.uploadGpu(encoder));
		pass.setUniform(OPTIONS_BLOCK_NAME, OptionsUniforms.BUFFER.uploadGpu(encoder));
		pass.setUniform(PLAYER_BLOCK_NAME, PlayerUniforms.BUFFER.uploadGpu(encoder));
		pass.setUniform(LEVEL_BLOCK_NAME, LevelUniforms.BUFFER.uploadGpu(encoder));
	}

	private static void deleteAll() {
		for (UniformBuffer buffer : ALL_BUFFERS) {
			buffer.delete();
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
