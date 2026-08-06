package dev.engine_room.flywheel.impl.compat.iris;

import java.util.Optional;

import dev.engine_room.flywheel.backend.iris.EmbedProgram;
import dev.engine_room.flywheel.backend.iris.IrisEmbedBridge;
import dev.engine_room.flywheel.impl.compat.IrisCompat;
import dev.engine_room.flywheel.impl.compat.iris.accessor.IrisRenderingPipelineAccessor;
import dev.engine_room.flywheel.impl.compat.iris.accessor.ProgramSetAccessor;
import net.irisshaders.iris.Iris;
import net.irisshaders.iris.gl.framebuffer.GlFramebuffer;
import net.irisshaders.iris.pipeline.IrisRenderingPipeline;
import net.irisshaders.iris.shaderpack.ShaderPack;
import net.irisshaders.iris.shaderpack.programs.ProgramSet;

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
	public void onIrisPipelineDestroy() {
		// S5 引擎接线：清 PipelineData（程序缓存 + framebuffer）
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
