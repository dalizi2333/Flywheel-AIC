package dev.engine_room.flywheel.backend;

import dev.engine_room.flywheel.api.backend.Backend;
import dev.engine_room.flywheel.backend.compile.FlwPrograms;
import dev.engine_room.flywheel.backend.compile.InstancingPrograms;
import dev.engine_room.flywheel.backend.compile.iris.EmbedPrograms;
import dev.engine_room.flywheel.backend.engine.EngineImpl;
import dev.engine_room.flywheel.backend.engine.instancing.InstancedDrawManager;
import dev.engine_room.flywheel.backend.engine.iris.IrisEmbeddingEngine;
import dev.engine_room.flywheel.backend.engine.iris.IrisInstancedDrawManager;
import dev.engine_room.flywheel.backend.gl.GlCompat;
import dev.engine_room.flywheel.backend.iris.IrisEmbedBridge;
import dev.engine_room.flywheel.lib.backend.SimpleBackend;
import dev.engine_room.flywheel.lib.util.ResourceUtil;
import dev.engine_room.flywheel.lib.util.ShadersModHelper;

public final class Backends {
	/**
	 * Use GPU instancing to render everything.
	 */
	public static final Backend INSTANCING = SimpleBackend.builder()
			.engineFactory(level -> new EngineImpl(level, new InstancedDrawManager(InstancingPrograms.get()), 256))
			.priority(500)
			.supported(() -> GlCompat.SUPPORTS_INSTANCING && InstancingPrograms.allLoaded() && !ShadersModHelper.isShaderPackInUse())
			.register(ResourceUtil.rl("instancing"));

	/**
	 * 26.1.2 C5 + indirect 清理：保留 {@code flywheel:indirect} 注册项（API 兼容），
	 * 但实际指向 INSTANCING 引擎。原 indirect 后端（compute cull + glDrawElementsIndirect）
	 * 在 26.1.2 framegraph 下非功能性（raw GL 无法绑定渲染目标）且迁移成本高，已移除，
	 * 其专属代码（IndirectDrawManager/IndirectPrograms/GlVertexArray/GlFence/GlPrimitive/GlBuffer 等）删除。
	 */
	public static final Backend INDIRECT = SimpleBackend.builder()
			.engineFactory(level -> new EngineImpl(level, new InstancedDrawManager(InstancingPrograms.get()), 256))
			// 优先级调低，确保默认后端仍是 INSTANCING（INDIRECT 仅作 API 兼容别名）
			.priority(1)
			.supported(() -> GlCompat.SUPPORTS_INSTANCING && InstancingPrograms.allLoaded() && !ShadersModHelper.isShaderPackInUse())
			.register(ResourceUtil.rl("indirect"));

	/**
	 * PLAN_IRIS_EMBEDDING.md S1：Colorwheel 式 Iris 嵌入点后端（flywheel:iris_instancing）。
	 * Iris + 兼容 shaderpack 激活时，经嵌入点 instancing 渲染 Flywheel 内容，效果与
	 * shaderpack 匹配。
	 * <p>priority 400 低于 INSTANCING（500）：defaultBackend() 取 priority 最高者且不看
	 * supported，若高于 500 会把无 pack 环境的默认后端顶成 iris_instancing（每次选择都
	 * 回退告警）。两者 supported 互斥（isShaderPackInUse），priority 顺序不影响选择结果。
	 * <p>S5：engineFactory 接 IrisInstancedDrawManager（嵌入点绘制），supported 实装
	 * （Iris + shaderpack + 可走嵌入点路径）。pack 含 clrwl_gbuffers 时原生嵌入；
	 * 无 clrwl 时经 Iris 标准 program fallback 链激活（有意设计，patcher 已适配
	 * mellow/Bliss/BSL/Complementary/Solas）——故任意有 gbuffers 的 pack 手动选本后端
	 * 都会被激活，非"无 clrwl → off"。
	 */
	public static final Backend IRIS_INSTANCING = SimpleBackend.builder()
			.engineFactory(level -> new IrisEmbeddingEngine(level, new IrisInstancedDrawManager(EmbedPrograms.build()), 256))
			.priority(400)
			.supported(() -> GlCompat.SUPPORTS_INSTANCING && IrisEmbedBridge.INSTANCE.isShaderPackInUse() && IrisEmbedBridge.INSTANCE.hasClrwlSupport())
			.register(ResourceUtil.rl("iris_instancing"));

	private Backends() {
	}

	public static void init() {
		// Accessing the static fields forces class initialization, which is what registers
		// the backends above. An empty method here would leave the class unloaded and
		// the backends unregistered, defaulting the runtime to 'flywheel:off'.
		Backend.REGISTRY.getIdOrThrow(INSTANCING);
		Backend.REGISTRY.getIdOrThrow(INDIRECT);
		Backend.REGISTRY.getIdOrThrow(IRIS_INSTANCING);
	}
}
