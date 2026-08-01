package dev.engine_room.flywheel.backend.engine;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import net.minecraft.core.SectionPos;

/**
 * {@link LightLut} 纯数据结构测试：三级（Y→X→Z）稀疏索引的增删、rebase 与扁平化。
 * LUT 存储值为 arena index + 1，0 表示空洞（供着色器直接消费）。
 */
class TestLightLut {
	@Test
	void addAndNavigate() {
		var lut = new LightLut();
		lut.add(SectionPos.asLong(1, 2, 3), 5);

		var yLayer = lut.indices.get(2);
		Assertions.assertNotNull(yLayer);
		var xLayer = yLayer.get(1);
		Assertions.assertNotNull(xLayer);
		// 存的是 index + 1
		Assertions.assertEquals(6, xLayer.get(3));
	}

	@Test
	void emptyLutNavigatesToNull() {
		var lut = new LightLut();
		Assertions.assertNull(lut.indices.get(0));
	}

	@Test
	void multipleSectionsResolve() {
		var lut = new LightLut();
		lut.add(SectionPos.asLong(0, 0, 0), 0);
		lut.add(SectionPos.asLong(3, 0, 0), 1);
		lut.add(SectionPos.asLong(0, 0, 7), 2);
		lut.add(SectionPos.asLong(0, 4, 0), 3);

		Assertions.assertEquals(1, lut.indices.get(0).get(0).get(0));
		Assertions.assertEquals(2, lut.indices.get(0).get(3).get(0));
		Assertions.assertEquals(3, lut.indices.get(0).get(0).get(7));
		Assertions.assertEquals(4, lut.indices.get(4).get(0).get(0));
	}

	@Test
	void negativeCoordinatesAndRebase() {
		var lut = new LightLut();
		lut.add(SectionPos.asLong(-5, -10, -3), 7);
		// 触发 X 层扩容与 Y 层 rebase
		lut.add(SectionPos.asLong(1, -10, -3), 2);
		lut.add(SectionPos.asLong(-5, -20, -3), 4);

		Assertions.assertEquals(8, lut.indices.get(-10).get(-5).get(-3));
		Assertions.assertEquals(3, lut.indices.get(-10).get(1).get(-3));
		Assertions.assertEquals(5, lut.indices.get(-20).get(-5).get(-3));
	}

	@Test
	void overwriteSameSection() {
		var lut = new LightLut();
		var section = SectionPos.asLong(1, 1, 1);
		lut.add(section, 1);
		lut.add(section, 9);

		Assertions.assertEquals(10, lut.indices.get(1).get(1).get(1));
	}

	@Test
	void removeClearsToZero() {
		var lut = new LightLut();
		var a = SectionPos.asLong(0, 0, 0);
		var b = SectionPos.asLong(0, 0, 5);
		lut.add(a, 1);
		lut.add(b, 2);

		lut.remove(a);

		Assertions.assertEquals(0, lut.indices.get(0).get(0).get(0));
		Assertions.assertEquals(3, lut.indices.get(0).get(0).get(5));
	}

	@Test
	void removeMissingSectionIsNoop() {
		var lut = new LightLut();
		lut.add(SectionPos.asLong(0, 0, 0), 1);
		// 不存在的 Y / X / Z 分支都不应抛异常
		lut.remove(SectionPos.asLong(0, 9, 0));
		lut.remove(SectionPos.asLong(9, 0, 0));
		lut.remove(SectionPos.asLong(0, 0, 9));

		Assertions.assertEquals(2, lut.indices.get(0).get(0).get(0));
	}

	@Test
	void pruneReclaimsEmptyLayers() {
		var lut = new LightLut();
		var section = SectionPos.asLong(1, 2, 3);
		lut.add(section, 5);
		lut.remove(section);

		lut.prune();

		Assertions.assertNull(lut.indices.get(2));
	}

	@Test
	void pruneKeepsOccupiedLayers() {
		var lut = new LightLut();
		var a = SectionPos.asLong(0, 0, 0);
		var b = SectionPos.asLong(0, 0, 10);
		lut.add(a, 1);
		lut.add(b, 2);
		lut.remove(a);

		lut.prune();

		// a 已清除、b 保留，且头部空洞被裁剪
		Assertions.assertEquals(3, lut.indices.get(0).get(0).get(10));
		Assertions.assertEquals(0, lut.indices.get(0).get(0).get(0));
	}

	@Test
	void flattenSingleEntryLayout() {
		// 单条目扁平布局（着色器消费格式）：
		// [yBase, ySize, middlePos, xBase, xSize, intPos, zBase, zSize, index + 1]
		var lut = new LightLut();
		lut.add(SectionPos.asLong(1, 2, 3), 5);

		Assertions.assertArrayEquals(new int[]{2, 1, 3, 1, 1, 6, 3, 1, 6}, lut.flatten().toIntArray());
	}
}
