package dev.engine_room.flywheel.backend.compile.core;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import dev.engine_room.flywheel.backend.gl.shader.GlShader;
import dev.engine_room.flywheel.backend.gl.shader.ShaderType;
import dev.engine_room.flywheel.backend.glsl.GlslVersion;
import dev.engine_room.flywheel.backend.glsl.SourceComponent;

public class ShaderCache {
	private final Map<ShaderKey, ShaderResult> inner = new HashMap<>();
	private final Map<ShaderKey, String> sources = new HashMap<>();

	public ShaderCache() {
	}

	public GlShader compile(GlslVersion glslVersion, ShaderType shaderType, String name, Consumer<Compilation> callback, List<SourceComponent> sourceComponents) {
		var key = new ShaderKey(glslVersion, shaderType, name);
		var cached = inner.get(key);
		if (cached != null) {
			return cached.unwrap();
		}

		ShaderResult out = compileSource(glslVersion, shaderType, name, callback, sourceComponents);
		inner.put(key, out);
		return out.unwrap();
	}

	private ShaderResult compileSource(GlslVersion glslVersion, ShaderType shaderType, String name, Consumer<Compilation> callback, List<SourceComponent> sourceComponents) {
		Compilation ctx = new Compilation();
		ctx.version(glslVersion);
		ctx.define(shaderType.define);

		callback.accept(ctx);

		expand(sourceComponents, ctx::appendComponent);

		return ctx.compile(shaderType, name);
	}

	/**
	 * 26.1.2 (C 组): 只拼装源码、不执行 GL 编译的变体。
	 * 供 RenderPipeline 委托路径（precompilePipeline + ShaderSource）复用同一套
	 * 组件拼装逻辑（#version/#extension/#define/#line），结果按 key 缓存。
	 *
	 * @return 完整 GLSL 源码（含头部与 #line 指令），失败时为 null
	 */
	public String getSource(GlslVersion glslVersion, ShaderType shaderType, String name, Consumer<Compilation> callback, List<SourceComponent> sourceComponents) {
		var key = new ShaderKey(glslVersion, shaderType, name);
		var cached = sources.get(key);
		if (cached != null) {
			return cached;
		}

		Compilation ctx = new Compilation();
		ctx.version(glslVersion);
		ctx.define(shaderType.define);

		callback.accept(ctx);

		expand(sourceComponents, ctx::appendComponent);

		var source = ctx.source();
		sources.put(key, source);
		return source;
	}


	public void delete() {
		inner.values()
				.stream()
				.filter(r -> r instanceof ShaderResult.Success)
				.map(ShaderResult::unwrap)
				.forEach(GlShader::delete);
		inner.clear();
	}

	private static void expand(List<SourceComponent> rootSources, Consumer<SourceComponent> out) {
		var included = new LinkedHashSet<SourceComponent>(); // use hash set to deduplicate. linked to preserve order
		for (var component : rootSources) {
			recursiveDepthFirstInclude(included, component);
			included.add(component);
		}
		included.forEach(out);
	}

	private static void recursiveDepthFirstInclude(Set<SourceComponent> included, SourceComponent component) {
		for (var include : component.included()) {
			recursiveDepthFirstInclude(included, include);
		}
		included.addAll(component.included());
	}

	private record ShaderKey(GlslVersion glslVersion, ShaderType shaderType, String name) {
	}
}
