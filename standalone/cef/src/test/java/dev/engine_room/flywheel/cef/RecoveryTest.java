package dev.engine_room.flywheel.cef;

import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import com.sun.net.httpserver.HttpServer;

public final class RecoveryTest {
	private static final String TARGET = "windows_amd64";

	private static void check(boolean ok, String message) {
		if (!ok) throw new AssertionError(message);
	}

	@org.junit.jupiter.api.Test
	void recover() throws Exception {
		Path dir = Files.createTempDirectory("aic-runtime-test");
		var http = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		try {
			check(TARGET.equals(CefRuntime.target("Windows 11", "amd64")), "Windows");
			check("linux_arm64".equals(CefRuntime.target("Linux", "aarch64")), "Linux");
			check("macos_amd64".equals(CefRuntime.target("Darwin", "x86_64")), "macOS");
			check("macos_arm64".equals(CefRuntime.target("Mac OS X", "arm64")), "Apple silicon");

			Path root = Files.createDirectory(dir.resolve(TARGET));
			Path payload = Files.writeString(root.resolve("sample.bin"), "test");
			Path manifest = root.resolve("DISTRIBUTION-MANIFEST.json");
			Files.writeString(manifest, """
					{"target":"%s","java_cef_commit":"%s","runtime_files":[
					 {"path":"sample.bin","size":4,"sha256":"%s"}]}
					""".formatted(TARGET, CefRuntime.REV, CefRuntime.hash(payload)));
			Path archive = dir.resolve("fixture.tar.gz");
			check(new ProcessBuilder("tar", "-czf", archive.toString(), "-C", dir.toString(), TARGET)
					.start().waitFor() == 0, "tar fixture");
			String pin = CefRuntime.hash(archive);
			var count = new AtomicInteger();
			var misses = new AtomicInteger();
			var badCount = new AtomicInteger();
			http.createContext("/ok", request -> {
				count.incrementAndGet();
				request.sendResponseHeaders(200, Files.size(archive));
				try (var out = request.getResponseBody()) { Files.copy(archive, out); }
			});
			http.createContext("/bad", request -> {
				badCount.incrementAndGet();
				request.sendResponseHeaders(200, 3);
				try (var out = request.getResponseBody()) { out.write(new byte[3]); }
			});
			http.createContext("/retry", request -> {
				if (misses.incrementAndGet() == 1) {
					request.sendResponseHeaders(503, -1);
					request.close();
				} else {
					request.sendResponseHeaders(200, Files.size(archive));
					try (var out = request.getResponseBody()) { Files.copy(archive, out); }
				}
			});
			http.start();
			URI base = URI.create("http://127.0.0.1:" + http.getAddress().getPort());
			Path cache = dir.resolve("cache");
			var offline = new CefRuntime(cache, TARGET, pin, List.of());
			try (var layer = new WebLayer(offline, dir.resolve("profile"), "about:blank", 16, 16, ignored -> {})) {
				for (int i = 0; i < 200 && layer.state() == WebLayer.State.PREPARING; i++) {
					layer.tick();
					Thread.sleep(5);
				}
				check(layer.state() == WebLayer.State.FALLBACK && layer.retry(), "Cold offline fallback");
			}
			var bad = new CefRuntime(cache, TARGET, pin, List.of(base.resolve("/bad")));
			check(!bad.prepare().get().installed() && badCount.get() == 2, "Bad digest");
			check(!Files.exists(cache.resolve(TARGET).resolve(CefRuntime.REV)), "Published bad runtime");
			var endpoints = List.of(base.resolve("/bad"), base.resolve("/ok"));
			var first = new CefRuntime(cache, TARGET, pin, endpoints);
			var second = new CefRuntime(cache, TARGET, pin, endpoints);
			var a = first.prepare();
			var b = second.prepare();
			var c = first.prepare();
			var ready = a.get(10, TimeUnit.SECONDS);
			check(ready.installed() && b.get().equals(ready) && c.get().equals(ready)
					&& count.get() == 1 && badCount.get() == 3, "Mirror fallback and concurrency");
			check(offline.prepare().get().installed(), "Offline reuse");
			Path installed = ready.directory().resolve("sample.bin");
			Files.writeString(installed, "xxxx");
			check(!offline.prepare().get().installed(), "Same-size corruption");
			check(first.prepare().get().installed() && Files.readString(installed).equals("test"), "Self repair");
			Files.delete(installed);
			check(!offline.prepare().get().installed(), "Missing runtime file");
			var retry = new CefRuntime(cache, TARGET, pin, List.of(base.resolve("/retry")));
			check(retry.prepare().get().installed() && misses.get() == 2, "Transient error retry");
			check(!new CefRuntime(cache, TARGET, "different-pin", List.of()).prepare().get().installed(), "Stale pin");
			try (var children = Files.list(cache.resolve(TARGET))) {
				check(children.noneMatch(p -> p.getFileName().toString().startsWith(".install-")), "Staging cleanup");
			}
			System.out.println("CEF_RECOVERY_PASS");
		} finally {
			http.stop(0);
			try (var paths = Files.walk(dir)) {
				for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
			}
		}
	}
}
