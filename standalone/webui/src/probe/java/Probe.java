import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

import org.graalvm.polyglot.Context;
import org.graalvm.polyglot.HostAccess;
import org.graalvm.polyglot.Source;
import org.graalvm.polyglot.proxy.ProxyExecutable;

/** Standalone DOM regression uses the smaller runtime-only Vue distribution. */
final class Probe {
	private static String read(String file) throws IOException {
		try (var stream = Probe.class.getResourceAsStream("/dev/flywheelui/vendor/" + file)) {
			if (stream == null) throw new IOException("Missing " + file);
			return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
		}
	}

	public static void main(String[] args) throws IOException {
		try (var context = Context.newBuilder("js").allowHostAccess(HostAccess.NONE).allowHostClassLookup(x -> false).build()) {
			context.getBindings("js").putMember("atob", (ProxyExecutable) a -> new String(
					Base64.getDecoder().decode(a[0].asString()), StandardCharsets.ISO_8859_1));
			context.eval(Source.newBuilder("js", read("linkedom/worker.js") + """
					const env = parseHTML('<html><head></head><body><div id="app"></div></body></html>');
					Object.assign(globalThis,{window:env.window, document:env.document, Node, Element, SVGElement,
					    HTMLElement, Event:env.window.Event, MutationObserver:env.window.MutationObserver});
					""", "dom.mjs").mimeType("application/javascript+module").build());
			context.eval("js", read("vue/vue.runtime.global.prod.js"));
			context.eval("js", """
					const { h, ref, createApp } = Vue, items = ref([1,2,3]);
					const app = createApp({render(){return h('section',{},[
					    h('button',{onClick:()=>items.value=[3,1,4]},'test'),
					    ...items.value.map(n=>h('p',{key:n,style:{color:'red'}},String(n)))
					])}});
					app.mount('#app');
					const old = document.querySelector('p');
					document.querySelector('button').click();
					""");
			context.eval("js", """
					const nodes = [...document.querySelectorAll('p')];
					if (old!==nodes[1] || nodes.map(x=>x.textContent).join()!=='3,1,4') throw Error('diff');
					app.unmount();
					if (document.querySelector('p')) throw Error('unmount');
					console.log('PASS Vue mount, click, keyed reorder, node reuse and unmount');
					""");
		}
	}
}
