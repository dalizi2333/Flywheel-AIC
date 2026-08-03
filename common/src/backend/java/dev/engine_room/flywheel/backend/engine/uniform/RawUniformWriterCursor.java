package dev.engine_room.flywheel.backend.engine.uniform;

import org.joml.Matrix4f;
import org.joml.Vector3fc;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * 26.1.2 C3: raw 指针直写游标（MemoryUtil，无分配、无对齐算术，low 帧更稳）。
 */
final class RawUniformWriterCursor extends UniformWriterCursor {
	private long ptr;

	RawUniformWriterCursor(long ptr) {
		this.ptr = ptr;
	}

	@Override
	void putInt(int value) {
		ptr = UniformWriter.writeInt(ptr, value);
	}

	@Override
	void putFloat(float value) {
		ptr = UniformWriter.writeFloat(ptr, value);
	}

	@Override
	void putVec2(float x, float y) {
		ptr = UniformWriter.writeVec2(ptr, x, y);
	}

	@Override
	void putVec3(float x, float y, float z) {
		ptr = UniformWriter.writeVec3(ptr, x, y, z);
	}

	@Override
	void putVec3(Vector3fc vec) {
		ptr = UniformWriter.writeVec3(ptr, vec);
	}

	@Override
	void putVec4(float x, float y, float z, float w) {
		ptr = UniformWriter.writeVec4(ptr, x, y, z, w);
	}

	@Override
	void putIVec2(int x, int y) {
		ptr = UniformWriter.writeIVec2(ptr, x, y);
	}

	@Override
	void putIVec3(int x, int y, int z) {
		ptr = UniformWriter.writeIVec3(ptr, x, y, z);
	}

	@Override
	void putIVec4(int x, int y, int z, int w) {
		ptr = UniformWriter.writeIVec4(ptr, x, y, z, w);
	}

	@Override
	void putMat4(Matrix4f mat) {
		ptr = UniformWriter.writeMat4(ptr, mat);
	}

	@Override
	void putInFluidAndBlock(Level level, BlockPos blockPos, Vec3 pos) {
		ptr = UniformWriter.writeInFluidAndBlock(ptr, level, blockPos, pos);
	}
}