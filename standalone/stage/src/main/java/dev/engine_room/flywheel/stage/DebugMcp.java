package dev.engine_room.flywheel.stage;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.IOException;
import java.io.StringReader;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.ByteBuffer;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Semaphore;
import java.util.function.BiFunction;
import java.util.regex.Pattern;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/** Opt-in, stateless Streamable HTTP endpoint for local stage debugging. No outbound requests or event replay. */
final class DebugMcp implements AutoCloseable {
	record Tool(String name, String description, JsonObject inputSchema) {}

	private static final String LATEST = "2025-11-25";
	private static final Set<String> VERSIONS = Set.of(LATEST, "2025-06-18");
	private static final int BODY_LIMIT = 64 * 1024;
	private static final Gson JSON = new GsonBuilder().disableHtmlEscaping().serializeNulls().create();
	private static final Pattern NAME = Pattern.compile("[a-zA-Z0-9_.-]{1,128}");
	private static final byte[] READY = ": stage\n\n".getBytes(UTF_8);
	private static final byte[] HEARTBEAT = ": keep-alive\n\n".getBytes(UTF_8);
	private static final byte[] CHANGED = ("event: message\ndata: "
			+ "{\"jsonrpc\":\"2.0\",\"method\":\"notifications/tools/list_changed\"}\n\n").getBytes(UTF_8);
	private final HttpServer server;
	private final String authority;
	private final Semaphore permits = new Semaphore(8);
	private final Semaphore subscriptions = new Semaphore(4);
	private final Object updates = new Object();
	private boolean closed;
	private volatile Catalog catalog;
	private final BiFunction<String, JsonObject, JsonElement> handler;

	/** Own the schemas, so in-place edits by the page cannot silently mutate a published snapshot. */
	private record Catalog(List<Tool> ordered, Map<String, Tool> byName, JsonObject listing) {
		static Catalog snapshot(List<Tool> tools) {
			var entries = new JsonArray();
			var names = new LinkedHashMap<String, Tool>();
			for (var tool : tools) {
				if (!NAME.matcher(tool.name).matches() || names.containsKey(tool.name))
					throw new IllegalArgumentException("Invalid or duplicate MCP tool name " + tool.name);
				var copy = new Tool(tool.name, tool.description, tool.inputSchema.deepCopy());
				names.put(copy.name, copy);
				entries.add(JSON.toJsonTree(copy));
			}
			var listing = new JsonObject();
			listing.add("tools", entries);
			return new Catalog(List.copyOf(names.values()), Map.copyOf(names), listing);
		}
	}

	DebugMcp(int port, List<Tool> tools, BiFunction<String, JsonObject, JsonElement> call) throws IOException {
		handler = call;
		catalog = Catalog.snapshot(tools);
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 16);
		authority = "127.0.0.1:" + server.getAddress().getPort();
		server.createContext("/", this::handle);
		server.setExecutor(task -> Thread.ofVirtual().name("stage-mcp").start(task));
		server.start();
	}

	String url() { return "http://" + authority + "/mcp"; }

	/** Called on the host thread. Only a changed catalog needs serialization. No network I/O here. */
	void updateTools(List<Tool> tools) {
		if (catalog.ordered.equals(tools)) return;
		var next = Catalog.snapshot(tools);
		synchronized (updates) {
			if (closed || catalog.byName.equals(next.byName)) return;
			catalog = next;
			updates.notifyAll();
		}
	}

	@Override
	public void close() {
		synchronized (updates) {
			if (closed) return;
			closed = true;
			updates.notifyAll();
		}
		server.stop(0);
	}

	private void handle(HttpExchange exchange) throws IOException {
		try (exchange) {
			var h = exchange.getRequestHeaders();
			var response = exchange.getResponseHeaders();
			response.set("Cache-Control", "no-store");
			response.set("X-Content-Type-Options", "nosniff");
			if (!List.of(authority).equals(h.get("Host")) || h.containsKey("Origin")
					&& !List.of("http://" + authority).equals(h.get("Origin"))) {
				exchange.sendResponseHeaders(403, -1);
			} else if (!URI.create("/mcp").equals(exchange.getRequestURI())) {
				exchange.sendResponseHeaders(404, -1);
			} else if (h.containsKey("MCP-Protocol-Version") && (h.get("MCP-Protocol-Version").size() != 1
					|| !VERSIONS.contains(h.getFirst("MCP-Protocol-Version")))) {
				exchange.sendResponseHeaders(400, -1);
			} else if ("GET".equals(exchange.getRequestMethod())) {
				if (accepts(h.getOrDefault("Accept", List.of()), false)) subscribe(exchange);
				else exchange.sendResponseHeaders(406, -1);
			} else if (!"POST".equals(exchange.getRequestMethod())) {
				response.set("Allow", "GET, POST");
				exchange.sendResponseHeaders(405, -1);
			} else if (h.getOrDefault("Content-Type", List.of()).size() != 1
					|| !"application/json".equalsIgnoreCase(h.getFirst("Content-Type").split(";", 2)[0].strip())) {
				exchange.sendResponseHeaders(415, -1);
			} else if (!accepts(h.getOrDefault("Accept", List.of()), true)) {
				exchange.sendResponseHeaders(406, -1);
			} else if (!permits.tryAcquire()) {
				exchange.sendResponseHeaders(503, -1);
			} else {
				try {
					post(exchange);
				} finally {
					permits.release();
				}
			}
		}
	}

	private static boolean accepts(List<String> values, boolean requireJson) {
		boolean json = false, sse = false;
		for (String value : values) {
			for (String item : value.split(",")) {
				String type = item.split(";", 2)[0].strip();
				json |= type.equalsIgnoreCase("application/json");
				sse |= type.equalsIgnoreCase("text/event-stream");
			}
		}
		return (!requireJson || json) && sse;
	}

	private static void startStream(HttpExchange exchange) throws IOException {
		exchange.getResponseHeaders().set("Content-Type", "text/event-stream");
		exchange.sendResponseHeaders(200, 0);
		exchange.getResponseBody().write(READY);
		exchange.getResponseBody().flush();
	}

	/** Each GET is a stateless subscription. Slow clients see one invalidation for a burst of changes. */
	private void subscribe(HttpExchange exchange) throws IOException {
		if (!subscriptions.tryAcquire()) {
			exchange.sendResponseHeaders(503, -1);
			return;
		}
		try {
			var sent = catalog;
			startStream(exchange);
			var out = exchange.getResponseBody();
			while (true) {
				Catalog current;
				synchronized (updates) {
					if (!closed && catalog == sent) updates.wait(3000);
					if (closed) return;
					current = catalog;
				}
				out.write(current == sent ? HEARTBEAT : CHANGED);
				out.flush();
				sent = current;
			}
		} catch (InterruptedException interrupted) {
			Thread.currentThread().interrupt();
		} finally {
			subscriptions.release();
		}
	}

	private void post(HttpExchange exchange) throws IOException {
		byte[] body = exchange.getRequestBody().readNBytes(BODY_LIMIT + 1);
		if (body.length > BODY_LIMIT) {
			exchange.sendResponseHeaders(413, -1);
			return;
		}
		JsonElement input;
		try {
			String text = UTF_8.newDecoder().decode(ByteBuffer.wrap(body)).toString();
			var reader = new JsonReader(new StringReader(text));
			reader.setStrictness(Strictness.STRICT);
			reader.setNestingLimit(48);
			input = JsonParser.parseReader(reader);
			if (reader.peek() != JsonToken.END_DOCUMENT) throw new JsonParseException("Trailing input");
		} catch (IOException | JsonParseException invalid) {
			json(exchange, 400, error(null, -32700, "Parse error"));
			return;
		}
		var request = input.isJsonObject() ? input.getAsJsonObject() : new JsonObject();
		String method = string(request.get("method"));
		var id = request.get("id");
		if (!"2.0".equals(string(request.get("jsonrpc"))) || method == null
				|| request.has("result") || request.has("error") || id != null && !validId(id)) {
			json(exchange, 400, error(id != null && validId(id) ? id : null, -32600, "Invalid request"));
			return;
		}
		if (id == null) {
			// Notifications never invoke stage tools, even when sent with a request method.
			boolean notification = method.startsWith("notifications/")
					&& (!request.has("params") || request.get("params").isJsonObject());
			exchange.sendResponseHeaders(notification ? 202 : 400, -1);
			return;
		}
		if (request.has("params") && !request.get("params").isJsonObject()) {
			json(exchange, 200, error(id, -32602, "Expected an object for params"));
			return;
		}
		var params = request.has("params") ? request.getAsJsonObject("params") : new JsonObject();
		switch (method) {
		case "initialize" -> {
			String requested = string(params.get("protocolVersion"));
			if (requested == null) {
				json(exchange, 200, error(id, -32602, "Missing protocolVersion"));
				return;
			}
			var init = JsonParser.parseString("""
					{"serverInfo":{"name":"flywheel-aic-stage","version":"1.0"},
					 "capabilities":{"tools":{"listChanged":true}}}
					""").getAsJsonObject();
			init.addProperty("protocolVersion", VERSIONS.contains(requested) ? requested : LATEST);
			json(exchange, 200, result(id, init));
		}
		case "ping" -> json(exchange, 200, result(id, new JsonObject()));
		case "tools/list" -> json(exchange, 200, result(id, catalog.listing));
		case "tools/call" -> invoke(exchange, id, params);
		default -> json(exchange, 200, error(id, -32601, "Method not found"));
		}
	}

	private void invoke(HttpExchange exchange, JsonElement id, JsonObject params) throws IOException {
		String name = string(params.get("name"));
		Tool tool = name == null ? null : catalog.byName.get(name);
		if (tool == null || params.has("arguments") && !params.get("arguments").isJsonObject()) {
			json(exchange, 200, error(id, -32602, "Unknown tool or invalid arguments"));
			return;
		}
		var args = params.has("arguments") ? params.getAsJsonObject("arguments") : new JsonObject();
		// Flush before the handler waits for the render thread. This stateless stream has no resumable IDs.
		startStream(exchange);
		var answer = new JsonObject();
		var item = new JsonObject();
		item.addProperty("type", "text");
		try {
			if (!tool.equals(catalog.byName.get(name)))
				throw new IllegalArgumentException("Tool changed. Refresh tools/list before retrying.");
			var data = handler.apply(name, args);
			item.addProperty("text", JSON.toJson(data));
			if (data != null && data.isJsonObject()) answer.add("structuredContent", data);
			answer.addProperty("isError", false);
		} catch (RuntimeException failed) {
			String message = failed.getMessage();
			item.addProperty("text", message == null ? "Tool execution failed" : message);
			answer.addProperty("isError", true);
		}
		var content = new JsonArray();
		content.add(item);
		answer.add("content", content);
		exchange.getResponseBody().write(("event: message\ndata: " + JSON.toJson(result(id, answer)) + "\n\n").getBytes(UTF_8));
	}

	private static boolean validId(JsonElement value) {
		return value.isJsonPrimitive() && (value.getAsJsonPrimitive().isString()
				|| value.getAsJsonPrimitive().isNumber() && value.getAsString().matches("-?[0-9]+"));
	}

	private static String string(JsonElement value) {
		return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()
				? value.getAsString() : null;
	}

	private static JsonObject envelope(JsonElement id) {
		var out = new JsonObject();
		out.addProperty("jsonrpc", "2.0");
		out.add("id", id);
		return out;
	}

	private static JsonObject result(JsonElement id, JsonObject data) {
		var out = envelope(id);
		out.add("result", data);
		return out;
	}

	private static JsonObject error(JsonElement id, int code, String message) {
		var out = envelope(id);
		var error = new JsonObject();
		error.addProperty("code", code);
		error.addProperty("message", message);
		out.add("error", error);
		return out;
	}

	private static void json(HttpExchange exchange, int status, JsonObject rpc) throws IOException {
		byte[] bytes = JSON.toJson(rpc).getBytes(UTF_8);
		exchange.getResponseHeaders().set("Content-Type", "application/json");
		exchange.sendResponseHeaders(status, bytes.length);
		exchange.getResponseBody().write(bytes);
	}
}
