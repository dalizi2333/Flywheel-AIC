package dev.engine_room.flywheel.stage;

import static org.lwjgl.opengl.GL43C.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;

/** Project-local shader files and GL programs owned by the window thread. */
final class StageProgram {
	private StageProgram() {}

	static String source(Path root, String name) throws IOException {
		Path file = root.resolve(name);
		if (!Boolean.parseBoolean(System.getProperty("aic.shader", "true"))
				|| Files.notExists(file, LinkOption.NOFOLLOW_LINKS)) return null;
		file = file.toRealPath();
		if (!file.startsWith(root.toRealPath()) || !Files.isRegularFile(file) || Files.size(file) > 1_048_576)
			throw new IOException("Expected a file inside the project, at most 1 MiB");
		String source = Files.readString(file);
		if (source.indexOf('\0') >= 0) throw new IOException("Unexpected NUL character");
		return source.startsWith("\uFEFF") ? source.substring(1) : source;
	}

	static int link(String vertex, String fragment) {
		int candidate = glCreateProgram();
		try {
			attach(candidate, GL_VERTEX_SHADER, vertex);
			attach(candidate, GL_FRAGMENT_SHADER, fragment);
			glLinkProgram(candidate);
			if (glGetProgrami(candidate, GL_LINK_STATUS) == GL_FALSE)
				throw new IllegalArgumentException("Link failed: " + glGetProgramInfoLog(candidate));
			return candidate;
		} catch (RuntimeException | Error error) {
			glDeleteProgram(candidate);
			throw error;
		}
	}

	private static void attach(int program, int stage, String source) {
		int shader = glCreateShader(stage);
		try {
			glShaderSource(shader, source);
			glCompileShader(shader);
			if (glGetShaderi(shader, GL_COMPILE_STATUS) == GL_FALSE)
				throw new IllegalArgumentException("Compile failed: " + glGetShaderInfoLog(shader));
			glAttachShader(program, shader);
		} finally {
			glDeleteShader(shader);
		}
	}

}
