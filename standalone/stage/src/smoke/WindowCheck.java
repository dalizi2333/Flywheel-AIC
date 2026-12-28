package dev.engine_room.flywheel.stage;

import static org.lwjgl.glfw.GLFW.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

import dev.engine_room.flywheel.cef.CefRuntime;
import dev.engine_room.flywheel.cef.WebLayer;

/** Route window coordinates through the exact Stage pointer path and the actual CEF page. */
public final class WindowCheck {
	private final long handle;
	private final StageWindow window;
	private final StageProject project;
	private final WebLayer web;
	private final UiFrames frames;
	private final Stage.Controls controls;
	private int revision = -1;
	private int surfaceW, surfaceH;

	WindowCheck(long handle, StageProject project, WebLayer web, UiFrames frames) {
		this.handle = handle;
		this.project = project;
		this.web = web;
		this.frames = frames;
		window = new StageWindow(handle);
		controls = new Stage.Controls(project,web,window);
	}

	private void pump(int millis) throws Exception {
		long end = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(millis);
		long timeout = end + TimeUnit.SECONDS.toNanos(30);
		do {
			glfwPollEvents();
			if (window.update(project.windowSettings(),project.page(),web,frames) || revision != project.revision()) {
				revision = project.revision();
				project.windowStatus = window.status();
				web.present(StageProject.JSON.toJson(project.presentation()));
			}
			web.tick();
			if (web.state() == WebLayer.State.FALLBACK || System.nanoTime() > timeout)
				throw new AssertionError("Page unavailable: " + web.diagnostic() + " " + window.status());
			if (web.interactive()) {
				var paint = frames.poll();
				if (paint != null) {
					surfaceW = paint.canvasWidth(); surfaceH = paint.canvasHeight();
					controls.html = true;
					project.view = "cef";
				}
			}
			Thread.sleep(5);
		} while (System.nanoTime() < end || !web.interactive() || !controls.html
				|| surfaceW != window.status().get("cefWidth").getAsInt()
				|| surfaceH != window.status().get("cefHeight").getAsInt());
	}

	private void click(double x, double y, String expected) throws Exception {
		controls.move(x,y);
		controls.mouse(x,y,GLFW_PRESS);
		controls.mouse(x,y,GLFW_RELEASE);
		pump(215);
		String action = web.pollAction();
		if (!java.util.Objects.equals(action, expected) || web.pollAction()!=null)
			throw new AssertionError("At "+x+","+y+" expected "+expected+" got "+action+" "+window.status());
		if (action != null) controls.event(action);
		pump(250);
	}

	private void row(int index, String id) throws Exception {
		var p = window.viewport();
		double x = (p.left()+p.width()*212.0/960)*p.windowWidth()/p.framebufferWidth();
		double y = (p.top()+p.height()*(195+59*index)/540.0)*p.windowHeight()/p.framebufferHeight();
		click(x,y,"action:"+id);
		System.out.println(id + " " + window.status());
	}

	private void exercise() throws Exception {
		controls.bind(handle);
		pump(400);
		pump(200);
		var focus = glfwSetWindowFocusCallback(handle,null);
		glfwSetWindowFocusCallback(handle,focus);
		controls.move(210,194);
		controls.mouse(210,194,GLFW_PRESS);
		focus.invoke(handle,false);
		controls.mouse(210,194,GLFW_RELEASE);
		pump(250);
		if (web.pollAction()!=null) throw new AssertionError("Focus loss activated a button");
		glfwSetWindowSize(handle,1200,900);
		pump(450);
		click(270,40,null);
		click(270,870,null);
		row(3,"settings");
		glfwSetWindowSize(handle,1500,675);
		pump(450);
		click(50,460,null);
		click(1430,460,null);
		row(3,"display");
		row(3,"video");
		row(1,"cycle_resolution");
		row(1,"cycle_resolution");
		int beforeW = window.viewport().windowWidth(), beforeH = window.viewport().windowHeight();
		row(0,"toggle_fullscreen");
		if (!project.windowSettings().fullscreen()) throw new AssertionError("Fullscreen missing");
		var full = window.viewport();
		if (full.top()>0) click(full.windowWidth()/4.0,1,null);
		row(0,"toggle_fullscreen");
		if (beforeW!=window.viewport().windowWidth() || beforeH!=window.viewport().windowHeight())
			throw new AssertionError("Did not restore window size");
		var key = glfwSetKeyCallback(handle,null);
		glfwSetKeyCallback(handle,key);
		for (boolean expected : new boolean[]{true,false}) {
			key.invoke(handle,GLFW_KEY_F11,0,GLFW_PRESS,0);
			pump(375);
			if (window.status().get("fullscreen").getAsBoolean()!=expected)
				throw new AssertionError("F11 did not switch window mode");
		}
		System.out.println("WINDOW_F11_FOCUS_PASS");
		row(2,"return");
		row(4,"return");
		row(4,"return");
		row(0,"start");
		var p = window.viewport();
		click(p.windowWidth()*.5,p.windowHeight()*.825,"next");
		if (project.dialogue().step()!=2) throw new AssertionError("Missed dialogue");
		System.out.println("WINDOW_POINTER_PASS");
	}

	public static void main(String[] args) throws Exception {
		Path root = Path.of(args[0]).toRealPath();
		Path cache = root.resolve("runtime-cache");
		System.setProperty("aic.saves",Files.createTempDirectory("stage-display-").toString());
		if (!glfwInit()) throw new AssertionError("GLFW");
		try {
			glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
			glfwWindowHint(GLFW_CLIENT_API, GLFW_NO_API);
			long handle = glfwCreateWindow(960,540,"Stage pointer check",0,0);
			if (handle==0) throw new AssertionError("GLFW window");
			var runtime = new CefRuntime(cache,root.resolve("windows_amd64.tar.gz"),true,List.of());
			var frames = new UiFrames();
			try (var project = new StageProject(root.resolve("game.json"), data -> new Stage.VirtualModel());
				 var web = new WebLayer(runtime, cache.resolve("window-test"),project.page(),960,540,frames::offer)) {
				new WindowCheck(handle,project,web,frames).exercise();
			} finally { org.lwjgl.glfw.Callbacks.glfwFreeCallbacks(handle); }
		} finally { glfwTerminate(); }
	}
}
