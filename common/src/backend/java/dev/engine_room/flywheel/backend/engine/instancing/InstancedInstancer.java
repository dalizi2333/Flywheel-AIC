package dev.engine_room.flywheel.backend.engine.instancing;

import java.util.ArrayList;
import java.util.List;

import org.jetbrains.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderSystem;

import dev.engine_room.flywheel.api.instance.Instance;
import dev.engine_room.flywheel.api.instance.InstanceWriter;
import dev.engine_room.flywheel.backend.engine.BaseInstancer;
import dev.engine_room.flywheel.backend.engine.InstancerKey;
import dev.engine_room.flywheel.backend.gl.TextureBuffer;
import dev.engine_room.flywheel.backend.mixin.GlBufferAccessor;

public class InstancedInstancer<I extends Instance> extends BaseInstancer<I> {
	private final int instanceStride;

	private final InstanceWriter<I> writer;
	@Nullable
	private GpuBuffer vbo;

	private final List<InstancedDraw> draws = new ArrayList<>();

	public InstancedInstancer(InstancerKey<I> key, Recreate<I> recreate) {
		super(key, recreate);
		var layout = type.layout();
		// RED8I texel buffer: 1 byte/texel, no alignment requirement.
		// Must match shader-side stride in BufferTextureInstanceComponent (layout.byteSize()).
		instanceStride = layout.byteSize();
		writer = type.writer();
	}

	public List<InstancedDraw> draws() {
		return draws;
	}

	public void init() {
	}

	public void updateBuffer(CommandEncoder encoder) {
		if (changed.isEmpty()) {
			return;
		}

		int byteSize = instanceStride * instances.size();
		if (needsToGrow(byteSize)) {
			// 26.1.2 C13: 利用 MC 持久映射，mapBuffer 直接写入 GPU 内存（零拷贝），无需临时 malloc。
			if (vbo == null || vbo.size() < byteSize) {
				if (vbo != null) {
					vbo.close();
				}
				vbo = RenderSystem.getDevice()
						.createBuffer(() -> "flw_instances", GpuBuffer.USAGE_UNIFORM_TEXEL_BUFFER | GpuBuffer.USAGE_MAP_WRITE | GpuBuffer.USAGE_COPY_DST, increaseSize(byteSize));
			}

			try (var mapped = encoder.mapBuffer(vbo, false, true)) {
				writeAll(MemoryUtil.memAddress(mapped.data()));
			}
		} else {
			writeChanged(encoder);
		}

		changed.clear();
	}

	private void writeChanged(CommandEncoder encoder) {
		changed.forEachSetSpan((startInclusive, endInclusive) -> {
			// Generally we're good about ensuring we don't have changed bits set out of bounds, but check just in case
			if (startInclusive >= instances.size()) {
				return;
			}
			int actualEnd = Math.min(endInclusive, instances.size() - 1);
			long spanSize = (long) instanceStride * (actualEnd - startInclusive + 1);
			try (var mapped = encoder.mapBuffer(vbo.slice((long) startInclusive * instanceStride, spanSize), false, true)) {
				long ptr = MemoryUtil.memAddress(mapped.data());
				for (int i = startInclusive; i <= actualEnd; i++) {
					writer.write(ptr, instances.get(i));
					ptr += instanceStride;
				}
			}
		});
	}

	private void writeAll(long ptr) {
		for (I instance : instances) {
			writer.write(ptr, instance);
			ptr += instanceStride;
		}
	}

	private long increaseSize(long capacity) {
		return Math.max(capacity + (long) instanceStride * 16, (long) (capacity * 1.6));
	}

	public boolean needsToGrow(long capacity) {
		if (capacity < 0) {
			throw new IllegalArgumentException("Size " + capacity + " < 0");
		}

		if (capacity == 0) {
			return false;
		}

        return vbo == null || capacity > vbo.size();
    }

	public void parallelUpdate() {
		if (deleted.isEmpty()) {
			return;
		}

		// Figure out which elements are to be removed.
		final int oldSize = this.instances.size();
		int removeCount = deleted.cardinality();

		if (oldSize == removeCount) {
			clear();
			return;
		}

		final int newSize = oldSize - removeCount;

		// Start from the first deleted index.
		int writePos = deleted.nextSetBit(0);

		if (writePos < newSize) {
			// Since we'll be shifting everything into this space we can consider it all changed.
			changed.set(writePos, newSize);
		}

		// We definitely shouldn't consider the deleted instances as changed though,
		// else we might try some out of bounds accesses later.
		changed.clear(newSize, oldSize);

		// Punch out the deleted instances, shifting over surviving instances to fill their place.
		for (int scanPos = writePos; (scanPos < oldSize) && (writePos < newSize); scanPos++, writePos++) {
			// Find next non-deleted element.
			scanPos = deleted.nextClearBit(scanPos);

			if (scanPos != writePos) {
				// Grab the old instance/handle from scanPos...
				var handle = handles.get(scanPos);
				I instance = instances.get(scanPos);

				// ... and move it to writePos.
				handles.set(writePos, handle);
				instances.set(writePos, instance);

				// Make sure the handle knows it's been moved
				handle.index = writePos;
			}
		}

		deleted.clear();
		instances.subList(newSize, oldSize)
				.clear();
		handles.subList(newSize, oldSize)
				.clear();
	}

	public void delete() {
		if (vbo == null) {
			return;
		}
		vbo.close();
		vbo = null;

		for (InstancedDraw instancedDraw : draws) {
			instancedDraw.delete();
		}
	}

	public void addDrawCall(InstancedDraw instancedDraw) {
		draws.add(instancedDraw);
	}

	@Nullable
	public GpuBuffer vbo() {
		return vbo;
	}

	/**
	 * C10: 裸 GL OIT 路径的实例 texel 绑定（glBindTexture + glTexBuffer，句柄每帧解析）。
	 * RenderPipeline 委托路径经 {@link #vbo()} + setUniform，不经此方法。
	 */
	public void bind(TextureBuffer buffer) {
		if (vbo == null) {
			return;
		}
		buffer.bind(((GlBufferAccessor) vbo).flywheel$handle());
	}
}
