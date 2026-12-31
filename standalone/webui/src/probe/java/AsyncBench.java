import java.io.PrintWriter;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

import org.lwjgl.opengl.GL43C;

import com.sun.management.ThreadMXBean;

import dev.flywheelui.web.AsyncPage;
import dev.flywheelui.web.WebPage;

/**
 * Measure the worker + GL thread path without injecting an artificial polling interval.
 * The real game measures presentation opportunities on a separate render loop.
 */
public final class AsyncBench {
	private static final ThreadMXBean ALLOC = ManagementFactory.getPlatformMXBean(ThreadMXBean.class);
	private final Semaphore complete = new Semaphore(0);
	private final ExecutorService worker;
	private final PrintWriter out;
	private final long workerId;

	private AsyncBench(ExecutorService worker, PrintWriter out) throws Exception {
		this.worker = worker;
		this.out = out;
		workerId = worker.submit(() -> Thread.currentThread().threadId()).get();
	}

	public static void main(String[] args) throws Exception {
		System.setProperty("flywheelui.profile", "true");
		Locale.setDefault(Locale.ROOT);
		Path path = Path.of("build/reports/latency", args.length == 0 ? "async.csv" : args[0]);
		int samples = args.length < 2 ? 120 : Integer.parseInt(args[1]);
		if (samples < 1 || samples > 5000) throw new IllegalArgumentException("Expected 1..5000 samples");
		int clicks = args.length < 3 ? 0 : Integer.parseInt(args[2]);
		Files.createDirectories(path.getParent());
		try (var window = new ProbeWindow(false); var out = new PrintWriter(Files.newBufferedWriter(path));
				var worker = Executors.newSingleThreadExecutor()) {
			out.println("open,case,index,total_ns,allocated_B,queue_ns,worker_ns,handoff_ns,first_ns,submit_ns," +
					"batches,frames,draws,upload_B,event_ns,checkpoint_ns,vue_ns,style_ns,layout_ns,emit_ns,raster_ns");
			if (clicks > 0) WebPage.warmUpAsync(worker, clicks).get(240,TimeUnit.SECONDS);
			for (int i = 1; i <= 2; i++) new AsyncBench(worker,out).run(i,samples);
			if (out.checkError()) throw new IllegalStateException("Writing " + path);
		} finally {
			WebPage.shutdown();
		}
		System.out.println("PASS " + path);
	}

	private void post(Runnable task) {
		worker.execute(() -> {
			try { task.run(); }
			finally { complete.release(); }
		});
	}

	private long allocated() {
		return ALLOC == null || !ALLOC.isThreadAllocatedMemoryEnabled() ? -1 :
				ALLOC.getThreadAllocatedBytes(workerId) + ALLOC.getCurrentThreadAllocatedBytes();
	}

	private void run(int open, int samples) throws Exception {
		try (var page = worker.submit(() -> {
			var p = AsyncPage.demo(this::post);
			try {
				p.prepare(960,540,1);
				return p;
			} catch (RuntimeException | Error failure) {
				p.close();
				throw failure;
			}
		}).get(120,TimeUnit.SECONDS)) {
			GL43C.glViewport(0,0,960,540);
			page.draw(960,540,1);
			if (!page.settled()) throw new AssertionError("Unsettled initial frame");
			for (String kind : new String[]{"click","hover"}) {
				for (int i = 1; i <= samples + 20; i++) event(page,kind,open,i);
			}
			if (GL43C.glGetError() != 0) throw new AssertionError("GL error");
		}
	}

	private void event(AsyncPage page, String kind, int open, int index) throws Exception {
		long queue = 0, work = 0, handoff = 0, first = 0, submit = 0, upload = 0;
		long event = 0, checkpoint = 0, vue = 0, style = 0, layout = 0, emit = 0, raster = 0;
		int batches = 0, frames = 0, draws = 0;
		long bytes = allocated();
		long start = System.nanoTime();
		if (kind.equals("click")) {
			page.mouse(745,410,true);
			page.mouse(745,410,false);
		} else {
			page.move(index % 2 == 1 ? 575 : 690,237);
		}
		do {
			if (!complete.tryAcquire(30, TimeUnit.SECONDS)) throw new AssertionError("Worker timeout");
			boolean changed = page.dirty();
			var t = page.timing();
			if (++batches == 1) queue = t.start() - start;
			work += t.ready() - t.start();
			handoff += t.received() - t.ready();
			var s = t.sample();
			event += s.dispatch();
			checkpoint += s.checkpoint();
			vue += s.vue();
			style += s.style();
			layout += s.layout();
			emit += s.emit();
			raster += s.raster();
			if (changed) {
				long draw = System.nanoTime();
				GL43C.glClear(GL43C.GL_COLOR_BUFFER_BIT);
				page.draw(960,540,1);
				long posted = System.nanoTime();
				if (++frames == 1) first = posted - start;
				submit += posted - draw;
				draws += page.lastDrawCalls();
				upload += page.lastUploadBytes();
			}
		} while (!page.settled());
		long total = System.nanoTime() - start;
		long used = allocated() - bytes;
		if (frames == 0 || batches > 2) throw new AssertionError("Unexpected snapshots " + kind + " " + index);
		if (kind.equals("click") && !("count:" + index).equals(page.pollAction()))
			throw new AssertionError("Wrong action " + index);
		if (page.pollAction() != null) throw new AssertionError("Extra action");
		out.printf("%d,%s,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d%n",
				open,kind,index,total,used,queue,work,handoff,first,submit,batches,frames,draws,upload,
				event,checkpoint,vue,style,layout,emit,raster);
		if (index == 1) System.out.printf("Open %d %s first %.2f / stable %.2f ms%n",open,kind,first/1e6,total/1e6);
	}
}
