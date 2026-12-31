package dev.flywheelui.web;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

import org.graalvm.polyglot.Context;
import org.graalvm.polyglot.HostAccess;
import org.graalvm.polyglot.PolyglotAccess;
import org.graalvm.polyglot.Source;
import org.graalvm.polyglot.Value;
import org.graalvm.polyglot.proxy.ProxyArray;
import org.graalvm.polyglot.proxy.ProxyExecutable;

import dev.flywheelui.api.UiFrame;
import dev.flywheelui.gl.GlUiRenderer;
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
	private final PageRuntime runtime;
	private final PageTrace trace = Boolean.getBoolean("flywheelui.profile") ? new PageTrace() : null;
	private final Value bridge;
	private final Value timeline;
	private double elapsed;
	private long epoch;
	private boolean automatic;
	private double wake = Double.NaN;
	private Command[] slots = new Command[0];
	private PageCanvas canvas;
	private PreparedFrame prepared;
	private boolean dirty = true, pendingPaint, closed;
	private int width, height;
	private float scale;

	public static WebPage demo() { return new WebPage(resource("demo.html"), "demo"); }
	public static WebPage stage() { return new WebPage(resource("stage.html"), "stage"); }

	/** Retire this loader's cache after all active page contexts have been released. */
	public static void shutdown() { PageRuntime.shutdown(); }

	/** Run only the shipped, isolated sample. Never execute user handlers or forward actions. */
	public static void warmUp(int clicks) {
		warmUp(clicks, PageRuntime.generation());
	}

	/** Schedule on a host-owned executor. A queued request never reopens a retired engine. */
	public static CompletableFuture<Void> warmUpAsync(Executor worker, int clicks) {
		Objects.requireNonNull(worker);
		if (clicks == 0) return CompletableFuture.completedFuture(null);
		if (clicks < 0 || clicks > 512) throw new IllegalArgumentException("Warm-up must be in 0..512");
		long ticket = PageRuntime.generation();
		ClassLoader loader = Thread.currentThread().getContextClassLoader();
		return CompletableFuture.runAsync(() -> {
			Thread thread = Thread.currentThread();
			ClassLoader previous = thread.getContextClassLoader();
			try {
				if (previous != loader) thread.setContextClassLoader(loader);
				warmUp(clicks, ticket);
			} finally {
				if (previous != loader) thread.setContextClassLoader(previous);
			}
		}, worker);
	}

	private static void warmUp(int clicks, long ticket) {
		if (clicks < 0 || clicks > 512) throw new IllegalArgumentException("Warm-up must be in 0..512");
		if (clicks == 0) return;
		String html = resource("demo.html");
		var runtime = PageRuntime.acquire(ticket);
		if (runtime == null) return;
		try (var sample = new WebPage(html, "demo", runtime)) {
			sample.prepare(960, 540, 1);
			for (int i = 1; i <= clicks; i++) {
				if (Thread.currentThread().isInterrupted() || PageRuntime.generation() != ticket) return;
				sample.mouse(745, 410, true);
				sample.mouse(745, 410, false);
				sample.prepare(960, 540, 1);
				if (!("count:" + i).equals(sample.pollAction())) throw new IllegalStateException("Warm-up action");
			}
		}
	}

	public WebPage(String html) { this(html, null); }

	private static Context open(PageRuntime runtime) {
		return Context.newBuilder("js", "wasm").engine(runtime.engine).allowHostAccess(HostAccess.NONE)
				.allowHostClassLookup(name -> false).option("js.webassembly", "true")
				.allowPolyglotAccess(PolyglotAccess.newBuilder().allowEval("js", "wasm")
						.allowBindingsAccess("js").allowBindingsAccess("wasm").build()).build();
	}

	private WebPage(String html, String name) {
		this(Objects.requireNonNull(html), name, PageRuntime.acquire());
	}

	private WebPage(String html, String name, PageRuntime owner) {
		runtime = owner;
		try {
			context = open(runtime);
		} catch (RuntimeException | Error failure) {
			runtime.release();
			throw failure;
		}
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
			js.putMember("__reset", (ProxyExecutable) a -> {
				int count = a[0].asInt();
				if (count < 0 || count > 16384) throw new IllegalArgumentException("Invalid slot count");
				slots = new Command[count * 8];
				return null;
			});
			js.putMember("__paint", (ProxyExecutable) this::paint);
			context.eval(runtime.resource("dom.mjs", () -> Source.newBuilder("js", resource("/dev/flywheelui/vendor/linkedom/worker.js") + """
					const env = parseHTML(globalThis.__html);
					delete globalThis.__html;
					// The pinned LinkeDOM Image(w) constructor also sets height to w.
					// Preserve the natural ratio when only one hint was supplied.
					env.document[IMAGE] = globalThis.Image = function Image(width, height) {
						if (!new.target) throw TypeError("Image requires new");
						const img = env.document.createElement("img");
						if (width !== undefined) img.width = width;
						if (height !== undefined) img.height = height;
						return img;
					};
					globalThis.Image.prototype = env.window.HTMLImageElement.prototype;
					const parser = parseHTML('<html><head></head><body></body></html>').document;
					globalThis.__styleElement = () => parser.createElement('style');
					// Pinned worker.js embeds css-select. Compile once without caching ancestor
					// results, which would become stale across Vue class or topology changes.
					globalThis.__selectorTokens = parse$3;
					// Dynamic pseudo-classes must not create observable attribute mutations.
					const states = globalThis.__pointerStates = Object.create(null);
					const styleAdapter = {...adapter, hasAttrib(node, name) {
						return states[name]?.has(node) ?? adapter.hasAttrib(node, name);
					}};
					globalThis.__selector = selector => compile(selector, {adapter:styleAdapter, xmlMode:false, cacheResults:false});
					Object.assign(globalThis, {window: env.window, document: env.document, Node,
						Element, SVGElement, HTMLElement, Event: env.window.Event,
						EventTarget: env.window.EventTarget, MutationObserver: env.window.MutationObserver});
					""", "dom.mjs").mimeType("application/javascript+module").buildLiteral()));
			eval("/dev/flywheelui/layout/bridge.js").executeVoid(
					runtime.wasm(() -> Base64.getEncoder().encodeToString(bytes("/dev/flywheelui/layout/taffy.wasm"))));
			eval("/dev/flywheelui/vendor/vue/vue.global.prod.js");
			var values = eval("css-values.js");
			var grid = eval("css-grid.js").execute(values);
			var css = eval("style.js").execute(values, eval("css-rules.js").execute(values, grid), grid, eval("decoration.js").execute(values));
			var clock = eval("timeline.js").execute(eval("transforms.js"), eval("effects.js"));
			var images = eval("images.js").execute((ProxyExecutable) Bitmap::decode,
					eval("canvas.js").execute((ProxyExecutable) CanvasSurface::create));
			bridge = eval("page.js").execute(css, clock, eval("api.js"), eval("scene.js"), images);
			timeline = bridge.getMember("timeline");
			Value scripts = bridge.invokeMember("scripts");
			for (int i = 0; i < scripts.getArraySize(); i++) {
				String key = (name == null ? "inline" : name) + "-" + i + ".js";
				var builder = Source.newBuilder("js", scripts.getArrayElement(i).asString(), key);
				context.eval(name == null ? builder.buildLiteral() : runtime.resource(key, builder::buildLiteral));
			}
			bridge.invokeMember("ready");
		} catch (RuntimeException | Error e) {
			try { context.close(); } finally { runtime.release(); }
			throw e;
		}
	}

	private Value eval(String file) {
		return context.eval(runtime.resource(file, () -> Source.newBuilder("js", resource(file), file).buildLiteral()));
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
		int index = a[0].asInt();
		if (a.length == 1) {
			slots[index] = null;
			return null;
		}
		var matrix = a[1];
		var transform = matrix.isNull() ? GlUiRenderer.Transform.IDENTITY : new GlUiRenderer.Transform(
				number(matrix.getArrayElement(0)), number(matrix.getArrayElement(1)),
				number(matrix.getArrayElement(2)), number(matrix.getArrayElement(3)),
				number(matrix.getArrayElement(4)), number(matrix.getArrayElement(5)));
		float x = number(a[2]), y = number(a[3]), w = number(a[4]), h = number(a[5]);
		var clip = new PageCanvas.Clip(number(a[6]), number(a[7]), number(a[8]), number(a[9]), transform, a.length == 14 ? number(a[13]) : 0);
		int color = a[10].asInt();
		if (a.length == 12) {
			String svg = a[11].asString();
			slots[index] = (target, fonts, deviceScale) -> SvgTile.paint(target, svg, deviceScale, x, y, w, h, color, clip);
		} else if (a.length == 15) {
			var offset = a[14];
			slots[index] = new ShadowTile(x, y, w, h, color, clip, number(a[11]), number(a[12]), number(a[13]),
					number(offset.getArrayElement(0)), number(offset.getArrayElement(1)), number(offset.getArrayElement(2)));
		} else if (a.length == 16) {
			var fit = BitmapTile.Fit.read(a[12], w, h, number(a[13]), number(a[14]), a[15].asBoolean());
			slots[index] = new BitmapTile(a[11].asProxyObject(), x, y, w, h, fit, color, clip);
		} else if (a.length == 13 || a.length == 14) {
			var box = new UiFrame.Box(x, y, w, h, number(a[11]), number(a[12]), color);
			slots[index] = (target, fonts, deviceScale) -> target.box(box, clip);
		} else {
			var style = style(a, 11);
			var align = a[17].asString();
			slots[index] = (target, fonts, deviceScale) -> fonts.paint(target, style, deviceScale, x, y, w, align, color, clip);
		}
		if (trace != null) trace.command(started);
		return null;
	}

	/** Evaluate trusted page code without exposing guest handles to the host. */
	public String evaluate(String expression) {
		wake = Double.NaN;
		return context.eval("js", "String((" + expression + "\n))").asString();
	}

	/** Null unless the page was created with -Dflywheelui.profile=true. */
	public PageTrace trace() { return trace; }

	private Value event(String name, Object... args) {
		if (automatic) {
			// An input can arrive after an indefinite idle wait. Newly scheduled
			// timers must start at the event, not the previous painted frame.
			double now = (System.nanoTime() - epoch) * 1e-6;
			if (now > elapsed) {
				elapsed = now;
				timeline.invokeMember("sync", now);
			}
		}
		wake = Double.NaN;
		if (trace != null) trace.startEvent();
		var result = bridge.invokeMember(name, args);
		if (trace != null) trace.endEvent();
		return result;
	}

	public void present(String json) { event("present", json); }
	public void lighting(String json) { event("lighting", json); }
	public String pollAction() { return actions.pollFirst(); }
	public void move(float x, float y) { event("move", x, y); }
	public void mouse(float x, float y, boolean down) { event("mouse", x, y, down); }
	public void cancelPointer() { event("cancelPointer"); }
	public boolean dirty() { return dirty || pendingPaint; }
	public void key(String key) { event("key", key); }
	public void input(String text) { event("input", text); }
	public void wheel(float x, float y, float dx, float dy, int mode) { event("wheel", x, y, dx, dy, mode); }
	public void key(String key, boolean shift, boolean ctrl) { handleKey(key, shift, ctrl); }

	/** True when the document consumed the key, including text focus and canceled keydown. */
	public boolean handleKey(String key, boolean shift, boolean ctrl) {
		return event("key", key, shift, ctrl).asBoolean();
	}
	public void composition(String type, String data) { event("composition", type, data); }

	/** Drive from the wall clock. Idle frames only compare the cached deadline. */
	public void tick() {
		if (!automatic) {
			epoch = System.nanoTime() - Math.round(elapsed * 1e6);
			automatic = true;
			return;
		}
		long now = System.nanoTime();
		if (now >= deadline()) advance(Math.max(elapsed, (now - epoch) * 1e-6));
	}

	long deadline() {
		double delay = nextWakeupMillis();
		if (!Double.isFinite(delay)) return Long.MAX_VALUE;
		return epoch + Math.round((elapsed + delay) * 1e6);
	}

	/** Seconds until the next host wake. No sleep or polling is performed here. */
	public double waitSeconds() {
		long due = deadline();
		return due == Long.MAX_VALUE ? Double.POSITIVE_INFINITY : Math.max(0, (due - System.nanoTime()) * 1e-9);
	}

	/** Drive a single host frame at an absolute monotonic timestamp in milliseconds. */
	public void advance(double elapsedMillis) {
		checkClock(elapsedMillis);
		long start = trace == null ? 0 : System.nanoTime();
		timeline.invokeMember("begin", elapsed);
		checkpoint();
		if (trace != null) trace.advanced(start);
	}

	private void checkClock(double value) {
		if (closed) throw new IllegalStateException("Page is closed");
		if (!Double.isFinite(value) || value < elapsed) throw new IllegalArgumentException("Non-monotonic page time");
		elapsed = value;
		wake = Double.NaN;
	}

	private void checkpoint() {
		// Each callback leaves the realm before the next one. Graal drains promise
		// reactions (Vue and MutationObserver included) on each return to Java.
		for (int n = 0; n < 2048; n++) {
			if (!timeline.invokeMember("step").asBoolean()) break;
		}
		wake = Double.NaN;
	}

	/** Delay relative to the last advance, zero for the next frame, infinity for idle. */
	public double nextWakeupMillis() {
		if (Double.isNaN(wake)) wake = timeline.invokeMember("next").asDouble();
		return wake;
	}

	public void pause() {
		timeline.invokeMember("pause");
		wake = Double.NaN;
	}

	public void resume() { resume(automatic ? Math.max(elapsed, (System.nanoTime()-epoch)*1e-6) : elapsed); }

	public void resume(double elapsedMillis) {
		checkClock(elapsedMillis);
		timeline.invokeMember("resume", elapsed);
	}

	/**
	 * Compute the display list and rasterize visible tiles without touching GL. Before first draw, a background
	 * thread may construct and prepare the page, then transfer exclusive ownership.
	 */
	public void prepare(int width, int height, float scale) {
		if (layout(width, height, scale) || prepared == null) {
			var previous = prepared;
			prepared = null;
			long started = trace == null ? 0 : System.nanoTime();
			prepared = new PreparedFrame(displayList, text, scale, previous, trace);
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
				for (int pass = 0; pass < 10; pass++) {
					dirty = false;
					boolean callbacks = bridge.invokeMember("layout", width, height, scale).asBoolean();
					if (callbacks) checkpoint();
					if (!dirty) break;
				}
				for (Command command : slots) if (command != null) displayList.add(command);
				wake = Double.NaN;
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
		closed = true;
		try {
			if (canvas != null) canvas.close();
		} finally {
			prepared = null;
			slots = new Command[0];
			displayList.clear();
			actions.clear();
			try {
				timeline.invokeMember("close");
			} finally {
				try { context.close(); } finally { runtime.release(); }
			}
		}
	}
}
