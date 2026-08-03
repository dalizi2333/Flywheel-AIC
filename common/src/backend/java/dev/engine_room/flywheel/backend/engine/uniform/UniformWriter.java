package dev.engine_room.flywheel.backend.engine.uniform;

import org.joml.Matrix4f;
import org.joml.Vector3fc;

import com.mojang.blaze3d.buffers.Std140Builder;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;

/**
 * 26.1.2 C3: 基于 MC {@link Std140Builder} 的 std140 写入薄封装。
 * 布局与 1.21.1 手写 layout 一致（vec3 补 16B、vec4 16B、mat4 64B、vec2 8B、int 4B）。
 */
class UniformWriter {
	static Std140Builder writeInt(Std140Builder b, int value) {
		b.putInt(value);
		return b;
	}

	static Std140Builder writeFloat(Std140Builder b, float value) {
		b.putFloat(value);
		return b;
	}

	static Std140Builder writeVec2(Std140Builder b, float x, float y) {
		b.putVec2(x, y);
		return b;
	}

	static Std140Builder writeVec3(Std140Builder b, float x, float y, float z) {
		b.putVec3(x, y, z);
		return b;
	}

	static Std140Builder writeVec3(Std140Builder b, Vector3fc vec) {
		b.putVec3(vec);
		return b;
	}

	static Std140Builder writeVec4(Std140Builder b, float x, float y, float z, float w) {
		b.putVec4(x, y, z, w);
		return b;
	}

	static Std140Builder writeIVec2(Std140Builder b, int x, int y) {
		b.putIVec2(x, y);
		return b;
	}

	static Std140Builder writeIVec3(Std140Builder b, int x, int y, int z) {
		b.putIVec3(x, y, z);
		return b;
	}

	static Std140Builder writeIVec4(Std140Builder b, int x, int y, int z, int w) {
		b.putIVec4(x, y, z, w);
		return b;
	}

	static Std140Builder writeMat4(Std140Builder b, Matrix4f mat) {
		b.putMat4f(mat);
		return b;
	}

	static Std140Builder writeInFluidAndBlock(Std140Builder b, Level level, BlockPos blockPos, Vec3 pos) {
		FluidState fluidState = level.getFluidState(blockPos);
		BlockState blockState = level.getBlockState(blockPos);
		float height = fluidState.getHeight(level, blockPos);

		if (fluidState.isEmpty()) {
			b.putInt(0);
		} else if (pos.y < blockPos.getY() + height) {
			// TODO: handle custom fluids via defines
			if (fluidState.is(FluidTags.WATER)) {
				b.putInt(1);
			} else if (fluidState.is(FluidTags.LAVA)) {
				b.putInt(2);
			} else {
				b.putInt(-1);
			}
		}

		if (blockState.isAir()) {
			b.putInt(0);
		} else {
			// TODO: handle custom blocks via defines
			if (blockState.is(Blocks.POWDER_SNOW)) {
				b.putInt(0);
			} else {
				b.putInt(-1);
			}
		}

		return b;
	}
}