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
		var access = PolyglotAccess.newBuilder().allowEval("js", "wasm")
				.allowBindingsAccess("js").allowBindingsAccess("wasm").build();
		try (var context = Context.newBuilder("js", "wasm").allowHostAccess(HostAccess.NONE)
				.allowPolyglotAccess(access).option("js.webassembly", "true").build()) {
			if (args.length == 2) {
				blitz(context, Path.of(args[0]), Path.of(args[1]));
				return;
			}
			if (args.length != 0) throw new IllegalArgumentException("Expected a Blitz module and a TTF path");
			var bytes = Files.readAllBytes(MODULE.resolve("taffy.wasm"));
			var base64 = Base64.getEncoder().encodeToString(bytes);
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

	/** Optional comparison with a caller-supplied headless Blitz module and local TTF. */
	private static void blitz(Context context, Path binary, Path font) throws Exception {
		if (Files.size(font) > 16 * 1024 * 1024) throw new IllegalArgumentException("TTF exceeds 16 MiB");
		var encoded = Base64.getEncoder().encodeToString(Files.readAllBytes(binary));
		var ttf = Base64.getEncoder().encodeToString(Files.readAllBytes(font));
		var init = context.eval("js", """
				base64 => {
				    const module = new WebAssembly.Module(Uint8Array.fromBase64(base64));
				    const imports = WebAssembly.Module.imports(module);
				    if (imports.length) throw new Error('Unexpected imports ' + JSON.stringify(imports));
				    const api = new WebAssembly.Instance(module).exports;
				    return data => {
				        const font = Uint8Array.fromBase64(data);
				        const ptr = api.font(font.length);
				        if (!ptr) throw new Error('Invalid font length');
				        new Uint8Array(api.memory.buffer, ptr, font.length).set(font);
				        return {
				            frame: (width, expanded) => api.probe(width, expanded),
				            close: () => api.release()
				        };
				    };
				}
				""");
		long start = System.nanoTime();
		var loadFont = init.execute(encoded);
		long ready = System.nanoTime();
		var probe = loadFont.execute(ttf);
		System.out.printf(Locale.ROOT, "Blitz %d B, imports [], decode + instantiate %.2f ms, font %d B%n",
				Files.size(binary), (ready - start) / 1e6, Files.size(font));
		// Report an early and a later window separately so JIT warmup remains visible.
		long[] early = new long[7];
		long[] later = new long[31];
		for (int i = 0; i < 128 + later.length; i++) {
			int width = (i & 1) == 0 ? 320 : 480;
			start = System.nanoTime();
			int result = probe.invokeMember("frame", width, i & 1).asInt();
			long elapsed = System.nanoTime() - start;
			int fills = (result >>> 8) & 255;
			int glyphs = (result >>> 16) & 255;
			int commands = result >>> 24;
			if ((result & 255) != 15 || fills < 2 || glyphs != 3 || commands <= fills) {
				throw new AssertionError("Blitz probe result 0x" + Integer.toHexString(result));
			}
			if (i < 3) {
				System.out.printf(Locale.ROOT,
						"PASS %d px, DOM + CSS + flex, %d commands, %d fills, %d nonzero glyphs, %.2f ms%n",
						width, commands, fills, glyphs, elapsed / 1e6);
			}
			if (i >= 5 && i < 5 + early.length) early[i - 5] = elapsed;
			if (i >= 128) later[i - 128] = elapsed;
		}
		probe.invokeMember("close");
		Arrays.sort(early);
		Arrays.sort(later);
		System.out.printf(Locale.ROOT, "Retained DOM, resize + inline style change + paint, "
						+ "frames 6–12 median %.2f ms, frames 129–159 median %.2f ms, p95 %.2f ms%n",
				early[3] / 1e6, later[15] / 1e6, later[29] / 1e6);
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
