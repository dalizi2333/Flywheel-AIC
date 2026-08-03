package dev.engine_room.flywheel.backend.engine.uniform;

import java.nio.ByteBuffer;

import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL32;
import org.lwjgl.system.MemoryUtil;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderSystem;

import dev.engine_room.flywheel.backend.gl.buffer.GlBuffer;
import dev.engine_room.flywheel.backend.gl.buffer.GlBufferUsage;
import dev.engine_room.flywheel.lib.math.MoreMath;
import dev.engine_room.flywheel.lib.memory.MemoryBlock;

public class UniformBuffer {
	private final int index;
	private final MemoryBlock clientBuffer;
	/** 持久复用的 ByteBuffer 视图（C3a：避免每帧 memByteBuffer 分配）。 */
	private final ByteBuffer clientView;
	@Nullable
	private GlBuffer buffer;
	@Nullable
	private GpuBuffer gpuBuffer;
	private boolean needsUpload;

	public UniformBuffer(int index, int size) {
		this.index = index;

		// renderdoc complains if the size of the buffer is not 16-byte aligned,
		// though things work fine on my machine if we're short a few bytes
		clientBuffer = MemoryBlock.malloc(MoreMath.align16(size));
		clientBuffer.clear();
		clientView = MemoryUtil.memByteBuffer(clientBuffer.ptr(), (int) clientBuffer.size());
	}

	public long ptr() {
		return clientBuffer.ptr();
	}

	/**
	 * 26.1.2 C3: 返回写完 CPU 缓冲的 {@link Std140Builder}（复用持久 ByteBuffer 视图，position 归零，无每帧分配）。
	 * 写入后调用 {@link #markDirty()} 触发上传。
	 */
	public Std140Builder builder() {
		clientView.clear();
		return Std140Builder.intoBuffer(clientView);
	}

	public void markDirty() {
		needsUpload = true;
	}

	/**
	 * 26.1.2 C 组: 上传到 GpuBuffer（RenderPipeline 委托路径），返回整 buffer slice 供 setUniform。
	 * 与 {@link #bind()}（GL 路径）并行存在，互不影响。
	 */
	public GpuBufferSlice uploadGpu(CommandEncoder encoder) {
		if (gpuBuffer == null) {
			gpuBuffer = RenderSystem.getDevice()
					.createBuffer(() -> "flw_uniform_" + index, GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_MAP_WRITE | GpuBuffer.USAGE_COPY_DST, clientBuffer.size());
			needsUpload = true;
		}

		if (needsUpload) {
			// 26.1.2 C4: mapBuffer 持久映射直写，零拷贝。
			try (var mapped = encoder.mapBuffer(gpuBuffer, false, true)) {
				MemoryUtil.memCopy(clientBuffer.ptr(), MemoryUtil.memAddress(mapped.data()), clientBuffer.size());
			}
			needsUpload = false;
		}

		return gpuBuffer.slice();
	}

	public void deleteGpu() {
		if (gpuBuffer != null) {
			gpuBuffer.close();
			gpuBuffer = null;
		}
	}

	public void clear() {
		clientBuffer.clear();
		markDirty();
	}

	public void bind() {
		if (buffer == null) {
			buffer = new GlBuffer(GlBufferUsage.DYNAMIC_DRAW);
			needsUpload = true;
		}

		if (needsUpload) {
			buffer.upload(clientBuffer);
			needsUpload = false;
		}

		GL32.glBindBufferRange(GL32.GL_UNIFORM_BUFFER, index, buffer.handle(), 0, clientBuffer.size());
	}

	public void delete() {
		if (buffer != null) {
			buffer.delete();
			buffer = null;
		}
	}
}
