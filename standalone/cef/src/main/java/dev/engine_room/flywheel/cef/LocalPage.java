package dev.engine_room.flywheel.cef;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Vector;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.regex.Pattern;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.Strictness;
import org.cef.CefClient;
import org.cef.browser.CefBrowser;
import org.cef.browser.CefFrame;
import org.cef.browser.CefMessageRouter;
import org.cef.callback.CefContextMenuParams;
import org.cef.callback.CefFileDialogCallback;
import org.cef.callback.CefJSDialogCallback;
import org.cef.callback.CefMenuModel;
import org.cef.callback.CefQueryCallback;
import org.cef.handler.CefContextMenuHandlerAdapter;
import org.cef.handler.CefDialogHandler;
import org.cef.handler.CefDownloadHandlerAdapter;
import org.cef.handler.CefJSDialogHandlerAdapter;
import org.cef.handler.CefLifeSpanHandlerAdapter;
import org.cef.handler.CefLoadHandlerAdapter;
import org.cef.handler.CefMessageRouterHandlerAdapter;
import org.cef.handler.CefRequestHandlerAdapter;
import org.cef.handler.CefResourceRequestHandler;
import org.cef.handler.CefResourceRequestHandlerAdapter;
import org.cef.misc.BoolRef;
import org.cef.network.CefRequest;

/** A trusted, self-contained HTML document. The browser can only signal story controls. */
final class LocalPage {
	private static final String PREFIX = "data:text/html;base64,";
	private static final String BOOT = """
			<!doctype html><meta charset="utf-8">
			<meta http-equiv="Content-Security-Policy" content="default-src 'none'; base-uri 'none';
			  form-action 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline';
			  img-src data:; font-src data:; media-src data:">
			<script>
			window.aicSend = action => {
			  if (typeof action === 'string') window.cefQuery({
			    request: action, persistent: false, onSuccess() {}, onFailure() {}
			  });
			};
			</script>
			""";
	private static final Pattern ACTION = Pattern.compile("next|choice:(?:0|[1-9][0-9]{0,5})|action:[a-z][a-z0-9_]{0,47}");
	private static final Gson JSON = new GsonBuilder().setStrictness(Strictness.STRICT).create();

	private volatile String url;
	private final ArrayBlockingQueue<String> actions = new ArrayBlockingQueue<>(32);
	private CefMessageRouter router;
	// CEF callbacks are on its UI thread. A new identity forces replay after a reload.
	private volatile Object document;
	private Object delivered;
	private String latest, script;
	private String latestLight, lightScript;
	private Object deliveredLight;

	LocalPage(String source) {
		url = source.equals("about:blank") ? source : wrap(source);
	}

	String url() { return url; }

	static String wrap(String source) {
		if (!source.startsWith(PREFIX)) throw new IllegalArgumentException("Expected self-contained base64 HTML");
		String html = new String(Base64.getDecoder().decode(source.substring(PREFIX.length())), StandardCharsets.UTF_8);
		return PREFIX + Base64.getEncoder().encodeToString((BOOT + html).getBytes(StandardCharsets.UTF_8));
	}

	void replace(CefBrowser browser, String next) {
		url = next;
		document = null;
		actions.clear();
		browser.loadURL(next);
	}

	void present(String json) {
		if (json.equals(latest)) return;
		if (JSON.fromJson(json, JsonObject.class) == null) throw new IllegalArgumentException("Expected a JSON object");
		// Encode the entire wire message as a JS string. JSON.parse keeps e.g. __proto__ a data property.
		script = "window.aicRender?.(JSON.parse(" + JSON.toJson(json) + "));";
		latest = json;
		delivered = null;
	}

	void lighting(String json) {
		if (json.equals(latestLight)) return;
		if (json.length() > 1024 || JSON.fromJson(json, JsonObject.class) == null)
			throw new IllegalArgumentException("Expected a small JSON lighting object");
		lightScript = "window.aicLight?.(JSON.parse(" + JSON.toJson(json) + "));";
		latestLight = json;
		deliveredLight = null;
	}

	void flush(CefBrowser browser) {
		Object loaded = document;
		if (loaded == null || script == null) return;
		if (delivered != loaded) {
			browser.executeJavaScript(script, "aic-state.js", 1);
			delivered = loaded;
		}
		if (lightScript != null && deliveredLight != loaded) {
			browser.executeJavaScript(lightScript, "aic-light.js", 1);
			deliveredLight = loaded;
		}
	}

	boolean loaded() { return document != null; }

	String pollAction() { return actions.poll(); }

	private boolean trusted(CefFrame frame) {
		return frame != null && frame.isMain() && url.equals(frame.getURL());
	}

	void install(CefClient client) {
		client.addLoadHandler(new CefLoadHandlerAdapter() {
			@Override
			public void onLoadStart(CefBrowser browser, CefFrame frame, CefRequest.TransitionType transition) {
				if (frame.isMain()) {
					document = null;
					actions.clear();
				}
			}

			@Override
			public void onLoadEnd(CefBrowser browser, CefFrame frame, int statusCode) {
				if (trusted(frame)) document = new Object();
			}
		});
		router = CefMessageRouter.create(new CefMessageRouterHandlerAdapter() {
			@Override
			public boolean onQuery(CefBrowser browser, CefFrame frame, long id, String request, boolean persistent,
					CefQueryCallback callback) {
				if (persistent || !trusted(frame) || request == null || !ACTION.matcher(request).matches()) {
					callback.failure(400, "Invalid action");
				} else if (!actions.offer(request)) callback.failure(429, "Too many actions");
				else callback.success("");
				return true;
			}
		});
		client.addMessageRouter(router);
		client.addLifeSpanHandler(new CefLifeSpanHandlerAdapter() {
			@Override
			public boolean onBeforePopup(CefBrowser browser, CefFrame frame, String target, String name) {
				return true;
			}
		});
		client.addRequestHandler(new CefRequestHandlerAdapter() {
			@Override
			public boolean onBeforeBrowse(CefBrowser browser, CefFrame frame, CefRequest request, boolean gesture, boolean redirect) {
				return !frame.isMain() || !url.equals(request.getURL());
			}

			@Override
			public boolean onOpenURLFromTab(CefBrowser browser, CefFrame frame, String target, boolean gesture) {
				return true;
			}

			@Override
			public CefResourceRequestHandler getResourceRequestHandler(CefBrowser browser, CefFrame frame,
					CefRequest request, boolean navigation, boolean download, String initiator, BoolRef disableDefault) {
				if (download || !request.getURL().startsWith("data:")) disableDefault.set(true);
				return new CefResourceRequestHandlerAdapter() {
					@Override
					public boolean onBeforeResourceLoad(CefBrowser browser, CefFrame frame, CefRequest request) {
						return download || !request.getURL().startsWith("data:");
					}
				};
			}
		});
		client.addDownloadHandler(new CefDownloadHandlerAdapter() {
			@Override
			public boolean canDownload(CefBrowser browser, String url, String method) { return false; }
		});
		client.addContextMenuHandler(new CefContextMenuHandlerAdapter() {
			@Override
			public void onBeforeContextMenu(CefBrowser browser, CefFrame frame, CefContextMenuParams params, CefMenuModel model) {
				model.clear();
			}
		});
		client.addDialogHandler(new CefDialogHandler() {
			@Override
			public boolean onFileDialog(CefBrowser browser, FileDialogMode mode, String title, String path, Vector<String> filters,
					Vector<String> extensions, Vector<String> descriptions, CefFileDialogCallback callback) {
				callback.Cancel();
				return true;
			}
		});
		client.addJSDialogHandler(new CefJSDialogHandlerAdapter() {
			@Override
			public boolean onJSDialog(CefBrowser browser, String origin, JSDialogType type, String message, String prompt,
					CefJSDialogCallback callback, BoolRef suppress) {
				suppress.set(true);
				return false;
			}

			@Override
			public boolean onBeforeUnloadDialog(CefBrowser browser, String message, boolean reload, CefJSDialogCallback callback) {
				callback.Continue(true, "");
				return true;
			}
		});
	}

	void dispose(CefClient client) {
		if (router != null) {
			client.removeMessageRouter(router);
			router.dispose();
			router = null;
		}
		document = null;
		actions.clear();
	}
}
