package dev.engine_room.flywheel.stage;

import static java.net.http.HttpRequest.BodyPublishers.ofString;
import static java.net.http.HttpResponse.BodyHandlers.ofInputStream;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(15)
final class DebugMcpTest {
	private static final String VERSION = "2025-11-25";
	private static final String ACCEPT = "application/json, text/event-stream";
	private static final String CALL = """
			{"jsonrpc":"2.0","id":"r1","method":"tools/call","params":{"name":"inspect","arguments":{"actor":"马娘"}}}
			""";
	private static final List<DebugMcp.Tool> TOOLS = List.of(new DebugMcp.Tool("inspect", "Inspect actor",
			JsonParser.parseString("""
					{"type":"object","properties":{"actor":{"type":"string"}}}
					""").getAsJsonObject()));
	private final HttpClient client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();
	private final AtomicInteger calls = new AtomicInteger();
	private DebugMcp server;

	private void start() throws Exception {
		server = new DebugMcp(0, TOOLS, (name, args) -> {
			calls.incrementAndGet();
			throw new IllegalArgumentException("actor is missing");
		});
	}

	@AfterEach
	void close() {
		if (server != null) server.close();
		client.close();
	}

	private HttpRequest.Builder request(String body) {
		return HttpRequest.newBuilder(URI.create(server.url())).timeout(Duration.ofSeconds(5))
				.header("Content-Type", "application/json; charset=utf-8").header("Accept", ACCEPT)
				.POST(ofString(body));
	}

	private HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
		return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
	}

	private JsonObject rpc(String body) throws Exception {
		var response = send(request(body));
		assertEquals(200, response.statusCode());
		assertEquals("application/json", response.headers().firstValue("Content-Type").orElseThrow());
		var json = JsonParser.parseString(response.body()).getAsJsonObject();
		assertEquals("2.0", json.get("jsonrpc").getAsString());
		return json;
	}

	@Test
	void handshakeAndDiscovery() throws Exception {
		start();
		assertTrue(server.url().startsWith("http://127.0.0.1:"));
		for (String version : List.of("2025-06-18", VERSION, "unknown")) {
			var answer = rpc("""
					{"jsonrpc":"2.0","id":0,"method":"initialize","params":{
					"protocolVersion":"%s","clientInfo":{"name":"test","version":"1"},"capabilities":{}}}
					""".formatted(version));
			assertEquals(0, answer.get("id").getAsInt());
			var init = answer.getAsJsonObject("result");
			assertEquals(version.equals("unknown") ? VERSION : version, init.get("protocolVersion").getAsString());
			assertTrue(init.getAsJsonObject("capabilities").getAsJsonObject("tools").get("listChanged").getAsBoolean());
			assertTrue(init.getAsJsonObject("serverInfo").has("name"));
		}
		var notified = send(request("""
				{"jsonrpc":"2.0","method":"notifications/initialized"}
				""").header("MCP-Protocol-Version", VERSION));
		assertEquals(202, notified.statusCode());
		assertEquals("", notified.body());
		assertTrue(rpc("""
				{"jsonrpc":"2.0","id":1,"method":"ping"}
				""").getAsJsonObject("result").isEmpty());
		var tools = rpc("""
				{"jsonrpc":"2.0","id":2,"method":"tools/list"}
				""").getAsJsonObject("result").getAsJsonArray("tools");
		assertEquals(1, tools.size());
		assertEquals("inspect", tools.get(0).getAsJsonObject().get("name").getAsString());
		assertEquals(TOOLS.getFirst().inputSchema(), tools.get(0).getAsJsonObject().get("inputSchema"));
		assertEquals(0, calls.get());
	}

	private HttpRequest.Builder subscription() {
		return request("").GET().setHeader("Accept", "text/event-stream").header("MCP-Protocol-Version", VERSION);
	}

	private BufferedReader subscribe() throws Exception {
		var response = client.send(subscription().build(), ofInputStream());
		assertEquals(200, response.statusCode());
		assertEquals("text/event-stream", response.headers().firstValue("Content-Type").orElseThrow());
		var reader = new BufferedReader(new InputStreamReader(response.body(), UTF_8));
		assertEquals(": stage", reader.readLine());
		assertEquals("", reader.readLine());
		return reader;
	}

	private static void changed(BufferedReader reader) throws Exception {
		assertEquals("event: message", reader.readLine());
		String line = reader.readLine();
		assertTrue(line.startsWith("data: "));
		var event = JsonParser.parseString(line.substring(6)).getAsJsonObject();
		assertEquals("2.0", event.get("jsonrpc").getAsString());
		assertEquals("notifications/tools/list_changed", event.get("method").getAsString());
		assertFalse(event.has("id"));
		assertEquals("", reader.readLine());
	}

	private JsonObject firstTool() throws Exception {
		return rpc("""
				{"jsonrpc":"2.0","id":"get","method":"tools/list"}
				""").getAsJsonObject("result").getAsJsonArray("tools").get(0).getAsJsonObject();
	}

	@Test
	void publishesPageToolsAndRejectsStaleNames() throws Exception {
		server = new DebugMcp(0, TOOLS, (name, args) -> {
			calls.incrementAndGet();
			return args;
		});
		try (var a = subscribe(); var b = subscribe()) {
			var schema = TOOLS.getFirst().inputSchema().deepCopy();
			var page = new DebugMcp.Tool("page.inspect", "Inspect actor", schema);
			server.updateTools(List.of(page));
			changed(a);
			changed(b);
			assertEquals(page.name(), firstTool().get("name").getAsString());
			assertEquals(-32602, rpc(CALL).getAsJsonObject("error").get("code").getAsInt());
			assertEquals(0, calls.get());
			assertTrue(send(request(CALL.replace("inspect", "page.inspect"))).body().contains("\"isError\":false"));
			assertEquals(1, calls.get());

			var described = new DebugMcp.Tool(page.name(), "Inspect selected actor", schema);
			server.updateTools(List.of(described));
			changed(a);
			changed(b);
			assertEquals(described.description(), firstTool().get("description").getAsString());

			schema.addProperty("additionalProperties", false);
			assertFalse(firstTool().getAsJsonObject("inputSchema").has("additionalProperties"));
			server.updateTools(List.of(described));
			changed(a);
			changed(b);
			assertEquals(schema, firstTool().get("inputSchema"));
			assertThrows(IllegalArgumentException.class, () -> server.updateTools(List.of(page, page)));
			assertEquals(described.description(), firstTool().get("description").getAsString());
		}
	}

	@Test
	void unchangedCatalogOnlySendsHeartbeatAndStreamsDoNotStarvePost() throws Exception {
		start();
		try (var a = subscribe(); var b = subscribe(); var c = subscribe(); var d = subscribe()) {
			assertEquals(503, send(subscription()).statusCode());
			var old = TOOLS.getFirst();
			for (int i = 0; i < 20; i++) {
				server.updateTools(List.of(new DebugMcp.Tool(old.name(), old.description(), old.inputSchema().deepCopy())));
			}
			assertEquals(old.name(), firstTool().get("name").getAsString());
			assertEquals(": keep-alive", a.readLine());
			assertEquals("", a.readLine());
			server.close();
			// stop(0) may finish the HTTP body or abort the last chunk. Both end the stream.
			// BufferedReader.ready() only describes blocking, even a failed read can be ready.
			try {
				assertNull(a.readLine());
			} catch (IOException disconnected) {
				// The socket closed before the chunk terminator reached HttpClient.
			}
			assertThrows(IOException.class, () -> send(request(CALL)));
		}
	}

	@Test
	void streamStartsBeforeRenderThreadReturns() throws Exception {
		var release = new CountDownLatch(1);
		server = new DebugMcp(0, TOOLS, (name, args) -> {
			try {
				if (!release.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("Missing stream");
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				throw new IllegalStateException(e);
			}
			args.addProperty("tool", name);
			return args;
		});
		var response = client.send(request(CALL).header("MCP-Protocol-Version", VERSION).build(), ofInputStream());
		try (var lines = new BufferedReader(new InputStreamReader(response.body(), UTF_8))) {
			assertEquals(200, response.statusCode());
			assertEquals("text/event-stream", response.headers().firstValue("Content-Type").orElseThrow());
			assertTrue(lines.readLine().startsWith(":"));
			assertEquals("", lines.readLine());
			release.countDown();
			assertEquals("event: message", lines.readLine());
			String data = lines.readLine();
			assertTrue(data.startsWith("data: "));
			var rpc = JsonParser.parseString(data.substring(6)).getAsJsonObject();
			assertEquals("r1", rpc.get("id").getAsString());
			var result = rpc.getAsJsonObject("result");
			assertFalse(result.get("isError").getAsBoolean());
			var structured = result.getAsJsonObject("structuredContent");
			assertEquals("马娘", structured.get("actor").getAsString());
			assertEquals("inspect", structured.get("tool").getAsString());
			var content = result.getAsJsonArray("content").get(0).getAsJsonObject();
			assertEquals(structured, JsonParser.parseString(content.get("text").getAsString()));
			assertEquals("", lines.readLine());
			assertNull(lines.readLine());
		} finally {
			release.countDown();
		}
	}

	@Test
	void distinguishToolErrorsFromInvalidProtocolMessages() throws Exception {
		start();
		assertEquals(-32601, rpc(CALL.replace("tools/call", "eval")).getAsJsonObject("error").get("code").getAsInt());
		assertEquals(-32602, rpc(CALL.replace("inspect", "eval")).getAsJsonObject("error").get("code").getAsInt());
		assertEquals(-32602, rpc(CALL.replace("{\"actor\":\"马娘\"}", "[]")).getAsJsonObject("error").get("code").getAsInt());
		assertEquals(400, send(request(CALL.replace("\"id\":\"r1\",", ""))).statusCode());
		assertEquals(0, calls.get());
		var response = send(request(CALL).header("MCP-Protocol-Version", "2025-06-18"));
		String event = response.body().lines().filter(line -> line.startsWith("data: ")).findFirst().orElseThrow();
		var result = JsonParser.parseString(event.substring(6)).getAsJsonObject().getAsJsonObject("result");
		assertTrue(result.get("isError").getAsBoolean());
		assertEquals("actor is missing", result.getAsJsonArray("content").get(0).getAsJsonObject().get("text").getAsString());
		assertEquals(1, calls.get());
	}

	@Test
	void refuseOtherOriginsAndHosts() throws Exception {
		start();
		assertEquals(403, send(request(CALL).header("Origin", "https://example.org")).statusCode());
		assertEquals(403, send(request(CALL).header("Origin", "null").GET()).statusCode());
		assertEquals(406, send(subscription().setHeader("Accept", "application/json")).statusCode());
		assertEquals(400, send(subscription().setHeader("MCP-Protocol-Version", "unknown")).statusCode());
		var delete = send(request(CALL).DELETE());
		assertEquals(405, delete.statusCode());
		assertEquals("GET, POST", delete.headers().firstValue("Allow").orElseThrow());
		assertEquals(404, send(request(CALL).uri(URI.create(server.url() + "/extra"))).statusCode());
		// Host is a restricted Java HTTP client header, so exercise the server via the raw loopback socket.
		try (var socket = new Socket("127.0.0.1", URI.create(server.url()).getPort())) {
			socket.setSoTimeout(3000);
			socket.getOutputStream().write("GET /mcp HTTP/1.1\r\nHost: other.invalid\r\nConnection: close\r\n\r\n".getBytes(UTF_8));
			assertTrue(new BufferedReader(new InputStreamReader(socket.getInputStream(), UTF_8)).readLine().contains(" 403 "));
		}
		assertEquals(0, calls.get());
	}

	@Test
	void boundAndValidatePayloads() throws Exception {
		start();
		assertEquals(400, send(request(CALL).header("MCP-Protocol-Version", "unknown")).statusCode());
		assertEquals(415, send(request(CALL).setHeader("Content-Type", "text/plain")).statusCode());
		assertEquals(406, send(request(CALL).setHeader("Accept", "text/event-stream")).statusCode());
		assertEquals(413, send(request("x".repeat(65537))).statusCode());
		for (String bad : List.of("{", "[]", "[%s]".formatted(CALL), CALL + CALL, "{unquoted:1}",
				"[".repeat(100) + "]".repeat(100), CALL.replace("\"r1\"", "false"), CALL.replace("\"r1\"", "2.5"))) {
			assertEquals(400, send(request(bad)).statusCode(), bad);
		}
		assertEquals(0, calls.get());
	}
}
