package dev.engine_room.flywheel.backend.engine;

import java.lang.reflect.Proxy;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import dev.engine_room.flywheel.impl.task.SerialTaskExecutor;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.lighting.LevelLightEngine;

/**
 * {@link LightStorage} section 簿记聚焦测试：请求收集、更新邻居扩散（3×3×3 ∩ 已追踪）、
 * 未用 section 回收、LUT 重建标志与 arena 扩容。
 *
 * <p>通过覆写 {@link LightStorage#collectSection(long)} 截获收集请求，
 * 不触碰原生内存写入与 MC 方块数据（BlockState 需游戏 bootstrap，不在单测范围）；
 * GPU 上传路径（upload/uploadChangedSections）由 runTestCompat 覆盖。
 */
class TestLightStorage {
	private TestableLightStorage storage;

	@AfterEach
	void tearDown() {
		if (storage != null) {
			// 释放 arena 原生内存
			storage.delete();
			storage = null;
		}
	}

	@Test
	void requestedSectionsCollectedOnce() {
		var s = newStorage();
		var a = SectionPos.asLong(0, 0, 0);

		s.sections(setOf(a));
		runFrame();
		Assertions.assertEquals(setOf(a), collectedSet());

		// 无新请求、无更新 → 次帧早退，不重复收集
		s.collected.clear();
		runFrame();
		Assertions.assertTrue(s.collected.isEmpty());
	}

	@Test
	void updateCollectsTrackedNeighborsOnly() {
		var s = newStorage();
		var a = SectionPos.asLong(0, 0, 0);
		var b = SectionPos.offset(a, 1, 0, 0);
		// 已请求但不在 a 的 3×3×3 邻域内
		var far = SectionPos.offset(a, 5, 0, 0);

		s.sections(setOf(a, b, far));
		runFrame();
		Assertions.assertEquals(setOf(a, b, far), collectedSet());

		s.collected.clear();
		s.onLightUpdate(a);
		runFrame();

		// 收集范围 = a 的 3×3×3 邻域 ∩ 已追踪 = {a, b}
		Assertions.assertEquals(setOf(a, b), collectedSet());
	}

	@Test
	void updateForUntrackedSectionCollectsNothing() {
		var s = newStorage();
		s.onLightUpdate(SectionPos.asLong(0, 0, 0));
		runFrame();
		Assertions.assertTrue(s.collected.isEmpty());
	}

	@Test
	void shrinkingRequestsFreesSection() {
		var s = newStorage();
		var a = SectionPos.asLong(0, 0, 0);
		var b = SectionPos.offset(a, 1, 0, 0);

		s.sections(setOf(a, b));
		runFrame();

		// 请求集收缩：b 被移出追踪
		s.collected.clear();
		s.sections(setOf(a));
		runFrame();
		Assertions.assertTrue(s.collected.isEmpty());

		// b 的光照更新不再触发对 b 的收集；其邻域内只剩 a 被追踪
		s.onLightUpdate(b);
		runFrame();
		Assertions.assertEquals(setOf(a), collectedSet());

		// 重新请求 b：按未追踪的新 section 重新收集
		s.collected.clear();
		s.sections(setOf(a, b));
		runFrame();
		Assertions.assertEquals(setOf(b), collectedSet());
	}

	@Test
	void lutRebuildFlagLifecycle() {
		var s = newStorage();
		var a = SectionPos.asLong(0, 0, 0);
		var b = SectionPos.offset(a, 1, 0, 0);

		Assertions.assertFalse(s.checkNeedsLutRebuildAndClear());

		// 新增追踪 → 置位；读取即清零
		s.sections(setOf(a));
		runFrame();
		Assertions.assertTrue(s.checkNeedsLutRebuildAndClear());
		Assertions.assertFalse(s.checkNeedsLutRebuildAndClear());

		// 扩容追踪 → 置位
		s.sections(setOf(a, b));
		runFrame();
		Assertions.assertTrue(s.checkNeedsLutRebuildAndClear());

		// 移除追踪（prune）→ 置位
		s.sections(setOf(a));
		runFrame();
		Assertions.assertTrue(s.checkNeedsLutRebuildAndClear());
	}

	@Test
	void arenaGrowsBeyondDefaultCapacity() {
		var s = newStorage();
		// 超过 DEFAULT_ARENA_CAPACITY_SECTIONS（64），触发 CpuArena.grow
		var sections = new LongOpenHashSet();
		for (int i = 0; i < 70; i++) {
			sections.add(SectionPos.asLong(i, 0, 0));
		}

		s.sections(sections);
		runFrame();

		Assertions.assertEquals(70, s.collected.size());
		Assertions.assertTrue(s.capacity() >= 70);
	}

	private TestableLightStorage newStorage() {
		storage = new TestableLightStorage(fakeLevel());
		return storage;
	}

	private void runFrame() {
		storage.createFramePlan()
				.execute(SerialTaskExecutor.INSTANCE, null);
	}

	private LongSet collectedSet() {
		return new LongOpenHashSet(storage.collected);
	}

	private static LongSet setOf(long... sections) {
		return new LongOpenHashSet(sections);
	}

	/**
	 * 最小 LevelAccessor：仅 getLightEngine() 可用，返回 {@link LevelLightEngine#EMPTY}
	 * （双 engine 为 null → Dummy listener → 常量光照层，无需 MC bootstrap）。
	 * 其余方法被触达即失败，防止测试越界依赖游戏世界。
	 */
	private static LevelAccessor fakeLevel() {
		return (LevelAccessor) Proxy.newProxyInstance(TestLightStorage.class.getClassLoader(), new Class<?>[]{LevelAccessor.class}, (proxy, method, args) -> {
			if (method.getName()
					.equals("getLightEngine")) {
				return LevelLightEngine.EMPTY;
			}
			throw new UnsupportedOperationException("测试路径不应触达: " + method.getName());
		});
	}

	private static class TestableLightStorage extends LightStorage {
		final LongList collected = new LongArrayList();

		TestableLightStorage(LevelAccessor level) {
			super(level);
		}

		@Override
		public void collectSection(long section) {
			// 维持追踪状态（arena 槽位分配 + LUT + 重建标志），但不写原生内存、不采集方块数据
			indexForSection(section);
			collected.add(section);
		}
	}
}
