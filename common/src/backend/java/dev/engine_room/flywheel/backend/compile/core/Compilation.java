package dev.engine_room.flywheel.backend.compile.core;

import java.io.File;
import java.io.FileWriter;
import java.util.ArrayList;
import java.util.List;

import org.lwjgl.opengl.GL20;

import dev.engine_room.flywheel.backend.compile.FlwPrograms;
import dev.engine_room.flywheel.backend.gl.GlCompat;
import dev.engine_room.flywheel.backend.gl.shader.GlShader;
import dev.engine_room.flywheel.backend.gl.shader.ShaderType;
import dev.engine_room.flywheel.backend.glsl.GlslVersion;
import dev.engine_room.flywheel.backend.glsl.SourceComponent;
import dev.engine_room.flywheel.backend.glsl.SourceFile;
import dev.engine_room.flywheel.lib.util.StringUtil;
import net.minecraft.client.Minecraft;

/**
 * Builder style class for compiling shaders.
 * <p>
 * Keeps track of the source files and components used to compile a shader,
 * and interprets/pretty prints any errors that occur.
 */
public class Compilation {
	public static final boolean DUMP_SHADER_SOURCE = System.getProperty("flw.dumpShaderSource") != null;

	private final List<SourceFile> files = new ArrayList<>();
	private final StringBuilder generatedSource = new StringBuilder();
	private final StringBuilder fullSource = new StringBuilder();
	private int generatedLines = 0;

	/**
	 * 26.1.2 (C 组): 只拼装源码、不执行 GL 编译。供 RenderPipeline 委托路径
	 * （precompilePipeline + ShaderSource）在任意线程取最终 GLSL 文本。
	 */
	public String source() {
		return fullSource.toString();
	}

	public ShaderResult compile(ShaderType shaderType, String name) {
		int handle = GL20.glCreateShader(shaderType.glEnum);
		var source = fullSource.toString();

		GlCompat.safeShaderSource(handle, source);
		GL20.glCompileShader(handle);

		var shaderName = name + "." + shaderType.extension;
		dumpSource(source, shaderName);

		var infoLog = GL20.glGetShaderInfoLog(handle);

		if (compiledSuccessfully(handle)) {
			return ShaderResult.success(new GlShader(handle, shaderType, shaderName), infoLog);
		}

		GL20.glDeleteShader(handle);
		return ShaderResult.failure(new FailedCompilation(shaderName, files, generatedSource.toString(), source, infoLog));
	}

	public void version(GlslVersion version) {
		fullSource.append("#version ")
				.append(version.version)
				.append('\n');
	}

	public void enableExtension(String ext) {
		fullSource.append("#extension ")
				.append(ext)
				.append(" : enable\n");
	}

	public void requireExtension(String ext) {
		fullSource.append("#extension ")
				.append(ext)
				.append(" : require\n");
	}

	public void define(String key, String value) {
		fullSource.append("#define ")
				.append(key)
				.append(' ')
				.append(value)
				.append('\n');
	}

	public void define(String key) {
		fullSource.append("#define ")
				.append(key)
				.append('\n');
	}

	public void appendComponent(SourceComponent component) {
		var source = component.source();

		if (component instanceof SourceFile file) {
			int fileId = files.size() + 1;

			files.add(file);
			// C7: import 已由 MC preprocessor 内联进扁平源，这里只按展开顺序登记占位 fileId
			// （与 MC sourceId 1..N 对应），不发头部、不重复拼源；
			// 扁平源内的 #line 指令同步改写为 Flywheel 编号，保证编译错误能反查到具体文件。
			files.addAll(file.importedFiles);

			fullSource.append("\n#line 0 ")
					.append(fileId)
					.append(" // ")
					.append(file.name())
					.append('\n');

			fullSource.append(file.remapFileIds(fileId));
		} else {
			// Add extra newline to keep line numbers consistent
			generatedSource.append(source)
					.append('\n');

			fullSource.append("\n#line ")
					.append(generatedLines)
					.append(" 0 // (generated) ") // all generated code is put in file 0
					.append(component.name())
					.append('\n');

			fullSource.append(source);

			generatedLines += StringUtil.countLines(source);
		}
	}

	private static void dumpSource(String source, String fileName) {
		if (!DUMP_SHADER_SOURCE) {
			return;
		}

		File file = new File(new File(Minecraft.getInstance().gameDirectory, "flywheel_sources"), fileName);
		// mkdirs of the parent so we don't create a directory named by the leaf file we want to write
		file.getParentFile()
				.mkdirs();
		try (FileWriter writer = new FileWriter(file)) {
			writer.write(source);
		} catch (Exception e) {
			FlwPrograms.LOGGER.error("Could not dump source.", e);
		}
	}

	public static boolean compiledSuccessfully(int handle) {
		return GL20.glGetShaderi(handle, GL20.GL_COMPILE_STATUS) == GL20.GL_TRUE;
	}
}
