package dev.engine_room.flywheel.api.skin;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;

/**
 * Local sidecar client. A trusted server chooses a digest, never an incoming player URI.
 * One instance per server. Authorize and re-check the player on the server thread before sending.
 */
public final class LocalSkinLibrary implements AutoCloseable {
	private final HttpClient client;
	private final String prefix;
	private final Semaphore permits = new Semaphore(4);
	private final ConcurrentHashMap<String, CompletableFuture<SkinAsset>> pending = new ConcurrentHashMap<>();

	public LocalSkinLibrary(int port) {
		if (port < 1 || port > 65535) throw new IllegalArgumentException("Invalid skin library port");
		prefix = "http://127.0.0.1:" + port + "/v1/assets/";
		client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2))
				.proxy(HttpClient.Builder.NO_PROXY).followRedirects(HttpClient.Redirect.NEVER)
				.version(HttpClient.Version.HTTP_1_1).build();
	}

	/** No blocking queue. Concurrent requests for the same asset share work, not cancellation. */
	public CompletableFuture<SkinAsset> load(String sha256) {
		if (!sha256.matches("[0-9a-f]{64}")) throw new IllegalArgumentException("Expected a lowercase SHA-256");
		var task = pending.computeIfAbsent(sha256, this::fetch);
		task.whenComplete((result, error) -> pending.remove(sha256, task));
		return task.copy();
	}

	private CompletableFuture<SkinAsset> fetch(String digest) {
		if (!permits.tryAcquire()) return CompletableFuture.failedFuture(new IllegalStateException("Skin library busy"));
		try {
			var request = HttpRequest.newBuilder(URI.create(prefix + digest)).timeout(Duration.ofSeconds(5)).GET().build();
			return client.sendAsync(request, HttpResponse.BodyHandlers.limiting(
							HttpResponse.BodyHandlers.ofByteArray(), SkinAsset.MAX_BYTES))
					.thenApplyAsync(response -> {
						if (response.statusCode() != 200) throw new IllegalStateException("Skin HTTP " + response.statusCode());
						return SkinAsset.verified(response.body(), digest);
					}).whenComplete((result, error) -> permits.release());
		} catch (RuntimeException failure) {
			permits.release();
			return CompletableFuture.failedFuture(failure);
		}
	}

	@Override
	public void close() {
		client.shutdownNow();
	}
}
