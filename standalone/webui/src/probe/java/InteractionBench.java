import java.util.Arrays;
import java.util.Locale;

import org.lwjgl.opengl.GL43C;

import dev.flywheelui.web.WebPage;

/** CPU latency of a complete Vue update, including input and GL submission. No swap or GPU wait. */
public final class InteractionBench {
	public static void main(String[] args) {
		try (var window = new ProbeWindow(false)) {
			for (int run = 1; run <= 2; run++) {
				long start = System.nanoTime();
				try (var page = WebPage.demo()) {
					long ready = System.nanoTime();
					page.draw(960, 540, 1);
					long paint = System.nanoTime();
					int warmup = 20;
					long[] times = new long[80];
					long bytes = 0;
					for (int i = 0; i < warmup + times.length; i++) {
						long before = System.nanoTime();
						page.mouse(745, 410, true);
						page.mouse(745, 410, false);
						if (!("count:" + (i + 1)).equals(page.pollAction()) || !page.dirty())
							throw new AssertionError("Incorrect dispatch at " + i);
						GL43C.glClear(GL43C.GL_COLOR_BUFFER_BIT);
						page.draw(960, 540, 1);
						if (page.dirty() || page.lastDrawCalls() != 1) throw new AssertionError("Invalid redraw");
						if (i >= warmup) {
							times[i - warmup] = System.nanoTime() - before;
							bytes += page.lastUploadBytes();
						}
					}
					Arrays.sort(times);
					System.out.printf(Locale.ROOT, "Open %d: init %.1f ms, first paint %.1f ms, "
							+ "click+draw CPU median %.3f ms, p95 %.3f ms, mean upload %d B%n",
							run, (ready - start) * 1e-6, (paint - ready) * 1e-6,
							(times[39] + times[40]) * .5e-6, times[75] * 1e-6, bytes / times.length);
				}
			}
		}
	}
}
