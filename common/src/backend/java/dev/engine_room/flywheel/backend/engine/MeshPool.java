package dev.engine_room.flywheel.backend.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL32;
import org.lwjgl.system.MemoryUtil;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderSystem;

import dev.engine_room.flywheel.api.model.Mesh;
import dev.engine_room.flywheel.backend.InternalVertex;
import dev.engine_room.flywheel.backend.gl.array.GlVertexArray;
import dev.engine_room.flywheel.backend.mixin.GlBufferAccessor;
import dev.engine_room.flywheel.backend.util.ReferenceCounted;
import dev.engine_room.flywheel.lib.memory.MemoryBlock;
import dev.engine_room.flywheel.lib.vertex.VertexView;

public class MeshPool {
	private final VertexView vertexView;
	private final Map<Mesh, PooledMesh> meshes = new HashMap<>();
	private final List<PooledMesh> meshList = new ArrayList<>();
	private final List<PooledMesh> recentlyAllocated = new ArrayList<>();

	/**
	 * 26.1.2 C 组: RenderPipeline 委托路径的顶点 buffer。
	 */
	private GpuBuffer gpuVbo;
	private final IndexPool indexPool;

	private boolean dirty;
	private boolean anyToRemove;

	/**
	 * Create a new mesh pool.
	 */
	public MeshPool() {
		vertexView = InternalVertex.createVertexView();
		indexPool = new IndexPool();
	}

	/**
	 * Allocate a model in the arena.
	 *
	 * @param mesh The model to allocate.
	 * @return A handle to the allocated model.
	 */
	public PooledMesh alloc(Mesh mesh) {
		var pooled = meshes.get(mesh);
		if (pooled == null || pooled.isDeleted()) {
			// 已删条目可能仍留在 map（flush 只在 dirty 时 processDeletions，而 allDraws 空时
			// render/upload 提前 return、flush 不跑）——同模型再次 alloc 必须重建，否则
			// acquire() 抛 "Tried to acquire deleted instance"（runClient 实测：拆光后放置同模型即崩）。
			pooled = _alloc(mesh);
			meshes.put(mesh, pooled);
		}
		return pooled;
	}

	private PooledMesh _alloc(Mesh m) {
		PooledMesh bufferedModel = new PooledMesh(m);
		meshList.add(bufferedModel);
		recentlyAllocated.add(bufferedModel);

		dirty = true;
		return bufferedModel;
	}

	@Nullable
	public MeshPool.PooledMesh get(Mesh mesh) {
		return meshes.get(mesh);
	}

	public void flush() {
		flush(null);
	}

	/**
	 * @param encoder 非 null 时同步维护 GpuBuffer 副本（26.1.2 C 组 RenderPipeline 委托路径）
	 */
	public void flush(@Nullable CommandEncoder encoder) {
        if (!dirty) {
            return;
        }

		if (anyToRemove) {
			anyToRemove = false;
			processDeletions();
		}

		if (!recentlyAllocated.isEmpty()) {
			// Otherwise, just update the index with the new counts.
			for (PooledMesh mesh : recentlyAllocated) {
				indexPool.updateCount(mesh.mesh.indexSequence(), mesh.indexCount());
			}
			indexPool.flush(encoder);
			recentlyAllocated.clear();
		}

		uploadAll(encoder);
        dirty = false;
    }

	private void processDeletions() {
		// remove deleted meshes
		meshList.removeIf(pooledMesh -> {
			boolean deleted = pooledMesh.isDeleted();
			if (deleted) {
				// 按 key+value 删除：stale 条目与重建条目共享同一 Mesh key（alloc 修复后
				// 已删条目可能已被同模型重建的新 PooledMesh 覆盖），key 式删除会误删活条目，
				// 导致每轮“拆→放”周期向 meshList/GPU VBO 泄漏一份顶点数据。
				meshes.remove(pooledMesh.mesh, pooledMesh);
			}
			return deleted;
		});
	}

	private void uploadAll(@Nullable CommandEncoder encoder) {
		long neededSize = 0;
		for (PooledMesh mesh : meshList) {
			neededSize += mesh.byteSize();
		}

		final var vertexBlock = MemoryBlock.malloc(neededSize);
		final long vertexPtr = vertexBlock.ptr();

		int byteIndex = 0;
		int baseVertex = 0;
		for (PooledMesh mesh : meshList) {
			mesh.baseVertex = baseVertex;

			vertexView.ptr(vertexPtr + byteIndex);
			vertexView.vertexCount(mesh.vertexCount());
			mesh.mesh.write(vertexView);

			byteIndex += mesh.byteSize();
			baseVertex += mesh.vertexCount();
		}

		if (encoder != null) {
			// 26.1.2 C4: 同步维护 GpuBuffer 副本（RenderPipeline 委托路径），mapBuffer 持久映射直写零拷贝
			if (gpuVbo == null || gpuVbo.size() < vertexBlock.size()) {
				if (gpuVbo != null) {
					gpuVbo.close();
				}
				gpuVbo = RenderSystem.getDevice()
						.createBuffer(() -> "flw_mesh_pool", GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_MAP_WRITE | GpuBuffer.USAGE_COPY_DST, vertexBlock.size());
			}
			try (var mapped = encoder.mapBuffer(gpuVbo, false, true)) {
				MemoryUtil.memCopy(vertexBlock.ptr(), MemoryUtil.memAddress(mapped.data()), vertexBlock.size());
			}
		}

		vertexBlock.free();
	}

	/**
	 * 26.1.2 C 组: RenderPipeline 委托路径的顶点/索引 buffer。
	 */
	public GpuBuffer gpuVbo() {
		return gpuVbo;
	}

	/**
	 * C10: 裸 GL OIT 路径的 VAO 绑定（vbo/ebo 句柄每帧解析，适配 GpuBuffer 重建）。
	 * RenderPipeline 委托路径经 {@link #gpuVbo} + setVertexBuffer，不经此方法。
	 */
	public void bind(GlVertexArray vertexArray) {
		indexPool.bind(vertexArray);
		if (gpuVbo != null) {
			vertexArray.bindVertexBuffer(0, ((GlBufferAccessor) gpuVbo).flywheel$handle(), 0, InternalVertex.STRIDE);
		}
		vertexArray.bindAttributes(0, 0, InternalVertex.ATTRIBUTES);
	}

	public GpuBuffer gpuEbo() {
		return indexPool.gpuEbo();
	}

	public void delete() {
		if (gpuVbo != null) {
			gpuVbo.close();
			gpuVbo = null;
		}
		indexPool.delete();
		meshes.clear();
		meshList.clear();
	}

	public List<PooledMesh> pooledMeshes() {
		return meshList;
	}

	public class PooledMesh extends ReferenceCounted {
		public static final int INVALID_BASE_VERTEX = -1;

		private final Mesh mesh;
		private int baseVertex = INVALID_BASE_VERTEX;

		private PooledMesh(Mesh mesh) {
			this.mesh = mesh;
		}

		public int vertexCount() {
			return mesh.vertexCount();
		}

		public int byteSize() {
			return mesh.vertexCount() * InternalVertex.STRIDE;
		}

		public int indexCount() {
			return mesh.indexCount();
		}

		public int baseVertex() {
			return baseVertex;
		}

		public int firstIndex() {
			return MeshPool.this.indexPool.firstIndex(mesh.indexSequence());
		}

		public long firstIndexByteOffset() {
			return (long) firstIndex() * Integer.BYTES;
		}

		public boolean isInvalid() {
			return mesh.vertexCount() == 0 || baseVertex == INVALID_BASE_VERTEX || isDeleted();
		}

		/**
		 * C10: 裸 GL OIT 路径的绘制调用（glDrawElements[Instanced]BaseVertex）。
		 * RenderPipeline 委托路径经 pass.drawIndexed，不经此方法。
		 */
		public void draw(int instanceCount) {
			if (instanceCount <= 0) {
				return; // 0 实例必须跳过（else 分支的 glDrawElementsBaseVertex 会画 1 个实例）
			}
			if (instanceCount > 1) {
				GL32.glDrawElementsInstancedBaseVertex(GL32.GL_TRIANGLES, mesh.indexCount(), GL32.GL_UNSIGNED_INT, firstIndexByteOffset(), instanceCount, baseVertex);
			} else {
				GL32.glDrawElementsBaseVertex(GL32.GL_TRIANGLES, mesh.indexCount(), GL32.GL_UNSIGNED_INT, firstIndexByteOffset(), baseVertex);
			}
		}

		@Override
		protected void _delete() {
			MeshPool.this.dirty = true;
			MeshPool.this.anyToRemove = true;
		}
	}
}
