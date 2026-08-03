package dev.engine_room.flywheel.backend.glsl;

import java.util.Collection;
import java.util.List;

import org.jetbrains.annotations.Nullable;

import dev.engine_room.flywheel.backend.glsl.span.Span;
import dev.engine_room.flywheel.backend.glsl.span.StringSpan;
import net.minecraft.resources.Identifier;

/**
 * 26.1.2 C7: 单个 shader 文件的 {@link SourceComponent}。
 * <p>import（{@code #moj_import}）由 {@link FlywheelGlslPreprocessor} 展开为扁平源，
 * 不再维护 {@code #include} 树（{@code included()} 恒空）。{@code source} 保留原始文本
 * 供错误定位（{@link #getLineSpanNoWhitespace(int)} / {@link #getLineSpanMatching(int, String)}）。
 */
public class SourceFile implements SourceComponent {
	public final Identifier name;

	public final SourceLines source;

	/**
	 * 经 {@link FlywheelGlslPreprocessor} 展开后的扁平源码（import 已内联，含 #line 指令）。
	 */
	public final String finalSource;

	private SourceFile(Identifier name, SourceLines source, String finalSource) {
		this.name = name;
		this.source = source;
		this.finalSource = finalSource;
	}

	public static LoadResult empty(Identifier name) {
		return new LoadResult.Success(new SourceFile(name, new SourceLines(name, ""), ""));
	}

	public static LoadResult parse(FlywheelGlslPreprocessor preprocessor, Identifier name, String stringSource) {
		var source = new SourceLines(name, stringSource);

		// import 解析错误由 applyImport 内部处理（返回 null 则 #moj_import 被注释掉），process 通常不抛
		String flat = String.join("", preprocessor.process(stringSource));

		return new LoadResult.Success(new SourceFile(name, source, flat));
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