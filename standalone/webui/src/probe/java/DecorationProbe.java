import java.nio.ByteBuffer;

import org.lwjgl.opengl.GL33C;

import dev.flywheelui.web.WebPage;

public final class DecorationProbe {
	private static final ByteBuffer RGBA = ByteBuffer.allocateDirect(4);

	public static void main(String[] args) {
		try (var window = new ProbeWindow(false); var page = new WebPage("""
				<html><head><style>
				body {margin:0}
				div {position:absolute;left:40px;top:40px;width:200px;height:80px;border-radius:12px;
				     background:linear-gradient(to right, red, lime 50%, blue);
				     box-shadow:12px 10px 6px 0px #ff0000}
				#cut {top:170px;background:transparent;box-shadow:10px 0px 0px blue}
				#big {top:300px;width:3000px;background-image:linear-gradient(90deg, red, blue)}
				</style></head><body><div id="test"></div><div id="cut"></div><div id="big"></div></body></html>
				""")) {
			draw(page);
			assertChannel(54, 80, 0, 190, 255);
			assertChannel(140, 80, 1, 220, 255);
			assertChannel(225, 80, 2, 190, 255);
			assertChannel(245, 80, 0, 150, 255);
			assertChannel(253, 80, 0, 1, 180);
			assertChannel(120, 205, 2, 0, 0);
			assertChannel(245, 205, 2, 240, 255);
			assertChannel(790, 350, 0, 165, 220);
			long cold = page.lastUploadBytes();
			draw(page);
			if (page.lastUploadBytes() >= cold) throw new AssertionError("No atlas reuse");
			page.evaluate("document.querySelector('#test').style.background = 'black'");
			draw(page);
			assertChannel(140, 80, 1, 0, 0);
			System.out.println("PASS CSS linear gradients, oversized tile, shadow blur, knockout, reset and atlas reuse");
		} finally {
			WebPage.shutdown();
		}
	}

	private static void draw(WebPage page) {
		GL33C.glClearColor(0, 0, 0, 0);
		GL33C.glClear(GL33C.GL_COLOR_BUFFER_BIT);
		page.draw(960, 540, 1);
		if (GL33C.glGetError() != 0) throw new AssertionError("GL error");
	}

	private static void assertChannel(int x, int y, int channel, int min, int max) {
		GL33C.glReadPixels(x, 539 - y, 1, 1, GL33C.GL_RGBA, GL33C.GL_UNSIGNED_BYTE, RGBA);
		int value = RGBA.get(channel) & 255;
		if (value < min || value > max) throw new AssertionError(x + "," + y + " channel " + channel + " = " + value);
	}
}
