import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Base64;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import javax.imageio.ImageIO;

import org.lwjgl.opengl.GL43C;
import org.lwjgl.system.MemoryStack;

import dev.flywheelui.web.AsyncPage;
import dev.flywheelui.web.WebPage;

/** Self-contained generated fixtures, evaluated by the same page, CPU snapshot and GL paths as a host. */
public final class ImageProbe {
	private static final Path REPORT = Path.of(ProbeWindow.GL33 ? "build/reports/images33" : "build/reports/images");
	private static final int RED = 0xffff0000, BLUE = 0xff0000ff, GREEN = 0xff1c9d52;
	private static int checks;

	public static void main(String[] args) throws Exception {
		Files.createDirectories(REPORT);
		String png = data("png", 40, 20, RED, BLUE);
		String jpeg = data("jpeg", 32, 24, GREEN, GREEN);
		String alpha = data("png", 1, 1, 0x80ff0080, 0x80ff0080);
		String html = DOCUMENT.replace("$png", png).replace("$jpeg", jpeg).replace("$alpha", alpha);
		try (var window = new ProbeWindow(false); var page = new WebPage(html)) {
			test(page, "events.length === 0 && !nativeImage.complete && nativeImage.naturalWidth === 40");
			page.prepare(960, 540, 1);
			test(page, "events.join() === 'png,missing,replaced,window'");
			test(page, "nativeImage.complete && nativeImage.currentSrc === png && nativeImage.naturalHeight === 20");
			test(page, "nativeImage.width === 40 && nativeImage.height === 20");
			test(page, "nativeImage instanceof Image && nativeImage instanceof HTMLImageElement && Image === window.Image");
			test(page, "single.width === 50 && !single.hasAttribute('height') && single.complete");
			test(page, "decoded && rejected === 'EncodingError' && stale === 'EncodingError'");
			test(page, "failed === 6 && broken.every(el => el.complete && el.naturalWidth === 0)");
			test(page, "by('hint').width === 80 && by('hint').height === 40");
			test(page, "by('fixed').width === 60 && by('fixed').height === 30");
			test(page, "by('jpeg').naturalWidth === 32 && by('jpeg').naturalHeight === 24");
			test(page, "getComputedStyle(by('cover')).objectFit === 'cover'");
			test(page, "by('unsupported').getContext('webgl2') === null");
			test(page, "ctx instanceof CanvasRenderingContext2D && ctx.canvas === by('canvas')");
			test(page, "tool.getContext('2d') === c && c.getTransform().isIdentity && arcHit && strokeHit");
			test(page, "c.measureText('abc').width > 15 && c.measureText('abc').actualBoundingBoxAscent > 5");
			test(page, "c.getImageData(15,65,1,1).data.join() === '255,0,255,255'");
			test(page, "c.getImageData(-4,-4,1,1).data.every(n => n === 0)");
			test(page, "outPng.naturalWidth === 400 && outJpeg.naturalHeight === 200");
			test(page, "c.getImageData(0,100,220,38).data.some(value => value > 0)");
			test(page, "c.getLineDash().join() === '2,3,4,2,3,4'");
			draw(page, "initial");
			pixel(15, 15, RED);
			pixel(45, 15, BLUE);
			pixel(65, 15, 0);
			pixel(150, 45, BLUE);
			pixel(175, 38, RED);
			pixel(258, 16, 0xff101010);
			pixel(258, 35, RED);
			pixel(316, 62, BLUE);
			pixel(348, 14, BLUE);
			pixel(416, 85, BLUE);
			pixel(446, 55, 0);
			pixel(477, 74, RED);
			pixel(505, 74, BLUE);
			pixel(528, 15, 0);
			pixel(544, 50, RED);
			pixel(574, 50, BLUE);
			pixel(630, 30, GREEN);
			pixel(730, 28, 0x40400020);
			pixel(825, 30, RED);
			pixel(849, 30, 0);
			pixel(38, 138, 0xfff0c240);
			pixel(100, 110, 0);
			pixel(108, 144, 0xff101010);
			pixel(117, 144, RED);
			pixel(158, 144, BLUE);
			pixel(212, 115, BLUE);
			pixel(242, 115, RED);
			pixel(312, 115, RED);
			pixel(410, 114, 0xff101010);
			pixel(410, 145, RED);
			pixel(456, 145, BLUE);
			pixel(505, 115, RED);
			pixel(533, 115, BLUE);
			pixel(545, 115, RED);
			pixel(545, 145, 0);
			pixel(615, 125, 0xff00ff00);
			pixel(25, 245, GREEN);
			pixel(245, 245, 0xfff1000e);
			pixel(390, 260, 0xffffff00);
			pixel(369, 239, 0);
			pixel(441, 250, GREEN);
			pixel(526, 247, BLUE);
			pixel(565, 245, RED);
			pixel(588, 245, BLUE);
			pixel(255, 295, 0xffff00ff);
			pixel(285, 295, 0xffff00ff);
			pixel(368, 312, 0xff00ffff);
			pixel(508, 312, 0);
			pixel(538, 312, 0xff00ff00);
			pixel(15, 515, BLUE);
			pixel(392, 515, BLUE);
			// Identity, flipped, identity and the translated wide tile each form one batch.
			check(page.lastDrawCalls() == 4 && !page.dirty(), "mixed atlas batching and idle " + page.lastDrawCalls());
			long cold = page.lastUploadBytes();
			draw(page, null);
			check(page.lastUploadBytes() < cold && page.lastUploadBytes() < 2048, "warm tile reuse");
			test(page, "document.elementFromPoint(212,115) === by('flip')");
			test(page, "(by('cover').style.objectPosition = 'left center', true)");
			test(page, "(vm.url = jpeg, true)");
			test(page, "(ctx.fillStyle = '#00ffff', ctx.fillRect(0,0,80,60), true)");
			check(page.dirty(), "CSS, Vue and canvas invalidation");
			page.prepare(960, 540, 1);
			draw(page, "updated");
			pixel(348, 14, RED);
			pixel(312, 115, GREEN);
			pixel(25, 245, 0xff00ffff);
			test(page, "vm.loaded === 2 && by('bound').width === 32 && by('bound').height === 24");
			test(page, "(by('bound').removeAttribute('src'), true)");
			test(page, "(by('canvas').width = 200, ctx.fillStyle === '#000000')");
			draw(page, null);
			pixel(25, 245, 0);
			pixel(312, 115, 0);
			test(page, "(nativeImage.src = jpeg, nativeImage.decode().then(() => nativeImage.width = 48), true)");
			page.advance(1);
			draw(page, null);
			pixel(52, 40, GREEN);
			test(page, "nativeImage.width === 48 && nativeImage.height === 36 && nativeImage.complete");
			async();
			check(GL43C.glGetError() == GL43C.GL_NO_ERROR, "OpenGL errors");
		} finally {
			WebPage.shutdown();
		}
		System.out.println("IMAGE_PASS checks=" + checks + " reports=" + REPORT);
	}

	private static void async() throws Exception {
		var tasks = new ArrayDeque<Runnable>();
		try (var worker = Executors.newSingleThreadExecutor()) {
			try (var page = new AsyncPage("""
					<html><body><canvas width=60 height=60></canvas><script>
					const c = document.querySelector('canvas').getContext('2d');
					window.aicRender = color => { c.fillStyle = color; c.fillRect(0,0,60,60); };
					window.aicRender('red');
					</script></body></html>
					""", tasks::addLast)) {
				page.prepare(960, 540, 1);
				page.draw(960, 540, 1);
				pixel(30, 30, RED);
				page.present("\"blue\"");
				worker.submit(tasks.removeFirst()).get(30, TimeUnit.SECONDS);
				// The old logical display list can still be replayed at a different
				// scale before dirty() acquires the worker's new pixel snapshot.
				page.draw(480, 270, 2);
				pixel(90, 90, RED);
				check(page.dirty(), "new canvas snapshot");
				page.draw(480, 270, 2);
				pixel(90, 90, BLUE);
				worker.submit(tasks.removeFirst()).get(30, TimeUnit.SECONDS);
				check(page.dirty(), "canvas resize");
				page.draw(480, 270, 2);
				pixel(90, 90, BLUE);
				check(page.settled(), "canvas idle");
			}
			worker.submit(tasks.removeFirst()).get(30, TimeUnit.SECONDS);
			check(tasks.isEmpty(), "async release");
		}
	}

	private static String data(String type, int w, int h, int left, int right) throws IOException {
		var img = new BufferedImage(w, h, type.equals("png") ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
		for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) img.setRGB(x, y, x < w / 2 ? left : right);
		var bytes = new ByteArrayOutputStream();
		check(ImageIO.write(img, type, bytes), "fixture encoder " + type);
		return "data:image/" + type + ";base64," + Base64.getEncoder().encodeToString(bytes.toByteArray());
	}

	private static void check(boolean condition, String message) {
		if (!condition) throw new AssertionError(message);
		checks++;
	}

	private static void test(WebPage page, String expression) {
		if (!page.evaluate(expression).equals("true")) {
			String details = page.evaluate("JSON.stringify({events,failed,decoded,stale,rejected,loaded:vm.loaded,rects:" +
					"[...document.querySelectorAll('img,canvas,svg')].map(e=>[e.id,e.width,e.height,e.complete])})");
			throw new AssertionError(expression + " " + details);
		}
		checks++;
	}

	private static void draw(WebPage page, String file) throws IOException {
		GL43C.glViewport(0, 0, 960, 540);
		GL43C.glClearColor(0, 0, 0, 0);
		GL43C.glClear(GL43C.GL_COLOR_BUFFER_BIT);
		page.draw(960, 540, 1);
		if (file == null) return;
		int[] raw = new int[960 * 540];
		GL43C.glReadPixels(0, 0, 960, 540, GL43C.GL_BGRA, GL43C.GL_UNSIGNED_INT_8_8_8_8_REV, raw);
		var image = new BufferedImage(960, 540, BufferedImage.TYPE_INT_ARGB_PRE);
		for (int y = 0; y < 540; y++) image.getRaster().setDataElements(0, 539 - y, 960, 1,
				java.util.Arrays.copyOfRange(raw, y * 960, (y + 1) * 960));
		ImageIO.write(image, "png", REPORT.resolve(file + ".png").toFile());
	}

	private static void pixel(int x, int y, int expected) {
		try (var stack = MemoryStack.stackPush()) {
			var value = stack.mallocInt(1);
			GL43C.glReadPixels(x, 539 - y, 1, 1, GL43C.GL_BGRA, GL43C.GL_UNSIGNED_INT_8_8_8_8_REV, value);
			int actual = value.get(0);
			for (int shift = 0; shift < 32; shift += 8) {
				if (Math.abs((expected >> shift & 255) - (actual >> shift & 255)) > 3)
					throw new AssertionError("Pixel (%d,%d) expected %08x actual %08x".formatted(x, y, expected, actual));
			}
		}
		checks++;
	}

	private static final String DOCUMENT = """
			<html><head><style>
			img,canvas,svg { position:absolute; left:10px; top:10px; image-rendering:pixelated }
			.fit { width:80px; height:80px }
			#contain { left:250px; object-fit:contain; background:#101010 }
			#cover { left:340px; object-fit:cover; object-position:right center }
			#none { left:430px; object-fit:none; object-position:right bottom }
			#small { left:520px; object-fit:scale-down }
			#round { left:100px; top:110px; width:50px; height:50px; padding:6px;
				border:4px solid orange; border-radius:28px; background:#101010 }
			#flip { left:200px; top:110px; transform:translateX(10px) scaleX(-1) }
			#canvas { top:230px }
			#tool { top:230px; left:240px }
			.bg { position:absolute; top:110px; width:80px; height:80px; image-rendering:pixelated }
			#poster { left:400px; background:#101010 url("$png") center / contain no-repeat }
			#pattern { left:500px; background-image:url($png); background-repeat:repeat-x }
			#blocked { left:600px; background:lime url("https://example.invalid/image.png") }
			#wide { left:0; top:510px; width:2200px; height:12px; transform:translateX(-1700px) }
			</style></head><body>
			<img id="native" src="$png"><img id="hint" width="80" style="left:80px" src="$png">
			<img id="fixed" style="left:170px;height:30px" src="$png">
			<img class="fit" id="contain" src="$png"><img class="fit" id="cover" src="$png">
			<img class="fit" id="none" src="$png"><img class="fit" id="small" src="$png">
			<img class="fit" id="jpeg" style="left:620px" src="$jpeg">
			<img class="fit" id="alpha" style="left:710px;opacity:.5" src="$alpha">
			<div style="position:absolute;left:800px;top:10px;width:42px;height:50px;overflow:hidden">
			    <img class="fit" id="clip" src="$png"></div>
			<canvas id="unsupported" hidden></canvas>
			<svg width="0" height="0"><defs><symbol id="sun" viewBox="0 0 16 16">
			<circle cx="8" cy="8" r="7" fill="currentColor"/></symbol></defs></svg>
			<svg style="top:110px;color:#f0c240" width="60" height="60"><use href="#sun"/></svg>
			<img id="round" src="$png"><img id="flip" src="$png">
			<div id="app"><img id="bound" style="left:300px;top:110px" :src="url" @load="loaded++"></div>
			<div class="bg" id="poster"></div><div class="bg" id="pattern"></div><div class="bg" id="blocked"></div>
			<canvas id="canvas" width="200" height="120">fallback text</canvas>
			<canvas id="tool" width="400" height="200"></canvas>
			<img id="wide" src="$png">
			<script>
			const by = id => document.getElementById(id);
			const png = '$png', jpeg = '$jpeg', nativeImage = by('native');
			const events = [], broken = [], single = new Image(50), missing = new Image(), volatile = new Image();
			let failed = 0, decoded = false, rejected = null, stale = null;
			nativeImage.onload = () => events.push('png');
			missing.onerror = () => events.push('missing');
			missing.src = 'data:image/png;base64,eA==';
			volatile.onload = () => events.push('replaced');
			volatile.src = jpeg;
			volatile.decode().catch(error => stale = error.name);
			volatile.src = png;
			missing.decode().catch(error => rejected = error.name);
			single.src = png;
			single.decode().then(() => decoded = true);
			for (const src of ['https://example.invalid/a.jpg','file:///no.png','../file.png',
				'data:image/svg+xml,<svg/>','data:image/png;base64,!!!',png.replace('/png','/jpeg')]) {
			    const image = new Image();
			    broken.push(image);
			    image.addEventListener('error',() => failed++);
			    image.src = src;
			}
			window.onload = () => events.push('window');
			const ctx = by('canvas').getContext('2d');
			ctx.fillStyle = '#1c9d52'; ctx.fillRect(0,0,200,120);
			const tool = by('tool'), c = tool.getContext('2d');
			const gradient = c.createLinearGradient(0,0,100,0);
			gradient.addColorStop(0,'red'); gradient.addColorStop(1,'blue');
			c.fillStyle = gradient; c.fillRect(0,0,100,30);
			c.save(); c.translate(150,30); c.beginPath(); c.arc(0,0,20,0,2*Math.PI);
			const arcHit = c.isPointInPath(150,30) && !c.isPointInPath(0,0);
			c.clip(); c.fillStyle = 'yellow'; c.fillRect(-30,-30,60,60); c.restore();
			c.lineWidth = 6; c.strokeStyle = '#1c9d52';
			c.beginPath(); c.rect(200,10,42,40); c.stroke();
			const strokeHit = c.isPointInStroke(201,20) && !c.isPointInStroke(215,20);
			c.drawImage(nativeImage,20,0,20,20,270,0,40,48);
			c.drawImage(nativeImage,320,0);
			const pixels = c.createImageData(20,20);
			for (let i=0;i<pixels.data.length;i+=4) pixels.data.set([255,0,255,255],i);
			c.putImageData(pixels,10,60,2,2,12,12);
			c.drawImage(tool,10,60,20,20,40,60,20,20);
			c.fillStyle = 'cyan'; c.beginPath(); c.roundRect(108,60,52,36,8); c.fill();
			c.fillStyle = 'lime'; c.fillRect(260,60,50,35);
			c.save(); c.globalCompositeOperation = 'destination-out'; c.fillRect(260,60,20,35); c.restore();
			c.fillStyle='white'; c.font='bold 22px sans-serif'; c.fillText('Flying UI',8,125);
			c.setLineDash([2,3,4]);
			const outPng = new Image(), outJpeg = new Image();
			outPng.src = tool.toDataURL(); outJpeg.src = tool.toDataURL('image/jpeg',.9);
			const vm = Vue.createApp({data:() => ({url:png,loaded:0})}).mount('#app');
			</script></body></html>
			""";
}
