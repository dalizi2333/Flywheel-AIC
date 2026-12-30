import java.io.PrintWriter;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;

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
		boolean gpu = mode.equals("gl");
		if (!gpu && !mode.equals("cpu")) throw new IllegalArgumentException("Expected cpu or gl");
		try (var window = gpu ? new ProbeWindow(false) : null; var writer = new PrintWriter(Files.newBufferedWriter(path))) {
			writer.println("open,case,index,total_ns,allocated_B,event_ns,checkpoint_ns,style_ns,layout_ns,emit_ns,paint_bridge_ns,measure_ns,raster_ns,submit_ns,commands,measures,layouts,visits,painted,passes,draws,upload_B");
			var bench = new LatencyBench(writer, gpu);
			for (int run = 1; run <= 2; run++) bench.exercise(run, samples);
			if (writer.checkError()) throw new IllegalStateException("Failed to write " + path);
		}
		System.out.println("PASS " + path);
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

	private void log(int run, String kind, int index, long elapsed, long used, WebPage page) {
		PageTrace.Sample s = page.trace().sample();
		out.printf("%d,%s,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d%n",
				run, kind, index, elapsed, used, s.dispatch(), s.checkpoint(), s.style(), s.layout(),
				s.emit(), s.paint(), s.measure(), s.raster(), s.submit(), s.commands(), s.measures(),
				s.layouts(), s.visits(), s.painted(), s.passes(), page.lastDrawCalls(), page.lastUploadBytes());
	}

	private static void report(String label, long[] samples) {
		Arrays.sort(samples);
		int n = samples.length;
		System.out.printf("%s n=%d p50 %.3f p95 %.3f", label, n,
				(samples[(n-1)/2] + samples[n/2])/2e6, samples[(int) Math.ceil(n * .95) - 1]/1e6);
		if (n >= 100) System.out.printf(" p99 %.3f", samples[(int) Math.ceil(n * .99) - 1]/1e6);
		System.out.println(" ms");
	}
}
