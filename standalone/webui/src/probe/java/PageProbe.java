import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;

import javax.imageio.ImageIO;

import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL43C;
import org.lwjgl.system.MemoryUtil;

import dev.flywheelui.web.WebPage;

public final class PageProbe {
	private static final Path REPORT = Path.of(ProbeWindow.GL33 ? "build/reports/pages33" : "build/reports/pages");

	public static void main(String[] args) throws Exception {
		Files.createDirectories(REPORT);
		try (var window = new ProbeWindow(false)) {
			try (var page = CompletableFuture.supplyAsync(() -> {
				var result = WebPage.demo();
				try {
					result.prepare(960, 540, 1);
					check(result.dirty() && result.lastDrawCalls() == 0, "CPU-only preparation");
					return result;
				} catch (RuntimeException | Error error) {
					result.close();
					throw error;
				}
			}).join()) {
				int before = draw(page, "desktop", 1);
				check(!page.dirty(), "idle repaint");
				long cold = page.lastUploadBytes();
				draw(page, "warm", 1);
				check(page.lastUploadBytes() < cold, "atlas reuse");
				check(page.lastDrawCalls() == 1, "page batching");
				DesktopDemo.smoke(window.handle, page);
				check(before != draw(page, "desktop-click", 1), "button pixels unchanged");
				page.key("Enter");
				check("count:2".equals(page.pollAction()), "keyboard activation");
				check(page.dirty(), "missing Vue invalidation");
				check(before == draw(page, "keyboard", 1), "keyboard style did not reset");
				external(page);
			}
			AsyncPageProbe.verify();
			try (var page = new WebPage(DOCUMENT)) {
				page.prepare(960, 540, 1);
				draw(page, "events", 1);
				check(ImageIO.read(REPORT.resolve("events.png").toFile()).getRGB(270, 30) == 0xfffc005e, "SVG color");
				page.lighting("{\"color\":\"#22aa99\"}");
				check(page.dirty(), "in-place CSS declaration did not invalidate");
				draw(page, "events-light", 1);
				check(ImageIO.read(REPORT.resolve("events-light.png").toFile()).getRGB(140, 160) == 0xff22aa99, "CSS mutation");
				check(!page.dirty(), "unexpected style invalidation");
				click(page, 114, 112, "squircle");
				page.mouse(100, 100, true);
				page.mouse(100, 100, false);
				check(page.pollAction() == null, "hit outside squircle");
				page.mouse(125, 125, true);
				page.mouse(-1, -1, false);
				check(page.pollAction() == null, "cancelled press");
				page.mouse(60, 220, true);
				page.mouse(60, 220, false);
				page.input("拼音");
				check("拼音".equals(page.pollAction()), "committed input");
				page.input("😀");
				check("拼音😀".equals(page.pollAction()), "supplementary character");
				page.key("Backspace");
				check("拼音".equals(page.pollAction()), "code point deletion");
				draw(page, "events-typed", 1);
				// Change an ancestor selector, width and clip after several cached repaints.
				page.present("{\"active\":true}");
				draw(page, "changed", 1);
				var output = ImageIO.read(REPORT.resolve("changed.png").toFile());
				check(output.getRGB(420, 50) == 0xffffa500, "ancestor class change");
				check(output.getRGB(462, 50) != 0xffffa500, "overflow clip");
				click(page, 422, 50, "marker");
				page.mouse(462, 50, true);
				page.mouse(462, 50, false);
				check(page.pollAction() == null, "clipped element accepted input");
				page.present("{\"active\":false}");
				draw(page, "reverted", 1);
				check(ImageIO.read(REPORT.resolve("reverted.png").toFile()).getRGB(420, 50) == 0xff0000ff,
						"ancestor style did not revert");
				page.present("{\"flood\":true}");
				for (int i = 0; i < 32; i++) check(("q" + i).equals(page.pollAction()), "action FIFO");
				check(page.pollAction() == null, "unbounded actions");
			}
			// The first image fills one RGBA atlas. The second must reuse the
			// storage only after the first draw, even with CPU preparation enabled.
			try (var page = new WebPage("""
					<html><body>
					<svg width="2048" height="2048" viewBox="0 0 2048 2048" style="position:absolute;left:0;top:0">
					    <rect width="2048" height="2048" fill="#439bc0"/>
					</svg>
					<svg width="32" height="32" viewBox="0 0 32 32" style="position:absolute;left:0;top:0">
					    <rect width="32" height="32" fill="#fed413"/>
					</svg>
					</body></html>
					""")) {
				page.prepare(960, 540, 1);
				check(draw(page, "atlas-overflow", 1) == 0xff439bc0, "reused atlas before flush");
				var image = ImageIO.read(REPORT.resolve("atlas-overflow.png").toFile());
				check(image.getRGB(15, 15) == 0xfffed413, "missing second atlas");
				check(page.lastDrawCalls() == 2 && page.lastUploadBytes() == 2048L * 2048 * 4 + 32 * 32 * 4 + 104,
						"atlas overflow accounting");
			}
			try (var page = WebPage.stage()) {
				page.present("""
						{"title":"日落前的彩排","speaker":"训练员","text":"离日落还有十分钟。先排哪一段？",
						 "lighting":{"pbr":true},"actions":[{"name":"save_menu","label":"保存进度"}],
						 "choices":["试试发令动作","让她们一起跑第一棒"],"step":3,"ended":false}
						""");
				draw(page, "stage", 1);
				click(page, 650, 332, "choice:1");
				page.present("""
						{"page":"video","locale":"en-US","title":"Video","subtitle":"Click to cycle · Autosaved",
						 "actions":[{"name":"mode","label":"Window mode","detail":"Borderless fullscreen"},
						            {"name":"resolution","label":"Resolution","detail":"3840 × 2160"},
						            {"name":"return","label":"Back"}],
						 "windowStatus":{"viewportWidth":1920,"viewportHeight":1080},
						 "window":{"fullscreen":true,"resolution":"3840x2160"},
						 "strings":{"uiViewport":"Current viewport",
						   "uiBorderlessFixed":"Fullscreen centers a 16:9 image. This limit applies to the 3D scene only, keeping text and menus sharp."}}
						""");
				draw(page, "video", 1);
				click(page, 184, 194, "action:mode");
				page.present("""
						{"page":"journal","title":"回顾","subtitle":"日落前的彩排",
						 "actions":[{"name":"history_1","label":"回放 01","detail":"发令练习 · 第 3 句"},
						            {"name":"return","label":"返回"}],
						 "journal":{"history":[{"id":"a","speaker":"训练员","text":"离日落还有十分钟。先排哪一段？"}],
						            "achievements":["ready"]},
						 "strings":{"uiHistory":"对话记录","uiAchievements":"成就","uiAchievement_ready":"准备就绪"}}
						""");
				draw(page, "journal", 1);
				click(page, 184, 194, "action:history_1");
			}
		}
		System.out.println("PASS Vue + DOM + Taffy + OpenGL");
	}

	private static final String DOCUMENT = """
			<html><head><style>
			button { position:absolute; top:100px; left:100px; width:100px; height:100px; background:blue;
			    border-radius:50%; corner-shape:superellipse(2) }
			input { position:absolute; top:210px; left:10px; width:200px; height:40px; background:white }
			#clip {position:absolute; left:400px; top:40px; width:55px; height:40px; overflow:hidden}
			#marker {position:absolute; width:90px; height:40px; background:blue}
			.active #marker {background:orange; width:80px}
			</style></head><body>
			<div id="clip"><div id="marker"></div></div>
			<button style="color:white">Test</button><input>
			<svg width="40" height="40" viewBox="0 0 40 40" style="position:absolute;left:250px;top:10px">
			    <circle cx="20" cy="20" r="18" fill="#fc005e"/>
			</svg>
			<script>
			window.aicRender = state => {
			    document.body.classList.toggle("active", !!state.active);
			    if (state.flood) for (let i = 0; i < 48; i++) window.aicSend("q" + i);
			};
			document.querySelector("#marker").onclick = () => window.aicSend("marker");
			window.aicLight = light => document.querySelector("button").style.backgroundColor = light.color;
			document.querySelector("button").onclick = () => window.aicSend("squircle");
			const edit = document.querySelector("input");
			edit.addEventListener("input", () => window.aicSend(edit.value));
			</script></body></html>
			""";

	private static void external(WebPage page) throws Exception {
		int fbo = GL43C.glGenFramebuffers();
		int color = GL43C.glGenRenderbuffers();
		int texture = GL43C.glGenTextures();
		int sampler = GL43C.glGenSamplers();
		int pbo = GL43C.glGenBuffers();
		try {
			GL43C.glBindFramebuffer(GL43C.GL_FRAMEBUFFER, fbo);
			GL43C.glBindRenderbuffer(GL43C.GL_RENDERBUFFER, color);
			GL43C.glRenderbufferStorage(GL43C.GL_RENDERBUFFER, GL43C.GL_RGBA8, 1920, 1080);
			GL43C.glFramebufferRenderbuffer(GL43C.GL_FRAMEBUFFER, GL43C.GL_COLOR_ATTACHMENT0, GL43C.GL_RENDERBUFFER, color);
			check(GL43C.glCheckFramebufferStatus(GL43C.GL_FRAMEBUFFER) == GL43C.GL_FRAMEBUFFER_COMPLETE, "FBO");
			GL43C.glBindTexture(GL43C.GL_TEXTURE_2D, texture);
			GL43C.glBindSampler(0, sampler);
			GL43C.glActiveTexture(GL43C.GL_TEXTURE2);
			GL43C.glBindBuffer(GL43C.GL_PIXEL_UNPACK_BUFFER, pbo);
			GL43C.glPixelStorei(GL43C.GL_UNPACK_ROW_LENGTH, 17);
			GL43C.glPixelStorei(GL43C.GL_UNPACK_ALIGNMENT, 8);
			GL43C.glPixelStorei(GL43C.GL_UNPACK_SKIP_PIXELS, 9);
			GL43C.glPixelStorei(GL43C.GL_UNPACK_SKIP_ROWS, 5);
			int before = draw(page, "external-2x", 2);
			click(page, 745, 410, "count:3");
			check(before != draw(page, "external-click-2x", 2), "external Vue update");
			check(GL43C.glGetInteger(GL43C.GL_ACTIVE_TEXTURE) == GL43C.GL_TEXTURE2, "active texture");
			GL43C.glActiveTexture(GL43C.GL_TEXTURE0);
			check(GL43C.glGetInteger(GL43C.GL_TEXTURE_BINDING_2D) == texture, "texture");
			check(GL43C.glGetInteger(GL43C.GL_SAMPLER_BINDING) == sampler, "sampler");
			check(GL43C.glGetInteger(GL43C.GL_PIXEL_UNPACK_BUFFER_BINDING) == pbo, "unpack buffer");
			check(GL43C.glGetInteger(GL43C.GL_UNPACK_ROW_LENGTH) == 17, "unpack width");
			check(GL43C.glGetInteger(GL43C.GL_UNPACK_ALIGNMENT) == 8, "unpack alignment");
			check(GL43C.glGetInteger(GL43C.GL_UNPACK_SKIP_PIXELS) == 9, "unpack pixels");
			check(GL43C.glGetInteger(GL43C.GL_UNPACK_SKIP_ROWS) == 5, "unpack rows");
		} finally {
			GL43C.glPixelStorei(GL43C.GL_UNPACK_ROW_LENGTH, 0);
			GL43C.glPixelStorei(GL43C.GL_UNPACK_ALIGNMENT, 4);
			GL43C.glPixelStorei(GL43C.GL_UNPACK_SKIP_PIXELS, 0);
			GL43C.glPixelStorei(GL43C.GL_UNPACK_SKIP_ROWS, 0);
			GL43C.glDeleteBuffers(pbo);
			GL43C.glDeleteSamplers(sampler);
			GL43C.glDeleteTextures(texture);
			GL43C.glDeleteFramebuffers(fbo);
			GL43C.glDeleteRenderbuffers(color);
		}
	}

	private static void click(WebPage page, int x, int y, String action) {
		page.mouse(x, y, true);
		page.mouse(x, y, false);
		String actual = page.pollAction();
		check(action.equals(actual) && page.pollAction() == null, "Expected " + action + " got " + actual);
	}

	private static int draw(WebPage page, String name, int scale) throws Exception {
		int width = 960 * scale, height = 540 * scale;
		if (GL43C.glGetInteger(GL43C.GL_READ_FRAMEBUFFER_BINDING) == 0) {
			int[] w = new int[1], h = new int[1];
			GLFW.glfwGetFramebufferSize(GLFW.glfwGetCurrentContext(), w, h);
			check(w[0] >= width && h[0] >= height, "Default framebuffer too small for " + name);
		}
		GL43C.glViewport(0, 0, width, height);
		GL43C.glClearColor(.83f, .87f, .87f, 1);
		GL43C.glClear(GL43C.GL_COLOR_BUFFER_BIT);
		page.draw(960, 540, scale);
		System.out.printf("%s draws=%d bytes=%d dirty=%b%n", name, page.lastDrawCalls(), page.lastUploadBytes(), page.dirty());
		var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
		var buffer = MemoryUtil.memAllocInt(width * height);
		try {
			GL43C.glReadPixels(0, 0, width, height, GL43C.GL_BGRA, GL43C.GL_UNSIGNED_BYTE, buffer);
			check(GL43C.glGetError() == GL43C.GL_NO_ERROR, name + " GL error");
			for (int y = 0; y < height; y++)
				for (int x = 0; x < width; x++) image.setRGB(x, height - 1 - y, buffer.get(y * width + x));
			ImageIO.write(image, "png", REPORT.resolve(name + ".png").toFile());
			return image.getRGB(650 * scale, 410 * scale);
		} finally {
			MemoryUtil.memFree(buffer);
		}
	}

	private static void check(boolean ok, String message) {
		if (!ok) throw new AssertionError(message);
	}
}
