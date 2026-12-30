package dev.engine_room.flywheel.webui;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;

import javax.imageio.ImageIO;

import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL43C;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.mojang.blaze3d.opengl.GlTexture;
import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.neoforged.fml.ModList;

/** Only the automatic runs perform GL readback or synthesize screen input. */
final class WebUiProbe {
	private static final Logger LOG = LoggerFactory.getLogger(WebUiProbe.class);
	private static final int COLOR_X = 670;
	private static final int CLICK_X = 745;
	private static final int BUTTON_Y = 410;
	private static final List<String> EXPECTED = List.of("count:1", "count:2", "count:3", "count:1");
	private final Path report;
	private final Runnable reopen;
	private final boolean compat;
	private final List<String> actions = new ArrayList<>();
	private final List<Integer> colors = new ArrayList<>();
	private final List<Integer> drawCalls = new ArrayList<>();
	private final List<Long> uploadBytes = new ArrayList<>();
	private final List<Long> drawMicros = new ArrayList<>();
	private final List<Long> closeMicros = new ArrayList<>();
	private final List<Long> inputMillis = new ArrayList<>();
	private final List<String> sizes = new ArrayList<>();
	private List<Integer> state;
	private long drawStart, inputStart;
	private int priorPaints, released, originalWidth, resizeTicks, loadingFrames, pendingTicks, pendingFrames;
	private Step step = Step.INITIAL;

	private enum Step {
		INITIAL, IDLE, FIRST_CLICK, SECOND_CLICK, ENTER, REOPEN, REQUEST_RESIZE, RESIZE, FINAL_CLICK
	}

	static WebUiProbe fromProperties(Runnable reopen) {
		String report = System.getProperty("flywheel.webui.report");
		return report == null ? null : new WebUiProbe(Path.of(report), reopen);
	}

	private WebUiProbe(Path report, Runnable reopen) {
		this.report = report;
		this.reopen = reopen;
		compat = Boolean.getBoolean("flywheel.webui.compat");
		for (String mod : List.of("sodium", "iris")) {
			check(ModList.get().isLoaded(mod) == compat, "Unexpected mod list for " + mod);
		}
	}

	void beforeDraw() {
		checkError("before Web UI");
		state = snapshot();
		drawStart = System.nanoTime();
	}

	void afterLoadingFrame(WebUiScreen screen) {
		if (++loadingFrames != 1) return;
		Minecraft client = Minecraft.getInstance();
		closeScreen(client, screen);
		check(released == 0, "A loading screen should not allocate a page texture");
		reopen.run();
		check(client.screen instanceof WebUiScreen && client.screen != screen, "Could not reopen after cancellation");
		LOG.info("Cancelled the first page during asynchronous loading and reopened");
	}

	void tick() {
		check(++pendingTicks < 1200, "No progress for 1200 client ticks at " + step);
		// Minecraft clears Window.isResized before polling events each frame. Issue the
		// resize during a tick so synchronous GLFW callbacks reach the next extraction.
		if (step == Step.REQUEST_RESIZE) {
			step = Step.RESIZE;
			Minecraft.getInstance().getWindow().setWindowed(originalWidth == 997 ? 1031 : 997, 673);
		} else if (step == Step.RESIZE) {
			check(++resizeTicks < 100, "No framebuffer resize after 100 client ticks");
		}
	}

	void afterDraw(BundledPage page, int width, int height, float scale) {
		drawMicros.add((System.nanoTime() - drawStart) / 1000L);
		check(state.equals(snapshot()), "Web UI changed Minecraft render pass bindings or raster state");
		check(page.drawCalls() > 0 && page.uploadBytes() > 0, "No page geometry submitted");
		String size = width + "x" + height;
		if (sizes.isEmpty() || !sizes.getLast().equals(size)) sizes.add(size);
		check(pixel(2, 2, height) == 0, "Transparent margin overwritten");
		int button = pixel((int) (COLOR_X * scale), (int) (BUTTON_Y * scale), height);
		check((button >>> 24) == 255 && (button & 0xffffff) != 0, "Missing opaque button");
		colors.add(button);
		drawCalls.add(page.drawCalls());
		uploadBytes.add(page.uploadBytes());
		checkError("after Web UI");
		LOG.info("Web UI {} drew {} at scale {}, draw calls={}, uploaded bytes={}",
				step, size, scale, page.drawCalls(), page.uploadBytes());
	}

	void action(String action) {
		actions.add(action);
	}

	void waitingForUpdate() {
		pendingFrames++;
	}

	void released(GlTexture texture) {
		check(texture.isClosed() && !GL43C.glIsTexture(texture.glId()), "Page texture survived screen close");
		released++;
	}

	void afterRender(WebUiScreen screen, int left, int top, float scale) {
		Minecraft client = Minecraft.getInstance();
		var target = client.getMainRenderTarget();
		if (step == Step.REQUEST_RESIZE || (step == Step.RESIZE && target.width == originalWidth)) return;
		pendingTicks = 0;
		int count = switch (step) {
			case INITIAL, IDLE -> 0;
			case FIRST_CLICK -> 1;
			case SECOND_CLICK -> 2;
			case ENTER, REOPEN, REQUEST_RESIZE, RESIZE -> 3;
			case FINAL_CLICK -> 4;
		};
		check(actions.equals(EXPECTED.subList(0, count)), "Unexpected actions at " + step + " " + actions);
		if (inputStart != 0) {
			inputMillis.add((System.nanoTime() - inputStart) / 1_000_000L);
			inputStart = 0;
		}
		int x = left + (int) (COLOR_X * scale);
		int y = top + (int) (BUTTON_Y * scale);
		var encoder = RenderSystem.getDevice().createCommandEncoder();
		int actual;
		try (var pass = encoder.createRenderPass(() -> "Verify Web UI", target.getColorTextureView(), OptionalInt.empty())) {
			actual = pixel(x, y, target.height);
			if (step == Step.INITIAL) writeFrame(target.width, target.height, ".png");
			if (step == Step.RESIZE) writeFrame(target.width, target.height, "-resized.png");
		}
		checkError("Minecraft composite");
		int expected = colors.getLast();
		for (int shift = 0; shift <= 16; shift += 8) {
			check(Math.abs((actual >> shift & 255) - (expected >> shift & 255)) <= 2,
					"Wrong composite color, expected %08x but got %08x".formatted(expected, actual));
		}

		// Input and resize can publish intermediate frames. Compare the final one with
		// the last settled frame, allowing no additional draws during the idle test.
		check(step == Step.IDLE ? colors.size() == priorPaints : colors.size() > priorPaints, "Unexpected paint count at " + step);
		switch (step) {
			case FIRST_CLICK, SECOND_CLICK, ENTER, FINAL_CLICK ->
					check(!colors.getLast().equals(colors.get(priorPaints - 1)), "No pixel change at " + step);
			case REOPEN, RESIZE -> check(colors.getLast().equals(colors.getFirst()), "Wrong initial color at " + step);
			default -> { }
		}
		priorPaints = colors.size();

		switch (step) {
			case INITIAL -> step = Step.IDLE;
			case IDLE, FIRST_CLICK, RESIZE -> {
				if (step == Step.RESIZE) check(sizes.size() == 2, "Page target did not resize");
				double clickX = (left + (double) CLICK_X * scale) * screen.width / target.width;
				double clickY = (top + (double) BUTTON_Y * scale) * screen.height / target.height;
				var click = new MouseButtonEvent(clickX, clickY, new MouseButtonInfo(GLFW.GLFW_MOUSE_BUTTON_LEFT, 0));
				inputStart = System.nanoTime();
				check(screen.mouseClicked(click, false) && screen.mouseReleased(click), "Screen rejected mouse input");
				if (step == Step.IDLE) step = Step.FIRST_CLICK;
				else if (step == Step.FIRST_CLICK) step = Step.SECOND_CLICK;
				else step = Step.FINAL_CLICK;
			}
			case SECOND_CLICK -> {
				inputStart = System.nanoTime();
				check(screen.keyPressed(new KeyEvent(GLFW.GLFW_KEY_ENTER, 0, 0)), "Screen rejected Enter");
				step = Step.ENTER;
			}
			case ENTER -> {
				closeScreen(client, screen);
				reopen.run();
				check(client.screen instanceof WebUiScreen && client.screen != screen, "Could not reopen screen");
				step = Step.REOPEN;
			}
			case REOPEN -> {
				originalWidth = target.width;
				step = Step.REQUEST_RESIZE;
			}
			case FINAL_CLICK -> {
				closeScreen(client, screen);
				check(loadingFrames > 0, "No loading frame reached the screen");
				check(released == 2, "Both page textures must be released");
				writeReport();
				client.stop();
			}
		}
	}

	private void closeScreen(Minecraft client, WebUiScreen screen) {
		long start = System.nanoTime();
		check(screen.keyPressed(new KeyEvent(GLFW.GLFW_KEY_ESCAPE, 0, 0)) && client.screen != screen, "Esc did not exit");
		closeMicros.add((System.nanoTime() - start) / 1000L);
		checkError("screen close");
	}

	private void writeReport() {
		String result = "PASS Web UI, Sodium+Iris=" + compat + ", GPU=" + GL43C.glGetString(GL43C.GL_RENDERER)
				+ ", GL=" + GL43C.glGetString(GL43C.GL_VERSION) + ", actions=" + actions
				+ ", colors=" + colors.stream().map(c -> "%08x".formatted(c)).toList()
				+ ", targets=" + sizes + ", loading frames=" + loadingFrames + ", cancelled=1, released=" + released
				+ ", pending frames=" + pendingFrames + ", draws=" + drawCalls + ", uploaded bytes=" + uploadBytes
				+ ", CPU draw us=" + drawMicros + ", Esc us=" + closeMicros + ", input to settled frame ms=" + inputMillis;
		try {
			Files.createDirectories(report.getParent());
			Files.writeString(report, result + "\n");
		} catch (IOException error) {
			throw new UncheckedIOException(error);
		}
		LOG.info(result);
	}

	private void writeFrame(int width, int height, String suffix) {
		var pixels = MemoryUtil.memAllocInt(Math.multiplyExact(width, height));
		int alignment = GL43C.glGetInteger(GL43C.GL_PACK_ALIGNMENT);
		int rowLength = GL43C.glGetInteger(GL43C.GL_PACK_ROW_LENGTH);
		try {
			GL43C.glPixelStorei(GL43C.GL_PACK_ALIGNMENT, 4);
			GL43C.glPixelStorei(GL43C.GL_PACK_ROW_LENGTH, 0);
			GL43C.glReadPixels(0, 0, width, height, GL43C.GL_BGRA, GL43C.GL_UNSIGNED_INT_8_8_8_8_REV, pixels);
			var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
			int[] data = ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
			for (int y = 0; y < height; y++) {
				pixels.get((height - 1 - y) * width, data, y * width, width);
			}
			Files.createDirectories(report.getParent());
			Path png = report.resolveSibling(report.getFileName().toString().replace(".txt", suffix));
			check(ImageIO.write(image, "png", png.toFile()), "PNG writer missing");
		} catch (IOException error) {
			throw new UncheckedIOException(error);
		} finally {
			GL43C.glPixelStorei(GL43C.GL_PACK_ROW_LENGTH, rowLength);
			GL43C.glPixelStorei(GL43C.GL_PACK_ALIGNMENT, alignment);
			MemoryUtil.memFree(pixels);
		}
	}

	private static List<Integer> snapshot() {
		var values = new ArrayList<Integer>();
		for (int key : new int[] {
				GL43C.GL_CURRENT_PROGRAM, GL43C.GL_VERTEX_ARRAY_BINDING, GL43C.GL_ARRAY_BUFFER_BINDING,
				GL43C.GL_DRAW_FRAMEBUFFER_BINDING, GL43C.GL_READ_FRAMEBUFFER_BINDING, GL43C.GL_BLEND,
				GL43C.GL_BLEND_EQUATION_RGB, GL43C.GL_BLEND_EQUATION_ALPHA, GL43C.GL_BLEND_SRC_RGB,
				GL43C.GL_BLEND_DST_RGB, GL43C.GL_BLEND_SRC_ALPHA, GL43C.GL_BLEND_DST_ALPHA,
				GL43C.GL_DEPTH_TEST, GL43C.GL_DEPTH_WRITEMASK, GL43C.GL_CULL_FACE, GL43C.GL_SCISSOR_TEST,
				GL43C.GL_ACTIVE_TEXTURE, GL43C.GL_TEXTURE_BINDING_2D, GL43C.GL_SAMPLER_BINDING,
				GL43C.GL_PIXEL_UNPACK_BUFFER_BINDING, GL43C.GL_UNPACK_ALIGNMENT, GL43C.GL_UNPACK_ROW_LENGTH,
				GL43C.GL_UNPACK_SKIP_PIXELS, GL43C.GL_UNPACK_SKIP_ROWS
		}) values.add(GL43C.glGetInteger(key));
		int[] viewport = new int[4];
		GL43C.glGetIntegerv(GL43C.GL_VIEWPORT, viewport);
		for (int value : viewport) values.add(value);
		return values;
	}

	private static int pixel(int x, int y, int height) {
		check(GL43C.glGetInteger(GL43C.GL_PIXEL_PACK_BUFFER_BINDING) == 0
				&& GL43C.glGetInteger(GL43C.GL_PACK_SKIP_ROWS) == 0
				&& GL43C.glGetInteger(GL43C.GL_PACK_SKIP_PIXELS) == 0, "Unexpected host readback configuration");
		try (var stack = MemoryStack.stackPush()) {
			var bytes = stack.malloc(4);
			GL43C.glReadPixels(x, height - 1 - y, 1, 1, GL43C.GL_RGBA, GL43C.GL_UNSIGNED_BYTE, bytes);
			return bytes.get(3) << 24 | (bytes.get(0) & 255) << 16 | (bytes.get(1) & 255) << 8 | bytes.get(2) & 255;
		}
	}

	private static void checkError(String stage) {
		int error = GL43C.glGetError();
		check(error == GL43C.GL_NO_ERROR, stage + " GL error 0x" + Integer.toHexString(error));
	}

	private static void check(boolean pass, String message) {
		if (!pass) throw new AssertionError(message);
	}
}
