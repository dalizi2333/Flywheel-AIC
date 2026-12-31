package dev.engine_room.flywheel.stage;

import static org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MAJOR;
import static org.lwjgl.glfw.GLFW.GLFW_CONTEXT_VERSION_MINOR;
import static org.lwjgl.glfw.GLFW.GLFW_FALSE;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_A;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_BACKSPACE;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_DELETE;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_END;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_F11;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_HOME;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_TAB;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_X;
import static org.lwjgl.glfw.GLFW.GLFW_MOD_CONTROL;
import static org.lwjgl.glfw.GLFW.GLFW_MOD_SHIFT;
import static org.lwjgl.glfw.GLFW.GLFW_OPENGL_CORE_PROFILE;
import static org.lwjgl.glfw.GLFW.GLFW_OPENGL_PROFILE;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;
import static org.lwjgl.glfw.GLFW.GLFW_REPEAT;
import static org.lwjgl.glfw.GLFW.GLFW_VISIBLE;
import static org.lwjgl.glfw.GLFW.glfwCreateWindow;
import static org.lwjgl.glfw.GLFW.glfwInit;
import static org.lwjgl.glfw.GLFW.glfwMakeContextCurrent;
import static org.lwjgl.glfw.GLFW.glfwPollEvents;
import static org.lwjgl.glfw.GLFW.glfwSetCharCallback;
import static org.lwjgl.glfw.GLFW.glfwSetKeyCallback;
import static org.lwjgl.glfw.GLFW.glfwSetScrollCallback;
import static org.lwjgl.glfw.GLFW.glfwSetWindowFocusCallback;
import static org.lwjgl.glfw.GLFW.glfwSetWindowSize;
import static org.lwjgl.glfw.GLFW.glfwTerminate;
import static org.lwjgl.glfw.GLFW.glfwWindowHint;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import org.lwjgl.opengl.GL;

/** Route window coordinates through the exact Stage pointer path and the selected page. */
public final class WindowCheck {
	private final long handle;
	private final StageWindow window;
	private final StageProject project;
	private final StageUi web;
	private final Screen screen;
	private final Stage.Controls controls;
	private int revision = -1;
	private int surfaceW, surfaceH;
	private int paints;

	WindowCheck(long handle, StageProject project, StageUi web, Screen screen) {
		this.handle = handle;
		this.project = project;
		this.web = web;
		this.screen = screen;
		window = new StageWindow(handle);
		controls = new Stage.Controls(project,web,window);
	}

	private void pump(int millis) throws Exception {
		long end = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(millis);
		long timeout = end + TimeUnit.SECONDS.toNanos(30);
		do {
			glfwPollEvents();
			if (window.update(project.windowSettings(),web) || revision != project.revision()) {
				revision = project.revision();
				project.windowStatus = window.status();
				web.present(StageProject.JSON.toJson(project.presentation()));
			}
			long started = System.nanoTime();
			web.tick();
			if (web.fallback() || System.nanoTime() > timeout)
				throw new AssertionError("Page unavailable: " + web.diagnostic() + " " + window.status());
			if (web.paint(screen) != null) {
				paints++;
				if (paints == 1)
					System.out.println("WINDOW_FIRST_PAINT_MS " + (System.nanoTime() - started) / 1e6);
				surfaceW = window.status().get("uiWidth").getAsInt();
				surfaceH = window.status().get("uiHeight").getAsInt();
				controls.html = true;
				project.view = "flywheel";
			}
			Thread.sleep(5);
		} while (System.nanoTime() < end || !controls.html
				|| surfaceW != window.status().get("uiWidth").getAsInt()
				|| surfaceH != window.status().get("uiHeight").getAsInt());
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
		click(p.windowWidth()*.5,p.windowHeight()*.825,"next");
		if (project.dialogue().choices().size()!=2) throw new AssertionError("Missing choices");
		click(p.windowWidth()*650.0/960, p.windowHeight()*332.0/540, "choice:1");
		if (project.dialogue().step()!=4) throw new AssertionError("Missed branch");
		System.out.println("WINDOW_POINTER_PASS");
		exerciseInput();
		exerciseNative();
	}

	private void exerciseNative() throws Exception {
		web.replacePage("<html><body><script>throw Error('native recovery probe')</script></body></html>");
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
		while (!web.fallback()) {
			web.tick();
			if (System.nanoTime() > deadline) throw new AssertionError("No native recovery");
			Thread.sleep(4);
		}
		if (!web.diagnostic().contains("native recovery probe")) throw new AssertionError(web.diagnostic());
		controls.html = false;
		project.view = "native";
		int step = project.dialogue().step();
		press(480,445);
		if (project.dialogue().step() != step + 1) throw new AssertionError("Native dialogue click was lost");
		web.replacePage(project.page());
		pump(50);
		if (!controls.html || !project.view.equals("flywheel")) throw new AssertionError("Recovery failed");
		System.out.println("WINDOW_NATIVE_RECOVERY_PASS");
	}

	private void awaitAction(String expected) throws Exception {
		String action;
		long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
		while ((action = web.pollAction()) == null && System.nanoTime() < end) pump(15);
		if (!expected.equals(action)) throw new AssertionError("Expected " + expected + ", got " + action);
	}

	private double logicalX(double x) {
		var p = window.viewport();
		return (p.left()+p.width()*x/960)*p.windowWidth()/p.framebufferWidth();
	}

	private double logicalY(double y) {
		var p = window.viewport();
		return (p.top()+p.height()*y/540)*p.windowHeight()/p.framebufferHeight();
	}

	private void press(double x, double y) {
		controls.move(logicalX(x),logicalY(y));
		controls.mouse(logicalX(x),logicalY(y),GLFW_PRESS);
		controls.mouse(logicalX(x),logicalY(y),GLFW_RELEASE);
	}

	private void exerciseInput() throws Exception {
		web.replacePage("""
				<!doctype html><html><head><style>
				body {margin:0;width:960px;height:540px}
				input,button,div {position:absolute;top:36px;width:160px;height:64px}
				input {left:20px} button {left:240px} #port {left:560px;overflow:auto}
				#content {position:static;height:500px;background:lime}
				</style></head><body>
				<input id="text" value="abc"><button id="verify">Verify</button><div id="port"><div id="content"></div></div>
				<script>
				window.aicRender = () => {};
				const field = document.querySelector('#text'), button = document.querySelector('#verify');
				const port = document.querySelector('#port');
				let entries = 0, delta = 0;
				field.onfocus = () => entries++;
				field.onkeydown = e => { if (e.key === 'x') e.preventDefault(); };
				button.onclick = () => window.aicSend(field.value === '拼好' && entries === 2 ? 'action:keyboard' : 'action:bad_field');
				port.onwheel = e => { if (e.deltaMode === 1) delta = e.deltaY; };
				port.onscroll = () => window.aicSend(delta === 3 && port.scrollTop > 0 ? 'action:wheel' : 'action:bad_scroll');
				port.onpointerdown = e => port.setPointerCapture(e.pointerId);
				port.onpointerup = e => { if (e.clientX < 400 && port.hasPointerCapture(e.pointerId)) window.aicSend('action:capture'); };
				port.onpointercancel = () => window.aicSend('action:cancel');
				setTimeout(() => requestAnimationFrame(() => window.aicSend('action:timer')), 20);
				</script></body></html>
				""");
		controls.html = false;
		glfwSetWindowSize(handle,1200,900);
		pump(400);
		awaitAction("action:timer");
		var key = glfwSetKeyCallback(handle,null);
		glfwSetKeyCallback(handle,key);
		var text = glfwSetCharCallback(handle,null);
		glfwSetCharCallback(handle,text);
		var scroll = glfwSetScrollCallback(handle,null);
		glfwSetScrollCallback(handle,scroll);
		if (scroll == null) throw new AssertionError("Missing wheel callback");
		press(60,56);
		double before = project.time;
		key.invoke(handle,GLFW_KEY_A,0,GLFW_PRESS,GLFW_MOD_CONTROL);
		for (int c : "拼🦊z".codePoints().toArray()) text.invoke(handle,c);
		key.invoke(handle,GLFW_KEY_LEFT,0,GLFW_PRESS,0);
		if (project.time != before) throw new AssertionError("Edit also moved story time");
		key.invoke(handle,GLFW_KEY_DELETE,0,GLFW_PRESS,0);
		key.invoke(handle,GLFW_KEY_HOME,0,GLFW_PRESS,0);
		key.invoke(handle,GLFW_KEY_RIGHT,0,GLFW_REPEAT,0);
		key.invoke(handle,GLFW_KEY_END,0,GLFW_PRESS,GLFW_MOD_SHIFT);
		text.invoke(handle,'X');
		key.invoke(handle,GLFW_KEY_BACKSPACE,0,GLFW_PRESS,0);
		key.invoke(handle,GLFW_KEY_X,0,GLFW_PRESS,0);
		text.invoke(handle,'x');
		text.invoke(handle,'好');
		key.invoke(handle,GLFW_KEY_TAB,0,GLFW_PRESS,0);
		key.invoke(handle,GLFW_KEY_TAB,0,GLFW_PRESS,GLFW_MOD_SHIFT);
		key.invoke(handle,GLFW_KEY_TAB,0,GLFW_PRESS,0);
		key.invoke(handle,GLFW_KEY_ENTER,0,GLFW_PRESS,0);
		awaitAction("action:keyboard");
		controls.scroll(logicalX(600),1,0,-1);
		pump(25);
		if (web.pollAction()!=null) throw new AssertionError("Letterbox accepted a wheel");
		controls.scroll(logicalX(600),logicalY(56),0,-1);
		awaitAction("action:wheel");
		controls.mouse(logicalX(600),logicalY(56),GLFW_PRESS);
		controls.move(logicalX(250),logicalY(56));
		controls.mouse(logicalX(250),logicalY(56),GLFW_RELEASE);
		awaitAction("action:capture");
		if (web.pollAction()!=null) throw new AssertionError("Unexpected action after pointer capture");
		var focus = glfwSetWindowFocusCallback(handle,null);
		glfwSetWindowFocusCallback(handle,focus);
		controls.mouse(logicalX(600),logicalY(56),GLFW_PRESS);
		controls.move(logicalX(250),logicalY(56));
		focus.invoke(handle,false);
		controls.mouse(logicalX(250),logicalY(56),GLFW_RELEASE);
		awaitAction("action:cancel");
		if (web.pollAction()!=null) throw new AssertionError("Focus loss did not cancel capture");
		System.out.println("WINDOW_WEB_INPUT_PASS");
	}

	/** Real SFC, with test-only action names adapted in the private fixture. */
	private void exerciseMotion() throws Exception {
		controls.bind(handle);
		pump(150);
		press(650,245);
		pump(50);
		press(730,300);
		awaitAction("action:duration_400");
		press(830,305);
		awaitAction("action:repeat_true");
		pump(280);
		press(830,305);
		awaitAction("action:repeat_false");
		pump(280);
		int before = paints;
		press(650,390);
		awaitAction("action:play");
		awaitAction("action:finished");
		pump(50);
		int after = paints;
		if (after <= before+1) throw new AssertionError("Missing playback frames");
		pump(120);
		if (paints != after || web.pollAction()!=null) throw new AssertionError("Expected idle after playback");
		System.out.println("WINDOW_MOTION_PASS playFrames=" + (after-before));
	}

	public static void main(String[] args) throws Exception {
		Path root = Path.of(args[0]).toRealPath();
		if (System.getProperty("aic.saves") == null)
			System.setProperty("aic.saves",Files.createTempDirectory("stage-display-").toString());
		if (!glfwInit()) throw new AssertionError("GLFW");
		try {
			glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
			glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 4);
			glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3);
			glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE);
			long handle = glfwCreateWindow(960,540,"Stage pointer check",0,0);
			if (handle==0) throw new AssertionError("GLFW window");
			glfwMakeContextCurrent(handle);
			GL.createCapabilities();
			try (var project = new StageProject(root.resolve("game.json"), data -> new Stage.VirtualModel());
				 var screen = new Screen();
				 var web = new StageUi(project.page())) {
				var check = new WindowCheck(handle,project,web,screen);
				if (args.length > 1 && args[1].equals("--motion")) check.exerciseMotion();
				else check.exercise();
			} finally { org.lwjgl.glfw.Callbacks.glfwFreeCallbacks(handle); }
		} finally {
			try { StageUi.shutdown(); }
			finally { glfwTerminate(); }
		}
	}
}
