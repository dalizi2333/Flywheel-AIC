package dev.engine_room.flywheel.backend.engine;

import org.jetbrains.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderSystem;

import dev.engine_room.flywheel.api.model.IndexSequence;
import dev.engine_room.flywheel.backend.gl.array.GlVertexArray;
import dev.engine_room.flywheel.backend.gl.buffer.GlBuffer;
import dev.engine_room.flywheel.backend.gl.buffer.GlBufferUsage;
import dev.engine_room.flywheel.lib.memory.MemoryBlock;
import it.unimi.dsi.fastutil.objects.Reference2IntMap;
import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;

public class IndexPool {
	private final GlBuffer ebo;

	/**
	 * 26.1.2 C 组: RenderPipeline 委托路径的索引 buffer（与 ebo 并行上传）。
	 */
	private GpuBuffer gpuEbo;

	private final Reference2IntMap<IndexSequence> indexCounts;
	private final Reference2IntMap<IndexSequence> firstIndices;

	private boolean dirty;

    public IndexPool() {
		ebo = new GlBuffer(GlBufferUsage.DYNAMIC_DRAW);

		indexCounts = new Reference2IntOpenHashMap<>();
		firstIndices = new Reference2IntOpenHashMap<>();

		indexCounts.defaultReturnValue(0);
	}

	public int firstIndex(IndexSequence sequence) {
		return firstIndices.getInt(sequence);
	}

	public void reset() {
		indexCounts.clear();
		firstIndices.clear();
		dirty = true;
	}

	public void updateCount(IndexSequence sequence, int indexCount) {
		int oldCount = indexCounts.getInt(sequence);
		int newCount = Math.max(oldCount, indexCount);

		if (newCount > oldCount) {
			indexCounts.put(sequence, newCount);
			dirty = true;
		}
	}

	/**
	 * @param encoder 非 null 时同步维护 GpuBuffer 副本（26.1.2 C 组 RenderPipeline 委托路径）
	 */
	public void flush(@Nullable CommandEncoder encoder) {
		if (!dirty) {
			return;
		}

		firstIndices.clear();
		dirty = false;

		long totalIndexCount = 0;

		for (int count : indexCounts.values()) {
			totalIndexCount += count;
		}

		final var indexBlock = MemoryBlock.malloc(totalIndexCount * Integer.BYTES);
		final long indexPtr = indexBlock.ptr();

		int firstIndex = 0;
		for (Reference2IntMap.Entry<IndexSequence> entries : indexCounts.reference2IntEntrySet()) {
			var indexSequence = entries.getKey();
			var indexCount = entries.getIntValue();

			firstIndices.put(indexSequence, firstIndex);

			indexSequence.fill(indexPtr + (long) firstIndex * Integer.BYTES, indexCount);

			firstIndex += indexCount;
		}

		ebo.upload(indexBlock);

		if (encoder != null) {
			// 26.1.2 C4: 同步维护 GpuBuffer 副本（RenderPipeline 委托路径），mapBuffer 持久映射直写零拷贝
			if (gpuEbo == null || gpuEbo.size() < indexBlock.size()) {
				if (gpuEbo != null) {
					gpuEbo.close();
				}
				gpuEbo = RenderSystem.getDevice()
						.createBuffer(() -> "flw_index_pool", GpuBuffer.USAGE_INDEX | GpuBuffer.USAGE_MAP_WRITE | GpuBuffer.USAGE_COPY_DST, indexBlock.size());
			}
			try (var mapped = encoder.mapBuffer(gpuEbo, false, true)) {
				MemoryUtil.memCopy(indexBlock.ptr(), MemoryUtil.memAddress(mapped.data()), indexBlock.size());
			}
		}

		indexBlock.free();
	}

	public void bind(GlVertexArray vertexArray) {
		vertexArray.setElementBuffer(ebo.handle());
	}

	/**
	 * 26.1.2 C 组: RenderPipeline 委托路径的索引 buffer。
	 */
	public GpuBuffer gpuEbo() {
		return gpuEbo;
	}

	public void delete() {
		ebo.delete();
		if (gpuEbo != null) {
			gpuEbo.close();
			gpuEbo = null;
		}
	}
}
