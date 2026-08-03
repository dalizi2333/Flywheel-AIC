package dev.engine_room.flywheel.backend.glsl;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import org.jetbrains.annotations.Nullable;

import com.mojang.blaze3d.preprocessor.GlslPreprocessor;

import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;

/**
 * 26.1.2 C7: Flywheel 的 {@link GlslPreprocessor} 实现。
 * <p>{@code #moj_import <flywheel:X>} 的绝对路径按资源定位符加载，路径前缀 {@link ShaderSources#SHADER_DIR}。
 * 与官方 {@literal GlslPreprocessor} 一致不做显式循环检测（循环 import 会栈溢出，属 shader 作者错误）。
 */
public class FlywheelGlslPreprocessor extends GlslPreprocessor {
	private final ResourceManager manager;

	public FlywheelGlslPreprocessor(ResourceManager manager) {
		this.manager = manager;
	}

	@Override
	public @Nullable String applyImport(boolean isRelative, String path) {
		Identifier loc;
		try {
			loc = Identifier.parse(path);
		} catch (Exception e) {
			return null;
		}

		return manager.getResource(loc.withPrefix(ShaderSources.SHADER_DIR))
				.map(FlywheelGlslPreprocessor::readResource)
				.orElse(null);
	}

	private static @Nullable String readResource(Resource resource) {
		try (var stream = resource.open()) {
			return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
		} catch (IOException e) {
			return null;
		}
	}
}