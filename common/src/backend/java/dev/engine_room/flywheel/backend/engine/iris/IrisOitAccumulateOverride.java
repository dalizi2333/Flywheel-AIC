package dev.engine_room.flywheel.backend.engine.iris;

import net.irisshaders.iris.gl.texture.InternalTextureFormat;

/**
 * PLAN_IRIS_EMBEDDING.md P3：pack 声明的 accumulate 目标配置
 * （colorwheel.properties 的 {@code oit.gbuffers.colortexN} 键）。
 * <p>
 * {@code coefficientId} 为 {@link #FRONTMOST} 时该 accumulate 目标为 frontmost
 * 缓冲（无系数评估，composite 直接 texelFetch）；否则为对应系数秩（下标
 * 0..ranks.length-1），composite 按该秩的总透射率归一化。
 */
public record IrisOitAccumulateOverride(int drawBuffer, int coefficientId, InternalTextureFormat format) {

	/**
	 * frontmost 哨兵（Colorwheel 契约：{@code colortexN = frontmost}）。
	 */
	public static final int FRONTMOST = -1;

	public static IrisOitAccumulateOverride frontmost(int drawBuffer, InternalTextureFormat format) {
		return new IrisOitAccumulateOverride(drawBuffer, FRONTMOST, format);
	}

	public static IrisOitAccumulateOverride coefficient(int drawBuffer, int coefficientId, InternalTextureFormat format) {
		return new IrisOitAccumulateOverride(drawBuffer, coefficientId, format);
	}

	public boolean isFrontmost() {
		return coefficientId == FRONTMOST;
	}
}
