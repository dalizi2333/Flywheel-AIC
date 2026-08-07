package dev.engine_room.flywheel.impl.compat.iris;

import java.util.Optional;

import dev.engine_room.flywheel.backend.engine.iris.IrisEmbeddingEngine;
import dev.engine_room.flywheel.backend.iris.EmbedProgram;
import dev.engine_room.flywheel.backend.iris.IrisEmbedBridge;
import dev.engine_room.flywheel.impl.compat.IrisCompat;
import dev.engine_room.flywheel.impl.compat.iris.accessor.IrisRenderingPipelineAccessor;
import dev.engine_room.flywheel.impl.compat.iris.accessor.ProgramSetAccessor;
import dev.engine_room.flywheel.impl.compat.iris.accessor.ShaderPackAccessor;
import dev.engine_room.flywheel.impl.visualization.VisualizationManagerImpl;
import net.irisshaders.iris.Iris;
import net.irisshaders.iris.gl.framebuffer.GlFramebuffer;
import net.irisshaders.iris.mixinterface.GpuTextureInterface;
import net.irisshaders.iris.pipeline.IrisRenderingPipeline;
import net.irisshaders.iris.shaderpack.ShaderPack;
import net.irisshaders.iris.shaderpack.programs.ProgramSet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;

/**
 * {@link IrisEmbedBridge} 的 main 侧实现（经 DependencyInjection 静态注入）。
 * <p>
 * 安全约束：字段/构造器不得引用 Iris 类型（runTest 无 Iris 环境类加载安全性）；
 * 所有 Iris 交互收敛在方法体内，且入口均先判 {@link IrisCompat#ACTIVE}。
 */
public class IrisEmbedBridgeImpl implements IrisEmbedBridge {
	@Override
	public boolean isShaderPackInUse() {
		return IrisCompat.isShaderPackInUse();
	}

	@Override
	public boolean hasClrwlSupport() {
		return getProgramSetAccessor()
				.map(accessor -> accessor.flywheel$getRealClrwlProgram(EmbedProgram.GBUFFERS).isPresent())
				.orElse(false);
	}

	@Override
	public boolean isFallbackMode() {
		return getProgramSetAccessor()
				.map(ProgramSetAccessor::flywheel$isFallbackMode)
				.orElse(false);
	}

	@Override
	public Object getProgramSet() {
		if (!IrisCompat.ACTIVE) {
			return null;
		}

		return Iris.getCurrentPack()
				.map(pack -> (Object) pack.getProgramSet(Iris.getCurrentDimension()))
				.orElse(null);
	}

	@Override
	public Object getShaderPack() {
		if (!IrisCompat.ACTIVE) {
			return null;
		}

		return Iris.getCurrentPack()
				.map(pack -> (Object) pack)
				.orElse(null);
	}

	@Override
	public Object getPipeline() {
		if (!IrisCompat.ACTIVE) {
			return null;
		}

		return Iris.getPipelineManager().getPipelineNullable();
	}

	@Override
	public String getProgramVertexSource(EmbedProgram program) {
		return getProgramSourceText(program, true);
	}

	@Override
	public String getProgramFragmentSource(EmbedProgram program) {
		return getProgramSourceText(program, false);
	}

	private String getProgramSourceText(EmbedProgram program, boolean vertex) {
		if (!IrisCompat.ACTIVE) {
			return null;
		}

		Object programSet = getProgramSet();

		if (!(programSet instanceof ProgramSet casted) || !(casted instanceof ProgramSetAccessor accessor)) {
			return null;
		}

		return accessor.flywheel$getClrwlProgramSource(program)
				.flatMap(source -> vertex ? source.getVertexSource() : source.getFragmentSource())
				.orElse(null);
	}

	@Override
	public Object createGbuffersFramebuffer(EmbedProgram program) {
		if (!IrisCompat.ACTIVE) {
			return null;
		}

		Object pipelineObj = getPipeline();
		Object programSet = getProgramSet();

		if (!(pipelineObj instanceof IrisRenderingPipeline pipeline)
				|| !(pipeline instanceof IrisRenderingPipelineAccessor accessor)
				|| !(programSet instanceof ProgramSet casted)
				|| !(casted instanceof ProgramSetAccessor programAccessor)) {
			return null;
		}

		return programAccessor.flywheel$getClrwlProgramSource(program)
				.map(source -> program.afterTranslucent()
						? accessor.flywheel$createTranslucentGbuffersFramebuffer(source)
						: accessor.flywheel$createSolidGbuffersFramebuffer(source))
				.map(framebuffer -> (Object) framebuffer)
				.orElse(null);
	}

	@Override
	public void destroyGbuffersFramebuffer(Object framebuffer) {
		if (!(getPipeline() instanceof IrisRenderingPipelineAccessor accessor) || !(framebuffer instanceof GlFramebuffer fbo)) {
			return;
		}

		accessor.flywheel$destroyGbuffersFramebuffer(fbo);
	}

	@Override
	public Object createShadowFramebuffer(EmbedProgram program) {
		if (!IrisCompat.ACTIVE) {
			return null;
		}

		Object pipelineObj = getPipeline();
		Object programSet = getProgramSet();

		if (!(pipelineObj instanceof IrisRenderingPipeline pipeline)
				|| !(pipeline instanceof IrisRenderingPipelineAccessor accessor)
				|| !(programSet instanceof ProgramSet casted)
				|| !(casted instanceof ProgramSetAccessor programAccessor)) {
			return null;
		}

		return programAccessor.flywheel$getClrwlProgramSource(program)
				.map(accessor::flywheel$createShadowFramebuffer)
				.map(framebuffer -> (Object) framebuffer)
				.orElse(null);
	}

	@Override
	public void destroyShadowFramebuffer(Object framebuffer) {
		if (!(getPipeline() instanceof IrisRenderingPipelineAccessor accessor) || !(framebuffer instanceof GlFramebuffer fbo)) {
			return;
		}

		accessor.flywheel$destroyShadowFramebuffer(fbo);
	}

	@Override
	public boolean consumeFramebufferChanged() {
		if (!(getPipeline() instanceof IrisRenderingPipelineAccessor accessor)) {
			return false;
		}

		return accessor.flywheel$consumeFramebufferChanged();
	}

	@Override
	public int getGbuffersDepthTexture() {
		if (!IrisCompat.ACTIVE) {
			return -1;
		}

		if (!(getPipeline() instanceof IrisRenderingPipelineAccessor accessor)) {
			return -1;
		}

		var targets = accessor.flywheel$getGbuffersRenderTargets();
		if (targets == null) {
			return -1;
		}

		var depth = targets.getDepthTexture();
		if (depth == null) {
			return -1;
		}

		return ((GpuTextureInterface) depth).iris$getGlId();
	}

	@Override
	public int[] getGbuffersSize() {
		if (!IrisCompat.ACTIVE) {
			return null;
		}

		if (!(getPipeline() instanceof IrisRenderingPipelineAccessor accessor)) {
			return null;
		}

		var targets = accessor.flywheel$getGbuffersRenderTargets();
		if (targets == null) {
			return null;
		}

		var depth = targets.getDepthTexture();
		if (depth == null) {
			return null;
		}

		return new int[] {depth.getWidth(0), depth.getHeight(0)};
	}

	@Override
	public boolean isOitEnabled() {
		return getShaderProperties()
				.map(IrisShaderProperties::isOitEnabled)
				.orElse(false);
	}

	@Override
	public int[] getGbuffersCoeffRanks() {
		return getShaderProperties()
				.map(IrisShaderProperties::getGbuffersCoeffRanks)
				.orElseGet(() -> new int[0]);
	}

	@Override
	public int[] getGbuffersDrawBuffers() {
		if (!IrisCompat.ACTIVE) {
			return new int[0];
		}

		Object programSet = getProgramSet();

		if (!(programSet instanceof ProgramSet casted) || !(casted instanceof ProgramSetAccessor accessor)) {
			return new int[0];
		}

		// translucent 嵌入点程序（clrwl_gbuffers_translucent，缺省回退链）的输出 attachment
		return accessor.flywheel$getClrwlProgramSource(EmbedProgram.GBUFFERS_TRANSLUCENT)
				.map(source -> source.getDirectives().getDrawBuffers())
				.orElseGet(() -> new int[0]);
	}

	@Override
	public java.util.List<dev.engine_room.flywheel.backend.engine.iris.IrisOitAccumulateOverride> getGbuffersOitOverrides() {
		return getShaderProperties()
				.map(IrisShaderProperties::getGbuffersOitAccumulateOverrides)
				.orElseGet(java.util.List::of);
	}

	private java.util.Optional<IrisShaderProperties> getShaderProperties() {
		if (!IrisCompat.ACTIVE) {
			return java.util.Optional.empty();
		}

		if (!(getShaderPack() instanceof ShaderPackAccessor accessor)) {
			return java.util.Optional.empty();
		}

		return java.util.Optional.of(accessor.flywheel$getProperties());
	}

	@Override
	public void onIrisPipelineDestroy() {
		// 转发到嵌入点引擎：清 framebuffer + programCache（切 pack/关 shader 时）——
		// 否则新 pack 复用旧 pipeline 的程序/贴图，导致渲染异常甚至崩溃
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null) {
			return;
		}
		var manager = VisualizationManagerImpl.get(level);
		if (manager != null && manager.getEngineImpl() instanceof IrisEmbeddingEngine engine) {
			engine.onIrisPipelineDestroy();
		}
	}

	private Optional<ProgramSetAccessor> getProgramSetAccessor() {
		Object programSet = getProgramSet();

		if (!(programSet instanceof ProgramSet casted)) {
			return Optional.empty();
		}

		if (!(casted instanceof ProgramSetAccessor accessor)) {
			return Optional.empty();
		}

		return Optional.of(accessor);
	}
}
