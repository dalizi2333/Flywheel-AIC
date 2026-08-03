package dev.engine_room.flywheel.backend.engine.uniform;

import org.joml.Matrix4f;
import org.joml.Vector3fc;
import org.lwjgl.system.MemoryUtil;

import com.mojang.blaze3d.buffers.Std140Builder;

import dev.engine_room.flywheel.backend.BackendConfig;
import dev.engine_room.flywheel.lib.util.ExtraMemoryOps;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;

/**
 * 26.1.2 C3: 全局 UBO 写入工具。按配置 {@link BackendConfig#materialUploadMode()} 无关，
 * 由 {@link BackendConfig#uniformWriterMode()} 决定用 raw 指针直写还是 MC {@link Std140Builder}。
 * 两种写法的内存布局一致（vec3 补 16B、vec4 16B、mat4 64B、vec2 8B、int 4B）。
 */
class UniformWriter {
	/** 按配置返回写入游标。 */
	static UniformWriterCursor cursor(UniformBuffer buffer) {
		if (BackendConfig.INSTANCE.uniformWriterMode() == BackendConfig.UniformWriterMode.RAW) {
			return new RawUniformWriterCursor(buffer.ptr());
		} else {
			return new Std140UniformWriterCursor(buffer.builder());
		}
	}

	// ---- raw 指针直写原语（供 RawUniformWriterCursor 使用） ----

	static long writeInt(long ptr, int value) {
		MemoryUtil.memPutInt(ptr, value);
		return ptr + 4;
	}

	static long writeFloat(long ptr, float value) {
		MemoryUtil.memPutFloat(ptr, value);
		return ptr + 4;
	}

	static long writeVec2(long ptr, float x, float y) {
		MemoryUtil.memPutFloat(ptr, x);
		MemoryUtil.memPutFloat(ptr + 4, y);
		return ptr + 8;
	}

	static long writeVec3(long ptr, float x, float y, float z) {
		MemoryUtil.memPutFloat(ptr, x);
		MemoryUtil.memPutFloat(ptr + 4, y);
		MemoryUtil.memPutFloat(ptr + 8, z);
		MemoryUtil.memPutFloat(ptr + 12, 0f); // empty component of vec4 because we don't trust std140
		return ptr + 16;
	}

	static long writeVec3(long ptr, Vector3fc vec) {
		return writeVec3(ptr, vec.x(), vec.y(), vec.z());
	}

	static long writeVec4(long ptr, float x, float y, float z, float w) {
		MemoryUtil.memPutFloat(ptr, x);
		MemoryUtil.memPutFloat(ptr + 4, y);
		MemoryUtil.memPutFloat(ptr + 8, z);
		MemoryUtil.memPutFloat(ptr + 12, w);
		return ptr + 16;
	}

	static long writeIVec2(long ptr, int x, int y) {
		MemoryUtil.memPutInt(ptr, x);
		MemoryUtil.memPutInt(ptr + 4, y);
		return ptr + 8;
	}

	static long writeIVec3(long ptr, int x, int y, int z) {
		MemoryUtil.memPutInt(ptr, x);
		MemoryUtil.memPutInt(ptr + 4, y);
		MemoryUtil.memPutInt(ptr + 8, z);
		MemoryUtil.memPutInt(ptr + 12, 0); // empty component of vec4 because we don't trust std140
		return ptr + 16;
	}

	static long writeIVec4(long ptr, int x, int y, int z, int w) {
		MemoryUtil.memPutInt(ptr, x);
		MemoryUtil.memPutInt(ptr + 4, y);
		MemoryUtil.memPutInt(ptr + 8, z);
		MemoryUtil.memPutInt(ptr + 12, w);
		return ptr + 16;
	}

	static long writeMat4(long ptr, Matrix4f mat) {
		ExtraMemoryOps.putMatrix4f(ptr, mat);
		return ptr + 64;
	}

	static long writeInFluidAndBlock(long ptr, Level level, BlockPos blockPos, Vec3 pos) {
		FluidState fluidState = level.getFluidState(blockPos);
		BlockState blockState = level.getBlockState(blockPos);
		float height = fluidState.getHeight(level, blockPos);

		if (fluidState.isEmpty()) {
			MemoryUtil.memPutInt(ptr, 0);
		} else if (pos.y < blockPos.getY() + height) {
			// TODO: handle custom fluids via defines
			if (fluidState.is(FluidTags.WATER)) {
				MemoryUtil.memPutInt(ptr, 1);
			} else if (fluidState.is(FluidTags.LAVA)) {
				MemoryUtil.memPutInt(ptr, 2);
			} else {
				MemoryUtil.memPutInt(ptr, -1);
			}
		} else {
			// 流体非空但视角在液面之上：显式写 0，避免残留上一帧的 stale 值
			MemoryUtil.memPutInt(ptr, 0);
		}

		if (blockState.isAir()) {
			MemoryUtil.memPutInt(ptr + 4, 0);
		} else {
			// TODO: handle custom blocks via defines
			if (blockState.is(Blocks.POWDER_SNOW)) {
				MemoryUtil.memPutInt(ptr + 4, 0);
			} else {
				MemoryUtil.memPutInt(ptr + 4, -1);
			}
		}

		return ptr + 8;
	}

	// ---- std140 写入原语（供 Std140UniformWriterCursor 使用） ----

	static void writeInFluidAndBlock(Std140Builder b, Level level, BlockPos blockPos, Vec3 pos) {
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
		} else {
			// 流体非空但视角在液面之上：仍须占位写 4 字节，否则后续字段整体错位 4 字节（与 raw 版固定 8 字节布局保持一致）
			b.putInt(0);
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
	}
}