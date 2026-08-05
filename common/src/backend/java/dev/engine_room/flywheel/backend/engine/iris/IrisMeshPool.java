package dev.engine_room.flywheel.backend.engine.iris;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL32;
import org.lwjgl.system.MemoryUtil;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderSystem;

import dev.engine_room.flywheel.api.model.Mesh;
import dev.engine_room.flywheel.backend.engine.IndexPool;
import dev.engine_room.flywheel.backend.gl.array.GlVertexArray;
import dev.engine_room.flywheel.backend.iris.IrisVertex;
import dev.engine_room.flywheel.backend.iris.IrisVertexView;
import dev.engine_room.flywheel.backend.mixin.GlBufferAccessor;
import dev.engine_room.flywheel.backend.util.ReferenceCounted;
import dev.engine_room.flywheel.lib.memory.MemoryBlock;
import dev.engine_room.flywheel.lib.model.QuadMesh;
import dev.engine_room.flywheel.lib.model.RetexturedMesh;
import net.irisshaders.iris.vertices.NormalHelper;

/**
 * PLAN_IRIS_EMBEDDING.md S3：嵌入点网格池（基于 AIC {@code MeshPool} 改造）。
 * <p>
 * 与原生 MeshPool 的差异：
 * <ul>
 * <li>顶点布局换 {@link IrisVertex}（10 项扩展格式，Iris terrain 扩展属性）。</li>
 * <li>上传时计算扩展数据：meshCenter（视锥剔除）、tangent/midTexCoord（QuadMesh 用
 * Iris NormalHelper 真算，其余默认值）、entity/midBlock 常量。</li>
 * <li>mesh.write 已写扩展数据（IrisVertexFormats.TERRAIN 源）时跳过计算，只修正 midUV
 * （退化三角形防御）。</li>
 * </ul>
 */
public class IrisMeshPool {
	private final IrisVertexView vertexView;
	private final Map<Mesh, PooledMesh> meshes = new HashMap<>();
	private final List<PooledMesh> meshList = new ArrayList<>();
	private final List<PooledMesh> recentlyAllocated = new ArrayList<>();

	/**
	 * 26.1.2 C 组同款：RenderPipeline 委托路径的顶点 buffer（嵌入点路径只走裸 GL，
	 * GpuBuffer 副本由 {@link #flush(CommandEncoder)} 的 encoder 参数驱动）。
	 */
	private GpuBuffer gpuVbo;
	private final IndexPool indexPool;

	private boolean dirty;
	private boolean anyToRemove;

	public IrisMeshPool() {
		vertexView = IrisVertex.createVertexView();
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
			// 与 MeshPool.alloc 同款修复：已删条目可能仍留在 map（flush 只在 dirty 时
			// processDeletions），同模型再次 alloc 必须重建，否则 acquire() 抛异常。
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
	public PooledMesh get(Mesh mesh) {
		return meshes.get(mesh);
	}

	public void flush() {
		flush(null);
	}

	/**
	 * @param encoder 非 null 时同步维护 GpuBuffer 副本（与 MeshPool.flush 同款）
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
		meshList.removeIf(pooledMesh -> {
			boolean deleted = pooledMesh.isDeleted();
			if (deleted) {
				// 与 MeshPool 同款：按 key+value 删除，防同模型重建后误删活条目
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

			mesh.meshCenter = computeMeshCenter(vertexView);

			if (!vertexView.consumeExtendedWriteFlag()) {
				Mesh baseMesh = mesh.mesh;

				while (baseMesh instanceof RetexturedMesh retextured) {
					baseMesh = retextured.mesh();
				}

				if (baseMesh instanceof QuadMesh quad) {
					computeExtendedQuadData(quad, vertexView);
				} else {
					computeExtendedData(baseMesh, vertexView);
				}
			} else {
				// 顶点格式已是 IrisVertexFormats.TERRAIN，mesh 必为 QuadMesh：
				// 只修正 midUV（Create 水车等退化三角形会破坏 Iris 的 midTexCoord 算法）
				patchMidUVCoords(mesh.mesh, vertexView);
			}

			byteIndex += mesh.byteSize();
			baseVertex += mesh.vertexCount();
		}

		if (encoder != null) {
			// 26.1.2 C4 同款：mapBuffer 持久映射直写零拷贝
			if (gpuVbo == null || gpuVbo.size() < vertexBlock.size()) {
				if (gpuVbo != null) {
					gpuVbo.close();
				}
				gpuVbo = RenderSystem.getDevice()
						.createBuffer(() -> "flw_iris_mesh_pool", GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_MAP_WRITE | GpuBuffer.USAGE_COPY_DST, vertexBlock.size());
			}
			try (var mapped = encoder.mapBuffer(gpuVbo, false, true)) {
				MemoryUtil.memCopy(vertexBlock.ptr(), MemoryUtil.memAddress(mapped.data()), vertexBlock.size());
			}
		}

		vertexBlock.free();
	}

	private Vector3f computeMeshCenter(IrisVertexView vertexView) {
		float minX = Float.MAX_VALUE;
		float minY = Float.MAX_VALUE;
		float minZ = Float.MAX_VALUE;
		float maxX = -Float.MAX_VALUE;
		float maxY = -Float.MAX_VALUE;
		float maxZ = -Float.MAX_VALUE;

		for (int i = 0; i < vertexView.vertexCount(); i++) {
			float x = vertexView.x(i);
			float y = vertexView.y(i);
			float z = vertexView.z(i);

			if (x < minX) {
				minX = x;
			}

			if (x > maxX) {
				maxX = x;
			}

			if (y < minY) {
				minY = y;
			}

			if (y > maxY) {
				maxY = y;
			}

			if (z < minZ) {
				minZ = z;
			}

			if (z > maxZ) {
				maxZ = z;
			}
		}

		return new Vector3f((minX + maxX) / 2.0f, (minY + maxY) / 2.0f, (minZ + maxZ) / 2.0f);
	}

	private void computeExtendedQuadData(QuadMesh mesh, IrisVertexView vertexView) {
		var quadCnt = mesh.vertexCount() / 4;

		var uArr = new float[4];
		var vArr = new float[4];

		for (int q = 0; q < quadCnt; q++) {
			int base = q * 4;

			float normalX = 0;
			float normalY = 0;
			float normalZ = 0;
			int uvCnt = 0;

			top:
			for (int vId = 0; vId < 4; vId++) {
				int idx = base + vId;

				normalX += vertexView.normalX(idx);
				normalY += vertexView.normalY(idx);
				normalZ += vertexView.normalZ(idx);

				float u = vertexView.u(idx);
				float v = vertexView.v(idx);

				for (int i = 0; i < uvCnt; i++) {
					if (uArr[i] == u && vArr[i] == v) {
						continue top;
					}
				}

				uArr[uvCnt] = u;
				vArr[uvCnt] = v;
				uvCnt += 1;
			}

			normalX /= 4.0F;
			normalY /= 4.0F;
			normalZ /= 4.0F;

			float midU = 0;
			float midV = 0;

			for (int i = 0; i < uvCnt; i++) {
				midU += uArr[i];
				midV += vArr[i];
			}

			midU /= uvCnt;
			midV /= uvCnt;

			int tangent = NormalHelper.computeTangent(normalX, normalY, normalZ,
					vertexView.x(base + 0), vertexView.y(base + 0), vertexView.z(base + 0), vertexView.u(base + 0), vertexView.v(base + 0),
					vertexView.x(base + 1), vertexView.y(base + 1), vertexView.z(base + 1), vertexView.u(base + 1), vertexView.v(base + 1),
					vertexView.x(base + 2), vertexView.y(base + 2), vertexView.z(base + 2), vertexView.u(base + 2), vertexView.v(base + 2));

			for (int vId = 0; vId < 4; vId++) {
				vertexView.packedEntity(base + vId, 0xFFFFFFFF);
				vertexView.midU(base + vId, midU);
				vertexView.midV(base + vId, midV);
				vertexView.packedTangent(base + vId, tangent);
				vertexView.packedMidBlock(base + vId, 0xFF << 24);
			}
		}
	}

	private void computeExtendedData(Mesh mesh, IrisVertexView vertexView) {
		for (int i = 0; i < mesh.vertexCount(); i++) {
			vertexView.packedEntity(i, 0xFFFFFFFF);
			vertexView.midU(i, 0);
			vertexView.midV(i, 0);
			vertexView.packedTangent(i, 0);
			vertexView.packedMidBlock(i, 0xFF << 24);
		}
	}

	// Create 的部分方块（如水车）是带退化三角形的 QuadMesh，会破坏 Iris 的 midTexCoord 算法
	private void patchMidUVCoords(Mesh mesh, IrisVertexView vertexView) {
		var quadCnt = mesh.vertexCount() / 4;

		var uArr = new float[4];
		var vArr = new float[4];

		for (int q = 0; q < quadCnt; q++) {
			int base = q * 4;

			int uvCnt = 0;

			top:
			for (int vId = 0; vId < 4; vId++) {
				int idx = base + vId;
				float u = vertexView.u(idx);
				float v = vertexView.v(idx);

				for (int i = 0; i < uvCnt; i++) {
					if (uArr[i] == u && vArr[i] == v) {
						continue top;
					}
				}

				uArr[uvCnt] = u;
				vArr[uvCnt] = v;
				uvCnt += 1;
			}

			float midU = 0;
			float midV = 0;

			for (int i = 0; i < uvCnt; i++) {
				midU += uArr[i];
				midV += vArr[i];
			}

			midU /= uvCnt;
			midV /= uvCnt;

			for (int vId = 0; vId < 4; vId++) {
				vertexView.midU(base + vId, midU);
				vertexView.midV(base + vId, midV);
			}
		}
	}

	/**
	 * 裸 GL 路径的 VAO 绑定（嵌入点只用裸 GL，GpuBuffer 句柄每帧解析，适配重建）。
	 */
	public void bind(GlVertexArray vertexArray) {
		indexPool.bind(vertexArray);
		if (gpuVbo != null) {
			vertexArray.bindVertexBuffer(0, ((GlBufferAccessor) gpuVbo).flywheel$handle(), 0, IrisVertex.STRIDE);
		}
		vertexArray.bindAttributes(0, 0, IrisVertex.ATTRIBUTES);
	}

	public GpuBuffer gpuVbo() {
		return gpuVbo;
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

	public class PooledMesh extends ReferenceCounted {
		public static final int INVALID_BASE_VERTEX = -1;

		private final Mesh mesh;
		private int baseVertex = INVALID_BASE_VERTEX;
		private Vector3f meshCenter = new Vector3f();

		private PooledMesh(Mesh mesh) {
			this.mesh = mesh;
		}

		public int vertexCount() {
			return mesh.vertexCount();
		}

		public int byteSize() {
			return mesh.vertexCount() * IrisVertex.STRIDE;
		}

		public int indexCount() {
			return mesh.indexCount();
		}

		public int baseVertex() {
			return baseVertex;
		}

		public int firstIndex() {
			return IrisMeshPool.this.indexPool.firstIndex(mesh.indexSequence());
		}

		public long firstIndexByteOffset() {
			return (long) firstIndex() * Integer.BYTES;
		}

		public boolean isInvalid() {
			return mesh.vertexCount() == 0 || baseVertex == INVALID_BASE_VERTEX || isDeleted();
		}

		/**
		 * 包围盒中心（视锥剔除用；嵌入点 DrawManager 在排序时查询）。
		 */
		public Vector3f meshCenter() {
			return meshCenter;
		}

		/**
		 * 裸 GL 绘制调用（glDrawElements[Instanced]BaseVertex）。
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
			IrisMeshPool.this.dirty = true;
			IrisMeshPool.this.anyToRemove = true;
		}
	}
}
