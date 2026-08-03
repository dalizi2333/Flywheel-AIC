package dev.engine_room.flywheel.backend.glsl;

import java.util.Collection;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jetbrains.annotations.Nullable;

import dev.engine_room.flywheel.backend.glsl.span.Span;
import dev.engine_room.flywheel.backend.glsl.span.StringSpan;
import net.minecraft.resources.Identifier;

/**
 * 26.1.2 C7: 单个 shader 文件的 {@link SourceComponent}。
 * <p>import（{@code #moj_import}）由 {@link FlywheelGlslPreprocessor} 展开为扁平源，
 * 不再维护 {@code #include} 树（{@code included()} 恒空）。{@code source} 保留原始文本
 * 供错误定位（{@link #getLineSpanNoWhitespace(int)} / {@link #getLineSpanMatching(int, String)}）。
 * <p>扁平源中的 {@code #line} 指令用 MC 编号（0=顶层文件、1..N=import），
 * 编译时经 {@link #remapFileIds(int)} 改写为 Flywheel 编号（文件从 1 起），
 * import 原文按展开顺序登记在 {@link #importedFiles} 供错误反查。
 */
public class SourceFile implements SourceComponent {
	private static final Pattern LINE_DIRECTIVE = Pattern.compile("#line (\\d+) (\\d+)");

	public final Identifier name;

	public final SourceLines source;

	/**
	 * 经 {@link FlywheelGlslPreprocessor} 展开后的扁平源码（import 已内联，含 #line 指令）。
	 */
	public final String finalSource;

	/**
	 * 扁平源中内联的 import 文件，顺序与 MC preprocessor 的 sourceId（1..N）一致。
	 */
	public final List<SourceFile> importedFiles;

	private SourceFile(Identifier name, SourceLines source, String finalSource, List<SourceFile> importedFiles) {
		this.name = name;
		this.source = source;
		this.finalSource = finalSource;
		this.importedFiles = importedFiles;
	}

	public static LoadResult empty(Identifier name) {
		return new LoadResult.Success(new SourceFile(name, new SourceLines(name, ""), "", List.of()));
	}

	public static LoadResult parse(FlywheelGlslPreprocessor preprocessor, Identifier name, String stringSource) {
		var source = new SourceLines(name, stringSource);

		String flat;
		try {
			flat = String.join("", preprocessor.process(stringSource));
		} catch (RuntimeException e) {
			// 循环 import 上限等预处理失败：加载期快速失败而非推迟到编译期
			return new LoadResult.Failure(new LoadError.PreprocessError(name, e));
		}

		var imports = preprocessor.lastImports()
				.stream()
				.map(imported -> new SourceFile(imported.name(), new SourceLines(imported.name(), imported.content()), imported.content(), List.of()))
				.toList();

		return new LoadResult.Success(new SourceFile(name, source, flat, imports));
	}

	/**
	 * 把扁平源中 MC preprocessor 插入的 {@code #line} 指令改写为 Flywheel 的文件编号：
	 * 顶层文件 0 → {@code rootFileId}，import k → {@code rootFileId + k}
	 * （import 在 Compilation 中按 {@link #importedFiles} 顺序紧随顶层文件登记）。
	 */
	public String remapFileIds(int rootFileId) {
		if (importedFiles.isEmpty()) {
			return finalSource;
		}

		var matcher = LINE_DIRECTIVE.matcher(finalSource);
		var sb = new StringBuilder(finalSource.length());
		while (matcher.find()) {
			int mcId = Integer.parseInt(matcher.group(2));
			matcher.appendReplacement(sb, Matcher.quoteReplacement("#line " + matcher.group(1) + " " + (rootFileId + mcId)));
		}
		matcher.appendTail(sb);
		return sb.toString();
	}

	@Override
	public Collection<? extends SourceComponent> included() {
		return List.of();
	}

	@Override
	public String source() {
		return finalSource;
	}

	@Override
	public String name() {
		return name.toString();
	}

	public Span getLineSpanNoWhitespace(int line) {
		int begin = source.lineStartIndex(line);
		int end = begin + source.lineString(line)
				.length();

		while (begin < end && Character.isWhitespace(source.charAt(begin))) {
			begin++;
		}

		return new StringSpan(source, begin, end);
	}

	public Span getLineSpanMatching(int line, @Nullable String match) {
		if (match == null) {
			return getLineSpanNoWhitespace(line);
		}

		var spanBegin = source.lineString(line)
				.indexOf(match);

		if (spanBegin == -1) {
			return getLineSpanNoWhitespace(line);
		}

		int begin = source.lineStartIndex(line) + spanBegin;
		int end = begin + match.length();

		return new StringSpan(source, begin, end);
	}

	@Override
	public String toString() {
		return name.toString();
	}

	@Override
	public boolean equals(Object o) {
		// SourceFiles are only equal by reference.
		return this == o;
	}

	@Override
	public int hashCode() {
		return System.identityHashCode(this);
	}
}