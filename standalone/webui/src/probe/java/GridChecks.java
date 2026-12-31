import dev.flywheelui.web.WebPage;

/** CSS Grid integration through the normal WebPage, CSSOM, Taffy and GL pipeline. */
final class GridChecks {
	private GridChecks() {}

	private static final String HTML = """
			<!doctype html><html><head><style>
			body { margin:0 }
			main { position:absolute; display:grid; gap:10px }
			#wall { left:10px; top:10px; width:min(470px, 100vw - 20px); --count:3;
			    grid-template-columns:repeat(var(--count), minmax(0, 1fr)); grid-auto-rows:32px }
			@supports (display:grid) and (grid-template-columns:repeat(3, minmax(0, 1fr))) {
			    #wall { background:#334455 }
			}
			#a { grid-column:1 / span 2; background:#1c596b }
			#b { grid-area:1 / 3 / span 2 / -1; background:#c03b18 }
			#c { background:#247b32 }
			#d { background:#a92789 }
			@media (max-width:500px) {
			    #wall { --count:2 }
			    #b { grid-area:auto }
			}
			#named { left:10px; top:140px; width:310px; height:100px;
			    grid-template:"hero hero" 30px "tools card" 1fr / 90px 1fr }
			#hero { grid-area:hero; background:royalblue }
			#tools { grid-area:tools }
			#card { grid-area:card; display:grid; grid-template-columns:25% calc(50% - 4px) 1fr; gap:2px }
			#mid { background:#bc7822 }
			#flow { left:350px; top:140px; width:320px; height:100px; grid-auto-flow:dense;
			    grid-template-columns:repeat(3,100px); grid-auto-rows:40px 50px }
			#flow .wide { grid-column:span 2 / span 2 }
			#hole { background:#991133 }
			#fit { left:10px; top:250px; width:min(410px,100vw - 20px); height:50px;
			    grid-template-columns:repeat(auto-fit,minmax(min(100%,90px),1fr)) }
			#fit i { background:#794311 }
			#lines { left:450px; top:250px; width:300px; height:60px; font-size:16px;
			    display:inline-grid; grid-template-columns:[left] 5em [middle] 1fr [right];
			    grid-template-rows:60px; place-items:end center; gap:0 }
			#lines i { width:20px; height:10px }
			#body { grid-column:middle / right }
			#corner { grid-area:1 / 1; place-self:start end }
			#cols { left:10px; top:340px; width:330px; height:100px;
			    grid:30px 40px / auto-flow dense 60px 70px }
			#empty { left:370px; top:340px; width:220px; grid-template-columns:repeat(2,[card] 1fr [end]);
			    grid-template-rows:20px 50px }
			#over { left:640px; top:340px; width:200px; height:90px }
			#over div { grid-area:1 / 1; background:#aa2244 }
			#over #front { z-index:1; background:#1246cc }
			#limits { left:10px; top:460px; width:320px; height:40px; grid-gap:0 10px;
			    grid-template-columns:min-content fit-content(120px) minmax(80px,1fr);
			    grid-template-columns:repeat(auto-fill,1fr) }
			#fixed1 { width:40px } #fixed2 { width:100px }
			</style></head><body>
			<main id="wall"><div id="a"></div><div id="b"></div><div id="c"></div><div id="d"></div></main>
			<main id="named">
			    <div id="card"><i></i><i id="mid"></i><i></i></div>
			    <div id="tools"></div><div id="hero"></div>
			</main>
			<main id="flow"><i class="wide"></i><i class="wide"></i><i id="hole"></i></main>
			<main id="fit"><i></i><i id="second"></i></main>
			<main id="lines"><i id="body"></i><i id="corner"></i></main>
			<main id="cols"><i></i><i></i><i></i><i></i><i id="tail"></i></main>
			<main id="empty"></main>
			<main id="over"><div id="front"></div><div id="back"></div></main>
			<main id="limits"><div id="fixed1"></div><div id="fixed2"></div><div></div></main>
			<script>
			const el = id => document.getElementById(id);
			const rect = id => {
			    const {x,y,width,height} = el(id).getBoundingClientRect();
			    return [x,y,width,height].join(',');
			};
			const style = id => getComputedStyle(el(id));
			const live = style('wall');
			el('flow').addEventListener('click', e => window.aicSend(e.target.id));
			</script></body></html>
			""";

	static void exercise() {
		try (var page = new WebPage(HTML)) {
			CssProbe.draw(page, 960);
			CssProbe.expect(page, "CSS.supports('display','grid') && CSS.supports('(display:inline-grid)')", "true");
			CssProbe.expect(page, "CSS.supports('grid-template-columns','repeat(auto-fill,1fr)')", "false");
			CssProbe.expect(page, "CSS.supports('grid-template-columns','repeat(1025,1fr)')", "false");
			CssProbe.expect(page, "CSS.supports('grid-column','span -1')", "false");
			CssProbe.expect(page, "CSS.supports('grid-template-areas','\"a a\" \"a b\"')", "false");
			CssProbe.expect(page, "live.gridTemplateColumns", "150px 150px 150px");
			CssProbe.expect(page, "live.getPropertyValue('grid-template-rows')", "32px 32px");
			CssProbe.expect(page, "live.gap", "10px");
			CssProbe.expect(page, "style('a').gridColumn", "1 / span 2");
			CssProbe.expect(page, "style('b').gridColumnEnd", "-1");
			CssProbe.expect(page, "rect('a')", "10,10,310,32");
			CssProbe.expect(page, "rect('b')", "330,10,150,74");
			CssProbe.expect(page, "rect('d')", "170,52,150,32");
			CssProbe.pixel(80, 20, 0x1c596b);
			CssProbe.pixel(325, 20, 0x334455);
			CssProbe.pixel(410, 65, 0xc03b18);
			CssProbe.expect(page, "style('named').gridTemplateAreas", "\"hero hero\" \"tools card\"");
			CssProbe.expect(page, "style('card').gridArea", "card");
			CssProbe.expect(page, "rect('hero')", "10,140,310,30");
			CssProbe.expect(page, "rect('tools')", "10,180,90,60");
			CssProbe.expect(page, "rect('card')", "110,180,210,60");
			CssProbe.expect(page, "style('card').gridTemplateColumns", "52.5px 101px 52.5px");
			CssProbe.expect(page, "rect('mid')", "164.5,180,101,60");
			CssProbe.pixel(180, 189, 0xbc7822);
			CssProbe.expect(page, "style('cols').gridAutoFlow", "column dense");
			CssProbe.expect(page, "style('cols').gridTemplateColumns", "60px 70px 60px");
			CssProbe.expect(page, "rect('tail')", "160,340,60,30");
			CssProbe.expect(page, "style('empty').gridTemplateColumns", "[card] 105px [end card] 105px [end]");
			CssProbe.expect(page, "rect('empty')", "370,340,220,80");
			CssProbe.expect(page, "style('lines').gridTemplateColumns", "[left] 80px [middle] 220px [right]");
			CssProbe.expect(page, "rect('body')", "630,300,20,10");
			CssProbe.expect(page, "rect('corner')", "510,250,20,10");
			CssProbe.expect(page, "style('limits').gridTemplateColumns", "40px 100px 160px");
			CssProbe.expect(page, "style('limits').gap", "0px 10px");
			CssProbe.expect(page, "document.elementFromPoint(680,365).id", "front");
			CssProbe.pixel(680, 365, 0x1246cc);

			// A change to a track list or placement alone must invalidate layout.
			// Do not query geometry before the click: that would hide a stale hit map.
			CssProbe.expect(page, "rect('hole')", "570,140,100,40");
			CssProbe.pixel(590, 160, 0x991133);
			page.evaluate("el('flow').style.gridAutoFlow='row'");
			page.mouse(590, 210, true);
			page.mouse(590, 210, false);
			if (!"hole".equals(page.pollAction())) throw new AssertionError("Stale hit target after grid-auto-flow");
			CssProbe.draw(page, 960);
			CssProbe.expect(page, "rect('hole')", "570,190,100,50");
			CssProbe.pixel(590, 160, 0xffffff);
			CssProbe.pixel(590, 210, 0x991133);
			page.evaluate("el('hole').style.gridArea='1 / 3'");
			CssProbe.expect(page, "rect('hole')", "570,140,100,40");
			page.evaluate("el('empty').innerHTML='<i id=added style=\"grid-column:card 2 / span end\"></i>'");
			CssProbe.expect(page, "rect('added')", "485,340,105,20");
			CssProbe.expect(page, "style('fit').gridTemplateColumns", "200px 200px 0px 0px");
			CssProbe.expect(page, "rect('second')", "220,250,200,50");
			page.evaluate("el('fit').style.gridTemplateColumns='repeat(auto-fill, minmax(90px, 1fr))'");
			CssProbe.expect(page, "style('fit').gridTemplateColumns", "95px 95px 95px 95px");
			CssProbe.expect(page, "rect('second')", "115,250,95,50");
			page.evaluate("el('fit').style.removeProperty('grid-template-columns')");
			CssProbe.expect(page, "style('fit').gridTemplateColumns", "200px 200px 0px 0px");
			CssProbe.draw(page, 330);
			CssProbe.expect(page, "live.gridTemplateColumns", "150px 150px");
			CssProbe.expect(page, "live.gridTemplateRows", "32px 32px 32px");
			CssProbe.expect(page, "rect('b')", "10,52,150,32");
			CssProbe.expect(page, "rect('d')", "10,94,150,32");
			CssProbe.expect(page, "style('fit').gridTemplateColumns", "150px 150px 0px");
			CssProbe.pixel(20, 60, 0xc03b18);
			CssProbe.pixel(20, 100, 0xa92789);
			CssProbe.draw(page, 960);
			CssProbe.expect(page, "live.gridTemplateColumns", "150px 150px 150px");
			CssProbe.expect(page, "rect('b')", "330,10,150,74");
			CssProbe.pixel(20, 60, 0x247b32);
		}
	}
}
