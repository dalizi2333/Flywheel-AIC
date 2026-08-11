package dev.engine_room.flywheel.backend.compile.iris;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import dev.engine_room.flywheel.backend.compile.FlwPrograms;
import net.irisshaders.iris.pipeline.IrisRenderingPipeline;

/**
 * PLAN_IRIS_EMBEDDING.md S4：嵌入点程序集合（per-pipeline 缓存 + brokenShaders 负缓存）。
 * <p>
 * 每个 {@link IrisRenderingPipeline} 实例一份 {@link PipelineProgramCache}（pack 切换
 * 即换 pipeline，缓存随之释放）；编译失败的程序进 brokenShaders 跳过（一次性日志，
 * 切 pack 时经 {@link #clearBrokenShaders()} 清空——否则 pack A 失败的 key 在 pack B
 * 下也会被负缓存命中）。
 */
public class EmbedPrograms {
	private static final Logger LOGGER = LogUtils.getLogger();

	private final IrisProgramCompiler compiler;
	private final Set<IrisShaderKey> brokenShaders = new java.util.HashSet<>();

	private EmbedPrograms(IrisProgramCompiler compiler) {
		this.compiler = compiler;
	}

	public static EmbedPrograms build() {
		if (!dev.engine_room.flywheel.backend.gl.GlCompat.SUPPORTS_INSTANCING) {
			return null;
		}

		return new EmbedPrograms(new IrisProgramCompiler(FlwPrograms.SOURCES));
	}

	public PipelineProgramCache createPipelineProgramsCache() {
		return new PipelineProgramCache();
	}

	/**
	 * 清空编译失败负缓存（切 pack/关 shader 时调用）。
	 * <p>
	 * 负缓存按 {@link IrisShaderKey} 持久：pack A 下某 key 编译失败后，切到 pack B
	 * 该 key 本可编译也会被跳过。pipeline 销毁即换 pack，必须同步清空。
	 */
	public void clearBrokenShaders() {
		brokenShaders.clear();
	}

	public void delete() {
		brokenShaders.clear();
	}

	public class PipelineProgramCache {
		private final Map<IrisShaderKey, EmbedIrisProgram> programCache = new HashMap<>();

		/**
		 * @param pipeline 当前 Iris 渲染管线（uniforms/samplers/flipped 消费）
		 */
		@Nullable
		public EmbedIrisProgram get(IrisShaderKey key, IrisRenderingPipeline pipeline) {
			EmbedIrisProgram program = programCache.get(key);

			if (program != null) {
				return program;
			}

			if (brokenShaders.contains(key)) {
				return null;
			}

			IrisProgramCompiler.EmbeddedSources source;
			try {
				source = compiler.compile(key);
			} catch (RuntimeException e) {
				// W4：编译期异常（malformed pack 的越界 ranks、缺失输出等）纳入负缓存——
				// 否则 renderIris 外层 catch 每帧重试编译 + 重复日志，或整包 OIT 被一刀切
				LOGGER.error("Failed to compile Iris embedding program {}", key, e);
				brokenShaders.add(key);
				return null;
			}

			if (source == null) {
				return null;
			}

			try {
				program = EmbedIrisProgram.createProgram("iris/" + key.program().programName(), key.program(), source, pipeline, key.oit(), key.oitInfo());
			} catch (RuntimeException e) {
				LOGGER.error("Failed to compile Iris embedding program {}", key, e);
				brokenShaders.add(key);
				return null;
			}

			programCache.put(key, program);
			return program;
		}

		public void delete() {
			for (EmbedIrisProgram program : programCache.values()) {
				program.free();
			}

			programCache.clear();
		}
	}
}
