package dev.engine_room.flywheel.webui;

import dev.engine_room.flywheel.api.gui.BundledPage;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.OptionalInt;
import java.util.function.Consumer;

import org.lwjgl.opengl.GL43C;
import org.lwjgl.system.MemoryUtil;

import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.Minecraft;

import static dev.engine_room.flywheel.webui.WebUiProbe.check;

/** Validate the compiled SFC on the real composited Minecraft surface. No JS inspection. */
final class MotionProbe {
	private static final List<String> EXPECTED = List.of("duration:1200", "repeat:true", "repeat:false", "play", "finished");
	private final Path csv;
	private final Consumer<String> capture;
	private final List<String> actions = new ArrayList<>();
	private final List<Point> markers = new ArrayList<>();
	private final List<Double> knobs = new ArrayList<>();
	private Step step = Step.OPEN;
	private boolean painted, playingFrame;
	private String sourceSha256;
	private double maxCurveError;
	private int paints;

	private enum Step { OPEN, MENU, SELECT, ON, OFF, PLAY }
	private record Point(double x, double y) {}

	MotionProbe(Path report, Consumer<String> capture) {
		this.csv = report.resolveSibling(report.getFileName().toString().replace(".txt", "-motion.csv"));
		this.capture = capture;
	}

	void action(String action) {
		actions.add(action);
		check(actions.size() <= EXPECTED.size() && EXPECTED.get(actions.size() - 1).equals(action),
				"Unexpected Motion Lab action " + actions);
	}

	void draw(BundledPage page) {
		if (paints == 0) {
			sourceSha256 = page.sourceSha256();
			check(sourceSha256 != null, "Missing source fingerprint");
		}
		painted = true;
		paints++;
	}

	boolean present(WebUiProbe.View view, boolean settled) {
		if (painted) {
			painted = false;
			if (step == Step.ON || step == Step.OFF) {
				var knob = center(view, 815, 301, 46, 8, 0xffffffff);
				knobs.add(knob.x);
			}
			if (step == Step.PLAY && actions.size() >= 4) {
				var marker = center(view, 103, 158, 380, 212, 0xfffda469);
				// A press can be presented separately before playback restarts at the left endpoint.
				if (!markers.isEmpty() || marker.x < 200) {
					if (!markers.isEmpty()) check(marker.x >= markers.getLast().x - 1, "Marker moved backwards " + marker);
					// MotionLab.vue uses smoothstep along the SVG cubic. Compare
					// against physical pixel centers, allowing for edge rasterization.
					double progress = (marker.x - 126) / 332;
					double y = 344 - 160 * progress * progress * (3 - 2 * progress);
					maxCurveError = Math.max(maxCurveError, Math.abs(marker.y - y));
					check(maxCurveError < 2, "Marker departed the cubic " + marker);
					markers.add(marker);
					if (!playingFrame && marker.x >= 225 && marker.x <= 380) {
						capture.accept("-playing.png");
						playingFrame = true;
					}
				}
			}
		}
		if (!settled) return false;
		check(!actions.isEmpty() || step.ordinal() < Step.SELECT.ordinal(), "Missing duration selection");
		switch (step) {
			case OPEN -> {
				check(view.color(258, 288) == 0xfffda469, "Missing initial motion marker");
				capture.accept(".png");
				step = Step.MENU;
				view.click(710, 242);
			}
			case MENU -> {
				check(view.color(760, 310) == 0xffffffff && view.color(770, 340) == 0xffdbf2e3, "Duration popup misplaced");
				capture.accept("-menu.png");
				step = Step.SELECT;
				view.click(738, 378);
			}
			case SELECT -> {
				check(actions.size() == 1 && view.color(826, 305) == 0xffffffff, "Initial switch");
				step = Step.ON;
				view.click(838, 305);
			}
			case ON -> {
				check(actions.size() == 2 && view.color(848, 305) == 0xffffffff && view.color(826, 305) == 0xff267659, "Switch on");
				capture.accept("-switch.png");
				step = Step.OFF;
				view.click(838, 305);
			}
			case OFF -> {
				check(actions.size() == 3 && view.color(826, 305) == 0xffffffff, "Switch off");
				check(knobs.stream().anyMatch(x -> x > 830 && x < 846), "No intermediate CSS transform " + knobs);
				step = Step.PLAY;
				view.click(710, 388);
			}
			case PLAY -> {
				check(actions.equals(EXPECTED), "Incomplete playback " + actions);
				check(playingFrame && markers.size() >= 3, "No intermediate rAF marker " + markers);
				var first = markers.getFirst();
				var last = markers.getLast();
				check(first.x < 160 && first.y > 330 && Math.abs(last.x - 458) < 2 && Math.abs(last.y - 184) < 2,
						"Wrong marker trajectory " + first + " -> " + last);
				capture.accept("-finished.png");
				write();
				return true;
			}
		}
		return false;
	}

	/** Sample only the plot or the knob's center strip. Convert pixel centers back to logical page units. */
	private Point center(WebUiProbe.View view, int left, int top, int width, int height, int argb) {
		var target = Minecraft.getInstance().getMainRenderTarget();
		var encoder = RenderSystem.getDevice().createCommandEncoder();
		float scale = view.scale();
		int x = (int) (left * scale), y = (int) (top * scale);
		int w = Math.round(width * scale), h = Math.round(height * scale);
		var pixels = MemoryUtil.memAllocInt(w * h);
		try (var pass = encoder.createRenderPass(() -> "Verify motion", target.getColorTextureView(), OptionalInt.empty())) {
			check(GL43C.glGetInteger(GL43C.GL_PIXEL_PACK_BUFFER_BINDING) == 0
					&& GL43C.glGetInteger(GL43C.GL_PACK_SKIP_PIXELS) == 0 && GL43C.glGetInteger(GL43C.GL_PACK_SKIP_ROWS) == 0,
					"Unexpected host pixel buffer");
			int alignment = GL43C.glGetInteger(GL43C.GL_PACK_ALIGNMENT);
			int row = GL43C.glGetInteger(GL43C.GL_PACK_ROW_LENGTH);
			try {
				GL43C.glPixelStorei(GL43C.GL_PACK_ALIGNMENT, 4);
				GL43C.glPixelStorei(GL43C.GL_PACK_ROW_LENGTH, 0);
				GL43C.glReadPixels(view.left() + x, target.height - view.top() - y - h,
						w, h, GL43C.GL_BGRA, GL43C.GL_UNSIGNED_INT_8_8_8_8_REV, pixels);
			} finally {
				GL43C.glPixelStorei(GL43C.GL_PACK_ROW_LENGTH, row);
				GL43C.glPixelStorei(GL43C.GL_PACK_ALIGNMENT, alignment);
			}
			WebUiProbe.checkError("Motion Lab readback");
			long sx = 0, sy = 0;
			int count = 0;
			for (int i = 0; i < w * h; i++) {
				if (pixels.get(i) != argb) continue;
				sx += x + i % w;
				sy += y + h - 1 - i / w;
				count++;
			}
			check(count > 12, "Missing object in " + step + " frame " + paints);
			return new Point(((double) sx / count + .5) / scale, ((double) sy / count + .5) / scale);
		} finally {
			MemoryUtil.memFree(pixels);
		}
	}

	private void write() {
		var out = new StringBuilder("element,sample,x,y\n");
		for (int i = 0; i < knobs.size(); i++) out.append(String.format(Locale.ROOT, "knob,%d,%.2f,\n", i + 1, knobs.get(i)));
		for (int i = 0; i < markers.size(); i++) {
			var point = markers.get(i);
			out.append(String.format(Locale.ROOT, "marker,%d,%.2f,%.2f\n", i + 1, point.x, point.y));
		}
		try {
			Files.writeString(csv, out);
		} catch (IOException error) {
			throw new UncheckedIOException(error);
		}
	}

	String summary() {
		return "\nPASS Motion Lab, actions=" + actions + ", paints=" + paints + ", knob positions=" + knobs.size()
				+ ", marker positions=" + markers.size() + ", max curve error px=" + String.format(Locale.ROOT, "%.3f", maxCurveError)
				+ ", CSV=" + csv.getFileName()
				+ "\nMotionLab.html SHA256=" + sourceSha256;
	}
}
