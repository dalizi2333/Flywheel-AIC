package dev.engine_room.flywheel.webui;

import dev.engine_room.flywheel.api.gui.BundledPage;

import java.nio.file.Files;
import java.nio.file.Path;

import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL33C;

/** Independent client. Only the host's LWJGL is on its class path. */
public final class Consumer {
	private static final int W = 480, H = 270;

	public static void main(String[] args) throws Exception {
		if (!GLFW.glfwInit()) throw new IllegalStateException("GLFW");
		GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_FALSE);
		long window = GLFW.glfwCreateWindow(W * 2, H * 2, "Client", 0, 0);
		if (window == 0) throw new IllegalStateException("Window");
		GLFW.glfwMakeContextCurrent(window);
		GL.createCapabilities();
		System.setProperty("flywheel.webui.bundle", Path.of("lib").toAbsolutePath().toString());
		try {
			var bundle = BundledPage.runtime();
			String html = Files.readString(Path.of("panel.html"));
			bundle.loadHtml(html, W, H, 2).abandon();
			for (int i = 0; i < 2; i++) {
				var load = bundle.loadHtml(html, W, H, 2);
				long deadline = System.nanoTime() + 60_000_000_000L;
				BundledPage next;
				while ((next = load.poll()) == null) waitForWorker(deadline);
				try (var page = next) {
					frame(page, deadline, false);
					page.present("{\"enabled\":true}");
					frame(page, deadline, true);
					page.mouse(61, 30, true);
					page.mouse(61, 30, false);
					frame(page, deadline, true);
					if (!"disable".equals(page.pollAction()) || page.pollAction() != null)
						throw new AssertionError("Expected exactly one disable request");
					page.present("{\"enabled\":false}");
					frame(page, deadline, false);
				}
			}
			System.out.println("PASS isolated GUI SDK / cancel, reopen, Vue state, action, host ack, 2x pixel");
		} finally {
			BundledPage.shutdown();
			GL.setCapabilities(null);
			GLFW.glfwDestroyWindow(window);
			GLFW.glfwTerminate();
		}
	}

	private static void waitForWorker(long deadline) throws InterruptedException {
		if (System.nanoTime() > deadline) throw new AssertionError("Timed out");
		Thread.sleep(2);
	}

	private static void frame(BundledPage page, long deadline, boolean enabled) throws InterruptedException {
		do {
			if (page.dirty()) {
				GL33C.glClear(GL33C.GL_COLOR_BUFFER_BIT);
				page.draw(W, H, 2);
			}
			waitForWorker(deadline);
		} while (!page.settled());
		var color = java.nio.ByteBuffer.allocateDirect(4);
		GL33C.glReadPixels(40, H * 2 - 40, 1, 1, GL33C.GL_RGBA, GL33C.GL_UNSIGNED_BYTE, color);
		int contrast = (color.get(1) & 255) - (color.get(0) & 255);
		if ((enabled ? contrast : -contrast) < 20 || GL33C.glGetError() != 0)
			throw new AssertionError("Wrong panel pixel, green - red = " + contrast);
	}
}
