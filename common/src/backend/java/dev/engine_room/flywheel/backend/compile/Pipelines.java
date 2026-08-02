package dev.engine_room.flywheel.backend.compile;

import dev.engine_room.flywheel.backend.Samplers;
import dev.engine_room.flywheel.backend.compile.component.BufferTextureInstanceComponent;
import dev.engine_room.flywheel.backend.compile.component.SsboInstanceComponent;
import dev.engine_room.flywheel.lib.util.ResourceUtil;

public final class Pipelines {
	public static final Pipeline INSTANCING = Pipeline.builder()
			.compilerMarker("instancing")
			.vertexMain(ResourceUtil.rl("internal/instancing/main.vert"))
			.fragmentMain(ResourceUtil.rl("internal/instancing/main.frag"))
			.assembler(BufferTextureInstanceComponent::new)
			.onLink(program -> {
				program.setSamplerBinding("_flw_instances", Samplers.INSTANCE_BUFFER);
				program.setSamplerBinding("_flw_lightLut", Samplers.LIGHT_LUT);
				program.setSamplerBinding("_flw_lightSections", Samplers.LIGHT_SECTIONS);
			})
			.build();

	/**
	 * 26.1.2 C 组: RenderPipeline 委托路径的 instancing 变体。
	 * 普通 uniform 已合并进 _FlwMaterialUniforms 块；采样器/texel buffer 由
	 * RenderPipeline 声明（FlwPipelines），onLink 仅保留空实现兼容 Pipeline API。
	 */
	public static final Pipeline INSTANCING_RP = Pipeline.builder()
			.compilerMarker("instancing_rp")
			.vertexMain(ResourceUtil.rl("internal/instancing_rp/main.vert"))
			.fragmentMain(ResourceUtil.rl("internal/instancing_rp/main.frag"))
			.assembler(BufferTextureInstanceComponent::new)
			.onLink($ -> {
			})
			.build();

	public static final Pipeline INDIRECT = Pipeline.builder()
			.compilerMarker("indirect")
			.vertexMain(ResourceUtil.rl("internal/indirect/main.vert"))
			.fragmentMain(ResourceUtil.rl("internal/indirect/main.frag"))
			.assembler(SsboInstanceComponent::new)
			.onLink($ -> {
			})
			.build();

	private Pipelines() {
	}
}
