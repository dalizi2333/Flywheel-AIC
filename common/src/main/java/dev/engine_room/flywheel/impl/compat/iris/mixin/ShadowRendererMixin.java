package dev.engine_room.flywheel.impl.compat.iris.mixin;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import dev.engine_room.flywheel.backend.engine.iris.ShadowRenderingPhase;
import dev.engine_room.flywheel.impl.compat.iris.IrisEmbedCompat;
import dev.engine_room.flywheel.impl.compat.iris.accessor.IrisRenderingPipelineAccessor;
import dev.engine_room.flywheel.impl.compat.iris.accessor.ShaderPackAccessor;
import dev.engine_room.flywheel.impl.compat.iris.accessor.ShadowRendererAccessor;
import net.irisshaders.iris.mixin.LevelRendererAccessor;
import net.irisshaders.iris.pipeline.IrisRenderingPipeline;
import net.irisshaders.iris.shaderpack.programs.ProgramSource;
import net.irisshaders.iris.shaderpack.properties.PackDirectives;
import net.irisshaders.iris.shadows.ShadowCompositeRenderer;
import net.irisshaders.iris.shadows.ShadowRenderTargets;
import net.irisshaders.iris.shadows.ShadowRenderer;
import net.irisshaders.iris.uniforms.custom.CustomUniforms;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.state.level.CameraRenderState;

/**
 * PLAN_IRIS_EMBEDDING.md P2：注入 Iris {@code ShadowRenderer}——shadow pass 锚点。
 * <p>
 * 在 {@code renderShadows} 的 "build blockentities"（SOLID，实体/方块实体之后、
 * translucent 之前）与 "translucent terrain"（TRANSLUCENT，translucent 地形之前）
 * 注入，经 {@link IrisEmbedCompat#renderShadow} 转发到嵌入点引擎。
 * <p>
 * 门控：colorwheel.properties 的 {@code shadow} 键（默认 true——与 Colorwheel 契约
 * 一致；pack 显式 {@code shadow = false} 时跳过）——锚点字符串在 Iris 侧存在性经
 * require=0 保底（锚点漂移不阻断启动，仅丢失嵌入点 shadow）。
 */
@Mixin(ShadowRenderer.class)
public abstract class ShadowRendererMixin implements ShadowRendererAccessor {
	@Shadow
	@Final
	private boolean shouldRenderTranslucent;

	@Accessor
	@Override
	public abstract ShadowRenderTargets getTargets();

	@Unique
	private boolean flywheel$shouldRenderShadow;

	@Inject(method = "<init>",
			at = @At("RETURN"))
	private void flywheel$injectInit(IrisRenderingPipeline pipeline, ProgramSource shadow, PackDirectives directives, ShadowRenderTargets shadowRenderTargets, ShadowCompositeRenderer compositeRenderer, CustomUniforms customUniforms, boolean separateHardwareSamplers, CallbackInfo ci) {
		// P2：门控从 pipeline 所属 pack 的 colorwheel.properties 判定。
		// 注意：维度 ProgramSet 的 packDirectives 与 ShaderPack.base 是独立实例，
		// ShaderPackMixin 设置的标志（base 上）在此不可见——改经 pipeline 的 pack
		// 读取；pipeline 构造时 pack 已完整加载（properties 已解析），此处必非 null。
		if (pipeline instanceof IrisRenderingPipelineAccessor accessor
				&& accessor.flywheel$getPack() instanceof ShaderPackAccessor packAccessor) {
			flywheel$shouldRenderShadow = packAccessor.flywheel$getProperties().shouldRenderShadow();
		}
	}

	@Inject(method = "renderShadows",
			at = @At(value = "CONSTANT", args = "stringValue=build blockentities"),
			require = 0)
	private void flywheel$injectRenderShadowsSolid(LevelRendererAccessor levelRenderer, Camera playerCamera, CameraRenderState renderState, CallbackInfo ci) {
		if (flywheel$shouldRenderShadow) {
			IrisEmbedCompat.renderShadow(ShadowRenderingPhase.SOLID);
		}
	}

	@Inject(method = "renderShadows",
			at = @At(value = "CONSTANT", args = "stringValue=translucent terrain"),
			require = 0)
	private void flywheel$injectRenderShadowsTranslucent(LevelRendererAccessor levelRenderer, Camera playerCamera, CameraRenderState renderState, CallbackInfo ci) {
		if (shouldRenderTranslucent && flywheel$shouldRenderShadow) {
			IrisEmbedCompat.renderShadow(ShadowRenderingPhase.TRANSLUCENT);
		}
	}
}
