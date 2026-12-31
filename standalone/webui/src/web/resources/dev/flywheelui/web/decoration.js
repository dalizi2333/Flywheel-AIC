// Only numeric geometry and normalized sRGB values enter the generated SVG.
// Raster keys omit absolute position and opacity, like other inline SVGs.
(({split, color, isColor, length}) => {
    const hex = c => '#' + (c & 0xffffff).toString(16).padStart(6,'0');
    const svg = (w,h,inner) => '<svg xmlns="http://www.w3.org/2000/svg" width="'+w+'" height="'+h+
        '" viewBox="0 0 '+w+' '+h+'">'+inner+'</svg>';
    function gradient(entry,slot,clip,r) {
        const {s,x,y,w,h,m} = entry;
        const match = /^linear-gradient\((.*)\)$/is.exec(s['background-image']);
        if (!match) return 0;
        const args = split(match[1],',');
        let u = 0, v = 1;
        const angle = /^([+-]?[\d.]+)(deg|rad|turn|grad)$/i.exec(args[0]);
        if (angle) {
            const a = +angle[1]*({deg:Math.PI/180,rad:1,turn:Math.PI*2,grad:Math.PI/200})[angle[2].toLowerCase()];
            u = Math.sin(a); v = -Math.cos(a);
            args.shift();
        } else if (/^to /i.test(args[0])) {
            const dir = args.shift().toLowerCase();
            u = dir.includes('left') ? -h : dir.includes('right') ? h : 0;
            v = dir.includes('top') ? -w : dir.includes('bottom') ? w : 0;
            const norm = Math.hypot(u,v);
            u /= norm; v /= norm;
        }
        const span = Math.abs(w*u)+Math.abs(h*v);
        if (!Number.isFinite(span) || args.length < 2 || args.length > 128) return 0;
        const stops = [];
        for (const arg of args) {
            const [name,...positions] = split(arg);
            if (!name || !isColor(name) || positions.length > 2) return 0;
            const c = color(/^currentcolor$/i.test(name) ? s.color : name);
            if (!positions.length) stops.push({c});
            for (const p of positions) {
                const at = length(p,s.size,span)/span;
                if (!Number.isFinite(at) || at < 0 || at > 1) return 0;
                stops.push({c,at});
            }
        }
        stops[0].at ??= 0;
        stops.at(-1).at ??= 1;
        let prev = 0;
        for (let i=1;i<stops.length;i++) if (stops[i].at != null) {
            const a = stops[prev].at, b = stops[i].at = Math.max(a,stops[i].at);
            for (let j=prev+1;j<i;j++) stops[j].at = a+(b-a)*(j-prev)/(i-prev);
            prev = i;
        }
        const dx = u*span, dy = v*span;
        const source = svg(w,h,'<defs><linearGradient id="g" gradientUnits="userSpaceOnUse" x1="'+(w-dx)/2+
            '" y1="'+(h-dy)/2+'" x2="'+(w+dx)/2+'" y2="'+(h+dy)/2+'">'+
            stops.map(({c,at}) => '<stop offset="'+at+'" stop-color="'+hex(c)+'" stop-opacity="'+(c>>>24)/255+'"/>').join('')+
            '</linearGradient></defs><rect width="'+w+'" height="'+h+'" rx="'+r+'" fill="url(#g)"/>');
        __paint(slot,m,x,y,w,h,...clip,color('white',s.alpha),source);
        return 1;
    }
    function shadow(entry,slot,clip,r) {
        const {s,x,y,w,h,m} = entry;
        const words = split(s['box-shadow']);
        let tint = s.color || 'black';
        const values = [];
        for (const word of words) {
            if (isColor(word)) tint = /^currentcolor$/i.test(word) ? s.color : word;
            else values.push(length(word,s.size));
        }
        const [dx,dy,blur=0,spread=0] = values;
        if (values.length < 2 || values.length > 4 || blur < 0 || blur > 128 ||
            !values.every(Number.isFinite) || Math.abs(spread)>512 || Math.min(w,h)+2*spread<=0) return 0;
        const c = color(tint,s.alpha);
        if (!(c>>>24)) return 0;
        const pad = Math.ceil(blur*1.6);
        const width = w+2*(pad+spread), height = h+2*(pad+spread);
        __paint(slot,m,x+dx-pad-spread,y+dy-pad-spread,width,height,...clip,c,r,blur,spread,[dx,dy,pad]);
        return 1;
    }
    return {gradient,shadow};
})
