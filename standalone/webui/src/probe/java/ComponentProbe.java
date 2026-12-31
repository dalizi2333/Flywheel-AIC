import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import javax.imageio.ImageIO;

import org.lwjgl.opengl.GL43C;
import org.lwjgl.system.MemoryUtil;

import dev.flywheelui.web.WebPage;

/** A bundled Vue SFC drives Headless UI, Floating UI and real Tailwind output. */
public final class ComponentProbe {
	private static final Path REPORT = Path.of(ProbeWindow.GL33 ? "build/reports/components33" : "build/reports/components");
	private final WebPage page;
	private int width = 960;
	private int height = 540;

	private ComponentProbe(WebPage page) {
		this.page = page;
	}

	public static void main(String[] args) throws Exception {
		Path file = Path.of(args.length == 0 ? "src/desktop/MotionLab.html" : args[0]);
		Files.createDirectories(REPORT);
		try (var window = new ProbeWindow(false); var page = new WebPage(Files.readString(file))) {
			new ComponentProbe(page).exercise();
		} finally {
			WebPage.shutdown();
		}
		System.out.println("PASS Vue SFC + TypeScript + Vite + Tailwind + Headless UI + Floating UI");
	}

	private void exercise() throws Exception {
		BufferedImage first = frame("studio", 0);
		check("flex".equals(page.evaluate("getComputedStyle(document.querySelector('.studio')).display")), "Tailwind flex");
		check("false".equals(page.evaluate("document.querySelector('#repeat').getAttribute('aria-checked')")), "switch");
		checkClosed();
		menu(1);
		width = 740;
		height = 510;
		frame("menu-resized", 2);
		aligned();
		click("duration-400");
		frame("selected", 3);
		action("duration:400");
		checkClosed();
		focus("duration");
		width = 960;
		height = 540;
		frame("restored", 4);
		double[] start = rect("knob");
		click("repeat");
		frame("switch-start", 5);
		action("repeat:true");
		frame("switch-mid", 95);
		double[] mid = rect("knob");
		frame("switch-end", 205);
		double[] end = rect("knob");
		check(mid[0] > start[0] && mid[0] < end[0] && near(end[0] - start[0], 20), "transition " +
				start[0] + "/" + mid[0] + "/" + end[0]);
		click("repeat");
		frame("switch-off", 206);
		action("repeat:false");
		click("play");
		frame("play", 206);
		action("play");
		double[] from = rect("marker");
		BufferedImage playing = frame("playing", 406);
		double[] middle = rect("marker");
		frame("finished", 606);
		double[] to = rect("marker");
		action("finished");
		check(near(middle[0]-from[0],166) && near(to[0]-from[0],332) && near(from[1]-to[1],160), "rAF bounds " +
				Arrays.toString(from) + "/" + Arrays.toString(middle) + "/" + Arrays.toString(to));
		int x = (int) (middle[0]+12), y = (int) (middle[1]+12);
		check(playing.getRGB(x,y) == 0xfffda469 && first.getRGB(x,y) != playing.getRGB(x,y), "marker pixel");
		check(!page.dirty() && Double.isInfinite(page.nextWakeupMillis()), "idle scheduler");
		width = 540;
		frame("narrow", 720);
		check("none".equals(page.evaluate("getComputedStyle(document.querySelector('.plot')).display")), "media query");
		menu(721);
		keyboard();
		consecutiveClicks();
	}

	private void consecutiveClicks() {
		width = 960;
		page.advance(800);
		page.prepare(width,height,1);
		// Stage can receive an action and click again before another paint.
		// Rect queries would flush pending updates and hide a stale hit list.
		for (int[] point : new int[][]{{650,245},{730,300},{830,305}}) {
			page.move(point[0],point[1]);
			page.mouse(point[0],point[1],true);
			page.mouse(point[0],point[1],false);
		}
		action("duration:400");
		action("repeat:true");
		check(page.pollAction() == null, "unexpected action between frames");
	}

	private void checkClosed() {
		check("true".equals(page.evaluate("""
				(() => {
				    const menu = document.querySelector('#options')
				    const option = document.querySelector('#duration-400')
				    option.focus()
				    const r = option.getBoundingClientRect()
				    const hit = document.elementFromPoint(r.x + 4,r.y + 4)
				    return document.activeElement !== option && !menu.contains(hit) &&
				        menu.hasAttribute('inert') && menu.getAttribute('aria-hidden') === 'true' &&
				        getComputedStyle(option).visibility === 'hidden' &&
				        document.querySelector('#duration').getAttribute('aria-expanded') === 'false'
				})()""")), "closed menu intercepted input or remained visible");
	}

	private void focus(String id) {
		check(id.equals(page.evaluate("document.activeElement.id")), "focus expected " + id
				+ ", received " + page.evaluate("document.activeElement.id"));
	}

	private void press(String key, String expected) {
		check(page.handleKey(key,false,false), "unhandled " + key);
		page.prepare(width,height,1);
		focus(expected);
	}

	private void keyboard() {
		press("ArrowDown","duration-400");
		press("ArrowDown","duration-800");
		press("End","duration-1200");
		press("Home","duration-400");
		press("ArrowUp","duration-1200");
		press("Enter","duration");
		checkClosed();
		action("duration:1200");
		check("1200 ms".equals(page.evaluate("document.querySelector('.labels .value[aria-hidden=false]').textContent")),
				"selected label");
		press("ArrowUp","duration-1200");
		press("Escape","duration");
		checkClosed();
		check(!page.handleKey("Escape",false,false), "closed menu consumed Escape");
		press("ArrowDown","duration-400");
		press("Tab","repeat");
		checkClosed();
		press("Tab","play");
		press("Tab","duration");
		press("ArrowDown","duration-400");
		check(page.handleKey("Tab",true,false), "unhandled Shift+Tab");
		page.prepare(width,height,1);
		focus("play");
		checkClosed();
		press("Tab","duration");
		press("Enter","duration");
		aligned();
		page.mouse(2,2,true);
		page.mouse(2,2,false);
		page.prepare(width,height,1);
		checkClosed();
		check(page.pollAction() == null, "unexpected action after dismissal");
	}

	private void menu(double time) throws Exception {
		click("duration");
		frame("menu-" + width, time);
		aligned();
	}

	private void aligned() {
		check("true".equals(page.evaluate("""
				(() => {
				    const menu = document.querySelector('#options')
				    return !menu.hasAttribute('inert') && menu.getAttribute('aria-hidden') === 'false' &&
				        getComputedStyle(menu).visibility !== 'hidden' &&
				        document.querySelector('#duration').getAttribute('aria-expanded') === 'true'
				})()""")), "menu not open");
		var anchor = rect("duration");
		var menu = rect("options");
		check(near(anchor[0]+anchor[2],menu[0]+menu[2]) && near(anchor[1]+anchor[3]+8,menu[1]),
				"floating position " + Arrays.toString(anchor) + " vs " + Arrays.toString(menu));
	}

	private void action(String expected) {
		var action = page.pollAction();
		check(expected.equals(action), "expected " + expected + " got " + action);
	}

	private double[] rect(String id) {
		String result = page.evaluate("((r) => [r.x,r.y,r.width,r.height].join(','))(document.getElementById('" +
				id + "').getBoundingClientRect())");
		return Arrays.stream(result.split(",")).mapToDouble(Double::parseDouble).toArray();
	}

	private void click(String id) {
		var target = rect(id);
		float x = (float) (target[0] + target[2] / 2);
		float y = (float) (target[1] + target[3] / 2);
		page.mouse(x,y,true);
		page.mouse(x,y,false);
	}

	private BufferedImage frame(String label, double now) throws Exception {
		page.advance(now);
		page.prepare(width,height,1);
		GL43C.glViewport(0,0,width,height);
		GL43C.glClear(GL43C.GL_COLOR_BUFFER_BIT);
		page.draw(width,height,1);
		var image = new BufferedImage(width,height,BufferedImage.TYPE_INT_ARGB);
		var pixels = MemoryUtil.memAllocInt(width*height);
		try {
			GL43C.glReadPixels(0,0,width,height,GL43C.GL_BGRA,GL43C.GL_UNSIGNED_BYTE,pixels);
			for (int y = 0; y < height; y++) for (int x = 0; x < width; x++)
				image.setRGB(x,height-1-y,pixels.get(y*width+x));
			check(GL43C.glGetError() == 0, "GL error");
			ImageIO.write(image,"png",REPORT.resolve(label + ".png").toFile());
		} finally {
			MemoryUtil.memFree(pixels);
		}
		System.out.println(label + " draws=" + page.lastDrawCalls() + " bytes=" + page.lastUploadBytes());
		return image;
	}

	private static boolean near(double a, double b) { return Math.abs(a-b) <= 1.1; }
	private void check(boolean ok, String message) {
		if (!ok) throw new AssertionError(message + ", additional action=" + page.pollAction());
	}
}
