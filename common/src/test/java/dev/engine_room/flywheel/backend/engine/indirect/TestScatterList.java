package dev.engine_room.flywheel.backend.engine.indirect;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.lwjgl.system.MemoryUtil;

/**
 * {@link ScatterList} 拆分与位打包测试：大传输按 maxBytesPerScatter(256) 拆分为多条 scatter 命令，
 * 每条记录的位布局锚定 cull compute 着色器的消费格式：
 * 第一个 int 为「高 1 字节 size>>2 | 低 3 字节 srcOffset>>2」，第二个 int 为 dstOffset>>2。
 */
class TestScatterList {
	private final ScatterList scatter = new ScatterList();
	private final TransferList transfers = new TransferList();

	@AfterEach
	void tearDown() {
		scatter.delete();
		transfers.delete();
	}

	@Test
	void defaultMaxBytesPerScatter() {
		Assertions.assertEquals(256, scatter.maxBytesPerScatter);
	}

	@Test
	void singlePushPacking() {
		scatter.push(64, 512, 1024);

		Assertions.assertEquals(1, scatter.copyCount());
		Assertions.assertEquals(ScatterList.STRIDE, scatter.usedBytes());
		Assertions.assertFalse(scatter.isEmpty());

		// 第一个 int：(512>>>2) | (64<<22) = 0x80 | 0x10000000
		Assertions.assertEquals(0x10000080, MemoryUtil.memGetInt(scatter.ptr()));
		// 第二个 int：1024>>2
		Assertions.assertEquals(256, MemoryUtil.memGetInt(scatter.ptr() + Integer.BYTES));
	}

	@Test
	void smallTransferNotSplit() {
		transfers.push(9, 0, 2048, 100);

		scatter.pushTransfer(transfers, 0);

		Assertions.assertEquals(1, scatter.copyCount());
		Assertions.assertEquals(ScatterList.STRIDE, scatter.usedBytes());
	}

	@Test
	void largeTransferSplitWithRemainder() {
		// 300 = 256 + 44
		transfers.push(9, 0, 2048, 300);

		scatter.pushTransfer(transfers, 0);

		Assertions.assertEquals(2, scatter.copyCount());
		Assertions.assertEquals(2 * ScatterList.STRIDE, scatter.usedBytes());

		// 第一条：size=256, srcOffset=0, dstOffset=2048
		Assertions.assertEquals(0x40000000, MemoryUtil.memGetInt(entryPtr(0)));
		Assertions.assertEquals(512, MemoryUtil.memGetInt(entryPtr(0) + Integer.BYTES));

		// 第二条：size=44, srcOffset=256, dstOffset=2304（连续衔接）
		// (256>>>2) | (44<<22) = 0x40 | 0x0B000000
		Assertions.assertEquals(0x0B000040, MemoryUtil.memGetInt(entryPtr(1)));
		Assertions.assertEquals(576, MemoryUtil.memGetInt(entryPtr(1) + Integer.BYTES));
	}

	@Test
	void exactMultipleSplitsCleanly() {
		// 512 = 256 + 256，不产生残余第三条
		transfers.push(9, 0, 0, 512);

		scatter.pushTransfer(transfers, 0);

		Assertions.assertEquals(2, scatter.copyCount());
		Assertions.assertEquals(0x40000000, MemoryUtil.memGetInt(entryPtr(0)));
		Assertions.assertEquals(0x40000040, MemoryUtil.memGetInt(entryPtr(1)));
	}

	@Test
	void exactMaxIsSingleCommand() {
		transfers.push(9, 0, 0, 256);

		scatter.pushTransfer(transfers, 0);

		Assertions.assertEquals(1, scatter.copyCount());
	}

	@Test
	void resetClears() {
		scatter.push(64, 512, 1024);
		scatter.reset();

		Assertions.assertEquals(0, scatter.copyCount());
		Assertions.assertEquals(0, scatter.usedBytes());
		Assertions.assertTrue(scatter.isEmpty());
	}

	private long entryPtr(int index) {
		return scatter.ptr() + index * ScatterList.STRIDE;
	}
}
