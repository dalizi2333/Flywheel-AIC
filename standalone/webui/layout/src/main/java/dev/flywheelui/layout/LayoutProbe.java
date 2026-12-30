package dev.flywheelui.layout;

import java.awt.Font;
import java.awt.font.FontRenderContext;
import java.awt.font.TextLayout;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Base64;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

import org.graalvm.polyglot.Context;
import org.graalvm.polyglot.HostAccess;
import org.graalvm.polyglot.PolyglotAccess;
import org.graalvm.polyglot.Value;
import org.graalvm.polyglot.proxy.ProxyArray;
import org.graalvm.polyglot.proxy.ProxyExecutable;

/** Isolated Java → JS → Wasm → JS → Java measurement and bulk layout regression tests. */
public final class LayoutProbe {
	private static final Path MODULE = Path.of("runtime/dev/flywheelui/layout");
	private static final Font FONT = new Font(Font.SANS_SERIF, Font.PLAIN, 17);
	private static final FontRenderContext FONT_CONTEXT = new FontRenderContext(null, true, true);

	public static void main(String[] args) throws Exception {
		var bytes = Files.readAllBytes(MODULE.resolve("taffy.wasm"));
		var base64 = Base64.getEncoder().encodeToString(bytes);
		var access = PolyglotAccess.newBuilder().allowEval("js", "wasm")
				.allowBindingsAccess("js").allowBindingsAccess("wasm").build();
		try (var context = Context.newBuilder("js", "wasm").allowHostAccess(HostAccess.NONE)
				.allowPolyglotAccess(access).option("js.webassembly", "true").build()) {
			var install = context.eval("js", Files.readString(MODULE.resolve("bridge.js")));
			var handle = install.execute(base64);
			var calls = new AtomicInteger();
			ProxyExecutable measure = arguments -> {
				calls.incrementAndGet();
				var line = new TextLayout(arguments[0].asString(), FONT, FONT_CONTEXT);
				return ProxyArray.fromArray(line.getAdvance(), height(line));
			};
			var tests = context.eval("js", Files.readString(Path.of("probe.js")));
			var suite = tests.execute(base64, handle, measure);
			System.out.println("Taffy 0.17.0, " + bytes.length + " B, " + suite.getMember("abi").asString());
			System.out.println("PASS " + suite.invokeMember("check").asString());

			// Compare the round trip with the same host font measured directly.
			var text = "Flywheel UI";
			var result = suite.invokeMember("font", text);
			var direct = new TextLayout(text, FONT, FONT_CONTEXT);
			if (calls.get() == 0 || result.getArrayElement(0).asFloat() != direct.getAdvance()
					|| result.getArrayElement(1).asFloat() != height(direct)) {
				throw new AssertionError("Intrinsic text measurements did not reach Taffy");
			}
			System.out.printf(Locale.ROOT, "PASS TextLayout callback, %d calls, %.3f × %.3f px%n",
					calls.get(), direct.getAdvance(), height(direct));

			// Keep timers out of guest code. Each sample crosses Java → JS once.
			var count = suite.getMember("count").asInt();
			System.out.printf(Locale.ROOT, "Batch of %d rows, %d B in + %d B out, median of 7 samples%n",
					count, count * 128, count * 16);
			time(suite.getMember("copy"), "typed-array copies only", 500);
			time(suite.getMember("frame"), "pack + Taffy + copy", 100);
			handle.invokeMember("release");
			suite.invokeMember("close");
		}
	}

	private static float height(TextLayout line) {
		return line.getAscent() + line.getDescent() + line.getLeading();
	}

	private static void time(Value work, String label, int iterations) {
		work.execute(iterations * 4);
		long[] nanos = new long[7];
		for (int i = 0; i < nanos.length; i++) {
			long start = System.nanoTime();
			var checksum = work.execute(iterations);
			nanos[i] = System.nanoTime() - start;
			if (checksum.asDouble() <= 0) {
				throw new AssertionError("Invalid " + label + " result");
			}
		}
		Arrays.sort(nanos);
		System.out.printf(Locale.ROOT, "%s, %.2f µs/batch%n", label, nanos[3] / (1000.0 * iterations));
	}
}
