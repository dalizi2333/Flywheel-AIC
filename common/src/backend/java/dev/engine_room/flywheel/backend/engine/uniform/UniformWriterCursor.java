package dev.engine_room.flywheel.backend.engine.uniform;

import org.joml.Matrix4f;
import org.joml.Vector3fc;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * 26.1.2 C3: 全局 UBO 写入游标抽象。
 * <p>提供两种实现：
 * <ul>
 * <li>{@link RawUniformWriterCursor}：raw 指针直写（MemoryUtil，无分配、无对齐算术，low 帧更稳）。</li>
 * <li>{@link Std140UniformWriterCursor}：MC {@link Std140Builder} 写入（复用 MC 原生 std140 机制）。</li>
 * </ul>
 * 两种实现产生相同的 std140 内存布局，仅写入机制不同。
 */
abstract class UniformWriterCursor {
	abstract void putInt(int value);

	abstract void putFloat(float value);

	abstract void putVec2(float x, float y);

	abstract void putVec3(float x, float y, float z);

	abstract void putVec3(Vector3fc vec);

	abstract void putVec4(float x, float y, float z, float w);

	abstract void putIVec2(int x, int y);

	abstract void putIVec3(int x, int y, int z);

	abstract void putIVec4(int x, int y, int z, int w);

	abstract void putMat4(Matrix4f mat);

	abstract void putInFluidAndBlock(Level level, BlockPos blockPos, Vec3 pos);
}