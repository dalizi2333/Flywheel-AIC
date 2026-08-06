package dev.engine_room.flywheel.backend.engine.iris;

/**
 * PLAN_IRIS_EMBEDDING.md P2：shadow pass 相位（对应 Iris ShadowRenderer 的两个
 * 注入锚点——"build blockentities"（SOLID）与 "translucent terrain"（TRANSLUCENT））。
 */
public enum ShadowRenderingPhase {
	SOLID,
	TRANSLUCENT;
}
