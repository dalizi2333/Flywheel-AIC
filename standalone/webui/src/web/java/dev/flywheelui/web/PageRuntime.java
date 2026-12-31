package dev.flywheelui.web;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

import org.graalvm.polyglot.Engine;
import org.graalvm.polyglot.Source;

/**
 * One compiler cache per host class loader. Each document always owns a distinct
 * Context, JS realm, DOM, callbacks and Wasm instance. No arbitrary application
 * sources are retained. Retirement is independent of an in-flight page load.
 */
final class PageRuntime {
	private static PageRuntime current;
	private static long generation;
	final Engine engine = Engine.create("js", "wasm");
	private final Map<String, Source> sources = new HashMap<>();
	private int clients;
	private boolean retired;
	private String wasm;

	static synchronized long generation() { return generation; }

	static synchronized PageRuntime acquire(long ticket) {
		return generation == ticket ? acquire() : null;
	}

	static synchronized PageRuntime acquire() {
		if (!Boolean.parseBoolean(System.getProperty("flywheelui.shared", "true"))) {
			var isolated = new PageRuntime();
			isolated.retired = true;
			isolated.clients = 1;
			return isolated;
		}
		if (current == null) current = new PageRuntime();
		current.clients++;
		return current;
	}

	synchronized String wasm(Supplier<String> build) {
		if (wasm == null) wasm = build.get();
		return wasm;
	}

	synchronized Source resource(String key, Supplier<Source> build) {
		return sources.computeIfAbsent(key, ignored -> build.get());
	}

	void release() {
		boolean dispose;
		synchronized (PageRuntime.class) {
			dispose = --clients == 0 && retired;
		}
		if (dispose) engine.close();
	}

	static void shutdown() {
		PageRuntime old;
		synchronized (PageRuntime.class) {
			generation++;
			old = current;
			current = null;
			if (old == null) return;
			old.retired = true;
			if (old.clients != 0) return;
		}
		old.engine.close();
	}
}
