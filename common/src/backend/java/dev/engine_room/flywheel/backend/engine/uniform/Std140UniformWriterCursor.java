package dev.engine_room.flywheel.backend.engine.uniform;

import org.joml.Matrix4f;
import org.joml.Vector3fc;

import com.mojang.blaze3d.buffers.Std140Builder;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * 26.1.2 C3: MC {@link Std140Builder} 写入游标（复用 MC 原生 std140 机制）。
 */
final class Std140UniformWriterCursor extends UniformWriterCursor {
	private final Std140Builder builder;

	Std140UniformWriterCursor(Std140Builder builder) {
		this.builder = builder;
	}

	@Override
	void putInt(int value) {
		builder.putInt(value);
	}

	@Override
	void putFloat(float value) {
		builder.putFloat(value);
	}

	@Override
	void putVec2(float x, float y) {
		builder.putVec2(x, y);
	}

	@Override
	void putVec3(float x, float y, float z) {
		builder.putVec3(x, y, z);
	}

	@Override
	void putVec3(Vector3fc vec) {
		builder.putVec3(vec);
	}

	@Override
	void putVec4(float x, float y, float z, float w) {
		builder.putVec4(x, y, z, w);
	}

	@Override
	void putIVec2(int x, int y) {
		builder.putIVec2(x, y);
	}

	@Override
	void putIVec3(int x, int y, int z) {
		builder.putIVec3(x, y, z);
	}

	@Override
	void putIVec4(int x, int y, int z, int w) {
		builder.putIVec4(x, y, z, w);
	}

	@Override
	void putMat4(Matrix4f mat) {
		builder.putMat4f(mat);
	}

	@Override
	void putInFluidAndBlock(Level level, BlockPos blockPos, Vec3 pos) {
		UniformWriter.writeInFluidAndBlock(builder, level, blockPos, pos);
	}
}