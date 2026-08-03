package dev.engine_room.flywheel.backend;

import dev.engine_room.flywheel.api.backend.Backend;
import dev.engine_room.flywheel.backend.compile.FlwPrograms;
import dev.engine_room.flywheel.backend.compile.InstancingPrograms;
import dev.engine_room.flywheel.backend.engine.EngineImpl;
import dev.engine_room.flywheel.backend.engine.instancing.InstancedDrawManager;
import dev.engine_room.flywheel.backend.gl.GlCompat;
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

	private Backends() {
	}

	public static void init() {
		// Accessing the static fields forces class initialization, which is what registers
		// the backends above. An empty method here would leave the class unloaded and
		// the backends unregistered, defaulting the runtime to 'flywheel:off'.
		Backend.REGISTRY.getIdOrThrow(INSTANCING);
		Backend.REGISTRY.getIdOrThrow(INDIRECT);
	}
}
