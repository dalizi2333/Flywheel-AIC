package dev.engine_room.flywheel.stage;

import static org.lwjgl.glfw.GLFW.*;

import java.util.concurrent.locks.LockSupport;

import com.google.gson.JsonObject;

/** Owns swap interval and the software frame deadline on the GLFW thread. */
final class DisplayPacer {
	private static final long SECOND = 1_000_000_000L;
	private static final int VRR_MARGIN = 3;
	private final long window;
	private int hz, interval = -1, limit;
	private boolean focused, iconified;
	private DisplaySettings settings;
	private long scanAt, deadline, sampleAt;
	private int frames;
	private double measured;
	private JsonObject status;

	DisplayPacer(long window) { this.window = window; }

	static int interval(DisplaySettings value) { return value.sync().equals("off") ? 0 : 1; }

	/** Zero means no additional software limit. A refresh rate is not proof of VRR support. */
	static int limit(DisplaySettings value, int hz, boolean active) {
		int cap = value.fps();
		if (value.sync().equals("vrr")) {
			int ceiling = hz > VRR_MARGIN ? hz - VRR_MARGIN : 60;
			cap = cap == 0 ? ceiling : Math.min(cap, ceiling);
		}
		if (!active) cap = cap == 0 ? value.backgroundFps() : Math.min(value.backgroundFps(), cap);
		return cap;
	}

	static long area(int x, int y, int w, int h, int mx, int my, int mw, int mh) {
		long dx = Math.min((long)x+w,(long)mx+mw) - Math.max(x,mx);
		long dy = Math.min((long)y+h,(long)my+mh) - Math.max(y,my);
		return Math.max(0L,dx) * Math.max(0L,dy);
	}

	private int refreshRate() {
		long monitor = StageWindow.monitor(window);
		var mode = monitor == 0 ? null : glfwGetVideoMode(monitor);
		return mode == null ? 0 : Math.max(0,mode.refreshRate());
	}

	/** Return true only if the page needs an updated monitor label. */
	boolean begin(DisplaySettings next) {
		long now = System.nanoTime();
		boolean focus = glfwGetWindowAttrib(window, GLFW_FOCUSED) == GLFW_TRUE;
		boolean minimized = glfwGetWindowAttrib(window, GLFW_ICONIFIED) == GLFW_TRUE;
		int oldHz = hz;
		if (!minimized && (settings == null || iconified || now >= scanAt)) {
			hz = refreshRate();
			scanAt = now + SECOND / 2;
		}
		if (!next.equals(settings) || focus != focused || minimized != iconified || oldHz != hz) {
			focused = focus;
			iconified = minimized;
			settings = next;
			limit = limit(next,hz,focus && !minimized);
			if (interval != interval(next)) {
				interval = interval(next);
				glfwSwapInterval(interval);
			}
			deadline = sampleAt = now;
			frames = 0;
			measured = 0;
			status = snapshot();
		} else if (now - sampleAt >= SECOND) {
			measured = frames * (double) SECOND / (now - sampleAt);
			status = snapshot();
			sampleAt = now;
			frames = 0;
		}
		return oldHz != hz;
	}

	boolean minimized() { return iconified; }
	JsonObject status() { return status; }

	private JsonObject snapshot() {
		var out = new JsonObject();
		out.addProperty("sync",settings.sync());
		out.addProperty("refreshHz",hz);
		out.addProperty("requestedSwapInterval",interval);
		out.addProperty("softwareLimit",limit);
		out.addProperty("focused",focused);
		out.addProperty("minimized",iconified);
		out.addProperty("measuredFps",Math.round(10 * measured) / 10.0);
		return out;
	}

	/** Count draw and swap time toward the budget. Do not bank frames during stalls. */
	void finish() {
		if (!iconified) frames++;
		if (limit == 0) return;
		long period = SECOND / limit;
		deadline += period;
		long now = System.nanoTime();
		if (now - deadline >= period) deadline = now;
		while (now < deadline && !glfwWindowShouldClose(window)) {
			long left = deadline - now;
			if (left >= 1_000_000L) glfwWaitEventsTimeout(left * 1e-9);
			else LockSupport.parkNanos(left);
			if (glfwGetWindowAttrib(window, GLFW_FOCUSED) != (focused ? GLFW_TRUE : GLFW_FALSE)
					|| glfwGetWindowAttrib(window, GLFW_ICONIFIED) != (iconified ? GLFW_TRUE : GLFW_FALSE)) break;
			now = System.nanoTime();
		}
	}
}
