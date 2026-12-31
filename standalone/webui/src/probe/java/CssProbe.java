import java.util.regex.Pattern;

import org.lwjgl.opengl.GL43C;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import dev.flywheelui.web.WebPage;

/** Offline CSS integration checks through the same DOM, layout and framebuffer as a normal page. */
public final class CssProbe {
	private CssProbe() {}

	private static final int WIDTH = 960;
	private static final int HEIGHT = 540;
	private static int checks;

	public static void main(String[] args) throws Exception {
		try (var window = new ProbeWindow(false)) {
			if (args.length == 0) {
				try (var page = new WebPage(DOCUMENT)) {
					draw(page, WIDTH);
					cascade(page);
					layout(page);
					interaction(page);
					reuse(page);
					responsive(page);
				}
				selectors();
				GridChecks.exercise();
				System.out.println("PASS " + checks + " CSS checks on WebPage and OpenGL");
			} else if (args[0].equals("--grid")) {
				GridChecks.exercise();
				System.out.println("PASS " + checks + " CSS Grid checks on WebPage and OpenGL");
			} else if (args[0].equals("--fetch-wpt") || args[0].equals("--wpt")) {
				wpt(args[0].equals("--fetch-wpt"), Pattern.compile(args.length > 1 ? args[1] : ".*"));
			} else throw new IllegalArgumentException("Expected --grid or --[fetch-]wpt [path regex]");
		}
	}

	// Use the upstream document, style blocks and scripts. Each row names a
	// target rectangle, the expected dimensions and its sRGB reference color.
	private static final String FIXTURES = """
			css/css-cascade/revert-layer-001.html 977d67ad0ff9facaf9ba4d028992c3696cf7699c55ed15970c607a8e0c1fc957 #target 100 100 008000
			css/css-cascade/revert-layer-002.html 6b738a81e6ffb0ab10a63f7d2fcccb4bed717e1d7bfa7bdb6366e6233eea632f #target 100 100 008000
			css/css-cascade/revert-layer-003.html f7377df38c5b1f3f9c6a43bb1b77fd27f3a890899a514b43fa2e3cf7da489c31 #target 100 100 008000
			css/css-cascade/revert-layer-005.html cc4f81677b47a7bb0e85bcb1b27c056fbede22fb979c57eb364d325b2a0d0074 #target 100 100 008000
			css/css-cascade/revert-layer-007.html 5ef1f0365a943753f1e0316417b2e81c246bf4ffff13613a1a957b403977512e #target 100 100 008000
			css/css-cascade/revert-layer-009.html b97c2e4de92e27af2bad8e1aed94b65bf58c283ff61574fb4b06fa030a30f0c0 #target 100 100 008000
			css/css-color/color-mix-basic-001.html d4aa4f21ca8e061314d5fef15827fe949aeefefa65ccaac095c2f78dd9a552ff .test 224 16 stripes
			css/css-color/color-mix-currentcolor-001.html efe99b34a7e072d7004cb20f7ce9df8b9a74a73e5354c25bdb7a02118cf062df div>div 100 100 008000
			css/css-color/oklab-001.html 49c36d0993212138306e3e4b102726a2cccf483963bad0110cedd76093828761 .test 192 192 008000
			css/css-color/oklab-002.html 37bebce433d1b942e348fc583c60c99bc2b9f8173f6d5132a601963f5e2fb29d .test 192 192 000000
			css/css-color/oklab-003.html 5e35bd040e8ff4590c4c0ebde365e4917656b5848769bdf3f38407fda498cd06 .test 192 192 ffffff
			css/css-color/oklab-004.html a4635e0d45825f8e26bf7c35c64e7fccea2509afee2e86ab3098f06399660f33 .test 192 96 7c5762
			css/css-color/oklab-005.html 68024586c11a7b71978cf99f869f6a9f66c734249ef05b0f1c126f84640a3fc5 .test 192 96 4bb3a1
			css/css-color/oklab-006.html 3d1fb8e65f4ff9ca037c6c079b1d3d17cb6c656f23c7e791c1055e10247a668d .test 192 96 bd9a32
			css/css-color/oklab-007.html 5a019e494e7454564a39742fa395008936bbf7a68b966795f70542ed01e25308 .test 192 96 4761e4
			css/css-color/oklab-008.html 0d4f6a806e5009edd7c84912d383a9ed44a25b3588857a45386f8063e4e9f79c .test 192 192 00ff00
			css/css-color/oklab-009.html 7302c7ddc82a06060df04ea4dcceab234228142a87f61fc6b8319630b9e6bdbe .test 192 192 008000
			css/css-color/oklch-001.html 7a9a260e471d0948a32fe19be860a7401d58bbf35caf567c2c1d5313491af24b .test 192 192 008000
			css/css-color/oklch-002.html 06d2d9a5ddd5f7bdbd16136a8ed1534438cc80f987e9a42b1a8b1e31bbba4ec5 .test 192 192 000000
			css/css-color/oklch-003.html 0e95c6141ad40e1c7eaeb8e9f739c5accb415dab086528545269b545ed53a75b .test 192 192 ffffff
			css/css-color/oklch-004.html 5e12cb626a7c05c4cb4b2ca7a2b5d037bb3d8612354a3cbef85ac8d719604cbb .test 192 96 b4065f
			css/css-color/oklch-005.html 9bc0075d69996e4e0cc4f2a46306b58c69818a2a7da3966e0b31798e3f571157 .test 192 96 3b51d3
			css/css-color/oklch-006.html 4a6555a2e64cdcdd065616eff2c09beaf36ff0b6c4f197ccd467816e97a95dae .test 192 96 52db9c
			css/css-color/oklch-007.html 095fdb18795c2141c3de046bf8c55cf88c7b6ca07ac007470594784a13bd3a27 .test 192 96 ac4785
			css/css-color/oklch-008.html 54061a53b7aa308695378cb184ae05f6aa02788c8f951790f82beb363a4d0ced .test 192 192 00ff00
			css/css-color/oklch-009.html c579f6ba93a541b72f5608ea8e7846511dc51b5387abc4e176ac045473f9c6de .test 192 192 ffffff
			css/css-values/calc-in-calc.html 4478d2dc60ef617da8bd28786251140a5c60411b8a75d8a469c269b9f3d64324 #outer 960 540 008000
			css/css-values/calc-in-max.html be57e336f33bf91df951b4f514dbed36b39fb7907f3d4a6beb39f830d79a7306 #outer 960 540 008000
			css/mediaqueries/mq-range-001.html a514f8f4ee98e2f19652a99a22612fa8ed1a55b6c885c590b4a6f77b1539e462 div 100 100 008000
			""";

	private static void wpt(boolean fetch, Pattern filter) throws Exception {
		int count = 0;
		for (String row : FIXTURES.lines().toList()) {
			String[] fields = row.split(" ");
			String file = fields[0];
			if (!filter.matcher(file).find()) continue;
			String html = ApiProbe.fixture(file, fields[1], fetch);
			// LinkeDOM does not insert missing html/head/body tags.
			if (!html.contains("<html")) {
				html = html.replaceFirst("(?i)<!doctype html>", "");
				int split = html.lastIndexOf("</style>") + 8;
				String content = html.substring(split).replace("<body>", "").replace("</body>", "");
				html = "<html><head>" + html.substring(0, split) + "</head><body>" + content + "</body></html>";
			}
			try (var page = new WebPage(html)) {
				draw(page, WIDTH);
				int width = Integer.parseInt(fields[3]), height = Integer.parseInt(fields[4]);
				if (fields[5].equals("stripes")) {
					// The seven source pairs generate 26 color-mix() variants over white.
					int[] colors = {0x800080, 0x004080, 0xff6666, 0xe6001a, 0x0000ff, 0x808080, 0x404040};
					int index = 0;
					expect(page, "document.querySelectorAll('.test').length", "26");
					for (int pair = 0; pair < colors.length; pair++) {
						int variants = pair == 3 || pair == 4 ? 3 : 4;
						for (int i = 0; i < variants; i++) region(page, fields[2], index++, width, height, colors[pair]);
					}
				} else region(page, fields[2], 0, width, height, Integer.parseInt(fields[5], 16));
				count++;
				System.out.println("PASS WPT region " + file);
			} catch (AssertionError error) {
				throw new AssertionError(file + " " + error.getMessage(), error);
			}
		}
		if (count == 0) throw new AssertionError("No matching WPT files");
		System.out.println("PASS OpenGL target regions from " + count + " WPT files at " + ApiProbe.REVISION);
	}

	private static void region(WebPage page, String selector, int index, int w, int h, int rgb) {
		String rect = page.evaluate("""
				(() => {
				    const {x,y,width,height} = document.querySelectorAll('%s')[%d].getBoundingClientRect();
				    return [x,y,width,height].join(',');
				})()
				""".formatted(selector, index));
		String[] box = rect.split(",");
		double x = Double.parseDouble(box[0]), y = Double.parseDouble(box[1]);
		if (Double.parseDouble(box[2]) != w || Double.parseDouble(box[3]) != h ||
				x < 0 || y < 0 || x + w > WIDTH || y + h > HEIGHT)
			throw new AssertionError(selector + " unexpected box " + rect);
		// Read only fully covered pixels, excluding fractional edge coverage.
		int left = (int) Math.ceil(x), top = (int) Math.ceil(y);
		int right = (int) Math.floor(x + w), bottom = (int) Math.floor(y + h);
		var pixels = MemoryUtil.memAllocInt((right - left) * (bottom - top));
		try {
			GL43C.glReadPixels(left, HEIGHT - bottom, right - left, bottom - top,
					GL43C.GL_BGRA, GL43C.GL_UNSIGNED_BYTE, pixels);
			if (GL43C.glGetError() != GL43C.GL_NO_ERROR) throw new AssertionError("Pixel read failure");
			for (int i = 0; i < pixels.capacity(); i++) {
				int actual = pixels.get(i) & 0xffffff;
				if (!near(actual, rgb)) throw new AssertionError("%s[%d] pixel %d expected #%06x got #%06x"
						.formatted(selector, index, i, rgb, actual));
			}
		} finally {
			MemoryUtil.memFree(pixels);
		}
	}

	private static void cascade(WebPage page) {
		expect(page, "prop('sample','--is')", "specific");
		expect(page, "prop('sample','--where')", "type");
		expect(page, "prop('sample','--not')", "specific");
		expect(page, "prop('sample','--list')", "class");
		expect(page, "prop('sample','--selector')", "attribute");
		expect(page, "prop('sample','--count')", "id");
		expect(page, "prop('sample','--order')", "last");
		expect(page, "prop('sample','--layer')", "base");
		expect(page, "prop('sample','--rollback')", "theme");
		expect(page, "prop('sample','--normal')", "unlayered");
		expect(page, "prop('sample','--inline')", "inline");
		expect(page, "prop('sample','--important')", "sheet");
		expect(page, "prop('sample','--quoted')", "\"x; y: var(--never)\"");
		expect(page, "prop('sample','--A')", "10px");
		expect(page, "prop('sample','--a')", "11px");
		expect(page, "prop('sample','--local')", "3px");
		expect(page, "prop('sample','--old')", "10px");
		expect(page, "prop('sample','--copy')", "27px");
		expect(page, "prop('sample','--cycle')", "");
		expect(page, "prop('sample','--cycle2')", "");
		expect(page, "prop('sample','--recover')", "15px");
		expect(page, "prop('sample','--lazy')", "11px");
		expect(page, "prop('sample','color')", "rgb(0, 0, 128)");
		expect(page, "prop('sample','font-size')", "10px");
		expect(page, "prop('sample','font-weight')", "600");
		expect(page, "prop('sample','line-height')", "27px");
		expect(page, "prop('sample','background-color')", "rgb(180, 6, 95)");
	}

	private static void layout(WebPage page) {
		expect(page, "rect('sample')", "32,32,168,50");
		expect(page, "prop('sample','padding-left')", "15px");
		expect(page, "prop('sample','padding-right')", "15px");
		expect(page, "prop('panel','border-left-width')", "2px");
		expect(page, "prop('panel','border-left-color')", "rgb(17, 34, 51)");
		expect(page, "rect('math')", "20,270,100,100");
		expect(page, "rect('nested')", "30,414,85,24");
		expect(page, "rect('first')", "225,270,50,20");
		expect(page, "rect('second')", "285,270,150,20");
		expect(page, "prop('math','background-color')", "rgb(0, 128, 0)");
		expect(page, "prop('tail','color')", "rgb(102, 51, 153)");
		pixel(20, 80, 0x112233);
		pixel(35, 60, 0xb4065f);
		pixel(205, 60, 0xeef0f2);
		pixel(520, 50, 0x7f7fff);
		pixel(65, 335, 0x008000);
		pixel(257, 275, 0x00ff00);
		pixel(301, 275, 0x0000ff);
	}

	private static void interaction(WebPage page) {
		page.move(80, 50);
		draw(page, WIDTH);
		pixel(80, 50, 0xff0000);
		page.move(-1, -1);
		draw(page, WIDTH);
		pixel(80, 50, 0xb4065f);
		page.evaluate("el('sample').focus()");
		draw(page, WIDTH);
		pixel(20, 80, 0x00ff00);
		page.evaluate("el('sample').blur()");
		page.evaluate("el('panel').classList.add('selected')");
		draw(page, WIDTH);
		expect(page, "prop('sample','color')", "rgb(255, 165, 0)");
		expect(page, "rect('sample')", "32,32,148,50");
		expect(page, "prop('tail','--sibling')", "yes");
		expect(page, "prop('panel','--contains')", "no");
		page.evaluate("el('sample').setAttribute('data-chosen','')");
		draw(page, WIDTH);
		expect(page, "prop('panel','--contains')", "yes");
		page.evaluate("el('panel').classList.remove('selected')");
		page.evaluate("el('sample').removeAttribute('data-chosen')");
		draw(page, WIDTH);
		expect(page, "prop('panel','--contains')", "no");
		expect(page, "prop('tail','--sibling')", "");
		expect(page, "rect('sample')", "32,32,168,50");
		page.evaluate("el('panel').style.setProperty('--A', '32px')");
		draw(page, WIDTH);
		expect(page, "prop('sample','--old')", "10px");
		expect(page, "prop('sample','--A')", "32px");
		page.evaluate("el('extra').textContent = '#sample{background:hsl(.5turn 100% 50%)}'");
		draw(page, WIDTH);
		pixel(80, 50, 0x00ffff);
	}

	private static void responsive(WebPage page) {
		expect(page, "rect('responsive')", "450,160,240,54");
		expect(page, "matchMedia('(width >= 48rem)').matches", "true");
		expect(page, "matchMedia('print, (orientation: portrait)').matches", "false");
		expect(page, "matchMedia('(resolution: 96dpi)').matches", "true");
		expect(page, "matchMedia('(min-width:calc(59em + 16px))').matches", "true");
		draw(page, 600);
		expect(page, "rect('responsive')", "450,160,60,54");
		expect(page, "rect('nested')", "30,414,40,24");
		expect(page, "matchMedia('(width >= 48rem)').matches", "false");
		draw(page, WIDTH);
		expect(page, "rect('responsive')", "450,160,240,54");
	}

	private static void reuse(WebPage page) {
		// Exercise eviction, the five common states, and an unrelated parent
		// change. Explicit inheritance also applies to non-inherited properties.
		expect(page, """
				(() => {
				    const panel = el('cache'), child = el('tile'), style = panel.style;
				    style.setProperty('--Caption','"a; b: c"','important');
				    style.setProperty('background-color','lime','important');
				    if (style.backgroundColor !== 'lime' || style.getPropertyPriority('background-color') !== 'important')
				        return 'priority';
				    if (prop('tile','background-color') !== 'rgb(0, 255, 0)') return 'explicit initial';
				    for (let i = 0; i < 21; i++) {
				        const n = i < 11 ? i : i % 5;
				        style.backgroundColor = 'rgb(' + n + ', 3, 7)';
				        style.color = 'rgb(1, 2, ' + n + ')';
				        style.setProperty('--tileWidth', (n + 10) + 'px');
				        if (style.getPropertyPriority('background-color') !== '') return 'overwritten priority';
				        if (style.getPropertyValue('--Caption') !== '"a; b: c"') return 'quoted custom';
				        if (prop('tile','background-color') !== 'rgb(' + n + ', 3, 7)') return 'background ' + n;
				        if (prop('tile','color') !== 'rgb(1, 2, ' + n + ')') return 'color ' + n;
				        if (child.offsetWidth !== n + 10) return 'size ' + n;
				    }
				    if (style.removeProperty('--Caption') !== '"a; b: c"') return 'removed value';
				    if (style.getPropertyValue('--Caption') !== '') return 'stale value';
				    return 'ok';
				})()
				""", "ok");
		draw(page, WIDTH);
		pixel(452, 326, 0x000307);
		page.evaluate("el('cache').style.setProperty('--tileWidth','27px')");
		draw(page, WIDTH);
		expect(page, "rect('tile')", "450,320,27,24");
	}

	static void expect(WebPage page, String expr, String expected) {
		String result = page.evaluate(expr);
		if (!expected.equals(result)) throw new AssertionError(expr + " expected " + expected + " got " + result);
		checks++;
	}

	static void draw(WebPage page, int width) {
		GL43C.glViewport(0, 0, width, HEIGHT);
		GL43C.glClearColor(1, 1, 1, 1);
		GL43C.glClear(GL43C.GL_COLOR_BUFFER_BIT);
		page.draw(width, HEIGHT, 1);
		if (GL43C.glGetError() != GL43C.GL_NO_ERROR) throw new AssertionError("OpenGL error");
	}

	static void pixel(int x, int y, int expected) {
		try (var stack = MemoryStack.stackPush()) {
			var buffer = stack.mallocInt(1);
			GL43C.glReadPixels(x, HEIGHT - 1 - y, 1, 1, GL43C.GL_BGRA, GL43C.GL_UNSIGNED_BYTE, buffer);
			int actual = buffer.get(0) & 0xffffff;
			if (!near(actual, expected))
				throw new AssertionError("pixel (%d,%d) expected #%06x got #%06x".formatted(x, y, expected, actual));
			checks++;
		}
	}

	private static boolean near(int actual, int expected) {
		for (int shift = 0; shift <= 16; shift += 8)
			if (Math.abs((actual >> shift & 255) - (expected >> shift & 255)) > 1) return false;
		return true;
	}

	private static void selectors() {
		// Count actual css-select calls without changing their inputs or outputs.
		// The work bound is deterministic even on a busy build machine.
		try (var page = new WebPage("""
				<html><head><style></style></head><body><main></main><script>
				const compile = globalThis.__selector;
				let matches = 0;
				globalThis.__selector = tokens => {
				    const test = compile(tokens);
				    return node => { matches++; return test(node); };
				};
				const style = ['main { display:flex; flex-wrap:wrap; width:512px }'];
				const items = [];
				for (let i = 0; i < 512; i++) {
				    style.push('.cell-' + i + '{width:16px;height:16px;background:#13579b}');
				    style.push('.cell-' + i + '[data-on]{background:#e97731}');
				    items.push('<div class="cell-' + i + '"></div>');
				}
				document.querySelector('style').textContent = style.join('');
				document.querySelector('main').innerHTML = items.join('');
				const cell = document.querySelector('.cell-511');
				</script></body></html>
				""")) {
			draw(page, WIDTH);
			pixel(504, 248, 0x13579b);
			int cold = Integer.parseInt(page.evaluate("matches"));
			page.evaluate("(matches = 0, cell.setAttribute('data-on',''))");
			draw(page, WIDTH);
			pixel(504, 248, 0xe97731);
			int edit = Integer.parseInt(page.evaluate("matches"));
			page.evaluate("(matches = 0, cell.setAttribute('data-ignore',''))");
			draw(page, WIDTH);
			int ignored = Integer.parseInt(page.evaluate("matches"));
			System.out.printf("512 elements, 1025 rules, predicate calls first=%d edit=%d unrelated=%d%n",
					cold, edit, ignored);
			if (cold < 512 || cold > 1024 || edit < 1 || edit > 2 || ignored != 0)
				throw new AssertionError("Selector candidate work exceeded the indexed subset");
			checks++;
		}
	}

	private static final String DOCUMENT = """
			<!doctype html><html><head><style>
			@layer theme, base, components, utilities;
			@property --local { syntax:"<length>"; inherits:false; initial-value:3px }
			@layer theme {
			    :root,:host { --spacing:.25rem; --tone:oklch(50% .2 0); font-size:20px; color:navy;
			        --A:10px; --a:11px; --old:var(--A) }
			    #sample { --rollback:theme }
			}
			@layer base {
			    * { box-sizing:border-box }
			    body { margin:0 }
			    #sample { --layer:base !important; --normal:base; --important:sheet !important;
			        --inline:sheet !important; background:maroon }
			}
			@layer components {
			    #sample { --layer:components !important; --rollback:components !important;
			        --rollback:revert-layer !important; --normal:components }
			}
			@layer utilities {
			    .fill { background-color:var(--tone) }
			    .hover\\:bg-red { &:hover { @media (hover:hover) { background:red } } }
			    .pad-3 { padding:calc(var(--spacing) * 3) }
			    .alpha\\/50 { background:color-mix(in oklab, blue 50%, transparent) }
			    .md\\:w-quarter { @media (48rem <= width < 65rem) and (orientation:landscape) { width:25vw } }
			}
			#panel { position:absolute; top:20px; left:20px; width:400px; height:220px;
			    background:#eef0f2; padding-inline:10px; padding-block:10px; border:2px solid #112233;
			    font:italic 600 18px/150% "Segoe UI",sans-serif; --contains:no; --local:9px }
			#panel:focus-within { border-color:lime }
			#panel:has(> [data-chosen]) { --contains:yes }
			#sample { width:calc(50% - 1rem); height:clamp(30px, calc(2rem + 10px), 90px);
			    font-size:10px; --quoted:"x; y: var(--never)";
			    --cycle:var(--cycle2); --cycle2:var(--cycle,blue);
			    --copy:var(--missing, var(--missing2, 27px));
			    --recover:var(--cycle, var(--missing, 15px)); --lazy:var(--a,var(--lazy));
			    --count:id; --order:first; --order:last }
			:is(.item, #absent) { --is:specific }
			:not(.skip, #absent).item { --not:specific }
			.item.item { --is:wrong; --not:wrong; --list:class }
			.item, #absent { --list:wrong }
			[id="sample"] { --selector:attribute; --normal:unlayered; --layer:wrong !important }
			button { --where:type }
			:where(#sample) { --where:wrong; --selector:wrong }
			$many { --count:wrong }
			.selected > #sample { color:orange; width:calc(50% - 2rem) }
			.selected + #tail { --sibling:yes }
			#tail { position:absolute; left:450px; top:20px; width:100px; height:80px; color:rebeccapurple }
			#math { position:absolute; left:20px; top:270px; height:max(calc(10px * 10),70px);
			    width:min(calc(100px + 1rem),clamp(100px,20px,50px)); background:hsl(120 100% 25%) }
			#bar { position:absolute; left:225px; top:270px; width:210px; height:20px;
			    display:flex; flex-flow:row nowrap; gap:10px; align-items:stretch }
			#first { flex:0 0 50px; background:hwb(120 0% 0%) }
			#second { flex:1; background:color(srgb 0 0 1) }
			#cache { position:absolute; left:450px; top:320px; width:100px; height:24px; --tileWidth:10px }
			#tile { width:var(--tileWidth); height:24px; background-color:inherit }
			#nest { position:absolute; left:20px; top:404px; padding:10px; width:calc(50% - 80px) }
			#nest > div { width:calc(50% - 10px) }
			#nested { width:calc(50% - 5px); height:clamp(none, 1em / 1rem * 24px, none) }
			@layer base { #responsive { position:absolute; top:160px; left:450px; width:10vw; height:10vh } }
			</style><style id="extra"></style></head><body>
			<section id="panel"><button id="sample" class="item fill pad-3 hover:bg-red"
			    style="--inline:inline !important; --important:wrong"></button></section>
			<div id="tail" class="alpha/50"></div>
			<div id="math"></div><div id="bar"><div id="first"></div><div id="second"></div></div>
			<div id="responsive" class="md:w-quarter"></div>
			<div id="cache"><div id="tile"></div></div>
			<div id="nest"><div><div id="nested"></div></div></div>
			<script>
			const el = id => document.getElementById(id);
			const prop = (id,key) => getComputedStyle(el(id)).getPropertyValue(key);
			const rect = id => {
			    const {x,y,width,height} = el(id).getBoundingClientRect();
			    return [x,y,width,height].join(',');
			};
			</script></body></html>
			""".replace("$many", ".item".repeat(101));
}
