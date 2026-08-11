package dev.engine_room.flywheel.backend.compile.iris;

import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import dev.engine_room.flywheel.backend.engine.iris.IrisOitAccumulateOverride;

/**
 * PLAN_IRIS_EMBEDDING.md P3：嵌入点 OIT 配置（编译与渲染共享的载体）。
 * <p>
 * 由 bridge 从 colorwheel.properties 解析（ranks/drawBuffers/overrides），
 * 随 {@link IrisShaderKey#oitInfo()} 进入编译 key，随
 * {@code IrisOitFramebuffers} 进入渲染路径。
 *
 * @param ranks     系数阶数数组（每秩 ≤ 3，vec4[4] 数组容纳；Bliss 为 [3,3]）
 * @param drawBuffers pack 嵌入点 translucent 程序的输出 attachment（如 Bliss 的 [2,7,11,14]）
 * @param overrides accumulate 目标配置（每 drawBuffer 一条；缺省条目按系数秩 0 默认处理）
 */
public record IrisOitInfo(int[] ranks, int[] drawBuffers, List<IrisOitAccumulateOverride> overrides) {

	private static final Logger LOGGER = LogUtils.getLogger();

	public IrisOitInfo {
		for (int rank : ranks) {
			if (rank < 1 || rank > 3) {
				throw new IllegalArgumentException("Unsupported OIT rank: " + rank + " (P3 支持 rank 1-3，vec4[4] 数组容纳)");
			}
		}

		// W4：override 的系数秩下标越界（>= ranks.length）→ 记日志丢弃。
		// 否则 IrisOitEvaluateComponent 的 ranks[coeffId] AIOOBE 绕过 per-key 负缓存，
		// 整包 OIT 被 oitDisabled 一刀切；越界 override 本就是 pack 声明错误。
		boolean hasInvalid = false;
		for (IrisOitAccumulateOverride override : overrides) {
			if (!override.isFrontmost() && override.coefficientId() >= ranks.length) {
				hasInvalid = true;
				break;
			}
		}

		if (hasInvalid) {
			var filtered = new ArrayList<IrisOitAccumulateOverride>(overrides.size());
			for (IrisOitAccumulateOverride override : overrides) {
				if (!override.isFrontmost() && override.coefficientId() >= ranks.length) {
					LOGGER.warn("Invalid OIT override for drawBuffer {}: coefficientId {} >= rank count {}, dropped",
							override.drawBuffer(), override.coefficientId(), ranks.length);
					continue;
				}
				filtered.add(override);
			}
			overrides = List.copyOf(filtered);
		}

		// 引用防篡改：record 组件数组默认直通，调用方修改会破坏 key 不变性
		ranks = ranks.clone();
		drawBuffers = drawBuffers.clone();
	}

	/**
	 * 系数秩数（Bliss 2、mellow 1）。
	 */
	public int rankCount() {
		return ranks.length;
	}

	/**
	 * 系数输出总数（sum(ceilingDiv(1 << (rank + 1), 4))；mellow 4、Bliss 8）。
	 */
	public int coefficientCount() {
		int total = 0;
		for (int rank : ranks) {
			total += (1 << (rank + 1)) / 4;
		}
		return total;
	}

	/**
	 * 双 FBO 附件峰值（对齐 Colorwheel `ClrwlOitFramebuffers` 的双 FBO 结构）：
	 * mainFbo = 1(depthBounds) + accumulate(drawBuffers.length)，coeffsFbo = coefficientCount()，
	 * 取两者最大值与 {@code GL_MAX_COLOR_ATTACHMENTS} 比较。F2 容量前移判定用。
	 */
	public int maxFboAttachments() {
		return Math.max(1 + drawBuffers.length, coefficientCount());
	}

	/**
	 * 按 drawBuffer 找 override；无则按系数秩 0（缺省 accumulate 语义）。
	 */
	public IrisOitAccumulateOverride overrideFor(int drawBuffer) {
		for (IrisOitAccumulateOverride override : overrides) {
			if (override.drawBuffer() == drawBuffer) {
				return override;
			}
		}
		return IrisOitAccumulateOverride.coefficient(drawBuffer, 0, null);
	}

	@Override
	public boolean equals(Object obj) {
		if (this == obj) {
			return true;
		}
		if (!(obj instanceof IrisOitInfo other)) {
			return false;
		}
		return java.util.Arrays.equals(ranks, other.ranks)
				&& java.util.Arrays.equals(drawBuffers, other.drawBuffers)
				&& overrides.equals(other.overrides);
	}

	@Override
	public int hashCode() {
		int result = java.util.Arrays.hashCode(ranks);
		result = 31 * result + java.util.Arrays.hashCode(drawBuffers);
		result = 31 * result + overrides.hashCode();
		return result;
	}
}
