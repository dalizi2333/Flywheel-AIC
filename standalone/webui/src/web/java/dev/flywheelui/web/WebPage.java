package dev.flywheelui.web;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Objects;

import org.graalvm.polyglot.Context;
import org.graalvm.polyglot.HostAccess;
import org.graalvm.polyglot.PolyglotAccess;
import org.graalvm.polyglot.Source;
import org.graalvm.polyglot.Value;
import org.graalvm.polyglot.proxy.ProxyArray;
import org.graalvm.polyglot.proxy.ProxyExecutable;

import dev.flywheelui.api.UiFrame;
import dev.flywheelui.gl.PageCanvas;
import dev.flywheelui.gl.PageTarget;

/**
 * One trusted, self-contained HTML page, owned by a single render thread. No Java host access,
 * URL loading or external script resolution. Hosts supply a current GL context at draw and close.
 */
public final class WebPage implements AutoCloseable {
	private final ArrayDeque<String> actions = new ArrayDeque<>();
	@FunctionalInterface
	interface Command {
		void paint(PageTarget canvas, TextRuns text, float scale);
	}

	private final List<Command> displayList = new ArrayList<>();
	private final TextRuns text = new TextRuns();
	private final Context context;
	private final PageTrace trace = Boolean.getBoolean("flywheelui.profile") ? new PageTrace() : null;
	private final Value bridge;
	private PageCanvas canvas;
	private PreparedFrame prepared;
	private boolean dirty = true, pendingPaint, closed;
	private int width, height;
	private float scale;

	public static WebPage demo() { return new WebPage(resource("demo.html")); }
	public static WebPage stage() { return new WebPage(resource("stage.html")); }

	public WebPage(String html) {
		Objects.requireNonNull(html);
		context = Context.newBuilder("js", "wasm").allowHostAccess(HostAccess.NONE)
				.allowHostClassLookup(name -> false).option("js.webassembly", "true")
				.allowPolyglotAccess(PolyglotAccess.newBuilder().allowEval("js", "wasm")
						.allowBindingsAccess("js").allowBindingsAccess("wasm").build()).build();
		try {
			var js = context.getBindings("js");
			js.putMember("atob", (ProxyExecutable) a -> new String(Base64.getDecoder().decode(a[0].asString()),
					StandardCharsets.ISO_8859_1));
			js.putMember("__html", html);
			js.putMember("__profile", trace == null ? null : (ProxyExecutable) a -> {
				trace.step(a[0].asInt(), a.length > 1 ? a[1].asInt() : 0);
				return null;
			});
			js.putMember("__invalidate", (ProxyExecutable) a -> { dirty = true; return null; });
			js.putMember("__send", (ProxyExecutable) a -> {
				if (a.length == 1 && a[0].isString() && actions.size() < 32) {
					String action = a[0].asString();
					if (action.length() <= 256) actions.addLast(action);
				}
				return null;
			});
			js.putMember("__measure", (ProxyExecutable) a -> {
				long started = trace == null ? 0 : System.nanoTime();
				var paragraph = text.measure(style(a, 0));
				if (trace != null) trace.measurement(started);
				return ProxyArray.fromArray(paragraph.width(), paragraph.height());
			});
			js.putMember("__paint", (ProxyExecutable) this::paint);
			context.eval(Source.newBuilder("js", resource("/dev/flywheelui/vendor/linkedom/worker.js") + """
					const env = parseHTML(globalThis.__html);
					delete globalThis.__html;
					const parser = parseHTML('<html><head></head><body></body></html>').document;
					globalThis.__styleElement = () => parser.createElement('style');
					// Pinned worker.js embeds css-select. Compile once without caching ancestor
					// results, which would become stale across Vue class or topology changes.
					globalThis.__selectorTokens = parse$3;
					globalThis.__selector = selector => compile(selector, {adapter, xmlMode:false, cacheResults:false});
					Object.assign(globalThis, {window: env.window, document: env.document, Node,
						Element, SVGElement, HTMLElement, Event: env.window.Event,
						EventTarget: env.window.EventTarget, MutationObserver: env.window.MutationObserver});
					""", "dom.mjs").mimeType("application/javascript+module").buildLiteral());
			eval("/dev/flywheelui/layout/bridge.js").executeVoid(
					Base64.getEncoder().encodeToString(bytes("/dev/flywheelui/layout/taffy.wasm")));
			eval("/dev/flywheelui/vendor/vue/vue.global.prod.js");
			bridge = eval("page.js").execute(eval("style.js"));
			Value scripts = bridge.invokeMember("scripts");
			for (int i = 0; i < scripts.getArraySize(); i++)
				context.eval(Source.newBuilder("js", scripts.getArrayElement(i).asString(), "inline-" + i + ".js").buildLiteral());
		} catch (RuntimeException | Error e) {
			context.close();
			throw e;
		}
	}

	private Value eval(String file) {
		return context.eval(Source.newBuilder("js", resource(file), file).buildLiteral());
	}

	private static byte[] bytes(String file) {
		try (var stream = WebPage.class.getResourceAsStream(file)) {
			if (stream == null) throw new IllegalStateException("Missing resource " + file);
			return stream.readAllBytes();
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static String resource(String file) {
		return new String(bytes(file), StandardCharsets.UTF_8);
	}

	private static TextRuns.Style style(Value[] a, int i) {
		return new TextRuns.Style(a[i].asString(), a[i + 1].asString(), number(a[i + 2]), a[i + 3].asInt(),
				number(a[i + 4]), number(a[i + 5]));
	}

	private static float number(Value value) {
		return (float) value.asDouble();
	}

	private Object paint(Value[] a) {
		long started = trace == null ? 0 : System.nanoTime();
		float x = number(a[0]), y = number(a[1]), w = number(a[2]), h = number(a[3]);
		var clip = new PageCanvas.Clip(number(a[4]), number(a[5]), number(a[6]), number(a[7]));
		int color = a[8].asInt();
		if (a.length == 10) {
			String svg = a[9].asString();
			displayList.add((target, fonts, deviceScale) -> SvgTile.paint(target, svg, deviceScale, x, y, w, h, color, clip));
		} else if (a.length == 11) {
			var box = new UiFrame.Box(x, y, w, h, number(a[9]), number(a[10]), color);
			displayList.add((target, fonts, deviceScale) -> target.box(box, clip));
		} else {
			var style = style(a, 9);
			var align = a[15].asString();
			displayList.add((target, fonts, deviceScale) -> fonts.paint(target, style, deviceScale, x, y, w, align, color, clip));
		}
		if (trace != null) trace.command(started);
		return null;
	}

	/** Evaluate trusted page code without exposing guest handles to the host. */
	public String evaluate(String expression) {
		return context.eval("js", "String((" + expression + "\n))").asString();
	}

	/** Null unless the page was created with -Dflywheelui.profile=true. */
	public PageTrace trace() { return trace; }

	private void event(String name, Object... args) {
		if (trace != null) trace.startEvent();
		bridge.invokeMember(name, args);
		if (trace != null) trace.endEvent();
	}

	public void present(String json) { bridge.invokeMember("present", json); }
	public void lighting(String json) { bridge.invokeMember("lighting", json); }
	public String pollAction() { return actions.pollFirst(); }
	public void move(float x, float y) { event("move", x, y); }
	public void mouse(float x, float y, boolean down) { event("mouse", x, y, down); }
	public boolean dirty() { return dirty || pendingPaint; }
	public void key(String key) { event("key", key); }
	public void input(String text) { event("input", text); }

	/**
	 * Compute the display list and rasterize visible tiles without touching GL. Before first draw, a background
	 * thread may construct and prepare the page, then transfer exclusive ownership.
	 */
	public void prepare(int width, int height, float scale) {
		if (layout(width, height, scale) || prepared == null) {
			var previous = prepared;
			prepared = null;
			long started = trace == null ? 0 : System.nanoTime();
			prepared = new PreparedFrame(displayList, text, scale, previous);
			if (trace != null) trace.prepared(started);
		}
	}

	private boolean layout(int width, int height, float scale) {
		if (closed) throw new IllegalStateException("Page is closed");
		if (width <= 0 || height <= 0 || !Float.isFinite(scale) || scale <= 0)
			throw new IllegalArgumentException("Invalid page dimensions");
		if (dirty || this.width != width || this.height != height || this.scale != scale) {
			this.width = width;
			this.height = height;
			this.scale = scale;
			displayList.clear();
			dirty = false;
			pendingPaint = true;
			try {
				bridge.invokeMember("layout", width, height, scale);
			} catch (RuntimeException | Error e) {
				dirty = true;
				throw e;
			}
			return true;
		}
		return false;
	}

	/** Paint into the bound draw framebuffer. The host sets the viewport and clears when needed. */
	public void draw(int width, int height, float scale) {
		if (layout(width, height, scale)) prepared = null;
		long started = trace == null ? 0 : System.nanoTime();
		if (canvas == null) canvas = new PageCanvas();
		canvas.draw(width, height, scale, () -> {
			if (prepared != null) prepared.paint(canvas, text, scale);
			else for (var command : displayList) command.paint(canvas, text, scale);
		});
		if (trace != null) trace.submitted(started);
		pendingPaint = false;
	}

	/** No guest handles, Java2D caches or GL objects escape. */
	PreparedFrame snapshot() {
		pendingPaint = false;
		return Objects.requireNonNull(prepared);
	}

	public int lastDrawCalls() { return canvas == null ? 0 : canvas.lastDrawCalls(); }
	public long lastUploadBytes() { return canvas == null ? 0 : canvas.lastUploadBytes(); }

	@Override
	public void close() {
		if (closed) return;
		if (canvas != null) canvas.close();
		context.close();
		prepared = null;
		displayList.clear();
		actions.clear();
		closed = true;
	}
}
