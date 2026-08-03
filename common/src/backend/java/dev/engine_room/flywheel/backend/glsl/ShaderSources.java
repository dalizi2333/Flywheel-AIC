package dev.engine_room.flywheel.backend.glsl;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import org.jetbrains.annotations.VisibleForTesting;

import dev.engine_room.flywheel.backend.compile.FlwPrograms;
import dev.engine_room.flywheel.lib.util.StringUtil;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;

/**
 * The main object for loading and parsing source files.
 */
public class ShaderSources {
	public static final String SHADER_DIR = "flywheel/";

	@VisibleForTesting
	protected final Map<Identifier, LoadResult> cache;

	public ShaderSources(ResourceManager manager) {
		var sourceFinder = new SourceFinder(manager, new FlywheelGlslPreprocessor(manager));

		long loadStart = System.nanoTime();
		manager.listResources("flywheel", ShaderSources::isShader)
				.forEach(sourceFinder::rootLoad);

		long loadEnd = System.nanoTime();

		FlwPrograms.LOGGER.info("Loaded {} shader sources in {}", sourceFinder.results.size(), StringUtil.formatTime(loadEnd - loadStart));

		this.cache = sourceFinder.results;
	}

	private static Identifier locationWithoutFlywheelPrefix(Identifier loc) {
		return Identifier.fromNamespaceAndPath(loc.getNamespace(), loc.getPath()
				.substring(SHADER_DIR.length()));
	}

	public LoadResult find(Identifier location) {
		return cache.computeIfAbsent(location, loc -> new LoadResult.Failure(new LoadError.ResourceError(loc)));
	}

	public SourceFile get(Identifier location) {
		return find(location).unwrap();
	}

	private static boolean isShader(Identifier loc) {
		var path = loc.getPath();
		return path.endsWith(".glsl") || path.endsWith(".vert") || path.endsWith(".frag") || path.endsWith(".comp");
	}

	private static class SourceFinder {
		private final Map<Identifier, LoadResult> results = new HashMap<>();
		private final ResourceManager manager;
		private final FlywheelGlslPreprocessor preprocessor;

		public SourceFinder(ResourceManager manager, FlywheelGlslPreprocessor preprocessor) {
			this.manager = manager;
			this.preprocessor = preprocessor;
		}

		public void rootLoad(Identifier loc, Resource resource) {
			var strippedLoc = locationWithoutFlywheelPrefix(loc);

			if (results.containsKey(strippedLoc)) {
				// Some other source already #included this one.
				return;
			}

			this.results.put(strippedLoc, readResource(strippedLoc, resource));
		}

		private LoadResult readResource(Identifier loc, Resource resource) {
			try (InputStream stream = resource.open()) {
				String sourceString = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
				return SourceFile.parse(preprocessor, loc, sourceString);
			} catch (IOException e) {
				return new LoadResult.Failure(new LoadError.IOError(loc, e));
			}
		}
	}
}
