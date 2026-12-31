import java.util.Arrays;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.graalvm.polyglot.PolyglotException;
import org.lwjgl.opengl.GL43C;

import dev.flywheelui.web.WebPage;

/** Compare retained updates with a full rebuild on the same device. No timings here. */
public final class RuntimeProbe {
	private static final int W = 320, H = 240;
	private static int assertions;
	private static final String HTML = """
			<!doctype html><html><head><style>
			* { box-sizing:border-box }
			body { margin:0; color:#131313 }
			#plane { position:absolute; left:24px; top:24px; width:80px; height:40px; background:#0055ff }
			#plane.hot { background:#ff1133; border-radius:10px }
			#plane.hot + #name { color:green }
			#name { position:absolute; left:20px; top:84px; width:120px; height:40px; font:16px monospace }
			#track { position:absolute; left:160px; top:50px; width:70px; height:60px; overflow:hidden }
			#track div { width:110px; height:100px; background:#00eeaa }
			#badge { position:absolute; left:36px; top:150px; width:96px; height:40px; background:#112233 }
			#badge:hover { background:#cc1144 }
			#badge:active { background:#eedd66 }
			#many { position:absolute; left:0; top:220px; height:20px; display:flex }
			#many i { width:1px; height:1px; background:black }
			#many i:hover { background:yellow }
			</style></head><body>
			<div id="plane"></div><div id="name"><span>ABCD</span></div>
			<div id="track"><div></div></div><button id="badge">Zoom</button>
			<div id="many"></div>
			<script>
			const el = id => document.getElementById(id), plane = el('plane'), badge = el('badge')
			el('many').innerHTML = '<i></i>'.repeat(256)
			plane.onclick = () => aicSend('plane')
			document.addEventListener('keydown', event => {if (event.key === 'p') event.preventDefault()})
			</script></body></html>""";

	public static void main(String[] args) throws Exception {
		System.setProperty("flywheelui.profile", "true");
		try (var window = new ProbeWindow(false)) {
			try (var page = new WebPage(HTML)) {
				page.advance(0);
				var baseline = image(page);
				check(pixel(baseline,30,30) == 0xff0055ff, "initial plane");
				check(pixel(baseline,228,78) == 0xff00eeaa && pixel(baseline,232,78) == 0xff000000, "clip");
				check(page.handleKey("p", false, false) && !page.handleKey("x", false, false), "host key routing");
				page.evaluate("(() => { globalThis.changes=0; new MutationObserver(r => changes+=r.length)" +
						".observe(document.body,{subtree:true,attributes:true}) })()");
				page.move(120,182);
				int hover = pixel(image(page),120,182);
				check(hover == 0xffcc1144, "hover state " + Integer.toHexString(hover) + " " + page.evaluate(
						"[document.elementFromPoint(120,182)?.id,getComputedStyle(badge).backgroundColor," +
						"__pointerStates['data-fw-hover'].has(badge),__selector('[data-fw-hover]')(badge)].join(',')"));
				page.mouse(120,182,true);
				check(pixel(image(page),120,182) == 0xffeedd66, "pressed state");
				page.mouse(120,182,false);
				page.move(-1,-1);
				check(Arrays.equals(baseline,image(page)), "release");
				check("0".equals(page.evaluate("changes")), "pointer generated DOM mutations");
				page.evaluate("badge.onpointerdown=e=>badge.setPointerCapture(e.pointerId)");
				page.evaluate("badge.onpointercancel=()=>aicSend('cancel')");
				page.evaluate("badge.onclick=()=>aicSend('unexpected')");
				page.mouse(120,182,true);
				page.cancelPointer();
				check("cancel".equals(page.pollAction()) && page.pollAction() == null, "canceled pointer clicked");
				check(Arrays.equals(baseline,image(page)), "cancel state");
				equivalent(page,"badge.style.backgroundColor='#55cc44'",1,false);
				equivalent(page,"badge.style.borderRadius='18px'",1,false);
				equivalent(page,"badge.style.transform='translate(30px,1px)'",2,false);
				equivalent(page,"badge.style.opacity='0.35'",2,false);
				equivalent(page,"el('name').style.color='#e12828'",3,false);
				equivalent(page,"el('name').firstChild.textContent='DCBA'",1,false);
				equivalent(page,"plane.className='hot'",0,true);
				equivalent(page,"plane.style.transform='rotate(90deg)'",1,false);
				check("plane".equals(page.evaluate("document.elementFromPoint(64,12)?.id")),"rotated center");
				check(!"plane".equals(page.evaluate("document.elementFromPoint(28,36)?.id")),"rotated exterior");
				page.mouse(64,12,true);
				page.mouse(64,12,false);
				check("plane".equals(page.pollAction()),"transformed pointer");
				equivalent(page,"el('track').firstChild.style.transform='translateX(16px)'",1,false);
				equivalent(page,"el('track').style.width='92px'",0,true);
				equivalent(page,"el('track').style.display='none'",0,true);
				equivalent(page,"el('track').style.display='block'",0,true);
				equivalent(page,"el('name').innerHTML='<strong>Bold</strong><em>Italic</em>'",0,true);
				equivalent(page,"el('name').style.setProperty('--Test','orange')",5,false);
				page.trace().reset();
				for (int i = 1; i <= 256; i++) {
					page.advance(i);
					page.prepare(W,H,1);
				}
				check(page.trace().sample().passes() == 0 && !page.dirty() && Double.isInfinite(page.nextWakeupMillis()),
						"idle should skip the entire scene");
				check(GL43C.glGetError() == 0, "GL error");
			}
			stacking();
			isolated();
		} finally {
			WebPage.shutdown();
		}
		System.out.println("PASS " + assertions + " runtime isolation, sparse invalidation and full-frame parity checks");
	}

	private static void stacking() {
		try (var page = new WebPage("""
				<html><head><style>
				body { margin:0 }
				#group, #popup, #cover { position:absolute; width:100px; height:100px; left:0; top:0 }
				#group { background:#ffffff }
				#popup { background:#33cc99; z-index:7 }
				#cover { background:#ca3311; z-index:2 }
				</style></head><body>
				<div id="group"><div id="popup"></div></div><div id="cover"></div>
				<script>
				const group = document.getElementById('group')
				const popup = document.getElementById('popup')
				document.addEventListener('click',e=>aicSend(e.target.id))
				</script></body></html>""")) {
			layer(page, "popup", 0xff33cc99);
			page.trace().reset();
			page.evaluate("group.style.zIndex='1'");
			layer(page, "cover", 0xffca3311);
			check(page.trace().sample().layouts() == 0, "stacking forced layout");
			page.evaluate("group.style.zIndex='3'");
			layer(page, "popup", 0xff33cc99);
			page.evaluate("popup.style.zIndex='-1'");
			layer(page, "popup", 0xff33cc99);
			page.evaluate("popup.style.pointerEvents='none'");
			layer(page, "group", 0xff33cc99);
			page.evaluate("popup.style.pointerEvents='auto'");
			page.evaluate("popup.style.zIndex='7'");
			page.evaluate("group.style.zIndex='auto'");
			page.evaluate("group.style.transform='translateX(1px)'");
			layer(page, "cover", 0xffca3311);
			page.evaluate("group.style.transform='none'");
			layer(page, "popup", 0xff33cc99);
			// Deliberately no prepare(), draw(), or DOM read between an edit and input.
			page.evaluate("group.inert=true");
			clickLayer(page, "cover");
			check("true".equals(page.evaluate("group.hasAttribute('inert') && group.inert")), "inert reflection");
			layer(page, "cover", 0xff33cc99);
			page.evaluate("group.inert=false");
			clickLayer(page, "popup");
			page.evaluate("popup.style.visibility='hidden'");
			clickLayer(page, "cover");
			page.evaluate("popup.style.visibility='visible'");
			clickLayer(page, "popup");
			page.evaluate("popup.style.transform='translateX(125px)'");
			clickLayer(page, "cover");
			page.evaluate("popup.style.removeProperty('transform')");
			clickLayer(page, "popup");
			page.evaluate("globalThis.sheet=document.querySelector('style')");
			page.evaluate("globalThis.baseCss=sheet.textContent");
			page.evaluate("sheet.textContent=baseCss+'#popup:is(:active){transform:translateX(125px)}'");
			image(page);
			page.mouse(15,15,true);
			page.mouse(15,15,false);
			check(page.pollAction() == null, "active transform changed the release target");
			page.evaluate("sheet.textContent=baseCss+'#popup:active{background:red}'");
			image(page);
			page.trace().reset();
			clickLayer(page, "popup");
			check(page.trace().sample().passes() == 0, "color-only active forced an intermediate update");
			page.evaluate("sheet.textContent=baseCss+'#popup:active{background:linear-gradient(red,blue);box-shadow:2px 2px black}'");
			image(page);
			page.trace().reset();
			clickLayer(page, "popup");
			check(page.trace().sample().passes() == 0, "decorations triggered a hit-test layout");
		}
	}

	private static void layer(WebPage page, String id, int color) {
		check(pixel(image(page), 15, 15) == color, "paint layer " + id);
		check(id.equals(page.evaluate("document.elementFromPoint(15,15).id")), "hit layer " + id);
		clickLayer(page, id);
	}

	private static void clickLayer(WebPage page, String id) {
		page.mouse(15,15,true);
		page.mouse(15,15,false);
		check(id.equals(page.pollAction()), "dispatch layer " + id);
	}

	private static void isolated() throws Exception {
		String simple = "<html><head></head><body><script>globalThis.token=12</script></body></html>";
		try (var pool = Executors.newSingleThreadExecutor(); var first = new WebPage(simple)) {
			first.evaluate("globalThis.token=99");
			var second = pool.submit(() -> {
				try (var page = new WebPage(simple)) {
					page.prepare(90,90,1);
					return page.evaluate("""
							(() => {
							    let denied = false
							    try { Java.type("java.lang.String") } catch { denied = true }
							    return [token,denied,typeof fetch].join(',')
							})()""");
				}
			});
			first.prepare(90,90,1);
			String result = second.get(60,TimeUnit.SECONDS);
			check("12,true,undefined".equals(result), "isolated realm / host access " + result);
			try (var broken = new WebPage("<html><body><script>throw Error('invalid fixture')</script></body></html>")) {
				throw new AssertionError("Failed load published");
			} catch (PolyglotException expected) {
				check(expected.getMessage().contains("invalid fixture"), "constructor failure");
			}
			var tasks = new java.util.ArrayDeque<Runnable>();
			var queued = WebPage.warmUpAsync(tasks::addLast, 1);
			check(!queued.isDone() && tasks.size() == 1, "warm-up must be deferred");
			WebPage.shutdown();
			tasks.removeFirst().run();
			check(queued.isDone() && !queued.isCompletedExceptionally(), "retired warm-up");
			try (var next = new WebPage(simple)) {
				check("99".equals(first.evaluate("token")) && "12".equals(next.evaluate("token")), "retirement with live context");
			}
		}
	}

	private static void equivalent(WebPage page, String change, int limit, boolean allowLayout) {
		page.trace().reset();
		page.evaluate(change);
		check(page.dirty(), "invalidation for " + change);
		var actual = image(page);
		var trace = page.trace().sample();
		if (limit > 0) check(trace.visits() <= limit, change + " visits " + trace.visits());
		if (!allowLayout) check(trace.layouts() == 0, change + " unexpected reflow");
		page.trace().reset();
		page.evaluate("(() => {const c=document.createComment('force');document.body.appendChild(c);c.remove()})()");
		var rebuilt = image(page);
		check(page.trace().sample().visits() >= 256 && page.trace().sample().layouts() >= 1, "force full rebuild");
		check(Arrays.equals(actual,rebuilt), "incorrect partial change " + change + " at " + Arrays.mismatch(actual,rebuilt));
	}

	private static int[] image(WebPage page) {
		page.prepare(W,H,1);
		GL43C.glViewport(0,0,W,H);
		GL43C.glClearColor(0,0,0,1);
		GL43C.glClear(GL43C.GL_COLOR_BUFFER_BIT);
		page.draw(W,H,1);
		var pixels = new int[W*H];
		GL43C.glReadPixels(0,0,W,H,GL43C.GL_BGRA,GL43C.GL_UNSIGNED_BYTE,pixels);
		return pixels;
	}

	private static int pixel(int[] pixels, int x, int y) { return pixels[(H-1-y)*W+x]; }

	private static void check(boolean condition, String message) {
		if (!condition) throw new AssertionError(message);
		assertions++;
	}
}
