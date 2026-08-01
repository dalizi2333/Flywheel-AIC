package dev.engine_room.flywheel.backend.engine.indirect;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * {@link TransferList} 合并语义测试：相邻且同 vbo 的连续传输合并为一条，
 * 任一条件破坏即追加新条目。
 */
class TestTransferList {
	private final TransferList transfers = new TransferList();

	@AfterEach
	void tearDown() {
		transfers.delete();
	}

	@Test
	void pushAppendsAndReadsBack() {
		transfers.push(7, 100, 200, 64);

		Assertions.assertEquals(1, transfers.length());
		Assertions.assertEquals(7, transfers.vbo(0));
		Assertions.assertEquals(100, transfers.srcOffset(0));
		Assertions.assertEquals(200, transfers.dstOffset(0));
		Assertions.assertEquals(64, transfers.size(0));
		Assertions.assertFalse(transfers.isEmpty());
	}

	@Test
	void contiguousSameVboMerges() {
		transfers.push(7, 100, 200, 64);
		// src: 100+64=164 衔接，dst: 200+64=264 衔接，vbo 相同 → 合并
		transfers.push(7, 164, 264, 32);

		Assertions.assertEquals(1, transfers.length());
		Assertions.assertEquals(96, transfers.size(0));
		Assertions.assertEquals(100, transfers.srcOffset(0));
		Assertions.assertEquals(200, transfers.dstOffset(0));
	}

	@Test
	void mergeChainsAcrossMultiplePushes() {
		transfers.push(7, 0, 0, 16);
		transfers.push(7, 16, 16, 16);
		transfers.push(7, 32, 32, 16);

		Assertions.assertEquals(1, transfers.length());
		Assertions.assertEquals(48, transfers.size(0));
	}

	@Test
	void differentVboDoesNotMerge() {
		transfers.push(7, 100, 200, 64);
		// 偏移均衔接，但 vbo 不同 → 新条目
		transfers.push(8, 164, 264, 32);

		Assertions.assertEquals(2, transfers.length());
		Assertions.assertEquals(8, transfers.vbo(1));
		Assertions.assertEquals(32, transfers.size(1));
	}

	@Test
	void dstGapDoesNotMerge() {
		transfers.push(7, 100, 200, 64);
		// src 衔接但 dst 有空隙（264 → 300）→ 新条目
		transfers.push(7, 164, 300, 32);

		Assertions.assertEquals(2, transfers.length());
	}

	@Test
	void srcGapDoesNotMerge() {
		transfers.push(7, 100, 200, 64);
		// dst 衔接但 src 有空隙（164 → 200）→ 新条目
		transfers.push(7, 200, 264, 32);

		Assertions.assertEquals(2, transfers.length());
	}

	@Test
	void overlappingDoesNotMerge() {
		transfers.push(7, 100, 200, 64);
		// 与上一条重叠而非衔接 → 新条目
		transfers.push(7, 132, 232, 32);

		Assertions.assertEquals(2, transfers.length());
	}

	@Test
	void mergeOnlyWithLastEntry() {
		transfers.push(7, 0, 0, 16);
		transfers.push(8, 0, 0, 16);
		// 与第一条连续，但最后一条的 vbo 不同 → 追加而非合并进第一条
		transfers.push(7, 16, 16, 16);

		Assertions.assertEquals(3, transfers.length());
	}

	@Test
	void resetClears() {
		transfers.push(7, 100, 200, 64);
		transfers.reset();

		Assertions.assertEquals(0, transfers.length());
		Assertions.assertTrue(transfers.isEmpty());
	}
}
