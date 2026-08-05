package dev.engine_room.flywheel.backend.compile;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import dev.engine_room.flywheel.api.Flywheel;
import dev.engine_room.flywheel.backend.glsl.ShaderSources;
import dev.engine_room.flywheel.backend.glsl.SourceComponent;
import dev.engine_room.flywheel.lib.util.ResourceUtil;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;

public final class FlwPrograms {
	public static final Logger LOGGER = LoggerFactory.getLogger(Flywheel.ID + "/backend/shaders");

	private static final Identifier COMPONENTS_HEADER_FRAG = ResourceUtil.rl("internal/components_header.frag");

	private static boolean needsReload = true;

	public static ShaderSources SOURCES;

	/**
	 * 26.1.2 C 组: RenderPipeline 委托路径（instancing 换底），随资源重载重建。
	 */
	public static FlwPipelines PIPELINES;

	private FlwPrograms() {
	}

	/**
	 * 26.1.2 黑屏修复：资源重载回调只标记需要重建，不在重载 apply 阶段执行
	 * 程序重建（与 MC 同期资源加载存在 GL 状态竞态，概率性黑屏：主渲染目标全黑）。
	 * 实际重建推迟到首次使用（backend 选择/引擎创建，渲染线程受控上下文）。
	 */
	static void markForReload() {
		needsReload = true;
		// OIT composite 管线缓存随资源重载失效（MC 清 shaderCache 后旧管线重编译用默认源
		// 找不到 flywheel 源）——重置使重载后首次 composite() 用新 FlwShaderSource 重编译
		FlwOitPipelines.reset();
	}

	/**
	 * 首次使用时按需重建。必须在渲染线程调用。
	 */
	public static void reloadIfNeeded() {
		if (needsReload) {
			reload(net.minecraft.client.Minecraft.getInstance()
					.getResourceManager());
			needsReload = false;
		}
	}

	static void reload(ResourceManager resourceManager) {
		// Reset the programs in case the ubershader load fails.
		InstancingPrograms.setInstance(null);

		var sources = new ShaderSources(resourceManager);
		SOURCES = sources;

		var fragmentComponentsHeader = sources.get(COMPONENTS_HEADER_FRAG);

		List<SourceComponent> vertexComponents = List.of();
		List<SourceComponent> fragmentComponents = List.of(fragmentComponentsHeader);

		InstancingPrograms.reload(sources, vertexComponents, fragmentComponents);

		PIPELINES = new FlwPipelines(Pipelines.INSTANCING_RP, vertexComponents, fragmentComponents, InstancingPrograms.EXTENSIONS);
	}
}
