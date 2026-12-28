package dev.engine_room.flywheel.cef;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import com.sun.net.httpserver.HttpServer;
import org.cef.CefApp;

public final class BrowserSmoke {
	private static final String HTML = """
			<body style="margin:0;background:transparent">
			<div id="button" style="width:80px;height:48px"></div>
			<div id="edge" style="position:fixed;bottom:0;right:0;width:32px;height:32px"></div>
			<script>
			const button = document.querySelector('#button');
			document.querySelector('#edge').onclick = () => aicSend('choice:1');
			window.onresize = () => {
			    if (innerWidth === 320 && innerHeight === 144) aicSend('choice:3');
			};
			let moved = false;
			button.onmousemove = () => moved = true;
			button.onclick = () => {
			    if (!moved) return;
			    aicSend('invalid');
			    aicSend('choice:-1');
			    aicSend('action:');
			    aicSend('action:Settings');
			    aicSend('action:0');
			    aicSend('action:a/b');
			    aicSend('action:' + 'x'.repeat(49));
			    aicSend('action:save_1');
			    aicSend('choice:0');
			};
			let renders = 0;
			window.aicLight = light => {
			    if (renders === 2 && light.direction[0] === -1) button.style.background = 'rgb(165,75,25)';
			};
			window.aicRender = state => {
			    renders++;
			    if (state.step === 1 && state.text === '训练员') button.style.background = 'rgb(14,88,164)';
			    if (state.step === 2 && state.text.startsWith('中文')) button.style.background = 'rgb(7,140,18)';
			};
			</script>
			""";

	private static String url(String html) {
		return "data:text/html;base64," + Base64.getEncoder().encodeToString(html.getBytes(StandardCharsets.UTF_8));
	}

	private static void await(WebLayer layer, String event, BooleanSupplier done) throws Exception {
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
		while (System.nanoTime() < deadline) {
			layer.tick();
			if (layer.state() == WebLayer.State.FALLBACK) throw new AssertionError(layer.diagnostic());
			if (done.getAsBoolean()) return;
			Thread.sleep(10);
		}
		throw new AssertionError("Missing " + event + " state=" + layer.state() + " interactive=" + layer.interactive());
	}

	private static boolean received(WebLayer layer, String expected) {
		String action = layer.pollAction();
		if (action == null) return false;
		if (!expected.equals(action)) throw new AssertionError("Unexpected action " + action);
		return true;
	}

	private static void checkPageIsolation(WebLayer layer) throws Exception {
		var hits = new AtomicInteger();
		var http = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		http.createContext("/", exchange -> {
			try (exchange) {
				hits.incrementAndGet();
				exchange.sendResponseHeaders(200, -1);
			}
		});
		try {
			http.start();
			layer.replacePage(url("""
					<script>
					window.aicRender = () => {
					  const target = 'http://127.0.0.1:%d/';
					  fetch(target).catch(() => {});
					  new Image().src = target;
					  window.open(target);
					  location.href = target;
					  setTimeout(() => aicSend('choice:2'), 250);
					};
					</script>
					""".formatted(http.getAddress().getPort())));
			await(layer, "retained local page", () -> received(layer, "choice:2"));
			if (hits.get() != 0) throw new AssertionError("Unexpected HTTP access from UI");
			System.out.println("CEF_LOCAL_UI_ONLY_PASS");
		} finally {
			http.stop(0);
		}
	}

	public static void main(String[] args) throws Exception {
		Path cache = Path.of(args[0]);
		var runtime = new CefRuntime(cache, args.length == 2 ? Path.of(args[1]) : null,
				Boolean.getBoolean("cef.offline"), List.of());
		var rgb = new AtomicInteger();
		var paintedWidth = new AtomicInteger();
		var paintedHeight = new AtomicInteger();
		try (var layer = new WebLayer(runtime, cache.resolve("profile"), url(HTML), 128, 72, frame -> {
			paintedWidth.set(frame.width());
			paintedHeight.set(frame.height());
			var b = frame.bgra();
			if (b.get(3) == -1 && b.get(frame.width() * 4 - 1) == 0)
				rgb.set((b.get(2) & 255) << 16 | (b.get(1) & 255) << 8 | (b.get(0) & 255));
		})) {
			layer.resize(160, 96);
			layer.present("{\"step\":1,\"text\":\"训练员\"}");
			CefRuntime.Phase last = null;
			boolean resizedDuringStartup = false;
			long deadline = System.nanoTime() + TimeUnit.MINUTES.toNanos(5);
			while (System.nanoTime() < deadline && !layer.interactive()) {
				layer.tick();
				if (!resizedDuringStartup && layer.state() == WebLayer.State.STARTING) {
					layer.resize(176, 100);
					resizedDuringStartup = true;
				}
				if (last != runtime.progress().phase()) {
					last = runtime.progress().phase();
					System.out.println(runtime.progress());
				}
				if (layer.state() == WebLayer.State.FALLBACK) throw new AssertionError(layer.diagnostic());
				Thread.sleep(10);
			}
			if (paintedWidth.get() != (resizedDuringStartup ? 176 : 160)
					|| paintedHeight.get() != (resizedDuringStartup ? 100 : 96))
				throw new AssertionError("Unexpected startup surface size");
			await(layer, "blue over transparency", () -> rgb.get() == 0x0e58a4);
			System.out.println("CEF_TRANSPARENT_PAINT_PASS");

			layer.move(30, 20);
			layer.mouse(30, 20, true);
			layer.mouse(30, 20, false);
			await(layer, "menu action", () -> received(layer, "action:save_1"));
			await(layer, "choice click", () -> received(layer, "choice:0"));
			layer.present("{\"step\":2,\"text\":\"中文 ' </script> \\\"));aicSend('choice:1'); //\"}");
			await(layer, "updated text", () -> rgb.get() == 0x078c12);
			System.out.println("CEF_STATE_AND_POINTER_PASS");

			layer.lighting("{\"direction\":[1,0,0]}");
			layer.lighting("{\"direction\":[-1,0,0]}");
			await(layer, "independent light", () -> rgb.get() == 0xa54b19);
			System.out.println("CEF_LIGHT_ONLY_PASS");

			// Neither releasing in the letterbox nor resizing mid-press may activate the old button.
			layer.mouse(30, 20, true);
			layer.move(-1, -1);
			layer.mouse(-1, -1, false);
			layer.move(30, 20);
			layer.mouse(30, 20, true);
			layer.resize(320, 144);
			layer.mouse(30, 20, false);
			await(layer, "resized page", () -> layer.interactive() && paintedWidth.get() == 320
					&& paintedHeight.get() == 144 && received(layer, "choice:3"));
			layer.move(303, 130);
			layer.mouse(303, 130, true);
			layer.mouse(303, 130, false);
			await(layer, "button in expanded area", () -> received(layer, "choice:1"));
			layer.resize(160, 96);
			await(layer, "shrunken page", () -> layer.interactive()
					&& paintedWidth.get() == 160 && paintedHeight.get() == 96);
			System.out.println("CEF_RESIZE_AND_RELEASE_PASS");

			layer.replacePage(url("<script>let step;window.aicRender=s=>step=s.step;"
					+ "window.aicLight=l=>{if(step===2 && l.direction[0]===-1) aicSend('next')}</script>"));
			await(layer, "replayed state", () -> received(layer, "next"));
			System.out.println("CEF_RELOAD_PASS");
			checkPageIsolation(layer);
		}
		for (int i = 0; i < 500 && CefApp.getState() != CefApp.CefAppState.TERMINATED; i++) Thread.sleep(10);
		if (CefApp.getState() != CefApp.CefAppState.TERMINATED) throw new AssertionError(CefApp.getState());
		System.out.println("CEF_SHUTDOWN_PASS");
	}
}
