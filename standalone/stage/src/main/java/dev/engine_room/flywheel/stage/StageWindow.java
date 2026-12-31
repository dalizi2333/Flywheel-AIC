package dev.engine_room.flywheel.stage;

import static org.lwjgl.glfw.GLFW.GLFW_DECORATED;
import static org.lwjgl.glfw.GLFW.GLFW_DONT_CARE;
import static org.lwjgl.glfw.GLFW.GLFW_FALSE;
import static org.lwjgl.glfw.GLFW.GLFW_MAXIMIZED;
import static org.lwjgl.glfw.GLFW.GLFW_RESIZABLE;
import static org.lwjgl.glfw.GLFW.GLFW_TRUE;
import static org.lwjgl.glfw.GLFW.glfwGetFramebufferSize;
import static org.lwjgl.glfw.GLFW.glfwGetMonitorPos;
import static org.lwjgl.glfw.GLFW.glfwGetMonitorWorkarea;
import static org.lwjgl.glfw.GLFW.glfwGetMonitors;
import static org.lwjgl.glfw.GLFW.glfwGetVideoMode;
import static org.lwjgl.glfw.GLFW.glfwGetWindowAttrib;
import static org.lwjgl.glfw.GLFW.glfwGetWindowFrameSize;
import static org.lwjgl.glfw.GLFW.glfwGetWindowPos;
import static org.lwjgl.glfw.GLFW.glfwGetWindowSize;
import static org.lwjgl.glfw.GLFW.glfwMaximizeWindow;
import static org.lwjgl.glfw.GLFW.glfwRestoreWindow;
import static org.lwjgl.glfw.GLFW.glfwSetWindowAttrib;
import static org.lwjgl.glfw.GLFW.glfwSetWindowPos;
import static org.lwjgl.glfw.GLFW.glfwSetWindowSize;
import static org.lwjgl.glfw.GLFW.glfwSetWindowSizeLimits;

import com.google.gson.JsonObject;

/** The desktop remains in its native mode. UI resolution is independent of the scene budget. */
final class StageWindow {
	private final long window;
	private final int[] x = new int[1], y = new int[1], w = new int[1], h = new int[1];
	private final int[] fbw = new int[1], fbh = new int[1];
	private WindowSettings current;
	private int savedX, savedY, savedW, savedH;
	private boolean savedMax;
	private String savedResolution;
	private int sceneLimit;
	private long resizeAt, verifyAt;
	private StageViewport viewport;
	private JsonObject status;
	private int uiW = Stage.W, uiH = Stage.H;
	private int sceneW, sceneH;

	StageWindow(long window) {
		this.window = window;
		glfwSetWindowSizeLimits(window,480,270,GLFW_DONT_CARE,GLFW_DONT_CARE);
	}

	static long monitor(long window) {
		var displays = glfwGetMonitors();
		if (displays == null) return 0;
		int[] x = new int[1], y = new int[1], w = new int[1], h = new int[1];
		glfwGetWindowPos(window,x,y);
		glfwGetWindowSize(window,w,h);
		int left = x[0], top = y[0];
		long best = -1, selected = 0;
		for (int i=0; i<displays.remaining(); ++i) {
			long id = displays.get(i);
			var mode = glfwGetVideoMode(id);
			if (mode == null) continue;
			glfwGetMonitorPos(id,x,y);
			long area = DisplayPacer.area(left,top,w[0],h[0],x[0],y[0],mode.width(),mode.height());
			if (area > best) { best = area; selected = id; }
		}
		return selected;
	}

	private void bounds(int left, int top, int width, int height) {
		glfwGetWindowPos(window,x,y);
		glfwGetWindowSize(window,w,h);
		if (left != x[0] || top != y[0]) glfwSetWindowPos(window,left,top);
		if (width != w[0] || height != h[0]) glfwSetWindowSize(window,width,height);
	}

	private void configure(WindowSettings next) {
		long monitor = monitor(window);
		if (monitor == 0) return;
		var mode = glfwGetVideoMode(monitor);
		if (mode == null) return;
		boolean wasFull = current != null && current.fullscreen();
		sceneLimit = next.resolution().equals("auto") ? 0
				: Integer.parseInt(next.resolution().split("x")[0]);
		if (current == null && !next.fullscreen() && sceneLimit == 0
				&& glfwGetWindowAttrib(window,GLFW_MAXIMIZED) == GLFW_TRUE) {
			current = next;
			return;
		}
		if (next.fullscreen()) {
			if (!wasFull) {
				savedMax = glfwGetWindowAttrib(window,GLFW_MAXIMIZED) == GLFW_TRUE;
				if (savedMax) glfwRestoreWindow(window);
				glfwGetWindowPos(window,x,y);
				glfwGetWindowSize(window,w,h);
				savedX = x[0]; savedY = y[0]; savedW = w[0]; savedH = h[0];
				savedResolution = current == null ? "auto" : current.resolution();
				glfwSetWindowAttrib(window,GLFW_RESIZABLE,GLFW_FALSE);
				glfwSetWindowAttrib(window,GLFW_DECORATED,GLFW_FALSE);
			}
			glfwGetMonitorPos(monitor,x,y);
			bounds(x[0],y[0],mode.width(),mode.height());
		} else {
			if (wasFull) {
				glfwSetWindowAttrib(window,GLFW_DECORATED,GLFW_TRUE);
				glfwSetWindowAttrib(window,GLFW_RESIZABLE,GLFW_TRUE);
			}
			if (glfwGetWindowAttrib(window,GLFW_MAXIMIZED) == GLFW_TRUE) glfwRestoreWindow(window);
			boolean restore = wasFull && next.resolution().equals(savedResolution);
			glfwGetWindowPos(window,x,y);
			glfwGetWindowSize(window,w,h);
			int centerX = x[0] + w[0]/2, centerY = y[0] + h[0]/2;
			int desiredW = restore ? savedW : sceneLimit > 0 ? sceneLimit : wasFull ? savedW : w[0];
			int desiredH = restore ? savedH : sceneLimit > 0 ? sceneLimit*9/16 : wasFull ? savedH : h[0];
			glfwGetMonitorWorkarea(monitor,x,y,w,h);
			int[] left = new int[1], top = new int[1], right = new int[1], bottom = new int[1];
			glfwGetWindowFrameSize(window,left,top,right,bottom);
			int areaW = Math.max(1,w[0]-left[0]-right[0]), areaH = Math.max(1,h[0]-top[0]-bottom[0]);
			double fit = Math.min(1,Math.min(areaW/(double)desiredW,areaH/(double)desiredH));
			int width = Math.max(1,(int)Math.round(desiredW*fit)), height = Math.max(1,(int)Math.round(desiredH*fit));
			int minX = x[0]+left[0], minY = y[0]+top[0];
			bounds(Math.clamp(restore ? savedX : centerX-width/2,minX,minX+areaW-width),
					Math.clamp(restore ? savedY : centerY-height/2,minY,minY+areaH-height),width,height);
			if (restore && savedMax) glfwMaximizeWindow(window);
		}
		current = next;
	}

	StageViewport measure() {
		glfwGetWindowSize(window,w,h);
		glfwGetFramebufferSize(window,fbw,fbh);
		if (viewport == null || viewport.windowWidth()!=w[0] || viewport.windowHeight()!=h[0]
				|| viewport.framebufferWidth()!=fbw[0] || viewport.framebufferHeight()!=fbh[0])
			viewport = StageViewport.fit(w[0],h[0],fbw[0],fbh[0]);
		return viewport;
	}

	boolean update(WindowSettings settings, StageUi web) {
		long now = System.nanoTime();
		boolean changed = !settings.equals(current);
		if (changed || settings.fullscreen() && now >= verifyAt) {
			configure(settings);
			verifyAt = now + 1_000_000_000L;
		}
		var previous = viewport;
		if (measure() != previous) {
			if (!changed) resizeAt = now + 125_000_000L;
			changed = true;
		} else if (!changed && (resizeAt == 0 || now < resizeAt)) return false;
		if (!viewport.valid()) return false;
		sceneW = sceneLimit == 0 ? viewport.width() : Math.min(sceneLimit,viewport.width());
		sceneH = sceneW == viewport.width() ? viewport.height() : sceneW*9/16;
		if (resizeAt == 0 || now >= resizeAt) {
			resizeAt = 0;
			// Keep the UI canvas exactly 16:9, even if the live window has odd dimensions.
			int units = Math.clamp(Math.round(viewport.width()/16f),60,240);
			int nextW = units*16, nextH = units*9;
			if (nextW != uiW || nextH != uiH) {
				uiW = nextW;
				uiH = nextH;
				web.resize(uiW,uiH);
			}
		}
		status = new JsonObject();
		status.addProperty("fullscreen",current != null && current.fullscreen());
		status.addProperty("windowWidth",w[0]); status.addProperty("windowHeight",h[0]);
		status.addProperty("framebufferWidth",fbw[0]); status.addProperty("framebufferHeight",fbh[0]);
		status.addProperty("viewportX",viewport.left()); status.addProperty("viewportY",viewport.top());
		status.addProperty("viewportWidth",viewport.width()); status.addProperty("viewportHeight",viewport.height());
		status.addProperty("sceneWidth",sceneW); status.addProperty("sceneHeight",sceneH);
		status.addProperty("uiBackend",StageUi.ID);
		status.addProperty("uiWidth",uiW); status.addProperty("uiHeight",uiH);
		return true;
	}

	StageViewport viewport() { return viewport; }
	JsonObject status() { return status; }
	int sceneWidth() { return sceneW; }
	int sceneHeight() { return sceneH; }

	StageViewport.Point map(double px, double py, boolean html) {
		if (viewport == null) return StageViewport.Point.OUT;
		return viewport.map(px,py,html ? uiW : Stage.W,html ? uiH : Stage.H);
	}
}
