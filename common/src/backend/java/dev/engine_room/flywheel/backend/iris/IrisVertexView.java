package dev.engine_room.flywheel.backend.iris;

import org.lwjgl.system.MemoryUtil;

import dev.engine_room.flywheel.lib.math.DataPacker;
import dev.engine_room.flywheel.lib.vertex.AbstractVertexView;

/**
 * PLAN_IRIS_EMBEDDING.md S3：{@link IrisVertex} 布局的顶点视图。
 * <p>
 * 字段偏移在静态初始化时从 {@link IrisVertex#LAYOUT} 解析（对齐规则以 LayoutBuilder
 * 为准，不手写魔法数）；overlay 尾置（offset 52）以与 IrisTerrainVertexView 单次
 * memcpy 兼容。扩展字段（entity/midTexCoord/tangent/midBlock）在 mesh 上传时计算。
 */
public class IrisVertexView extends AbstractVertexView {
	private static final long STRIDE = IrisVertex.STRIDE;

	private static final int OFFSET_POSITION = offset("position");
	private static final int OFFSET_COLOR = offset("color");
	private static final int OFFSET_TEX = offset("tex");
	private static final int OFFSET_LIGHT = offset("light");
	private static final int OFFSET_NORMAL = offset("normal");
	private static final int OFFSET_ENTITY = offset("entity");
	private static final int OFFSET_MID_TEX_COORD = offset("midTexCoord");
	private static final int OFFSET_TANGENT = offset("tangent");
	private static final int OFFSET_MID_BLOCK = offset("midBlock");
	private static final int OFFSET_OVERLAY = offset("overlay");

	private boolean isPreviousWriteExtended = false;

	private static int offset(String name) {
		return IrisVertex.LAYOUT.asMap().get(name).byteOffset();
	}

	/**
	 * 标记上一次写入为"已含扩展数据"（mesh.write 对 IrisVertexFormats.TERRAIN 格式
	 * 设置；上传时据此跳过扩展计算，只修正 midUV）。
	 */
	public void flagWriteAsExtended() {
		isPreviousWriteExtended = true;
	}

	public boolean consumeExtendedWriteFlag() {
		var state = isPreviousWriteExtended;
		isPreviousWriteExtended = false;
		return state;
	}

	@Override
	public long stride() {
		return STRIDE;
	}

	@Override
	public float x(int index) {
		return MemoryUtil.memGetFloat(ptr + index * STRIDE + OFFSET_POSITION);
	}

	@Override
	public float y(int index) {
		return MemoryUtil.memGetFloat(ptr + index * STRIDE + OFFSET_POSITION + 4);
	}

	@Override
	public float z(int index) {
		return MemoryUtil.memGetFloat(ptr + index * STRIDE + OFFSET_POSITION + 8);
	}

	@Override
	public float r(int index) {
		return DataPacker.unpackNormU8(MemoryUtil.memGetByte(ptr + index * STRIDE + OFFSET_COLOR));
	}

	@Override
	public float g(int index) {
		return DataPacker.unpackNormU8(MemoryUtil.memGetByte(ptr + index * STRIDE + OFFSET_COLOR + 1));
	}

	@Override
	public float b(int index) {
		return DataPacker.unpackNormU8(MemoryUtil.memGetByte(ptr + index * STRIDE + OFFSET_COLOR + 2));
	}

	@Override
	public float a(int index) {
		return DataPacker.unpackNormU8(MemoryUtil.memGetByte(ptr + index * STRIDE + OFFSET_COLOR + 3));
	}

	@Override
	public float u(int index) {
		return MemoryUtil.memGetFloat(ptr + index * STRIDE + OFFSET_TEX);
	}

	@Override
	public float v(int index) {
		return MemoryUtil.memGetFloat(ptr + index * STRIDE + OFFSET_TEX + 4);
	}

	@Override
	public int light(int index) {
		return MemoryUtil.memGetInt(ptr + index * STRIDE + OFFSET_LIGHT);
	}

	@Override
	public float normalX(int index) {
		return DataPacker.unpackNormI8(MemoryUtil.memGetByte(ptr + index * STRIDE + OFFSET_NORMAL));
	}

	@Override
	public float normalY(int index) {
		return DataPacker.unpackNormI8(MemoryUtil.memGetByte(ptr + index * STRIDE + OFFSET_NORMAL + 1));
	}

	@Override
	public float normalZ(int index) {
		return DataPacker.unpackNormI8(MemoryUtil.memGetByte(ptr + index * STRIDE + OFFSET_NORMAL + 2));
	}

	public short entityX(int index) {
		return MemoryUtil.memGetShort(ptr + index * STRIDE + OFFSET_ENTITY);
	}

	public short entityY(int index) {
		return MemoryUtil.memGetShort(ptr + index * STRIDE + OFFSET_ENTITY + 2);
	}

	public int packedEntity(int index) {
		return MemoryUtil.memGetInt(ptr + index * STRIDE + OFFSET_ENTITY);
	}

	public float midU(int index) {
		return MemoryUtil.memGetFloat(ptr + index * STRIDE + OFFSET_MID_TEX_COORD);
	}

	public float midV(int index) {
		return MemoryUtil.memGetFloat(ptr + index * STRIDE + OFFSET_MID_TEX_COORD + 4);
	}

	public float tangentX(int index) {
		return DataPacker.unpackNormI8(MemoryUtil.memGetByte(ptr + index * STRIDE + OFFSET_TANGENT));
	}

	public float tangentY(int index) {
		return DataPacker.unpackNormI8(MemoryUtil.memGetByte(ptr + index * STRIDE + OFFSET_TANGENT + 1));
	}

	public float tangentZ(int index) {
		return DataPacker.unpackNormI8(MemoryUtil.memGetByte(ptr + index * STRIDE + OFFSET_TANGENT + 2));
	}

	public float tangentW(int index) {
		return DataPacker.unpackNormI8(MemoryUtil.memGetByte(ptr + index * STRIDE + OFFSET_TANGENT + 3));
	}

	public int packedTangent(int index) {
		return MemoryUtil.memGetInt(ptr + index * STRIDE + OFFSET_TANGENT);
	}

	public byte midBlockX(int index) {
		return MemoryUtil.memGetByte(ptr + index * STRIDE + OFFSET_MID_BLOCK);
	}

	public byte midBlockY(int index) {
		return MemoryUtil.memGetByte(ptr + index * STRIDE + OFFSET_MID_BLOCK + 1);
	}

	public byte midBlockZ(int index) {
		return MemoryUtil.memGetByte(ptr + index * STRIDE + OFFSET_MID_BLOCK + 2);
	}

	public byte midBlockW(int index) {
		return MemoryUtil.memGetByte(ptr + index * STRIDE + OFFSET_MID_BLOCK + 3);
	}

	public int packedMidBlock(int index) {
		return MemoryUtil.memGetInt(ptr + index * STRIDE + OFFSET_MID_BLOCK);
	}

	@Override
	public int overlay(int index) {
		return MemoryUtil.memGetInt(ptr + index * STRIDE + OFFSET_OVERLAY);
	}

	@Override
	public void x(int index, float x) {
		MemoryUtil.memPutFloat(ptr + index * STRIDE + OFFSET_POSITION, x);
	}

	@Override
	public void y(int index, float y) {
		MemoryUtil.memPutFloat(ptr + index * STRIDE + OFFSET_POSITION + 4, y);
	}

	@Override
	public void z(int index, float z) {
		MemoryUtil.memPutFloat(ptr + index * STRIDE + OFFSET_POSITION + 8, z);
	}

	@Override
	public void r(int index, float r) {
		MemoryUtil.memPutByte(ptr + index * STRIDE + OFFSET_COLOR, DataPacker.packNormU8(r));
	}

	@Override
	public void g(int index, float g) {
		MemoryUtil.memPutByte(ptr + index * STRIDE + OFFSET_COLOR + 1, DataPacker.packNormU8(g));
	}

	@Override
	public void b(int index, float b) {
		MemoryUtil.memPutByte(ptr + index * STRIDE + OFFSET_COLOR + 2, DataPacker.packNormU8(b));
	}

	@Override
	public void a(int index, float a) {
		MemoryUtil.memPutByte(ptr + index * STRIDE + OFFSET_COLOR + 3, DataPacker.packNormU8(a));
	}

	@Override
	public void u(int index, float u) {
		MemoryUtil.memPutFloat(ptr + index * STRIDE + OFFSET_TEX, u);
	}

	@Override
	public void v(int index, float v) {
		MemoryUtil.memPutFloat(ptr + index * STRIDE + OFFSET_TEX + 4, v);
	}

	@Override
	public void light(int index, int light) {
		MemoryUtil.memPutInt(ptr + index * STRIDE + OFFSET_LIGHT, light);
	}

	@Override
	public void normalX(int index, float normalX) {
		MemoryUtil.memPutByte(ptr + index * STRIDE + OFFSET_NORMAL, DataPacker.packNormI8(normalX));
	}

	@Override
	public void normalY(int index, float normalY) {
		MemoryUtil.memPutByte(ptr + index * STRIDE + OFFSET_NORMAL + 1, DataPacker.packNormI8(normalY));
	}

	@Override
	public void normalZ(int index, float normalZ) {
		MemoryUtil.memPutByte(ptr + index * STRIDE + OFFSET_NORMAL + 2, DataPacker.packNormI8(normalZ));
	}

	public void packedEntity(int index, int entity) {
		MemoryUtil.memPutInt(ptr + index * STRIDE + OFFSET_ENTITY, entity);
	}

	public void midU(int index, float midU) {
		MemoryUtil.memPutFloat(ptr + index * STRIDE + OFFSET_MID_TEX_COORD, midU);
	}

	public void midV(int index, float midV) {
		MemoryUtil.memPutFloat(ptr + index * STRIDE + OFFSET_MID_TEX_COORD + 4, midV);
	}

	public void packedTangent(int index, int tangent) {
		MemoryUtil.memPutInt(ptr + index * STRIDE + OFFSET_TANGENT, tangent);
	}

	public void packedMidBlock(int index, int midBlock) {
		MemoryUtil.memPutInt(ptr + index * STRIDE + OFFSET_MID_BLOCK, midBlock);
	}

	@Override
	public void overlay(int index, int overlay) {
		MemoryUtil.memPutInt(ptr + index * STRIDE + OFFSET_OVERLAY, overlay);
	}
}
