package dev.engine_room.flywheel.stage;

import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import dev.engine_room.flywheel.cef.CefRuntime;
import dev.engine_room.flywheel.cef.WebLayer;

/** V7 demo integration probe. Reconstruct the actual CEF paints using only the uploaded subrectangles. */
public final class LightSync {
	private static final int W = Stage.W, H = Stage.H;
	private final UiFrames inbox = new UiFrames();
	private final ByteBuffer image = ByteBuffer.allocate(W * H * 4);
	private final AtomicInteger paints = new AtomicInteger();
	private volatile int changed, checks;

	private void paint(WebLayer.Frame frame) {
		inbox.offer(frame);
		var patch = inbox.poll();
		if (patch == null) return;
		var full = frame.bgra().slice();
		int different = 0;
		for (int y = 385; y < 461; y++) {
			for (int x = 824; x < 900; x++) {
				int i = (y * W + x) * 4;
				if (image.getInt(i) != full.getInt(i)) different++;
			}
		}
		int stride = patch.width() * 4;
		for (int j = 0; j < patch.height(); j++)
			image.put(((patch.y()+j)*W+patch.x())*4,patch.pixels(),j*stride,stride);
		int mismatch = image.mismatch(full);
		if (mismatch != -1) throw new IllegalStateException("Incomplete upload at byte " + mismatch);
		checks++;
		if (different > 300) {
			changed = different;
			paints.incrementAndGet();
		}
	}

	public static void main(String[] args) throws Exception {
		var root = Path.of(args[0]).toRealPath();
		var cache = root.resolve("runtime-cache");
		var runtime = new CefRuntime(cache,root.resolve("windows_amd64.tar.gz"),true,List.of());
		var test = new LightSync();
		String page = StageProject.html(root.resolve("game.json"));
		try (var web = new WebLayer(runtime, cache.resolve("check-profile"), page, W, H, test::paint)) {
			var json = StageProject.JSON;
			web.present("{\"page\":\"story\",\"speaker\":\"Mare-io\",\"text\":\"Light test\",\"lighting\":"
					+ json.toJson(StageLight.SUN) + "}");
			for (int i = 0; i < 9; i++) {
				int count = test.paints.get();
				web.lighting(json.toJson(i % 2 == 0 ? StageLight.SUN : StageLight.DUSK));
				long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(i == 0 ? 60 : 4);
				while (test.paints.get() <= count) {
					web.tick();
					if (web.state() == WebLayer.State.FALLBACK || System.nanoTime() > end)
						throw new AssertionError("No PBR paint for change " + i + " " + web.diagnostic());
					Thread.sleep(4);
				}
				// Allow the first canvas composite and any DOM layout to settle before toggling again.
				for (int j=0;j<25;j++) { web.tick(); Thread.sleep(4); }
				System.out.println("Light " + i + " changed " + test.changed + " seal pixels");
			}
			System.out.println("LIGHT_SYNC_PASS fullFramesChecked=" + test.checks);
		}
	}
}
