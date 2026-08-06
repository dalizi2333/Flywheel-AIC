package dev.engine_room.flywheel.impl.compat.iris.mixin;

import com.google.common.collect.ImmutableSet;
import com.llamalad7.mixinextras.sugar.Local;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import dev.engine_room.flywheel.backend.iris.IrisEmbedBridge;
import dev.engine_room.flywheel.impl.compat.iris.accessor.IrisRenderingPipelineAccessor;
import dev.engine_room.flywheel.impl.compat.iris.accessor.ShadowRenderTargetsAccessor;
import dev.engine_room.flywheel.impl.compat.iris.accessor.ShadowRendererAccessor;
import net.irisshaders.iris.gl.framebuffer.GlFramebuffer;
import net.irisshaders.iris.pipeline.IrisRenderingPipeline;
import net.irisshaders.iris.shaderpack.ShaderPack;
import net.irisshaders.iris.shaderpack.programs.ProgramSource;
import net.irisshaders.iris.shadows.ShadowRenderer;
import net.irisshaders.iris.targets.RenderTargets;

/**
 * PLAN_IRIS_EMBEDDING.md S2：注入 Iris {@code IrisRenderingPipeline}——嵌入点
 * gbuffers framebuffer 的创建/销毁、尺寸变更信号、pipeline 销毁回调。
 * <p>
 * shadow framebuffer（P2）不在本类，后续由 ShadowRenderer 接入。
 */
@Mixin(IrisRenderingPipeline.class)
public abstract class IrisRenderingPipelineMixin implements IrisRenderingPipelineAccessor {
	@Shadow
	@Final
	private RenderTargets renderTargets;

	@Shadow
	@Final
	private ImmutableSet<Integer> flippedAfterPrepare;

	@Shadow
	@Final
	private ImmutableSet<Integer> flippedAfterTranslucent;

	@Shadow
	@Final
	private ShadowRenderer shadowRenderer;

	@Shadow
	@Final
	private ShaderPack pack;

	@Override
	public ShaderPack flywheel$getPack() {
		return pack;
	}

	@Override
	public GlFramebuffer flywheel$createSolidGbuffersFramebuffer(ProgramSource sources) {
		var drawBuffers = sources.getDirectives().getDrawBuffers();

		return renderTargets.createGbufferFramebuffer(flippedAfterPrepare, drawBuffers);
	}

	@Override
	public GlFramebuffer flywheel$createTranslucentGbuffersFramebuffer(ProgramSource sources) {
		var drawBuffers = sources.getDirectives().getDrawBuffers();

		return renderTargets.createGbufferFramebuffer(flippedAfterTranslucent, drawBuffers);
	}

	@Override
	public RenderTargets flywheel$getGbuffersRenderTargets() {
		return renderTargets;
	}

	@Unique
	private boolean flywheel$hasFramebufferChanged = false;

	@Override
	public boolean flywheel$consumeFramebufferChanged() {
		boolean val = flywheel$hasFramebufferChanged;

		flywheel$hasFramebufferChanged = false;
		return val;
	}

	@Inject(method = "beginLevelRendering()V",
			at = @At("RETURN"),
			remap = false)
	private void flywheel$onBeginLevelRendering(CallbackInfo ci, @Local boolean changed) {
		if (changed) {
			flywheel$hasFramebufferChanged = true;
		}
	}

	@Override
	public void flywheel$destroyGbuffersFramebuffer(GlFramebuffer framebuffer) {
		renderTargets.destroyFramebuffer(framebuffer);
	}

	@Override
	public GlFramebuffer flywheel$createShadowFramebuffer(ProgramSource sources) {
		var drawBuffers = sources.getDirectives().getDrawBuffers();
		ShadowRendererAccessor renderer = (ShadowRendererAccessor) shadowRenderer;

		return renderer.getTargets().createShadowFramebuffer(ImmutableSet.of(), drawBuffers);
	}

	@Override
	public void flywheel$destroyShadowFramebuffer(GlFramebuffer framebuffer) {
		ShadowRendererAccessor renderer = (ShadowRendererAccessor) shadowRenderer;
		ShadowRenderTargetsAccessor renderTargets = (ShadowRenderTargetsAccessor) renderer.getTargets();

		renderTargets.flywheel$destroyFramebuffer(framebuffer);
	}

	@Inject(method = "destroy()V",
			at = @At("HEAD"),
			remap = false)
	private void flywheel$onDestroy(CallbackInfo ci) {
		IrisEmbedBridge.INSTANCE.onIrisPipelineDestroy();
	}
}
