package dev.engine_room.flywheel.backend.iris;

import org.jetbrains.annotations.Nullable;

import dev.engine_room.flywheel.api.material.Transparency;
import net.irisshaders.iris.shaderpack.loading.ProgramId;

/**
 * PLAN_IRIS_EMBEDDING.md S3：嵌入点 program 契约（shaderpack 的 clrwl_* 文件名）。
 * <p>
 * 这些字符串是跨 mod 的嵌入点标准（Colorwheel 契约），shaderpack 靠文件名识别嵌入点
 * program，必须 1:1 保持，不得改名。每个 program 带 {@code base} 链（缺省时回退到
 * 基础 program，如 TRANSLUCENT→GBUFFERS）与 Iris 标准 {@link ProgramId} fallback 链
 * （pack 完全没有 clrwl 支持时用 Iris 原版 program，如 gbuffers_water）。
 */
public enum EmbedProgram {
	GBUFFERS(Group.GBUFFERS, "clrwl_gbuffers", ProgramId.Terrain, null, false),
	GBUFFERS_ADDITIVE(Group.GBUFFERS, "clrwl_gbuffers_additive", null, GBUFFERS, false),
	GBUFFERS_GLINT(Group.GBUFFERS, "clrwl_gbuffers_glint", ProgramId.ArmorGlint, GBUFFERS, false),
	GBUFFERS_LIGHTNING(Group.GBUFFERS, "clrwl_gbuffers_lightning", null, GBUFFERS, false),
	GBUFFERS_TRANSLUCENT(Group.GBUFFERS, "clrwl_gbuffers_translucent", ProgramId.Water, GBUFFERS, true),
	GBUFFERS_DAMAGEDBLOCK(Group.GBUFFERS, "clrwl_gbuffers_damagedblock", ProgramId.DamagedBlock, GBUFFERS, false),

	SHADOW(Group.SHADOW, "clrwl_shadow", ProgramId.Shadow, null, false),
	SHADOW_ADDITIVE(Group.SHADOW, "clrwl_shadow_additive", null, SHADOW, false),
	SHADOW_GLINT(Group.SHADOW, "clrwl_shadow_glint", null, SHADOW, false),
	SHADOW_LIGHTNING(Group.SHADOW, "clrwl_shadow_lightning", null, null, false),
	SHADOW_TRANSLUCENT(Group.SHADOW, "clrwl_shadow_translucent", null, SHADOW, true);

	public enum Group {
		GBUFFERS,
		SHADOW;
	}

	private final Group group;
	private final String name;
	@Nullable
	private final ProgramId fallbackProgram;
	@Nullable
	private final EmbedProgram base;
	private final boolean afterTranslucent;

	EmbedProgram(Group group, String name, @Nullable ProgramId fallbackProgram, @Nullable EmbedProgram base, boolean afterTranslucent) {
		this.group = group;
		this.name = name;
		this.fallbackProgram = fallbackProgram;
		this.base = base;
		this.afterTranslucent = afterTranslucent;
	}

	public Group group() {
		return group;
	}

	public String programName() {
		return name;
	}

	@Nullable
	public ProgramId fallbackProgram() {
		return fallbackProgram;
	}

	@Nullable
	public EmbedProgram base() {
		return base;
	}

	public boolean afterTranslucent() {
		return afterTranslucent;
	}

	public static EmbedProgram fromTransparency(Transparency transparency, boolean isShadow) {
		if (!isShadow) {
			return switch (transparency) {
				case OPAQUE -> GBUFFERS;
				case ADDITIVE -> GBUFFERS_ADDITIVE;
				case LIGHTNING -> GBUFFERS_LIGHTNING;
				case GLINT -> GBUFFERS_GLINT;
				case CRUMBLING -> GBUFFERS_DAMAGEDBLOCK;
				case TRANSLUCENT -> GBUFFERS_TRANSLUCENT;
				// 不透明降级（2026-08-10 契约）：本映射只在嵌入 OIT 未启用时可达到
				// （启用时 ORDER_INDEPENDENT 走 submitOitDraws，显式用 GBUFFERS_TRANSLUCENT
				// OIT 变体），故按 solid program 处理，与原生委托路径降级一致
				case ORDER_INDEPENDENT -> GBUFFERS;
			};
		} else {
			return switch (transparency) {
				case OPAQUE -> SHADOW;
				case ADDITIVE -> SHADOW_ADDITIVE;
				case LIGHTNING -> SHADOW_LIGHTNING;
				case GLINT -> SHADOW_GLINT;
				case TRANSLUCENT -> SHADOW_TRANSLUCENT;
				// 不透明降级同主 pass（ORDER_INDEPENDENT 随 solid 进 shadow SOLID 相位）
				case ORDER_INDEPENDENT -> SHADOW;
				// 不应发生：crumbling 不进 shadow pass
				case CRUMBLING -> SHADOW;
			};
		}
	}
}
