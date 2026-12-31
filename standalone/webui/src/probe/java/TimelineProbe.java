import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;

import dev.flywheelui.web.WebPage;

/** Host-controlled tests. Callbacks run in a real GraalJS page without a GL context or wall-clock sleeps. */
public final class TimelineProbe {
	private static final int WIDTH = 480;
	private static final int HEIGHT = 300;
	private static int assertions;

	private TimelineProbe() {}

	public static void main(String[] args) throws Exception {
		if (args.length > 0) {
			wpt(args);
			return;
		}
		clock();
		callbacks();
		channel();
		animation();
		timing();
		cssAnimation();
		transition();
		geometry();
		reactive();
		System.out.println("PASS timeline " + assertions + " assertions");
	}

	private static WebPage page(String css, String body, String script) {
		return new WebPage("<!doctype html><html><head><style>body{margin:0}" + css +
				"</style></head><body>" + body + "<script>" + script + "</script></body></html>");
	}

	private static void frame(WebPage page, double elapsed) {
		page.advance(elapsed);
		page.prepare(WIDTH, HEIGHT, 1);
	}

	private static void run(WebPage page, String source) {
		page.evaluate("(()=>{" + source + "})()");
	}

	private static void check(boolean condition, String detail) {
		if (!condition) throw new AssertionError(detail);
		assertions++;
	}

	private static void equal(WebPage page, String expression, String expected) {
		String actual = page.evaluate(expression);
		check(expected.equals(actual), expression + " expected " + expected + ", got " + actual);
	}

	private static void near(WebPage page, String expression, double expected) {
		double actual = Double.parseDouble(page.evaluate(expression));
		check(Math.abs(actual - expected) < 0.001, expression + " expected " + expected + ", got " + actual);
	}

	private static void clock() {
		var page = page("", "", """
				const seen = [];
				document.addEventListener('visibilitychange', () => seen.push(document.visibilityState));
				performance.mark('start');
				const id = setTimeout(() => seen.push('cancelled'), 1);
				clearInterval(id);
				setTimeout((value) => seen.push(value + performance.now()), 20, 'fired');
				""");
		try (page) {
			check(page.nextWakeupMillis() == 20, "relative first wakeup");
			frame(page, 4.25);
			check(page.nextWakeupMillis() == 15.75, "fractional milliseconds");
			page.pause();
			page.advance(999);
			equal(page, "performance.now()", "4.25");
			equal(page, "document.hidden", "true");
			check(Double.isInfinite(page.nextWakeupMillis()), "paused host sleeps");
			page.resume(2_000);
			frame(page, 2_015.75);
			equal(page, "document.timeline.currentTime", "20");
			equal(page, "seen.join()", "hidden,visible,fired20");
			equal(page, "performance.measure('duration','start').duration", "20");
			check(Double.isInfinite(page.nextWakeupMillis()), "idle host sleeps");
			page.pause();
			page.advance(2_020);
			page.resume();
			page.advance(2_021);
			near(page, "performance.now()", 21);
			for (double invalid : new double[]{2_000, Double.NaN, Double.POSITIVE_INFINITY}) {
				try {
					page.advance(invalid);
					throw new AssertionError("Accepted invalid clock " + invalid);
				} catch (IllegalArgumentException expected) {
					near(page, "performance.now()", 21);
				}
			}
		}
		try {
			page.advance(2_100);
			throw new AssertionError("A closed context accepted another frame");
		} catch (IllegalStateException expected) {
			check(true, "closed");
		}
	}

	private static void callbacks() {
		try (var page = page("", "", """
				const order = [], add = entry => order.push(entry);
				queueMicrotask(() => add('boot'));
				setTimeout(function(a,b) {
				    add([this === window,a+b].join(':'));
				    Promise.resolve().then(() => { clearTimeout(id); add('promise'); });
				    queueMicrotask(() => add('micro'));
				}, 5, 4, 5);
				const id = setTimeout(() => add('removed'), 5);
				setTimeout(() => add('second'), 5);
				requestAnimationFrame(t => {
				    add('raf' + t);
				    queueMicrotask(() => { cancelAnimationFrame(other); add('cancel'); });
				    requestAnimationFrame(t => add('nested' + t));
				});
				const other = requestAnimationFrame(() => add('removed'));
				requestAnimationFrame(t => add('last' + t));
				""")) {
			equal(page, "order.join()", "boot");
			frame(page, 5);
			equal(page, "order.join()", "boot,true:9,promise,micro,second,raf5,cancel,last5");
			check(page.nextWakeupMillis() == 0, "nested rAF deferred");
			frame(page, 5);
			equal(page, "order.at(-1)", "nested5");
			check(Double.isInfinite(page.nextWakeupMillis()), "no orphan callbacks");
			run(page, """
					window.count = 0;
					for (let i = 0; i < 300; i++) setTimeout(() => ++count, 0);
					requestAnimationFrame(() => add(count));
					""");
			frame(page, 7);
			equal(page, "order.at(-1)", "256");
			equal(page, "count", "256");
			frame(page, 8);
			equal(page, "count", "300");
			run(page, "window.h = setInterval(() => { if (++count === 308) clearTimeout(h); }, 0)");
			frame(page, 10);
			equal(page, "count", "306");
			check(page.nextWakeupMillis() == 4, "nested timer clamped");
			frame(page, 14);
			frame(page, 18);
			equal(page, "count", "308");
			check(Double.isInfinite(page.nextWakeupMillis()), "interval cancelled inside callback");
		}
	}

	private static void channel() {
		try (var page = page("", "", """
				const bus = new MessageChannel();
				const bytes = new Uint8Array([3,5,8]), original = {bytes, same:bytes};
				original.cycle = original;
				const events = [];
				bus.port2.onmessage = e => {
				    const item = e.data;
				    events.push([item.bytes[1],item.same === item.bytes,item.cycle === item].join('/'));
				    queueMicrotask(() => events.push('after'));
				};
				bus.port1.postMessage(original);
				bytes[1] = 99;
				const aborter = new AbortController();
				const signal = AbortSignal.any([aborter.signal, AbortSignal.timeout(10)]);
				signal.onabort = () => events.push(signal.reason.name);
				""")) {
			equal(page, "events.length", "0");
			frame(page, 0);
			equal(page, "events.join()", "5/true/true,after");
			frame(page, 10);
			equal(page, "events.join()", "5/true/true,after,TimeoutError");
			run(page, "aborter.abort('late'); bus.port2.close(); bus.port1.postMessage(original)");
			frame(page, 11);
			equal(page, "events.length", "3");
			equal(page, "(()=>{try{structuredClone(document.body)}catch(e){return e.name}})()", "DataCloneError");
		}
	}

	private static void animation() {
		try (var page = page("#box{width:100px;height:30px;opacity:.8}", "<div id=box></div>", """
				const target = document.querySelector('#box'), events = [];
				const anim = target.animate([
				    {opacity:0, transform:'translateX(0%) rotate(0deg)', backgroundColor:'red'},
				    {opacity:1, transform:'translateX(100%) rotate(1turn)', backgroundColor:'blue'}
				], {duration:1000, delay:100, fill:'both', id:'example'});
				anim.ready.then(() => events.push('ready'));
				anim.finished.then(() => events.push('resolved'));
				anim.onfinish = e => events.push(e.type);
				""")) {
			frame(page, 0);
			equal(page, "events.join()", "ready");
			equal(page, "document.getAnimations()[0].id", "example");
			check(page.nextWakeupMillis() == 100, "animation delay sleep");
			frame(page, 600);
			near(page, "anim.effect.getComputedTiming().progress", .5);
			near(page, "getComputedStyle(target).opacity", .5);
			equal(page, "getComputedStyle(target).transform", "matrix(-1, 0, 0, -1, 50, 0)");
			equal(page, "getComputedStyle(target).backgroundColor", "rgb(128, 0, 128)");
			run(page, "anim.pause()");
			frame(page, 900);
			near(page, "anim.currentTime", 600);
			check(Double.isInfinite(page.nextWakeupMillis()), "paused animation does not spin");
			run(page, "anim.currentTime = 850; anim.playbackRate = 2; anim.play()");
			frame(page, 900);
			near(page, "getComputedStyle(target).opacity", .75);
			frame(page, 1_025);
			equal(page, "anim.playState", "finished");
			equal(page, "events.join()", "ready,resolved,finish");
			near(page, "getComputedStyle(target).opacity", 1);
			check(Double.isInfinite(page.nextWakeupMillis()), "filled animation sleeps");
			run(page, "anim.reverse()");
			frame(page, 1_025);
			frame(page, 1_150);
			near(page, "getComputedStyle(target).opacity", .75);
			run(page, "anim.finished.catch(e => events.push(e.name)); anim.cancel()");
			frame(page, 1_151);
			equal(page, "events.at(-1)", "AbortError");
			equal(page, "target.getAnimations().length", "0");
			near(page, "getComputedStyle(target).opacity", .8);
		}
	}

	private static void timing() {
		try (var page = page("", "<div></div>", """
				const target = document.querySelector('div');
				const effect = new KeyframeEffect(target,
				    [{opacity:0},{opacity:.3},{opacity:.9},{opacity:1}],
				    {duration:100,easing:'steps(4, jump-end)',fill:'both'});
				const anim = new Animation(effect,document.timeline);
				anim.currentTime = 74;
				""")) {
			near(page, "effect.getComputedTiming().progress", .5);
			near(page, "effect.getKeyframes()[1].computedOffset", 1.0 / 3);
			run(page, "anim.currentTime = 50; effect.updateTiming({easing:'cubic-bezier(.25,.1,.25,1)'})");
			near(page, "effect.getComputedTiming().progress", .8024);
			run(page, "effect.updateTiming({easing:'linear(0, .25 50%, 1)'})");
			near(page, "effect.getComputedTiming().progress", .25);
			run(page, "effect.updateTiming({easing:'linear',iterations:2.5,direction:'alternate',delay:-25})");
			near(page, "effect.getComputedTiming().endTime", 225);
			run(page, "anim.finish()");
			near(page, "effect.getComputedTiming().progress", .5);
			near(page, "effect.getComputedTiming().currentIteration", 2);
			equal(page, """
					(()=>{try { effect.setKeyframes([{offset:.8},{offset:.2}]); }
					       catch(e){ return e instanceof TypeError; }})()
					""", "true");
			equal(page, "effect.getKeyframes().length", "4");
			run(page, "anim.cancel()");
		}
	}

	private static void cssAnimation() {
		try (var page = page("""
				@keyframes travel {
				    from {width:40px; opacity:0; transform:translateX(0%)}
				    50% {opacity:.6}
				    to {width:120px; opacity:1; transform:translateX(100%)}
				}
				#box {height:30px; animation:travel 200ms linear 100ms 2 alternate both}
				""", "<div id=box></div>", """
				const target = document.getElementById('box'), seen = [];
				for (const type of ['animationstart','animationiteration','animationend','animationcancel']) {
				    target.addEventListener(type, e => seen.push(e.type + ':' + e.elapsedTime));
				}
				""")) {
			frame(page, 0);
			equal(page, "target.getAnimations()[0].animationName", "travel");
			equal(page, "getComputedStyle(target).width", "40px");
			frame(page, 100);
			equal(page, "seen.join()", "animationstart:0");
			frame(page, 200);
			equal(page, "getComputedStyle(target).width", "80px");
			near(page, "getComputedStyle(target).opacity", .6);
			near(page, "target.getBoundingClientRect().x", 40);
			frame(page, 300);
			near(page, "target.getBoundingClientRect().x", 120);
			frame(page, 400);
			near(page, "target.getBoundingClientRect().x", 40);
			frame(page, 500);
			equal(page, "seen.join()", "animationstart:0,animationiteration:0.2,animationend:0.4");
			near(page, "target.getBoundingClientRect().x", 0);
			check(Double.isInfinite(page.nextWakeupMillis()), "completed CSS animation sleeps");
			run(page, "target.style.animation = 'none'");
			frame(page, 510);
			equal(page, "target.getAnimations().length", "0");
			run(page, "target.style.animation = 'travel 200ms -50ms linear infinite'");
			frame(page, 520);
			near(page, "target.getBoundingClientRect().width", 60);
			equal(page, "seen.at(-1)", "animationstart:0.05");
			run(page, "target.remove()");
			frame(page, 550);
			equal(page, "seen.at(-1)", "animationcancel:0.08");
			check(Double.isInfinite(page.nextWakeupMillis()), "detached CSS animation stopped");
		}
	}

	private static void transition() {
		try (var page = page("""
				#box {width:20px;height:20px;opacity:0;transform:translateX(0px);background-color:black;
				      transition:opacity 200ms linear, transform 200ms linear, background-color 200ms linear}
				#box.on {opacity:1; transform:translateX(100px); background-color:white}
				""", "<div id=box></div>", """
				const target = document.getElementById('box'), seen = [];
				for (const type of ['transitionrun','transitionstart','transitionend','transitioncancel'])
				    target.addEventListener(type, e => {if (e.propertyName === 'opacity') seen.push(e.type + ':' + e.elapsedTime)});
				""")) {
			frame(page, 0);
			equal(page, "target.getAnimations().length", "0");
			run(page, "target.classList.add('on')");
			frame(page, 0);
			equal(page, "target.getAnimations().length", "3");
			frame(page, 100);
			near(page, "getComputedStyle(target).opacity", .5);
			equal(page, "getComputedStyle(target).backgroundColor", "rgb(128, 128, 128)");
			near(page, "target.getBoundingClientRect().x", 50);
			run(page, "target.classList.remove('on')");
			frame(page, 100);
			frame(page, 150);
			near(page, "getComputedStyle(target).opacity", .25);
			near(page, "target.getBoundingClientRect().x", 25);
			frame(page, 200);
			near(page, "getComputedStyle(target).opacity", 0);
			equal(page, "seen.join()", "transitionrun:0,transitionstart:0,transitioncancel:0.1," +
					"transitionrun:0,transitionstart:0,transitionend:0.1");
			equal(page, "target.getAnimations().length", "0");
			check(Double.isInfinite(page.nextWakeupMillis()), "transition stopped");
		}
	}

	private static void geometry() {
		try (var page = page("""
				#outer {position:absolute;left:100px;top:60px;width:120px;height:80px;
				        transform-origin:left top; transform:translate(10px,20px) rotate(90deg)}
				#inner {position:absolute;left:10px;top:20px;width:40px;height:20px;background:red;scale:2 1}
				""", "<div id=outer><div id=inner></div></div>", """
				const target = document.getElementById('inner');
				target.addEventListener('click',()=>window.aicSend('hit'));
				""")) {
			frame(page, 0);
			near(page, "target.getBoundingClientRect().left", 70);
			near(page, "target.getBoundingClientRect().top", 70);
			near(page, "target.getBoundingClientRect().width", 20);
			near(page, "target.getBoundingClientRect().height", 80);
			page.mouse(80,120,true);
			page.mouse(80,120,false);
			check("hit".equals(page.pollAction()), "inverse affine hit");
			page.mouse(125,95,true);
			page.mouse(125,95,false);
			check(page.pollAction() == null, "untransformed position is not clickable");
			run(page, """
					target.style.scale = 'none';
					target.animate([{transform:'rotate(90deg)'},{transform:'matrix(-1,0,0,-1,0,0)'}],
					               {duration:100,fill:'both'});
					""");
			frame(page, 50);
			near(page, "parseFloat(getComputedStyle(target).transform.slice(7))", -Math.sqrt(.5));
		}
	}

	private static void reactive() {
		try (var page = page("", "<div id=app></div>", """
				const log = [], value = Vue.ref(40);
				Vue.createApp({render:() => Vue.h('div', {
				    id:'item', style:{width:value.value+'px', height:'12px'}
				},String(value.value))}).mount('#app');
				const target = document.getElementById('item');
				const observer = new ResizeObserver(entries => {
				    const width = entries[0].contentRect.width;
				    log.push('obs' + width);
				    if (width === 50) value.value = 60;
				});
				observer.observe(target);
				""")) {
			frame(page, 0);
			run(page, """
					log.length = 0;
					requestAnimationFrame(() => { value.value = 50; Vue.nextTick(() => log.push('vue'+target.textContent)); });
					requestAnimationFrame(() => log.push('raf'+target.textContent));
					""");
			frame(page, 16);
			equal(page, "log.slice(0,2).join()", "vue50,raf50");
			equal(page, "log.includes('obs50')", "true");
			near(page, "target.getBoundingClientRect().width", 60);
			frame(page, 32);
			equal(page, "log.at(-1)", "obs60");
			run(page, "observer.disconnect()");
			check(Double.isInfinite(page.nextWakeupMillis()), "reactive page returned to idle");
		}
	}

	// Only the explicit WPT modes touch the fixture cache. The selected original
	// files and their local support scripts are pinned independently by SHA-256.
	private static final String SUPPORT = """
			css/css-animations/support/testcommon.js 270347124ba12410e17cc18e0c351bff85fcba32cdda2e5ca0dbfa202073526e
			css/css-transitions/support/helper.js 6f20604e620c28781c2acc9c63ff547b6ac578e00460c5bbbbac43188c0c8dbb
			web-animations/resources/keyframe-tests.js beec77f61f6cd7a5792c597c04a9898e928d5cf7fb6f5606c5e593e2979b604e
			web-animations/resources/keyframe-utils.js eaf6884804f88a89c3b066753f3d49ac7c36c5048a0591443b5128be7156da96
			web-animations/resources/timing-override.js 6cd1cd6d0bd38ae82fe5b4223b2d7d5c503c689bb94198bf7684497e512dbff4
			web-animations/testcommon.js e41bc4996c85abcfd7d02a982ec489566acaabdf29a1067cef1f1df46f29fbee
			""";
	private static final String FIXTURES = """
			css/css-animations/CSSAnimation-animationName.tentative.html a86b44c9035c63c7c77ec2f532a595a8fcd1db959d5dd68623f50879cb948bc0
			css/css-animations/CSSAnimation-id.tentative.html 12d7f20b74001c751f1f265fbc6a55014ea70adaf52eb8eda5290729475b29f9
			css/css-animations/CSSAnimation-pausing.tentative.html 734be3d1da8310d82eb3b49dcea3a4f1f1e02f906a34118c051ad8a04a80f69f
			css/css-animations/CSSAnimation-playState.tentative.html e29ace5dd255391035dc7691ad9aad107a69cf8cc9227c27325b2e0a9c8aa701
			css/css-transitions/CSSTransition-currentTime.tentative.html ace002781b9eed976a71f7fabbc76d753ac144fe8eb97d2df357790b791ca96e
			css/css-transitions/CSSTransition-effect.tentative.html c007498365d06dc205e9816a023a24f4de7a54ea5fa30a41368846c389d0b899
			css/css-transitions/CSSTransition-ready.tentative.html 53f11a23723c5f478a6110ff2ab59d13e876a0bb980e868631752476f3c1aa2e
			css/css-transitions/CSSTransition-transitionProperty.tentative.html 56c9e7dae59b83fbed657373e51340462271b26ec78e07fb34a02dac9af1fcac
			dom/abort/AbortSignal.any.js 64be009f125bb0111362b70540f752ae5a1b176746f9941380f48d1e66630c81
			dom/abort/event.any.js d67dcb62c7959d541ab6fe9fd3e2bfe1fb9ffcb27290f8c51d37a32074d844c5
			dom/abort/timeout.any.js c0388b0d5c0bab8785ab1421124706d4b70a16c981b5bb5c6d8477398f336911
			html/webappapis/animation-frames/callback-handle.html 2c607974886b6bf5f17fc8af90bcf014e2040ea1c8d5defb8e239df4086ed7ba
			html/webappapis/animation-frames/callback-invoked.html d361ecd270ea8e44fa40469c9554b41d46b0092a23cf21572df7cb709ee76916
			html/webappapis/animation-frames/callback-multicalls.html 6b5a9619059e8a07d5cf5892d209cc1c663808067070c03000e35e9766ecee4e
			html/webappapis/animation-frames/callback-timestamp.html d5e1e3869ceb493d451b5db026b2f7e3ed8526111fe32cf292413180a848764a
			html/webappapis/animation-frames/cancel-invoked.html 681efdeea85c65a0e21ac6e0d77b727eac4fea1b7e212f89132cdf97622e1d85
			html/webappapis/animation-frames/cancel-pending.html 0516b5e74c7e1712b3c984949a4dc9a0deaf3e727bd4b8918cf6eef9c209935a
			html/webappapis/animation-frames/nested-raf-not-sync.html e9f32e45a7e70db6a0216b70c88bb7b89209ced904a1307a819a616b22e8fd20
			html/webappapis/animation-frames/no-interference-timers.html 52a17d8f9717c03b7a3f4398896134f229ed5c890e948eedc61438c1670104aa
			html/webappapis/animation-frames/same-dispatch-time.html bafef655d2253d39dcb2bff681512eb22c01b44aed5f48161fce3de44a8c6989
			html/webappapis/microtask-queuing/queue-microtask.any.js 715bcb23b288b8d00107e5ffdd2e451e28a4492580243d4bc8d91385386ae21e
			html/webappapis/microtask-queuing/queue-microtask.window.js 4a0f7a626ea5d3f21785f5dc30649430c5cf9cfcf2a016759eb41270500402e4
			html/webappapis/timers/arguments.html a26427b54430eac87d25354a593c195525d563dff2b066dd1990b61c27cef2f8
			html/webappapis/timers/clear-due-timeout.any.js 0db71c5098ee03b58298f2795b0829dd58d5a6f218873885c070292fd60172d7
			html/webappapis/timers/clearinterval-from-callback.any.js c48db2297ad8796a98f4c0d12e0d4bf466ff599cbbb982065dcbd740490fb574
			html/webappapis/timers/cleartimeout-clearinterval.any.js 88249c3de681efa1db0c3a6ca39cdc74b657b052eeb96ca7d43b2971d5327985
			html/webappapis/timers/missing-timeout-setinterval.any.js 5edf0f09d55cacd4ffa6e62696d3614d7fcd099627a56b4a9d00449633395da5
			html/webappapis/timers/negative-setinterval.any.js cc6bba6aa3bffc42321a44380937b4b7fb97ad494dd3a6db919122372ddf1400
			html/webappapis/timers/negative-settimeout.any.js 31b648add2d808e7a6adf6ade347c7b47180e5eb35842d238d09f65594884420
			html/webappapis/timers/setinterval-settimeout-clamping.any.js 4b94600ee145a44c85b4b8c41bfd4f6b409638e43ef7d191d0869aa18b6f0f71
			html/webappapis/timers/settimeout-setinterval-handles.html 419bfcc95d315e18a4c760b7dd0b5016258f8e064cb37bdfca111f37718d9ae3
			html/webappapis/timers/timer-nesting-not-inherited-in-microtask.html 32c9514cdbf76af2f3666943f3710da9cb9177f78a48d44486138ce507d02771
			html/webappapis/timers/type-long-setinterval.any.js e8b26e677d157340785e1275c012be94311944118a70b43318e995c48a07f4c9
			html/webappapis/timers/type-long-settimeout.any.js 32135939cf01765305e5dee33c5c3eef0783bacd41e7320080b1c763850e2e8e
			html/webappapis/timers/zero-settimeout.any.js 9498ad3fa54110a71d24feffbd2bba25fbe0dad4fc8d67fd56cff960f060fe27
			web-animations/interfaces/Animation/cancel.html 8a49682348b53c3b994e465489e9eab31ce2cf68e4a66cd9f2642f590a02901b
			web-animations/interfaces/Animation/finished.html 34ed5e1250737722ae1fc3030eba74990ead07e26784ddb2089973ea4b4b38b1
			web-animations/interfaces/Animation/id.html 2d79fed837d6fbd2e14671f718b86a48e7dfd5768d55a836b4092c6579961c33
			web-animations/interfaces/Animation/oncancel.html 281ec519ab3895d87097421fc454dfee8c6a17166050a9ef082e02b388ed6ff1
			web-animations/interfaces/Animation/onfinish.html 2ef2142f90c7f30d0f8fb76192fa029930fbb4901fab6c1af04691fbf9411264
			web-animations/interfaces/Animation/pause.html 1423b9f1852318c0dd17df4732838fe904e9bf44afb2116035d91d0ccff91c95
			web-animations/interfaces/Animation/pending.html 87a18baac5ec6d084996175abed373bf7282fa8f4e34f991ee031dffbe283cfd
			web-animations/interfaces/Animation/play.html df9ed629bf854b19bc3d49b9d1ecd9b1e8a905af4d4f00c3d383a14d025d90b3
			web-animations/interfaces/Animation/ready.html 08a4c131a3be1988b78a0572fcf1d1a93fb8bfff608ea2e6ce14a8deedc671d0
			web-animations/interfaces/Animation/startTime.html da44ec1c81fb925ad7e9f7c91d6ae12e4e218dd4855b8292c6b9b94ddab45370
			web-animations/interfaces/KeyframeEffect/getKeyframes.html ad26346594f5410f22eb52893e016021d382b8bfdfdeb4107ff309676ec00521
			web-animations/interfaces/KeyframeEffect/processing-a-keyframes-argument-001.html 4e71ea939373b902d867b86346f10c7b91685d48989fbf67fc50f663e4fc2441
			web-animations/timing-model/animations/canceling-an-animation.html 2ccba6ad289ecb5cb20c5fb8bc3a18eef5329c4d3a7165d1d9b83d2ee1810659
			web-animations/timing-model/animations/finish-promise-after-reverse-delay.html 8cf20dfd5f043fbbd9f37f69153ed3e1d9fedc7bed1d0bd7099ddad13b2b6e01
			web-animations/timing-model/animations/finishing-an-animation.html fd9ea265357908b1649d57b3091d108f76563516df330fc23d5d08dabf6923d0
			web-animations/timing-model/animations/pausing-an-animation.html 0dbaacbe5edd21f3f56169313e4eb904c0fd92c069824d7bc514cf26e739051c
			web-animations/timing-model/animations/play-states.html 2926cb1a7616ff52b424f1bd84af4883c1069998fb8d1697c7eea3ae2ce3133a
			web-animations/timing-model/animations/playing-an-animation.html c9b59bfd6db5314deec33a38384d76f6e7649b11824fb834aa8211ef2ba5e3f7
			web-animations/timing-model/animations/reversing-an-animation.html c7a388a4d154dc54ed727b9419660c1e9d65928047d54f0816ead93ceae1c091
			web-animations/timing-model/animations/setting-the-current-time-of-an-animation.html 1faedb792f423b9331939ab804cee3275e3251cb4031c06d8d2b13c6d753c97d
			web-animations/timing-model/animations/setting-the-playback-rate-of-an-animation.html 4b028492edfa2bb744db4b70b1e7b1963106177ab9146e43867538255b203914
			web-animations/timing-model/animations/setting-the-start-time-of-an-animation.html 33a9a6b6b9684dd3444dd5cdeb5a46862901d427d096c4c3ef56d0682706c0e0
			web-animations/timing-model/animations/the-current-time-of-an-animation.html 44efae7a9a7e33dda6f3a6115c8393535f593c7299c5d30724b0b0fd72c24f42
			webmessaging/Channel_postMessage_DataCloneErr.any.js 99ca90ced292d596437cb96cc901b739f1c64602a61b0fe7b4443348f532f26f
			webmessaging/Channel_postMessage_clone_port.any.js 4eb7f31d3e99a8dfe97f37b993e5ef7259398ad026d38932f55d689816594148
			webmessaging/Channel_postMessage_clone_port_error.any.js 48957061b1b6810b1c229c92e66b5dcdd829a8904c14b4460abb406dd75360de
			webmessaging/Channel_postMessage_event_properties.any.js ca5e2e7f7e2a458342c0639afff82b3ef491a54bbc5e4e3d25cf8d458b5a367d
			webmessaging/Channel_postMessage_ports_readonly_array.any.js 23f1acd23eec27489fc70c4e39b61e693d5626af1a73db3954c100b6c56cd8a9
			webmessaging/Channel_postMessage_target_source.any.js 4b13d1047dda63a3cafbd5df5a50917c70333d9a807f8138ffcfd6d1bd59ff7d
			webmessaging/Channel_postMessage_transfer_target_port.any.js cfcf3953ba0a8e1762b8941c524262f4b885fec65dbca33135f5f67df323b34d
			webmessaging/Channel_postMessage_with_transfer_entangled.any.js 704df18065c92845990a4cea51bef35178ce3f4ad8ab052b9dfde310cb416656
			webmessaging/Channel_postMessage_with_transfer_incoming_messages.any.js 1af68294a3b07701795f6363d546da52616fb99decf7925ef247425c06349bb8
			webmessaging/Channel_postMessage_with_transfer_outgoing_messages.any.js aabdad5314fb58fb9b4a9e6e71c306c74a82bdf9277b3ea8d1fdab139a22e5f2
			webmessaging/MessagePort_initial_disabled.any.js c22d76bc95dbfbb328b0db1ba6cc17d0e6154f5ecdbefb150a972f6c22d27e38
			webmessaging/MessagePort_onmessage_start.any.js 21570df2898380ef3be31fbc96bb1f465af73761f717ec3d1b66dd721f3b3179
			""";
	private static final Pattern SCRIPT = Pattern.compile(
			"(?is)<script\\b[^>]*?\\bsrc\\s*=\\s*(['\"])([^'\"]+)\\1[^>]*>\\s*</script>");

	private static String inline(String path, String html, Map<String, String> scripts) {
		if (!path.endsWith(".html")) return html;
		return SCRIPT.matcher(html).replaceAll(match -> {
			String ref = match.group(2);
			if (ref.startsWith("/resources/")) return java.util.regex.Matcher.quoteReplacement(match.group());
			String key = ref.startsWith("/") ? ref.substring(1) :
					Path.of(path).resolveSibling(ref).normalize().toString().replace('\\', '/');
			String script = scripts.get(key);
			if (script == null) throw new IllegalArgumentException("Unpinned WPT dependency " + ref);
			return java.util.regex.Matcher.quoteReplacement("<script>\n" + script + "\n</script>");
		});
	}

	private static void wpt(String[] args) throws Exception {
		boolean fetch = args[0].equals("--fetch-wpt");
		if (!fetch && !args[0].equals("--wpt")) throw new IllegalArgumentException("Use --wpt or --fetch-wpt");
		if (!ApiProbe.REVISION.equals("7044bdbb5896c941344bb8807916d4037c2c562e"))
			throw new IllegalStateException("Check timeline fixtures before changing the WPT revision");
		var filter = Pattern.compile(args.length > 1 ? args[1] : ".*");
		var scripts = new HashMap<String, String>();
		var failures = new ArrayList<String>();
		int files = 0, tests = 0;
		for (String row : SUPPORT.lines().toList()) {
			String[] fields = row.split(" ");
			scripts.put(fields[0], ApiProbe.fixture(fields[0], fields[1], fetch));
		}
		for (String row : FIXTURES.lines().toList()) {
			String[] fields = row.split(" ");
			String path = fields[0];
			if (!filter.matcher(path).find()) continue;
			String source = ApiProbe.fixture(path, fields[1], fetch);
			files++;
			try {
				tests += ApiProbe.runWptFixture(path, inline(path, source, scripts));
			} catch (AssertionError | RuntimeException e) {
				failures.add(path + " " + e.getMessage());
				System.err.println("FAIL " + failures.getLast());
			}
		}
		if (!failures.isEmpty()) throw new AssertionError(String.join("\n", failures));
		if (files == 0) throw new AssertionError("No matching WPT files");
		System.out.println("PASS timeline " + tests + " WPT cases in " + files + " files at " + ApiProbe.REVISION);
	}
}
