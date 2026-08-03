package dev.engine_room.flywheel.backend.glsl;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import org.jetbrains.annotations.Nullable;

import com.mojang.blaze3d.preprocessor.GlslPreprocessor;

import dev.engine_room.flywheel.backend.compile.FlwPrograms;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;

/**
 * 26.1.2 C7: Flywheel 的 {@link GlslPreprocessor} 实现。
 * <p>{@code #moj_import <flywheel:X>} 的绝对路径按资源定位符加载，路径前缀 {@link ShaderSources#SHADER_DIR}。
 * <p>每次 {@link #process(String)} 会按展开顺序收集成功加载的 import（{@link #lastImports()}），
 * 供编译错误定位把 MC 的 sourceId 映射回具体文件；同时限制单次展开的 import 总数，
 * 把循环 {@code #moj_import} 从 StackOverflowError 转为可报告的加载错误。
 */
public class FlywheelGlslPreprocessor extends GlslPreprocessor {
	/** 单个 shader 展开的 import 数上限：远超任何正常 shader，循环 import 会先触发此上限而非栈溢出。 */
	private static final int MAX_IMPORTS_PER_FILE = 256;

	private final ResourceManager manager;

	private final List<LoadedImport> lastImports = new ArrayList<>();

	public FlywheelGlslPreprocessor(ResourceManager manager) {
		this.manager = manager;
	}

	/**
	 * 最近一次 {@link #process(String)} 按展开顺序成功加载的 import。
	 * 顺序与 MC 分配的 sourceId（1..N）一一对应。
	 */
	public List<LoadedImport> lastImports() {
		return lastImports;
	}

	@Override
	public List<String> process(String source) {
		lastImports.clear();
		return super.process(source);
	}

	@Override
	public @Nullable String applyImport(boolean isRelative, String path) {
		if (lastImports.size() >= MAX_IMPORTS_PER_FILE) {
			throw new IllegalStateException("展开 #moj_import 超过 " + MAX_IMPORTS_PER_FILE
					+ " 个，疑似循环 import（当前：\"" + path + "\"）");
		}

		Identifier loc;
		try {
			loc = Identifier.parse(path);
		} catch (Exception e) {
			FlwPrograms.LOGGER.warn("#moj_import \"{}\" 不是合法的资源定位符（相对路径 import 不受支持），指令将被注释掉", path);
			return null;
		}

		var content = manager.getResource(loc.withPrefix(ShaderSources.SHADER_DIR))
				.map(FlywheelGlslPreprocessor::readResource)
				.orElse(null);

		if (content == null) {
			FlwPrograms.LOGGER.warn("#moj_import <{}> 加载失败（资源缺失或读取错误），指令将被注释掉，编译期才会暴露", loc);
		} else {
			lastImports.add(new LoadedImport(loc, content));
		}

		return content;
	}

	private static @Nullable String readResource(Resource resource) {
		try (var stream = resource.open()) {
			return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
		} catch (IOException e) {
			return null;
		}
	}

	/**
	 * 成功加载的 import：资源定位符 + 原始内容（供编译错误定位）。
	 */
	public record LoadedImport(Identifier name, String content) {
	}
}