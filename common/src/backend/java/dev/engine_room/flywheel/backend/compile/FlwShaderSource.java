package dev.engine_room.flywheel.backend.compile;

import java.util.HashMap;
import java.util.Map;

import com.mojang.blaze3d.shaders.ShaderSource;
import com.mojang.blaze3d.shaders.ShaderType;

import net.minecraft.resources.Identifier;

/**
 * 26.1.2 C 组：把 Flywheel 生成的 GLSL 源码按 shader id 提供给 MC 的管线编译
 * （GpuDevice.precompilePipeline 的 ShaderSource 参数）。
 *
 * <p>每个 PipelineProgramKey 变体注册一对唯一 id（vertex/fragment），MC 的
 * shaderCache 以 (id, type, defines) 缓存编译结果，因此同 id 只编译一次。
 */
public class FlwShaderSource implements ShaderSource {
	private final Map<Identifier, String> sources = new HashMap<>();

	public void register(Identifier id, String source) {
		sources.put(id, source);
	}

	@Override
	public String get(Identifier id, ShaderType type) {
		return sources.get(id);
	}
}
