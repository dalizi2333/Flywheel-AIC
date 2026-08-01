package dev.engine_room.flywheel.backend.util;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * {@link ReferenceCounted} 与 {@link AtomicReferenceCounted} 生命周期测试：
 * 计数增减、归零触发 _delete 恰一次、删除后/超发释放的异常路径。
 */
class TestReferenceCounted {
	@Test
	void acquireIncrements() {
		var rc = new PlainReferenceCounted();
		Assertions.assertEquals(0, rc.referenceCount());

		rc.acquire();
		rc.acquire();

		Assertions.assertEquals(2, rc.referenceCount());
		Assertions.assertFalse(rc.isDeleted());
	}

	@Test
	void deleteFiresExactlyOnceAtZero() {
		var rc = new PlainReferenceCounted();
		rc.acquire();
		rc.acquire();

		rc.release();
		Assertions.assertFalse(rc.isDeleted());
		Assertions.assertEquals(0, rc.deleteCalls.get());

		rc.release();
		Assertions.assertTrue(rc.isDeleted());
		Assertions.assertEquals(1, rc.deleteCalls.get());
	}

	@Test
	void acquireAfterDeleteThrows() {
		var rc = new PlainReferenceCounted();
		rc.acquire();
		rc.release();
		Assertions.assertTrue(rc.isDeleted());

		Assertions.assertThrows(IllegalStateException.class, rc::acquire);
	}

	@Test
	void releaseAfterDeleteThrows() {
		var rc = new PlainReferenceCounted();
		rc.acquire();
		rc.release();

		Assertions.assertThrows(IllegalStateException.class, rc::release);
	}

	@Test
	void overReleaseThrows() {
		var rc = new PlainReferenceCounted();
		rc.acquire();

		rc.release();
		// 首次 release 已归零删除，再次 release 命中 isDeleted 分支
		Assertions.assertThrows(IllegalStateException.class, rc::release);

		// 未 acquire 直接 release：count 变负，抛异常且不删除
		var rc2 = new PlainReferenceCounted();
		Assertions.assertThrows(IllegalStateException.class, rc2::release);
		Assertions.assertFalse(rc2.isDeleted());
		Assertions.assertEquals(0, rc2.deleteCalls.get());
	}

	@Test
	void atomicSameLifecycle() {
		var rc = new PlainAtomicReferenceCounted();
		rc.acquire();
		rc.acquire();
		rc.release();
		Assertions.assertFalse(rc.isDeleted());

		rc.release();
		Assertions.assertTrue(rc.isDeleted());
		Assertions.assertEquals(1, rc.deleteCalls.get());

		Assertions.assertThrows(IllegalStateException.class, rc::acquire);
		Assertions.assertThrows(IllegalStateException.class, rc::release);
	}

	@Test
	void atomicConcurrentAcquireRelease() throws InterruptedException {
		var rc = new PlainAtomicReferenceCounted();
		// 保底引用：防止配对过程中计数归零触发删除，导致后续 acquire 抛异常
		rc.acquire();
		int threads = 8;
		int pairsPerThread = 1000;
		var start = new CountDownLatch(1);
		var done = new CountDownLatch(threads);

		for (int i = 0; i < threads; i++) {
			new Thread(() -> {
				try {
					start.await();
					for (int j = 0; j < pairsPerThread; j++) {
						rc.acquire();
						rc.release();
					}
				} catch (InterruptedException e) {
					throw new RuntimeException(e);
				} finally {
					done.countDown();
				}
			}).start();
		}

		start.countDown();
		done.await();

		// 配对全部完成后计数应回到保底值且未删除
		Assertions.assertEquals(1, rc.referenceCount());
		Assertions.assertFalse(rc.isDeleted());

		// 释放保底引用后恰删除一次
		rc.release();
		Assertions.assertTrue(rc.isDeleted());
		Assertions.assertEquals(1, rc.deleteCalls.get());
	}

	private static class PlainReferenceCounted extends ReferenceCounted {
		final AtomicInteger deleteCalls = new AtomicInteger();

		@Override
		protected void _delete() {
			deleteCalls.incrementAndGet();
		}
	}

	private static class PlainAtomicReferenceCounted extends AtomicReferenceCounted {
		final AtomicInteger deleteCalls = new AtomicInteger();

		@Override
		protected void _delete() {
			deleteCalls.incrementAndGet();
		}
	}
}
