import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

import javax.imageio.ImageIO;

import org.lwjgl.opengl.GL43C;
import org.lwjgl.system.MemoryUtil;

import dev.flywheelui.web.WebPage;

/** Optional real-framework test against desktopBundle's unchanged WebPage. */
public final class FrameworkProbe {
	private static final int HEIGHT = 540;
	private final String name;
	private final Path folder;
	private final WebPage page;
	private final boolean paint;
	private int width = 960;
	private double now;

	private FrameworkProbe(String name, Path folder, WebPage page, boolean paint) {
		this.name = name;
		this.folder = folder;
		this.page = page;
		this.paint = paint;
	}

	public static void main(String[] args) throws Exception {
		boolean paint = args.length == 1 && args[0].equals("--gl");
		if (args.length != 0 && !paint) throw new IllegalArgumentException("Optional flag --gl");
		try (var window = paint ? new ProbeWindow(false) : null) {
			for (String name : new String[]{"React", "Svelte"}) {
				var folder = Path.of("build", name.toLowerCase(Locale.ROOT));
				String html = Files.readString(folder.resolve("index.html"));
				try (var page = new WebPage(html)) {
					new FrameworkProbe(name, folder, page, paint).verify();
				}
			}
		} finally {
			WebPage.shutdown();
		}
	}

	private void verify() throws IOException {
		settle();
		expect("window.fixture.name", name);
		expect("window.fixture.mounts", "1");
		expect("window.fixture.subscribers", "1");
		expect("window.fixture.connected", "true");
		expect("window.fixture.observed.join(',')", "0");
		expect("document.getElementById('count').textContent", "0");
		expect("document.getElementById('note') === null", "true");
		capture("mounted");

		click(1);
		var wide = geometry();
		capture("open");
		width = 640;
		settle();
		var small = geometry();
		check(Math.abs(wide.x - 324) < .01 && Math.abs(small.x - 164) < .01, "anchor did not track the viewport");
		click(2);
		expect("window.fixture.stable", "true");
		expect("window.fixture.observed.join(',')", "0,1,2");
		capture("narrow");

		dispose(1);
		page.present("{\"count\":3}");
		settle();
		expect("window.fixture.observed.join(',')", "0,1,2");
		expect("window.fixture.subscribers", "0");
		check(page.pollAction() == null, "host update echoed a click");
		page.evaluate("window.fixture.mount()");
		settle();
		expect("window.fixture.mounts", "2");
		expect("window.fixture.subscribers", "1");
		expect("window.fixture.replaced", "true");
		expect("document.getElementById('count').textContent", "3");
		width = 960;
		settle();
		click(4);
		expect("window.fixture.clicks", "3");
		expect("window.fixture.stable", "true");
		expect("window.fixture.observed.join(',')", "0,1,2,3,4");
		expect("document.activeElement.id", "anchor");
		page.key("Enter");
		settle();
		check((name + "/anchor/anchor").equals(page.pollAction()), "keyboard activation");
		check(page.pollAction() == null, "duplicate keyboard activation");
		expect("window.fixture.clicks", "4");
		expect("window.fixture.observed.join(',')", "0,1,2,3,4,5");
		expect("document.getElementById('count').textContent", "5");
		geometry();
		capture("remounted");
		dispose(2);
		System.out.printf("PASS %s 0,1,2 → detached → 3,4,5, anchor x %.1f → %.1f, 3 clicks, Enter, 2 cleanups%s%n",
				name, wide.x, small.x, paint ? ", GL verified" : "");
	}

	private void settle() {
		// Drive the page's virtual timers, MessageChannel and animation frames.
		// Layout precedes callbacks that measure a newly resized viewport.
		for (int frame = 0; frame < 5; frame++) {
			page.prepare(width, HEIGHT, 1);
			page.advance(now += 16);
		}
		page.prepare(width, HEIGHT, 1);
	}

	private void click(int expectedCount) {
		var label = box("label");
		float x = (float) (label.x + label.w / 2);
		float y = (float) (label.y + label.h / 2);
		expect("document.elementFromPoint(" + x + "," + y + ").id", "label");
		page.mouse(x, y, true);
		page.mouse(x, y, false);
		settle();
		String action = page.pollAction();
		check((name + "/label/anchor").equals(action), "unexpected delegated event " + action);
		check(page.pollAction() == null, "duplicate click");
		expect("document.getElementById('count').textContent", Integer.toString(expectedCount));
		expect("document.getElementById('note').textContent.trim()", "Stored value · " + expectedCount);
	}

	private void dispose(int count) {
		page.evaluate("window.fixture.dispose()");
		settle();
		expect("document.getElementById('app').childElementCount", "0");
		expect("window.fixture.connected", "false");
		expect("document.activeElement?.id === 'anchor'", "false");
		expect("window.fixture.cleanups", Integer.toString(count));
		expect("window.fixture.subscribers", "0");
		page.evaluate("window.fixture.detachedClick()");
		settle();
		check(page.pollAction() == null, "detached button still sent an action");
	}

	private record Box(double x, double y, double w, double h) {}

	private Box box(String id) {
		String value = page.evaluate("""
				(() => {
				    const r = document.getElementById('%s').getBoundingClientRect();
				    return [r.x, r.y, r.width, r.height].join(',');
				})()
				""".formatted(id));
		String[] p = value.split(",");
		return new Box(Double.parseDouble(p[0]), Double.parseDouble(p[1]),
				Double.parseDouble(p[2]), Double.parseDouble(p[3]));
	}

	private Box geometry() {
		var anchor = box("anchor");
		var note = box("note");
		check(anchor.w == 312 && anchor.h == 56, "unexpected anchor " + anchor);
		check(Math.abs(note.x - anchor.x) < .01 && Math.abs(note.y - anchor.y - anchor.h - 8) < .01 &&
				note.w == anchor.w && note.h == 40, "incorrect popup " + note + " relative to " + anchor);
		return anchor;
	}

	private void expect(String expr, String expected) {
		String actual = page.evaluate(expr);
		check(expected.equals(actual), expr + " expected " + expected + " got " + actual);
	}

	private void check(boolean ok, String message) {
		if (!ok) throw new AssertionError(name + " " + message);
	}

	private void capture(String state) throws IOException {
		if (!paint) return;
		GL43C.glViewport(0, 0, width, HEIGHT);
		GL43C.glClearColor(1, 1, 1, 1);
		GL43C.glClear(GL43C.GL_COLOR_BUFFER_BIT);
		page.draw(width, HEIGHT, 1);
		var pixels = MemoryUtil.memAllocInt(width * HEIGHT);
		try {
			GL43C.glReadPixels(0, 0, width, HEIGHT, GL43C.GL_BGRA, GL43C.GL_UNSIGNED_BYTE, pixels);
			check(GL43C.glGetError() == GL43C.GL_NO_ERROR, "OpenGL readback failed");
			var image = new BufferedImage(width, HEIGHT, BufferedImage.TYPE_INT_ARGB);
			for (int y = 0; y < HEIGHT; y++)
				for (int x = 0; x < width; x++) image.setRGB(x, HEIGHT - 1 - y, pixels.get(y * width + x));
			ImageIO.write(image, "png", folder.resolve(state + ".png").toFile());
			check(image.getRGB(8, 8) == 0xffe9ede6, "incorrect backdrop");
			if (!state.equals("mounted")) {
				Box note = box("note");
				int rgb = image.getRGB((int) note.x + 20, (int) note.y + 20);
				check(rgb == (name.equals("React") ? 0xff75e9df : 0xffffad77), "incorrect popup tint");
			}
		} finally {
			MemoryUtil.memFree(pixels);
		}
	}
}
