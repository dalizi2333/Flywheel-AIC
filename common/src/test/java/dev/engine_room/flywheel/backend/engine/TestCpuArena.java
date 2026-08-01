package dev.engine_room.flywheel.backend.engine;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.lwjgl.system.MemoryUtil;

/**
 * {@link AbstractArena} 分配/回收协议测试（经 {@link CpuArena} 驱动）：
 * alloc 单调递增、free 后 LIFO 复用、超容量 grow 且数据保留、occupancy 语义。
 */
class TestCpuArena {
	private static final long ELEMENT_SIZE = 8;

	private CpuArena arena;

	@AfterEach
	void tearDown() {
		if (arena != null) {
			arena.delete();
			arena = null;
		}
	}

	@Test
	void allocIsMonotonic() {
		arena = new CpuArena(ELEMENT_SIZE, 4);

		Assertions.assertEquals(0, arena.alloc());
		Assertions.assertEquals(1, arena.alloc());
		Assertions.assertEquals(2, arena.alloc());
		Assertions.assertEquals(3, arena.capacity());
		Assertions.assertEquals(3, arena.occupancy());
	}

	@Test
	void freeIsReusedLifo() {
		arena = new CpuArena(ELEMENT_SIZE, 4);
		arena.alloc();
		arena.alloc();
		arena.alloc();

		arena.free(1);
		// 先复用刚释放的下标
		Assertions.assertEquals(1, arena.alloc());
		// 复用耗尽后继续单调递增
		Assertions.assertEquals(3, arena.alloc());
	}

	@Test
	void multipleFreesReusedInReverseOrder() {
		arena = new CpuArena(ELEMENT_SIZE, 4);
		arena.alloc();
		arena.alloc();
		arena.alloc();

		arena.free(0);
		arena.free(2);

		Assertions.assertEquals(2, arena.alloc());
		Assertions.assertEquals(0, arena.alloc());
		Assertions.assertEquals(3, arena.alloc());
	}

	@Test
	void growPreservesData() {
		arena = new CpuArena(ELEMENT_SIZE, 2);

		// 写满初始容量并打标记
		for (int i = 0; i < 2; i++) {
			int index = arena.alloc();
			MemoryUtil.memPutLong(arena.indexToPointer(index), 0xDEAD0000L + index);
		}

		// 触发 grow（capacity 2 → 4 → ...）
		for (int i = 2; i < 10; i++) {
			Assertions.assertEquals(i, arena.alloc());
		}
		Assertions.assertTrue(arena.byteCapacity() >= 10 * ELEMENT_SIZE);

		// grow 前写入的标记必须保留
		for (int i = 0; i < 2; i++) {
			Assertions.assertEquals(0xDEAD0000L + i, MemoryUtil.memGetLong(arena.indexToPointer(i)));
		}
	}

	@Test
	void occupancyAccountsForFreeStack() {
		arena = new CpuArena(ELEMENT_SIZE, 4);
		arena.alloc();
		arena.alloc();
		arena.alloc();

		arena.free(1);
		Assertions.assertEquals(3, arena.capacity());
		Assertions.assertEquals(2, arena.occupancy());

		arena.alloc();
		Assertions.assertEquals(3, arena.occupancy());
	}

	@Test
	void byteOffsetMatchesStride() {
		arena = new CpuArena(ELEMENT_SIZE, 4);
		Assertions.assertEquals(0, arena.byteOffsetOf(0));
		Assertions.assertEquals(ELEMENT_SIZE, arena.byteOffsetOf(1));
		Assertions.assertEquals(3 * ELEMENT_SIZE, arena.byteOffsetOf(3));
	}
}
