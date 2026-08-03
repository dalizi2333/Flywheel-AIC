package dev.engine_room.flywheel.backend.engine.uniform;

import java.nio.ByteBuffer;

import org.joml.Matrix4f;

import com.mojang.blaze3d.buffers.Std140Builder;

import net.minecraft.client.renderer.DynamicUniformStorage;

/**
 * 26.1.2 C3: per-draw 材质块（_FlwMaterialUniforms）的 std140 布局。
 * 经 {@link DynamicUniformStorage}（环形 UBO）写入，每 draw 一块。
 * 布局：uvec2(8) + int(4) + uint(4) + mat4(64) + mat3(48) = 128B，与 FlwPipelines.MATERIAL_BLOCK_SIZE 一致。
 */
public record MaterialBlock(int packedFogAndCutout, int packedMaterialProperties, int baseInstance, int baseVertex)
		implements DynamicUniformStorage.DynamicUniform {

	private static final Matrix4f ZERO_MATRIX = new Matrix4f().zero();

	@Override
	public void write(ByteBuffer buffer) {
		Std140Builder.intoBuffer(buffer)
				.putInt(packedFogAndCutout)
				.putInt(packedMaterialProperties)
				.putInt(baseInstance)
				.putInt(baseVertex)
				// embedded 矩阵（FLW_EMBEDDED 未用，保持 0；不依赖环形缓冲是否清零）
				.putMat4f(ZERO_MATRIX)
				.putVec4(0, 0, 0, 0)
				.putVec4(0, 0, 0, 0)
				.putVec4(0, 0, 0, 0); // mat3 按 3 列 vec4
	}
}