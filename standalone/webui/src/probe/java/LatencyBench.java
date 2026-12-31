import java.io.PrintWriter;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.lwjgl.opengl.GL43C;

import com.sun.management.ThreadMXBean;

import dev.flywheelui.web.PageTrace;
import dev.flywheelui.web.WebPage;

/** Wall clock timings. No capture, driver synchronization or logging in timed samples. */
public final class LatencyBench {
	private static final ThreadMXBean ALLOC = ManagementFactory.getPlatformMXBean(ThreadMXBean.class);
	private static final int WIDTH = 960, HEIGHT = 540;
	private static final int WARM = 20;
	private final PrintWriter out;
	private final boolean gpu;

	private LatencyBench(PrintWriter out, boolean gpu) {
		this.out = out;
		this.gpu = gpu;
	}

	public static void main(String[] args) throws Exception {
		System.setProperty("flywheelui.profile", "true");
		Locale.setDefault(Locale.ROOT);
		String mode = args.length == 0 ? "cpu" : args[0];
		Path path = Path.of("build/reports/latency", args.length < 2 ? mode + ".csv" : args[1]);
		Files.createDirectories(path.getParent());
		int samples = args.length < 3 ? 120 : Integer.parseInt(args[2]);
		if (samples < 1 || samples > 5000) throw new IllegalArgumentException("Expected 1..5000 samples");
		boolean gpu = mode.equals("gl");
		if (!gpu && !mode.equals("cpu")) throw new IllegalArgumentException("Expected cpu or gl");
		try (var window = gpu ? new ProbeWindow(false) : null; var writer = new PrintWriter(Files.newBufferedWriter(path))) {
			writer.println("open,case,index,total_ns,allocated_B,event_ns,checkpoint_ns,style_ns,layout_ns,emit_ns,paint_bridge_ns,measure_ns,raster_ns,submit_ns,commands,measures,layouts,visits,painted,passes,draws,upload_B,vue_ns,text_raster_ns,svg_raster_ns,callbacks_ns");
			var bench = new LatencyBench(writer, gpu);
			int warmClicks = args.length < 4 ? 0 : Integer.parseInt(args[3]);
			try {
				if (warmClicks > 0) warm(warmClicks);
				String fixture = args.length > 4 ? args[4] : "shape";
				if (fixture.equals("component")) {
					String html = Files.readString(Path.of(args.length > 5 ? args[5] : "src/desktop/MotionLab.html"));
					for (int run = 1; run <= 2; run++) bench.component(run, samples, html);
				} else {
					if (!fixture.equals("motion") && !fixture.equals("shape"))
						throw new IllegalArgumentException("Expected shape, motion or component");
					for (int run = 1; run <= 2; run++) bench.exercise(run, samples);
					if (fixture.equals("motion")) bench.motion(samples);
				}
			} finally {
				WebPage.shutdown();
			}
			if (writer.checkError()) throw new IllegalStateException("Failed to write " + path);
		}
		System.out.println("PASS " + path);
	}

	private static void warm(int clicks) throws Exception {
		var memory = ManagementFactory.getMemoryMXBean();
		long before = memory.getHeapMemoryUsage().getUsed();
		long start = System.nanoTime();
		try (var worker = Executors.newSingleThreadExecutor()) {
			long initial = worker.submit(LatencyBench::allocated).get();
			WebPage.warmUpAsync(worker, clicks).get(240, TimeUnit.SECONDS);
			long elapsed = System.nanoTime() - start;
			long total = worker.submit(LatencyBench::allocated).get() - initial;
			long after = memory.getHeapMemoryUsage().getUsed();
			System.out.printf("Warm-up %,d clicks: %.2f ms, %.1f MiB allocated on worker, heap %.1f -> %.1f MiB%n",
					clicks, elapsed / 1e6, total / 1048576., before / 1048576., after / 1048576.);
		}
	}

	private static long allocated() {
		return ALLOC != null && ALLOC.isThreadAllocatedMemoryEnabled() ? ALLOC.getCurrentThreadAllocatedBytes() : -1;
	}

	private void paint(WebPage page) {
		page.prepare(WIDTH, HEIGHT, 1);
		if (gpu) {
			GL43C.glClear(GL43C.GL_COLOR_BUFFER_BIT);
			page.draw(WIDTH, HEIGHT, 1);
		}
	}

	private void exercise(int run, int samples) {
		long bytes = allocated(), start = System.nanoTime();
		try (var page = WebPage.demo()) {
			long ready = System.nanoTime();
			paint(page);
			long first = System.nanoTime();
			log(run, "startup", 0, first - start, allocated() - bytes, page);
			System.out.printf("Open %d init %.3f prepare %.3f ms%n", run, (ready-start)/1e6, (first-ready)/1e6);
			for (String kind : new String[]{"click", "hover"}) {
				long[] times = new long[samples];
				for (int i = 1; i <= WARM + samples; i++) {
					page.trace().reset();
					bytes = allocated();
					start = System.nanoTime();
					if (kind.equals("click")) {
						page.mouse(745, 410, true);
						page.mouse(745, 410, false);
					} else {
						page.move(i % 2 == 1 ? 575 : 690, 237);
					}
					paint(page);
					long elapsed = System.nanoTime() - start;
					long used = allocated() - bytes;
					if (kind.equals("click") && !("count:" + i).equals(page.pollAction()))
						throw new AssertionError("Event out of sequence " + i);
					log(run, kind, i, elapsed, used, page);
					if (i == 1) System.out.printf("%s first %.3f ms %s%n", kind, elapsed / 1e6, page.trace().sample());
					if (i > WARM) times[i-WARM-1] = elapsed;
				}
				report(kind, times);
			}
		}
	}

	// Make the Vue SFC the first document of a fresh VM. Measure both the cost
	// of opening the menu (including Floating UI) and selecting an option.
	private void component(int run, int samples, String html) {
		long bytes = allocated(), start = System.nanoTime();
		try (var page = new WebPage(html)) {
			page.advance(0);
			paint(page);
			long first = System.nanoTime();
			log(run, "startup", 0, first - start, allocated() - bytes, page);
			long[] opening = new long[samples], selecting = new long[samples], hovering = new long[samples];
			for (int i = 1; i <= WARM + samples; i++) {
				long elapsed = menuInput(page, run, "click", i, 705, 241);
				// Assertions run only after the timed snapshot. The next click depends
				// on the actual position of the popup, not a JS action shortcut.
				if (i == 1) {
					String position = page.evaluate("""
							(() => {
							    const a = document.querySelector('#duration').getBoundingClientRect();
							    const b = document.querySelector('#options').getBoundingClientRect();
							    return Math.abs(b.right - a.right) <= 1 && Math.abs(b.top - a.bottom - 8) <= 1;
							})()""");
					if (!"true".equals(position)) throw new AssertionError("Misplaced menu");
				}
				boolean shortTime = i % 2 == 1;
				long chosen = menuInput(page, run, "select", i, 755, shortTime ? 300 : 376);
				if (!(shortTime ? "duration:400" : "duration:1200").equals(page.pollAction()))
					throw new AssertionError("Unexpected selection " + i);
				if (i > WARM) {
					opening[i-WARM-1] = elapsed;
					selecting[i-WARM-1] = chosen;
				}
			}
			for (int i = 1; i <= WARM + samples; i++) {
				long elapsed = menuInput(page, run, "hover", i, 705, i % 2 == 1 ? 241 : 386);
				if (i > WARM) hovering[i-WARM-1] = elapsed;
			}
			report("open menu", opening);
			report("select option", selecting);
			report("hover", hovering);
		}
	}

	private long menuInput(WebPage page, int run, String kind, int index, int x, int y) {
		page.trace().reset();
		long bytes = allocated(), start = System.nanoTime();
		if (kind.equals("hover")) {
			page.move(x, y);
		} else {
			page.mouse(x, y, true);
			page.mouse(x, y, false);
		}
		paint(page);
		long elapsed = System.nanoTime() - start;
		long used = allocated() - bytes;
		log(run, kind, index, elapsed, used, page);
		if (page.trace().sample().painted() == 0) throw new AssertionError("No " + kind + " update " + index);
		if (index == 1) System.out.printf("%s first %.3f ms%n", kind, elapsed / 1e6);
		return elapsed;
	}

	private void motion(int samples) throws Exception {
		String html = Files.readString(Path.of("src/desktop/MotionLab.html"));
		try (var page = new WebPage(html)) {
			long initialBytes = allocated(), init = System.nanoTime();
			page.advance(0);
			paint(page);
			log(3, "sfc-initial-paint", 0, System.nanoTime()-init, allocated()-initialBytes, page);
			page.mouse(834,305,true);
			page.mouse(834,305,false);
			page.mouse(696,387,true);
			page.mouse(696,387,false);
			if (!"repeat:true".equals(page.pollAction()) || !"play".equals(page.pollAction()))
				throw new AssertionError("SFC not playing");
			paint(page);
			long[] times = new long[samples];
			for (int i = 1; i <= WARM + samples; i++) {
				page.trace().reset();
				long bytes = allocated(), start = System.nanoTime();
				page.advance(i * (1000. / 60));
				paint(page);
				long elapsed = System.nanoTime() - start;
				long used = allocated() - bytes;
				if (page.trace().sample().painted() == 0) throw new AssertionError("No motion in frame " + i);
				log(3, "motion", i, elapsed, used, page);
				if (i > WARM) times[i-WARM-1] = elapsed;
			}
			report("motion", times);
		}
	}

	private void log(int run, String kind, int index, long elapsed, long used, WebPage page) {
		PageTrace.Sample s = page.trace().sample();
		out.printf("%d,%s,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d%n",
				run, kind, index, elapsed, used, s.dispatch(), s.checkpoint(), s.style(), s.layout(),
				s.emit(), s.paint(), s.measure(), s.raster(), s.submit(), s.commands(), s.measures(),
				s.layouts(), s.visits(), s.painted(), s.passes(), page.lastDrawCalls(), page.lastUploadBytes(),
				s.vue(), s.glyphs(), s.vectors(), s.callbacks());
	}

	private static void report(String label, long[] samples) {
		Arrays.sort(samples);
		int n = samples.length;
		System.out.printf("%s n=%d p50 %.3f", label, n, (samples[(n-1)/2] + samples[n/2])/2e6);
		if (n >= 20) System.out.printf(" p95 %.3f", samples[(int) Math.ceil(n * .95) - 1]/1e6);
		if (n >= 100) System.out.printf(" p99 %.3f", samples[(int) Math.ceil(n * .99) - 1]/1e6);
		System.out.println(" ms");
	}
}
