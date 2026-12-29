package dev.engine_room.flywheel.impl;

import java.util.Map;

import com.mojang.blaze3d.opengl.GlRenderPipeline;
import com.mojang.blaze3d.systems.RenderPassBackend;
import com.mojang.logging.LogUtils;

import net.irisshaders.iris.Iris;
import net.irisshaders.iris.pipeline.IrisRenderingPipeline;
import net.irisshaders.iris.pipeline.programs.ExtendedShader;

/** Mirror ExtendedShader's own white textures before NeoForge checks the extended sampler list.
 * Original pipeline requirements and explicit pass bindings still take precedence. */
public final class IrisSamplerDefaults {
	private static boolean logged;

	private IrisSamplerDefaults() {}

	public static void bind(RenderPassBackend pass, GlRenderPipeline pipeline, Map<String, ?> bound) {
		if (!(pipeline.program() instanceof ExtendedShader shader)) return;
		var declared = pipeline.info().getSamplers();
		var extended = shader.getUniforms();
		boolean overlay = extended.containsKey("Sampler1") && !declared.contains("Sampler1") && !bound.containsKey("Sampler1");
		boolean light = extended.containsKey("Sampler2") && !declared.contains("Sampler2") && !bound.containsKey("Sampler2");
		if ((!overlay && !light) || !(Iris.getPipelineManager().getPipelineNullable() instanceof IrisRenderingPipeline iris)) return;
		if (overlay) {
			var texture = iris.getBiggerWhitePixel();
			pass.bindTexture("Sampler1", texture.getTextureView(), texture.getSampler());
		}
		if (light) {
			var texture = iris.getWhitePixel();
			pass.bindTexture("Sampler2", texture.getTextureView(), texture.getSampler());
		}
		if (!logged) {
			logged = true;
			LogUtils.getLogger().info("Bound Iris defaults before GL validation in {} overlay={} light={}",
					pipeline.info().getLocation(), overlay, light);
		}
	}
}
