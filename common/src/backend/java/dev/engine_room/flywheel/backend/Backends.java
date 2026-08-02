package dev.engine_room.flywheel.backend;

import dev.engine_room.flywheel.api.backend.Backend;
import dev.engine_room.flywheel.backend.compile.FlwPrograms;
import dev.engine_room.flywheel.backend.compile.IndirectPrograms;
import dev.engine_room.flywheel.backend.compile.InstancingPrograms;
import dev.engine_room.flywheel.backend.engine.EngineImpl;
import dev.engine_room.flywheel.backend.engine.indirect.IndirectDrawManager;
import dev.engine_room.flywheel.backend.engine.instancing.InstancedDrawManager;
import dev.engine_room.flywheel.backend.gl.Driver;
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
	 * Use Compute shaders to cull instances.
	 *
	 * <p>26.1.2：indirect 后端仍走 raw GL（SSBO/glDrawElementsIndirect/compute cull），
	 * 尚未迁移到 RenderPipeline 委托路径。在 26.1.2 的 framegraph 架构下，游离于
	 * RenderPass 之外的 raw GL 绘制无法正确绑定渲染目标，会静默不渲染（不报错）。
	 * 因此暂时标记为不支持，让 DEFAULT 回退到 instancing；代码保留，待后续迁移。
	 */
	public static final Backend INDIRECT = SimpleBackend.builder()
			.engineFactory(level -> new EngineImpl(level, new IndirectDrawManager(IndirectPrograms.get()), 256))
			.priority(() -> {
				// Read from GlCompat in these provider because loading GlCompat
				// at the same time the backends are registered causes GlCapabilities to be null.
				if (GlCompat.DRIVER == Driver.INTEL) {
					// Intel has very poor performance with indirect rendering, and on top of that has graphics bugs
					return 1;
				} else {
					return 1000;
				}
			})
			.supported(() -> false)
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
