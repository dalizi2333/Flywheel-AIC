import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.regex.Pattern;

import dev.flywheelui.web.WebPage;

/** Real GraalJS, LinkeDOM and Taffy, independent of GLFW. Downloads are opt-in from this probe only. */
public final class ApiProbe {
	static final String REVISION = "7044bdbb5896c941344bb8807916d4037c2c562e";
	private static final String FIXTURES = """
			resize-observer/entry-size-arrays-cached.html f23fcf482d5288b034bfd634a4f1274573cfb975415676b047f8b45762560c3e
			resize-observer/ordering.html ffa58620d55278348d386448f2956107c6191715be0934f54f2197e3ff0d961f
			intersection-observer/observer-attributes.html a9cc00b377feaa8ab0797c420c6e54614b7038fa50ec5d9c21d1e82c789c0126
			intersection-observer/observer-exceptions.html c7387deddbd9e2a4c9b057ea799e252ef4b2e1a39e07fa8c5922361495bd1523
			intersection-observer/observer-callback-arguments.html 52a2b06b42a10dc2e579bc6a4a1e0058ba793ed91592936a97ab0e098a9ce13f
			css/cssom-view/offsetParent-fixed.html 3b671c3d88ed4e7c60b21d93294f2877562148e8aced123034d8ba86e8b3642d
			css/cssom-view/DOMRectList.html c530b9f596da642926ad90cb17456cde35e6e8fbf2dc2c61a619e657930c42fc
			dom/events/AddEventListenerOptions-once.any.js 9446ac20ed90dba10bb2cad56ae9fb67e57677b8930ce1703218564e172cd302
			dom/events/AddEventListenerOptions-passive.any.js 521c3c08a44b4aaab640dc5fdd0140afed0b9d3f5c290327aeed8824f4482e3c
			dom/events/AddEventListenerOptions-signal.any.js 26d439086c069f05f930ee3a3fda181e0034b489a89a7031696106cbdd97bc4c
			dom/events/Event-dispatch-bubbles-false.html f4a5214354110d1618aa10935c0f8449439ee5f22dd5bb840b9e2c9dba207682
			dom/events/Event-dispatch-bubbles-true.html 5b5dd38907cb8edda62a2c4ec909009c9648e6fd586a5ebc4e5fadc24ca400eb
			dom/events/Event-dispatch-order-at-target.html bd71385b4ba37db435e2abd4dfb2a1f63824e63ccba3e08d010abc812eb47e68
			dom/events/Event-dispatch-order.html eab3c16fe04011aab013c4454f80bd56b7117e4d6e01c3b182dd18a2386b0bbf
			dom/events/Event-dispatch-target-moved.html 4bea9c1e8d599aa06d6f833d35a6dc60fb94c6a0be34301b0a961cc94ec4a8ce
			dom/events/Event-dispatch-target-removed.html b5c3166a0ec16ffc4a482e83f416f3ad01ef4acd7b46f045c5486bfbed08d189
			dom/events/EventTarget-add-remove-listener.any.js f1c1c806afb2a3fa88e8fc8e8c1fbbe2c1c9d3d5b7a5cc0df96680717f46f830
			dom/events/EventTarget-constructible.any.js f345e70db0bfcfe8a6a5e0ba4251ad55c79ce6955998991243d6e3277b80ae0e
			dom/events/EventTarget-dispatchEvent-returnvalue.html a1892b3d3f67f32c7c623768ac3d080e92fa3138b42fa52e8a4f0f4a2ece29e6
			css/cssom-view/elementFromPoint-parameters.html 8729ff2c0484ab94fdfa99db02f0503e8541bbe3322d2c1e45a7ff31c629ad81
			css/selectors/not-specificity.html b27dcba6d8eed0124dcd5b959dd5565a1adefa17037f7a56c3ae3e3a966144ff
			css/selectors/has-specificity.html e117be61b35faf276c1465a39a7cb1914ac16d49fcd55f61d36ce875d1e5a24b
			css/selectors/is-specificity.html a43e2b30165ab8f4c5503b425c59b44afd1914e243e5e9c8e123829ad2a4f065
			css/css-cascade/layer-basic.html 03af0e7afcc5b1b7a39657f61e49fd9f898b3e60bfd8760bec22a7bf50cb1b75
			css/css-cascade/layer-important.html 10bf97f54563b7db36c600c3ad6e18243dba0a9204b60b4a10fda5e9de2b0096
			css/css-cascade/layer-vs-inline-style.html 3d6d5789b9d017c7c4b6a5625eed7393c7393713ff24435437a192b60c478984
			css/css-variables/variable-cycles.html a787dbc45d029c765d144309e0c003e731986595ced4555dae217e531dae39f7
			""";
	private static final Pattern SCRIPT = Pattern.compile("(?is)<script\\b([^>]*)>(.*?)</script\\s*>");
	private static final Pattern EXTERNAL = Pattern.compile("(?i)\\bsrc\\s*=\\s*['\"]?([^'\"\\s>]+)");

	private ApiProbe() {}

	public static void main(String[] args) throws Exception {
		try {
			switch (args.length == 0 ? "" : args[0]) {
				case "" -> local();
				case "--fetch-wpt", "--wpt" -> runSelection(args);
				default -> throw new IllegalArgumentException("Expected no options or --[fetch-]wpt [path regex]");
			}
		} finally {
			WebPage.shutdown();
		}
	}

	private static void local() {
		geometryAndScrolling();
		nestedScrolling();
		observerOrdering();
		pointerAndFocus();
		eventProperties();
		textAndComposition();
		pointerEditing();
		editableContent();
		rangeAndSelection();
		vueOverlay();
		System.out.println("PASS Web APIs, " + assertions + " assertions");
	}

	private static int assertions;

	private static WebPage document(String contents) {
		return new WebPage("<!doctype html><html><head><style>body{margin:0;width:100%;height:100%}</style></head>"
				+ "<body>" + contents + "</body></html>");
	}

	private static void run(WebPage page, String code) {
		page.evaluate("(() => {" + code + "})()");
	}

	private static void expect(WebPage page, String expression, String expected) {
		String result = page.evaluate(expression);
		if (!expected.equals(result)) throw new AssertionError(expression + " expected [" + expected + "] got [" + result + "]");
		assertions++;
	}

	private static void geometryAndScrolling() {
		try (var p = document("""
				<style>
				#port {position:absolute;left:20px;top:30px;width:240px;height:100px;overflow:auto}
				#tile {position:absolute;left:15px;top:12px;width:100px;height:30px;transform:translate(8px,3px);color:red}
				#far {position:absolute;left:0;top:260px;width:480px;height:40px}
				#cover {position:absolute;left:40px;top:45px;width:30px;height:30px;pointer-events:none}
				#sized {position:absolute;left:420px;top:20px;width:100px;height:50px;padding:3px 7px;
				    border:2px solid red;box-sizing:content-box}
				#large {position:absolute;left:10px;top:740px;width:50px;height:60px}
				#fixed {position:fixed;top:10px;left:300px;width:30px;height:20px}
				</style>
				<div id=port><div id=tile></div><div id=far></div></div>
				<div id=cover></div><div id=sized></div><div id=large></div><div id=fixed></div>
				<script>
				const $ = id => document.getElementById(id), port=$('port'), tile=$('tile'), sized=$('sized');
				const changes = [], style = getComputedStyle(tile);
				port.addEventListener('scroll', () => changes.push(port.scrollTop));
				const rect = el => { const {x,y,width,height} = el.getBoundingClientRect(); return [x,y,width,height]; };
				</script>
				""")) {
			p.prepare(800,600,2);
			expect(p,"[innerWidth,innerHeight,devicePixelRatio,document.documentElement.clientWidth]","800,600,2,800");
			expect(p,"rect(tile)","43,45,100,30");
			expect(p,"[tile.offsetParent === port,tile.offsetLeft,tile.offsetTop,tile.offsetWidth]","true,15,12,100");
			expect(p,"[sized.clientLeft,sized.clientTop,sized.clientWidth,sized.clientHeight]","2,2,114,56");
			expect(p,"[sized.offsetWidth,sized.offsetHeight,getComputedStyle(sized).width]","118,60,100px");
			expect(p,"[style.width,style.color,style.getPropertyValue('transform')]","100px,rgb(255, 0, 0),matrix(1, 0, 0, 1, 8, 3)");
			expect(p,"document.elementsFromPoint(50,50).map(el => el.id || el.localName)","tile,port,body,html");
			expect(p,"document.elementFromPoint(-1,50)","null");
			expect(p,"($('cover').style.pointerEvents='auto',document.elementFromPoint(50,50).id)","cover");
			expect(p,"(tile.style.width='120px',style.width)","120px");
			expect(p,"(tile.style.color='blue',style.color)","rgb(0, 0, 255)");
			expect(p,"(tile.style.color='rgba(1,2,3,.5)',style.color)","rgba(1, 2, 3, 0.5)");
			expect(p,"(tile.style.display='none',tile.getClientRects().length)","0");
			expect(p,"(tile.style.display='block',rect(tile))","43,45,120,30");
			expect(p,"[port.clientWidth,port.scrollWidth,port.clientHeight,port.scrollHeight]","240,480,100,300");
			run(p,"port.addEventListener('wheel',e => e.preventDefault(),{once:true});");
			p.wheel(110,60,0,20,0);
			expect(p,"port.scrollTop","0");
			p.wheel(110,60,0,20,0);
			expect(p,"[port.scrollTop,rect(tile),tile.offsetTop]","20,43,25,120,30,12");
			expect(p,"document.elementFromPoint(110,27) === tile","false");
			run(p,"port.scrollBy({left:20,top:5}); port.scrollTo(1000,1000);");
			p.prepare(800,600,2);
			expect(p,"[port.scrollLeft,port.scrollTop,changes]","240,200,200");
			expect(p,"rect($('far'))","-220,90,480,40");
			run(p,"tile.scrollIntoView({block:'start',inline:'start'});");
			expect(p,"[port.scrollLeft,port.scrollTop]","23,15");
			run(p,"window.scrollTo(0,1000)");
			expect(p,"[scrollY,document.scrollingElement.scrollTop,visualViewport.pageTop]","200,200,200");
			expect(p,"rect($('fixed'))","300,10,30,20");
			expect(p,"rect(port)","20,-170,240,100");
			expect(p,"Object.values(new DOMRect(6,8,-4,-2).toJSON())","6,8,-4,-2,2,6,6,8");
		}
	}

	private static void nestedScrolling() {
		try (var p = document("""
				<style>
				#outer {position:absolute;left:12px;top:12px;width:220px;height:120px;overflow:auto}
				#inner {position:absolute;left:0;top:0;width:200px;height:80px;overflow:auto}
				#item {position:absolute;left:0;top:150px;width:120px;height:30px}
				#end {position:absolute;top:419px;width:1px;height:1px}
				</style>
				<div id=outer><div id=inner><div id=item></div></div><div id=end></div></div>
				<script>
				const outer=document.querySelector('#outer'), inner=document.querySelector('#inner');
				const item=document.querySelector('#item'), scrollEvents=[];
				outer.onscroll=()=>scrollEvents.push('outer');
				inner.onscroll=()=>scrollEvents.push('inner');
				</script>
				""")) {
			p.prepare(480,320,1);
			expect(p,"[outer.scrollHeight,inner.scrollHeight]","420,180");
			p.wheel(20,20,0,1,2);
			expect(p,"[inner.scrollTop,outer.scrollTop]","80,0");
			p.wheel(20,20,0,30,0);
			expect(p,"[inner.scrollTop,outer.scrollTop]","100,0");
			run(p,"inner.style.overscrollBehavior='contain'");
			p.wheel(20,20,0,30,0);
			expect(p,"outer.scrollTop","0");
			run(p,"inner.style.overscrollBehavior='auto'");
			p.wheel(20,20,0,30,0);
			p.prepare(480,320,1);
			expect(p,"[inner.scrollTop,outer.scrollTop,item.getBoundingClientRect().top]","100,30,32");
			expect(p,"scrollEvents","inner,outer");
			expect(p,"document.elementFromPoint(20,40)===item","true");
			run(p,"inner.scrollTop=0; outer.scrollTop=130; item.scrollIntoView({block:'end',container:'nearest'});");
			expect(p,"[inner.scrollTop,outer.scrollTop]","100,130");
			run(p,"item.scrollIntoView({block:'nearest'})");
			expect(p,"item.getBoundingClientRect().top","12");
			run(p,"item.remove()");
			expect(p,"[inner.scrollTop,inner.scrollHeight]","0,80");
		}
	}

	private static void observerOrdering() {
		try (var p = document("""
				<style>
				#clipper {position:absolute;left:20px;top:40px;width:200px;height:100px;overflow:auto}
				#child {position:absolute;left:0;top:60px;width:100px;height:80px}
				#spacer {position:absolute;top:400px;width:1px;height:1px}
				</style>
				<div id=clipper><div id=child></div><div id=spacer></div></div>
				<script>
				const port=document.getElementById('clipper'), child=document.getElementById('child');
				const calls=[], ratios=[], sizes=[], media=[];
				const io=new IntersectionObserver(entries => {
				    calls.push('intersection');
				    ratios.push(...entries.map(e=>e.intersectionRatio));
				},{root:port,threshold:[.75,1]});
				const ro=new ResizeObserver(([entry]) => {
				    calls.push('resize');
				    sizes.push([entry.contentRect.width,entry.borderBoxSize[0].blockSize,
				        entry.devicePixelContentBoxSize[0].inlineSize]);
				    Promise.resolve().then(()=>calls.push('microtask'));
				});
				io.observe(child);
				ro.observe(child,{box:'device-pixel-content-box'});
				const narrow=matchMedia('(max-width: 600px)');
				narrow.addEventListener('change',e=>media.push(e.matches));
				</script>
				""")) {
			expect(p,"calls.length","0");
			p.prepare(800,600,2);
			expect(p,"calls","resize,microtask,intersection");
			expect(p,"sizes","100,80,200");
			expect(p,"ratios","0.5");
			run(p,"port.scrollTop=10");
			p.prepare(800,600,2);
			expect(p,"ratios.length","1");
			run(p,"port.scrollTop=20");
			p.prepare(800,600,2);
			expect(p,"ratios","0.5,0.75");
			run(p,"port.scrollTop=40");
			p.prepare(800,600,2);
			expect(p,"ratios","0.5,0.75,1");
			run(p,"port.scrollTop=141");
			p.prepare(800,600,2);
			expect(p,"ratios","0.5,0.75,1,0");
			p.prepare(600,400,1);
			expect(p,"[narrow.matches,media]","true,true");
			expect(p,"sizes.at(-1)","100,80,100");
			run(p,"child.style.width='70px'; child.style.width='60px';");
			p.prepare(540,400,1);
			expect(p,"sizes.at(-1)","60,80,60");
			expect(p,"media.length","1");
			run(p,"ro.disconnect(); io.unobserve(child); port.scrollTop=0; child.style.width='120px';");
			p.prepare(960,540,2);
			expect(p,"[media,sizes.length,ratios.length,io.takeRecords().length]","true,false,3,4,0");
		}
	}

	private static void pointerAndFocus() {
		try (var p = document("""
				<style>
				#drag {position:absolute;left:12px;top:12px;width:80px;height:50px}
				#other {position:absolute;left:150px;top:12px;width:80px;height:50px}
				button:focus-visible { background-color: red; }
				</style>
				<button id=drag>Drag</button><button id=other tabindex=1>Target</button><button disabled>Skip</button>
				<script>
				const drag = document.querySelector('#drag'), other = document.querySelector('#other'), events = [];
				const attributes = [];
				const observer = new MutationObserver(records => attributes.push(...records.map(r=>r.attributeName)));
				observer.observe(document.body,{attributes:true,subtree:true});
				drag.onpointerdown = e => {
				    events.push(e instanceof PointerEvent);
				    drag.setPointerCapture(e.pointerId);
				    events.push(drag.hasPointerCapture(e.pointerId));
				};
				drag.ongotpointercapture = () => events.push('got');
				drag.onlostpointercapture = () => events.push('lost');
				drag.onpointermove = e => { if (e.buttons && e.clientX > 100) events.push('drag'); };
				drag.onpointerup = () => events.push('up');
				other.onpointermove = () => events.push('hover');
				</script>
				""")) {
			p.prepare(400,240,1);
			expect(p,"Object.prototype.toString.call(drag)","[object HTMLButtonElement]");
			expect(p,"Object.prototype.toString.call(document.createElement('div'))","[object HTMLDivElement]");
			expect(p,"Vue.ref(drag).value === drag","true");
			expect(p,"Vue.ref(drag).value.getBoundingClientRect().width","80");
			expect(p,"[typeof HTMLMediaElement,typeof HTMLIFrameElement]","function,function");
			expect(p,"['firstChild','lastChild','nextSibling','previousSibling'].every(name=>{"
					+ "const get=Object.getOwnPropertyDescriptor(Node.prototype,name).get;"
					+ "return [document,document.body,drag,drag.firstChild,other,document.createComment('x'),"
					+ "document.createDocumentFragment()].every(n=>get.call(n)===n[name]);})","true");
			run(p,"window.direct=[];drag.onmousedown=()=>direct.push('down'); document.onmouseup=()=>direct.push('up');"
					+ "window.onmousemove=()=>direct.push('move')");
			p.mouse(30,30,true);
			p.move(180,30);
			p.mouse(180,30,false);
			expect(p,"events","true,true,got,drag,up,lost");
			expect(p,"direct","move,down,move,up");
			expect(p,"drag.hasPointerCapture(1)","false");
			p.move(180,30);
			expect(p,"events.at(-1)","hover");
			expect(p,"document.activeElement.id","drag");
			p.key("Tab");
			expect(p,"document.activeElement.id","other");
			expect(p,"getComputedStyle(other).backgroundColor","rgb(255, 0, 0)");
			p.key("Tab",true,false);
			expect(p,"document.activeElement.id","drag");
			expect(p,"attributes.filter(name=>name && name.startsWith('data-fw-')).length","0");
			run(p,"events.length=0; drag.onpointercancel=()=>events.push('cancel'); drag.onclick=()=>events.push('click');");
			p.mouse(30,30,true);
			p.move(180,30);
			p.cancelPointer();
			expect(p,"events","true,true,got,drag,cancel,lost");
			expect(p,"drag.hasPointerCapture(1)","false");
			run(p,"other.focus();other.blur();");
			expect(p,"document.activeElement === document.body","true");
			expect(p,"(() => {try {drag.setPointerCapture(999)} catch(e) {return e.name}})()","NotFoundError");
		}
	}

	private static void eventProperties() {
		try (var p = document("""
				<button id=drag style="position:absolute;left:10px;top:10px;width:120px;height:40px">Drag</button>
				<input id=text style="position:absolute;left:10px;top:60px;width:120px;height:40px">
				<script>
				const drag=document.querySelector('#drag'), field=document.querySelector('#text'), keys=[], captured=[];
				document.onkeydown=()=>keys.push('old');
				document.addEventListener('keydown',()=>keys.push('listener'));
				document.onkeydown=e=>keys.push('property',e.getModifierState('Control'),e.getModifierState('Shift'),
				    e.getModifierState('Alt'),e.getModifierState('Meta'),e.getModifierState('Other'));
				window.onkeydown=e=>{keys.push(e.key);return false};
				drag.onpointerdown=e=>{e.preventDefault();drag.setPointerCapture(e.pointerId)};
				drag.ongotpointercapture=()=>captured.push('got');
				drag.onlostpointercapture=()=>captured.push('lost');
				document.onpointercancel=e=>captured.push(e.cancelable, e.target.id);
				drag.onclick=()=>captured.push('click');
				</script>
				""")) {
			p.prepare(320,240,1);
			if (!p.handleKey("Q",true,true)) throw new AssertionError("Canceled keydown must reach the host");
			expect(p,"keys","property,true,true,false,false,false,listener,Q");
			run(p,"window.onkeydown=null; keys.length=0");
			if (p.handleKey("q",false,false)) throw new AssertionError("Unclaimed key was consumed");
			expect(p,"keys","property,false,false,false,false,false,listener");
			expect(p,"new PointerEvent('pointerdown',{altKey:true}).getModifierState('Alt')","true");
			p.mouse(30,30,true);
			expect(p,"drag.hasPointerCapture(1)","true");
			p.move(190,90);
			p.cancelPointer();
			expect(p,"captured","got,false,drag,lost");
			expect(p,"drag.hasPointerCapture(1)","false");
			run(p,"field.focus(); field.onkeydown=e=>{if(e.key==='x')e.preventDefault()};");
			p.handleKey("x",false,false);
			p.input("x");
			expect(p,"field.value","");
			run(p,"field.onkeydown=null");
			p.handleKey("x",false,false);
			p.input("x");
			expect(p,"field.value","x");
			run(p,"field.value=''; field.onbeforeinput=()=>false;");
			p.input("x");
			expect(p,"field.value","");
			run(p,"field.onbeforeinput=null; document.oninput=e=>window.detail=[e instanceof UIEvent,"
					+ "e instanceof InputEvent,e.data,e.isComposing,e.composed,e.getTargetRanges().length]");
			p.input("y");
			expect(p,"[field.value,detail]","y,true,true,y,false,true,0");
		}
	}

	private static void textAndComposition() {
		try (var p = document("""
				<style>input,textarea {width:200px;height:40px}</style>
				<input id=a value="abc"><textarea id=b></textarea><input id=c readonly value="read only">
				<script>
				const a=document.getElementById('a'), b=document.getElementById('b'), events=[];
				for (const name of ['beforeinput','input','compositionstart','compositionupdate','compositionend','change'])
				    a.addEventListener(name,e=>events.push(name));
				</script>
				""")) {
			p.prepare(480,320,1);
			run(p,"a.focus(); a.setSelectionRange(1,2,'backward');");
			expect(p,"[a.selectionStart,a.selectionEnd,a.selectionDirection]","1,2,backward");
			p.input("🦊");
			expect(p,"[a.value,a.selectionStart,a.selectionEnd]","a🦊c,3,3");
			p.key("Backspace");
			expect(p,"[a.value,a.selectionStart]","ac,1");
			p.key("ArrowRight",true,false);
			expect(p,"[a.selectionStart,a.selectionEnd,a.selectionDirection]","1,2,forward");
			run(p,"a.setRangeText('xy',1,2,'select');");
			expect(p,"[a.value,a.selectionStart,a.selectionEnd]","axy,1,3");
			run(p,"a.addEventListener('beforeinput',e=>e.preventDefault(),{once:true})");
			p.input("z");
			expect(p,"a.value","axy");
			p.key("a",false,true);
			run(p,"events.length=0");
			p.composition("compositionstart","");
			p.composition("compositionupdate","pin");
			p.prepare(480,320,1);
			expect(p,"a.value","pin");
			p.composition("compositionupdate","拼");
			p.composition("compositionend","拼");
			expect(p,"a.value","拼");
			expect(p,"events","compositionstart,compositionupdate,beforeinput,input,compositionupdate,beforeinput,input,compositionend");
			p.key("Tab");
			expect(p,"[events.at(-1),document.activeElement === b]","change,true");
			p.input("first");
			p.key("Enter");
			p.input("second");
			expect(p,"b.value","first\nsecond");
			p.key("Home");
			expect(p,"b.selectionStart","6");
			p.key("ArrowUp");
			expect(p,"b.selectionStart","0");
			p.key("End");
			expect(p,"b.selectionStart","5");
			p.key("ArrowDown",true,false);
			expect(p,"[b.selectionStart,b.selectionEnd,b.selectionDirection]","5,11,forward");
			p.key("Home",false,true);
			expect(p,"b.selectionStart","0");
			p.key("End",false,true);
			expect(p,"b.selectionStart","12");
			p.key("Tab");
			p.input("!");
			expect(p,"document.activeElement.value","read only");
			p.prepare(480,320,1);
		}
	}

	private static void pointerEditing() {
		try (var p = document("""
				<style>input {position:absolute;left:30px;top:20px;padding:4px;width:200px;height:36px;transform:translateX(10px)}</style>
				<input id=a value="A🦊B">
				<script>const a=document.querySelector('#a');</script>
				""")) {
			p.prepare(480,320,1);
			p.mouse(41,35,true);
			expect(p,"[document.activeElement===a,a.selectionStart,a.selectionEnd]","true,0,0");
			p.move(245,35);
			p.mouse(245,35,false);
			expect(p,"[a.selectionStart,a.selectionEnd,a.selectionDirection]","0,4,forward");
			p.mouse(220,35,true);
			p.move(10,35);
			p.mouse(10,35,false);
			expect(p,"[a.selectionStart,a.selectionEnd,a.selectionDirection]","0,4,backward");
			p.composition("start","");
			p.composition("update","preedit");
			p.composition("end","");
			expect(p,"a.value","A🦊B");
			run(p,"a.setSelectionRange(1,1);");
			p.key("Delete");
			expect(p,"[a.value,a.selectionStart]","AB,1");
			p.input("好");
			expect(p,"[a.value,a.selectionStart]","A好B,2");
		}
	}

	private static void editableContent() {
		try (var p = document("""
				<div id=h contenteditable="plaintext-only">Hello <span>world</span>!</div>
				<script>
				const h=document.querySelector('#h'), span=h.firstElementChild, s=getSelection(), log=[];
				let firstRange;
				h.onbeforeinput=e=>firstRange??=e.getTargetRanges()[0];
				h.oninput=e=>log.push(e.inputType);
				</script>
				""")) {
			p.prepare(480,320,1);
			run(p,"h.focus();s.setBaseAndExtent(span.firstChild,4,span.firstChild,2)");
			expect(p,"[document.activeElement===h,span.isContentEditable,s.direction,s.toString()]","true,true,backward,rl");
			p.input("X");
			expect(p,"[firstRange instanceof StaticRange,firstRange.startContainer===span.firstChild,"
					+ "firstRange.startOffset,firstRange.endOffset,firstRange.collapsed]","true,true,2,4,false");
			expect(p,"[h.textContent,h.firstElementChild===span,s.focusNode===span.firstChild,s.focusOffset]","Hello woXd!,true,true,3");
			p.key("ArrowLeft",true,false);
			expect(p,"s.toString()","X");
			p.composition("start","");
			p.composition("update","ping");
			p.composition("end","拼");
			expect(p,"[h.textContent,s.focusOffset]","Hello wo拼d!,3");
			p.key("a",false,true);
			expect(p,"s.toString()","Hello wo拼d!");
			p.input("one");
			p.key("Enter");
			p.input("two");
			expect(p,"h.textContent","one\ntwo");
			expect(p,"log","insertText,insertCompositionText,insertCompositionText,insertText,insertLineBreak,insertText");
			run(p,"h.replaceChildren();s.collapse(h,0);");
			p.input("🦊");
			p.key("Backspace");
			expect(p,"[h.textContent,s.isCollapsed,s.focusOffset]",",true,0");
		}
	}

	private static void rangeAndSelection() {
		try (var p = document("""
				<div id="label">Hello <span>world</span></div>
				<script>
				const label=document.querySelector('#label'), word=label.lastChild.firstChild;
				const range=document.createRange(), sel=window.getSelection();
				</script>
				""")) {
			p.prepare(400,240,1);
			run(p,"range.setStart(label.firstChild,3);range.setEnd(word,3);sel.addRange(range)");
			expect(p,"[sel.rangeCount,sel.isCollapsed,sel.toString()]","1,false,lo wor");
			expect(p,"range.getClientRects().length","2");
			expect(p,"range.getBoundingClientRect().width > 0","true");
			run(p,"sel.setBaseAndExtent(word,4,word,1)");
			expect(p,"[sel.direction,sel.toString(),sel.anchorOffset,sel.focusOffset]","backward,orl,4,1");
			run(p,"sel.deleteFromDocument()");
			expect(p,"[sel.isCollapsed,word.data]","true,wd");
			run(p,"sel.removeAllRanges();");
			expect(p,"document.getSelection().rangeCount","0");
		}
	}

	private static void vueOverlay() {
		try (var p = document("""
				<style>
				#anchor {position:absolute;left:20px;top:20px;width:120px;height:40px}
				#float {position:absolute;width:180px;height:80px;background:blue}
				@media (max-width:600px) { #anchor {left:110px} }
				</style>
				<div id="app"></div>
				<script>
				Vue.createApp({
				    setup() {
				        const open=Vue.ref(false), point=Vue.ref({});
				        function reposition() {
				            const r=document.getElementById('anchor').getBoundingClientRect();
				            point.value={left:r.left+'px',top:(r.bottom+6)+'px'};
				        }
				        Vue.onMounted(() => window.addEventListener('resize',()=>Vue.nextTick(reposition)));
				        return {open,point,reposition};
				    },
				    template:'<button id="anchor" @click="open=true;reposition()">Open</button>'
				        + '<div id="float" v-if="open" :style="point">Menu</div>'
				}).mount('#app');
				</script>
				""")) {
			p.prepare(800,600,1);
			p.mouse(40,40,true);
			p.mouse(40,40,false);
			p.prepare(800,600,1);
			expect(p,"document.elementFromPoint(40,80).id","float");
			p.prepare(480,320,2);
			p.advance(16);
			p.prepare(480,320,2);
			expect(p,"document.getElementById('float').getBoundingClientRect().left","110");
			expect(p,"document.elementFromPoint(120,80).id","float");
		}
	}

	static Path wptRoot() {
		String root = System.getenv("FLYWHEEL_WPT_ROOT");
		return root == null ? Path.of(".gradle", "api-wpt", REVISION) : Path.of(root);
	}

	// No arbitrary URLs, redirects, Java bindings or downloads performed by a WebPage.
	static String fixture(String path, String digest, boolean fetch) throws Exception {
		Path file = wptRoot().resolve(path);
		if (fetch && !Files.isRegularFile(file)) {
			URI uri = URI.create("https://raw.githubusercontent.com/web-platform-tests/wpt/" + REVISION + "/" + path);
			var request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(30)).build();
			try (var http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build()) {
				var response = http.send(request, HttpResponse.BodyHandlers.ofByteArray());
				if (response.statusCode() != 200) throw new IOException(uri + " returned " + response.statusCode());
				checkDigest(path, digest, response.body());
				Files.createDirectories(file.getParent());
				Files.write(file, response.body());
			}
		}
		if (!Files.isRegularFile(file)) throw new IOException("Missing " + file + ". Run with --fetch-wpt first.");
		byte[] data = Files.readAllBytes(file);
		checkDigest(path, digest, data);
		return new String(data, StandardCharsets.UTF_8);
	}

	private static void checkDigest(String path, String digest, byte[] data) throws Exception {
		if (!HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data)).equals(digest))
			throw new IOException("WPT digest mismatch for " + path);
	}

	private static void runSelection(String[] args) throws Exception {
		int files = 0, tests = 0;
		var filter = Pattern.compile(args.length > 1 ? args[1] : ".*");
		var failures = new java.util.ArrayList<String>();
		for (String row : FIXTURES.lines().toList()) {
			String[] fields = row.split(" ");
			String path = fields[0];
			if (!filter.matcher(path).find()) continue;
			String source = fixture(path, fields[1], args[0].equals("--fetch-wpt"));
			files++;
			try {
				tests += runWptFixture(path, source);
			} catch (AssertionError | RuntimeException e) {
				failures.add(path + " " + e.getMessage());
				System.err.println("FAIL " + failures.getLast());
			}
		}
		if (!failures.isEmpty()) throw new AssertionError(String.join("\n", failures));
		if (files == 0) throw new AssertionError("No matching WPT files");
		System.out.println("PASS " + tests + " WPT cases in " + files + " files");
	}

	/** Local window-scope subset. Each fixture has its own realm and clock. No test rewrites. */
	static int runWptFixture(String path, String fixture) {
		String html = wrapFixture(path, fixture);
		try (var page = new WebPage(html)) {
			double now = 0;
			for (int frame = 0; frame <= 256; frame++) {
				page.advance(now);
				page.prepare(800, 600, 1);
				String result = page.evaluate("__wptStatus()");
				if (result.startsWith("PASS ")) {
					System.out.println(result + " " + path);
					return Integer.parseInt(result.substring(5));
				}
				if (!result.equals("pending")) throw new AssertionError(result);
				double delay = page.nextWakeupMillis();
				now += Double.isFinite(delay) ? Math.min(2_000, Math.max(1, delay)) : 16;
			}
			throw new AssertionError("WPT timed out at " + now + "ms: " + page.evaluate("__wptPending()"));
		}
	}

	private static String wrapFixture(String path, String source) {
		var scripts = new StringBuilder();
		String markup = "";
		if (path.endsWith(".js")) {
			scripts.append("<script>").append(source).append("</script>");
		} else {
			var tags = SCRIPT.matcher(source);
			while (tags.find()) {
				var src = EXTERNAL.matcher(tags.group(1));
				if (!src.find()) scripts.append(tags.group());
				else if (!List.of("/resources/testharness.js", "/resources/testharnessreport.js").contains(src.group(1)))
					throw new IllegalArgumentException("Unsupported WPT dependency " + src.group(1));
			}
			markup = tags.replaceAll("").replaceAll("(?is)<!doctype[^>]*>|</?(?:html|head|body)\\b[^>]*>", "");
		}
		return "<!doctype html><html><head></head><body>" + markup + "<script>" + HARNESS + "</script>"
				+ scripts + "</body></html>";
	}

	/** Minimal assertions and completion bookkeeping for the selected upstream tests. */
	private static final String HARNESS = """
			(() => {
			    const pending = new Set(), failures = [];
			    let passed = 0, chain = Promise.resolve(), single;
			    const fail = reason => { throw Error(reason || 'Assertion failed'); };
			    const compare = (check, op) => (a,b,msg='') => {
			        if (!check(a,b)) fail(msg + ' expected ' + String(a) + ' ' + op + ' ' + String(b));
			    };
			    const equal = compare(Object.is, '===');
			    function throws(kind, fn, msg) {
			        try { fn(); }
			        catch (error) {
			            const ok = typeof kind === 'string' ?
			                error.name === kind || DOMException[kind] !== undefined && DOMException[kind] === error.code :
			                error instanceof kind;
			            if (!ok) fail(msg + ' got ' + error + ' instead of ' + kind);
			            return error;
			        }
			        fail(msg + ' expected exception ' + kind);
			    }
			    function create(name) {
			        const cleaners = [];
			        const t = {
			            name, add_cleanup: callback => cleaners.push(callback),
			            done() {
			                if (!pending.delete(t)) return;
			                for (const fn of cleaners.reverse()) t.step(fn);
			                passed++;
			            },
			            step(fn, ctx = t, ...args) {
			                try { return fn.apply(ctx, args); }
			                catch (error) { failures.push(name + ' ' + error); }
			            },
			            step_func(fn) { return function(...args) { return t.step(fn, t, ...args); }; },
			            step_func_done(fn = () => {}) {
			                return function(...args) { t.step(fn, t, ...args); t.done(); };
			            },
			            step_timeout(fn, ms, ...args) { return setTimeout(t.step_func(fn), ms, ...args); },
			            unreached_func(msg) { return t.step_func(() => fail(msg || 'Unexpected call')); }
			        };
			        pending.add(t);
			        return t;
			    }
			    class EventWatcher {
			        constructor(t,target,names,timeout) {
			            this.timeout = timeout;
			            const events = Array.isArray(names) ? names : [names];
			            const receive = t.step_func(event => {
			                const waiting = this.pending;
			                if (!waiting) fail('Unexpected event '+event.type);
			                equal(event.type,waiting.queue.shift(),'Unexpected event');
			                waiting.events.push(event);
			                if (waiting.queue.length) return;
			                this.pending = null;
			                waiting.resolve(waiting.all ? waiting.events : event);
			            });
			            for (const name of events) target.addEventListener(name,receive);
			            t.add_cleanup(() => {
			                for (const name of events) target.removeEventListener(name,receive);
			            });
			        }
			        wait_for(names,options) {
			            return new Promise((resolve,reject) => {
			                if (this.pending) return reject(Error('EventWatcher already waiting'));
			                const queue = Array.isArray(names) ? names.slice() : [names];
			                const pending = this.pending = {queue,resolve,events:[],all:options?.record==='all'};
			                if (this.timeout) this.timeout().then(() => {
			                    if (this.pending === pending) reject(Error('Missing event '+queue[0]));
			                },reject);
			            });
			        }
			    }
			    Object.assign(globalThis, {
			        EventWatcher,
			        setup(fn,options) {
			            if (fn?.single_test || options?.single_test) single = create('single_test');
			            if (typeof fn === 'function') fn();
			        },
			        done() { if (single) single.done(); },
			        test(fn, name = 'test') { const t = create(name); t.step(fn, t, t); t.done(); },
			        async_test(fn, name) {
			            const t = create(typeof fn === 'string' ? fn : name || 'async');
			            if (typeof fn === 'function') t.step(fn, t, t);
			            return t;
			        },
			        promise_test(fn, name = 'promise') {
			            const t = create(name);
			            chain = chain.then(() => fn.call(t,t)).then(t.done, e => failures.push(name + ' ' + e));
			        },
			        assert_equals: equal,
			        assert_not_equals: compare((a,b) => !Object.is(a,b), '!=='),
			        assert_greater_than: compare((a,b) => a > b, '>'),
			        assert_greater_than_equal: compare((a,b) => a >= b, '>='),
			        assert_less_than: compare((a,b) => a < b, '<'),
			        assert_less_than_equal: compare((a,b) => a <= b, '<='),
			        assert_true: (a,m) => equal(a,true,m),
			        assert_false: (a,m) => equal(a,false,m),
			        assert_class_string: (o,s,m) => equal(Object.prototype.toString.call(o),'[object '+s+']',m),
			        assert_approx_equals(a,b,epsilon,msg) {
			            if (!(Math.abs(a-b) <= epsilon)) fail(msg + ' got ' + a + ' expected ' + b + ' ± ' + epsilon);
			        },
			        assert_regexp_match(a,re,msg) { if (!re.test(a)) fail(msg + ' ' + a + ' does not match ' + re); },
			        promise_rejects_dom(t,code,promise,msg) {
			            return promise.then(() => fail(msg || 'Expected rejection'),e => {
			                throws(code,() => { throw e; },msg);
			            });
			        },
			        assert_array_equals(a,b,m) {
			            equal(a.length,b.length,m);
			            for (let i = 0; i < a.length; i++) equal(a[i],b[i],m);
			        },
			        assert_throws_js: throws, assert_throws_dom: throws,
			        assert_throws_exactly(reason,fn,msg) {
			            try { fn(); } catch (e) { equal(e,reason,msg); return; }
			            fail(msg || 'Exception expected');
			        },
			        assert_unreached: fail, step_timeout: (...a) => setTimeout(...a),
			        __wptPending: () => Array.from(pending, t => t.name).join(', '),
			        __wptStatus: () => failures.length ? failures.join('; ') :
			            pending.size ? 'pending' : passed ? 'PASS ' + passed : 'No tests registered'
			    });
			    for (const el of document.querySelectorAll('[id]')) {
			        if (!(el.id in globalThis)) globalThis[el.id] = el;
			    }
			})();
			""";
}
