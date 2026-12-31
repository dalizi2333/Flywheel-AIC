// Shared CSS tokenizer, arithmetic and color conversion. Values returned to
// Taffy are logical pixels. An unresolved percentage is NaN until layout.
(() => {
    const whitespace = ' \n\t\r\f';
    const pairs = {'(':')', '[':']', '{':'}'};
    function until(text, start, delimiters) {
        let quote, stack;
        for (let i = start; i < text.length; i++) {
            const ch = text[i];
            if (ch === '\\') { i++; continue; }
            if (quote) {
                if (ch === quote) quote = null;
            } else if (ch === '"' || ch === "'") quote = ch;
            else if (!stack?.length && delimiters.includes(ch)) return i;
            else if (pairs[ch]) (stack ??= []).push(pairs[ch]);
            else if (stack?.length && stack[stack.length - 1] === ch) stack.pop();
        }
        return text.length;
    }
    function split(text, delimiters = whitespace) {
        const pieces = [];
        for (let i = 0; i < text.length;) {
            const end = until(text, i, delimiters);
            const piece = text.slice(i, end).trim();
            if (piece || delimiters !== whitespace) pieces.push(piece);
            i = end + 1;
        }
        return pieces;
    }
    function uncomment(text) {
        if (!text.includes('/*')) return text;
        return text.replace(/\\.|"(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*'|\/\*[\s\S]*?(?:\*\/|$)/g,
            token => token.startsWith('/*') ? ' ' : token);
    }
    let rootSize = 16;
    function setRootSize(px) { rootSize = px; }
    const absolute = {px:1, in:96, cm:96 / 2.54, mm:96 / 25.4, q:96 / 101.6, pt:96 / 72, pc:16};
    function unitSize(unit, em, reference, rem) {
        if (!unit || unit === 'px') return 1;
        if (unit === '%') return reference / 100;
        if (unit === 'em') return em;
        if (unit === 'rem') return rem;
        if (unit === 'ex' || unit === 'ch') return em / 2;
        if (/^[dls]?v(w|i)$/.test(unit)) return innerWidth / 100;
        if (/^[dls]?v(h|b)$/.test(unit)) return innerHeight / 100;
        if (/^[dls]?vmin$/.test(unit)) return Math.min(innerWidth, innerHeight) / 100;
        if (/^[dls]?vmax$/.test(unit)) return Math.max(innerWidth, innerHeight) / 100;
        return absolute[unit] ?? NaN;
    }
    const scalar = /^([+-]?(?:\d+(?:\.\d+)?|\.\d+)(?:e[+-]?\d+)?)([a-z]+|%)?$/i;
    // Recursive descent keeps the dimension of each operand. No script evaluation.
    const token = /\s*(?:([+-]?(?:\d+(?:\.\d+)?|\.\d+)(?:e[+-]?\d+)?)([a-z]+|%)?|(calc|min|max|clamp)?(\())/iy;
    function math(text, em, reference, rem) {
        let pos = 0, depth = 0;
        function take(ch) {
            while (pos < text.length && whitespace.includes(text[pos])) pos++;
            if (text[pos] !== ch) return false;
            pos++;
            return true;
        }
        function bound() {
            const none = /^\s*none\b/i.exec(text.slice(pos));
            if (!none) return sum();
            pos += none[0].length;
            return null;
        }
        function clampValue() {
            const lower = bound();
            if (!take(',')) return {n:NaN};
            const item = sum();
            if (!take(',')) return {n:NaN};
            const upper = bound();
            if (lower && item.dim !== lower.dim || upper && item.dim !== upper.dim) item.n = NaN;
            else item.n = Math.max(lower?.n ?? -Infinity, Math.min(item.n, upper?.n ?? Infinity));
            return item;
        }
        function term() {
            token.lastIndex = pos;
            const t = token.exec(text);
            if (!t || depth > 64) return {n:NaN};
            pos = token.lastIndex;
            if (!t[4]) return {n:Number(t[1]) * unitSize(t[2]?.toLowerCase(), em, reference, rem), dim:t[2] ? 1 : 0};
            const name = t[3]?.toLowerCase();
            depth++;
            const item = name === 'clamp' ? clampValue() : sum();
            while (take(',')) {
                const next = sum();
                if (item.dim !== next.dim) item.n = NaN;
                else if (name === 'min') item.n = Math.min(item.n, next.n);
                else if (name === 'max') item.n = Math.max(item.n, next.n);
                else item.n = NaN;
            }
            depth--;
            if (!take(')')) item.n = NaN;
            return item;
        }
        function product() {
            const x = term();
            while (take('*') || take('/')) {
                const divide = text[pos - 1] === '/';
                const y = term();
                // Track powers of length until factors cancel. For example
                // 1em / 1rem * 20px is a length even though both factors
                // of the division carry units.
                x.dim += divide ? -y.dim : y.dim;
                x.n = divide ? (y.n === 0 ? NaN : x.n / y.n) : x.n * y.n;
            }
            return x;
        }
        function sum() {
            const x = product();
            while (take('+') || take('-')) {
                const sign = text[pos - 1] === '+' ? 1 : -1;
                const y = product();
                if (x.dim !== y.dim) x.n = NaN;
                else x.n += sign * y.n;
            }
            return x;
        }
        const result = term();
        return pos === text.length && (result.dim === 0 || result.dim === 1) && Number.isFinite(result.n) ? result.n : NaN;
    }
    function length(value, em = 16, reference = NaN, rem = rootSize) {
        if (typeof value === 'number') return Number.isFinite(value) ? value : NaN;
        if (!value || value === 'auto' || value === 'none') return NaN;
        const s = value.trim();
        if (s.endsWith(')')) return math(s, em, reference, rem);
        const m = scalar.exec(s);
        const result = m ? Number(m[1]) * unitSize(m[2]?.toLowerCase(), em, reference, rem) : NaN;
        return Number.isFinite(result) ? result : NaN;
    }

    function compare(a, op, b) {
        switch (op) {
            case '>': return a > b;
            case '>=': return a >= b;
            case '<': return a < b;
            case '<=': return a <= b;
            case '=': return a === b;
        }
        return false;
    }
    function feature(expr) {
        const viewport = {width:innerWidth, height:innerHeight, resolution:devicePixelRatio,
            'aspect-ratio':innerWidth / innerHeight, color:8};
        const keywords = {
            orientation:innerWidth > innerHeight ? 'landscape' : 'portrait',
            hover:'hover', 'any-hover':'hover', pointer:'fine', 'any-pointer':'fine',
            'prefers-color-scheme':'light', 'prefers-reduced-motion':'no-preference',
            'forced-colors':'none', 'color-gamut':'srgb', 'display-mode':'browser'
        };
        function number(name, s) {
            if (name === 'aspect-ratio') {
                const [a, b = 1] = s.split('/');
                return Number(a) / Number(b);
            }
            if (name === 'resolution') {
                const match = /^([\d.]+)(dppx|x|dpi|dpcm)$/.exec(s);
                return match ? +match[1] * ({dppx:1,x:1,dpi:1/96,dpcm:2.54/96})[match[2]] : NaN;
            }
            // em/rem in media queries refer to the initial font, not :root.
            return length(s, 16, NaN, 16);
        }
        const range = expr.split(/\s*([><]=?|=)\s*/);
        if (range.length > 1) {
            if (range.length !== 3 && range.length !== 5) return false;
            const [a, op, b, second, c] = range;
            if (Object.hasOwn(viewport, a)) return !second && compare(viewport[a], op, number(a,b));
            return Object.hasOwn(viewport, b) && compare(number(b,a), op, viewport[b]) &&
                (!second || op[0] === second[0] && compare(viewport[b], second, number(b,c)));
        }
        const m = /^(?:(min|max)-)?([a-z-]+)(?:\s*:\s*(.+))?$/.exec(expr);
        if (!m) return false;
        const [, limit, name, v] = m;
        if (Object.hasOwn(viewport, name))
            return v ? compare(viewport[name], limit === 'min' ? '>=' : limit ? '<=' : '=', number(name,v))
                : !limit && !!viewport[name];
        if (limit || !Object.hasOwn(keywords, name)) return false;
        return v ? keywords[name] === v : !['none','no-preference'].includes(keywords[name]);
    }
    function condition(text, test, depth = 0) {
        if (depth > 40) return false;
        if (text.startsWith('not ')) return !condition(text.slice(4).trim(), test, depth + 1);
        const words = split(text);
        if (words.length > 1) {
            const op = words[1];
            if (words.length % 2 === 0 || !['and','or'].includes(op)) return false;
            for (let i = 1; i < words.length; i += 2) if (words[i] !== op) return false;
            for (let i = 0; i < words.length; i += 2)
                if (condition(words[i], test, depth + 1) === (op === 'or')) return op === 'or';
            return op === 'and';
        }
        if (text.startsWith('(') && text.endsWith(')')) {
            const body = text.slice(1,-1).trim();
            if (body.startsWith('(') || body.startsWith('not ')) return condition(body, test, depth + 1);
            return test(body);
        }
        return test === feature && (text === 'all' || text === 'screen');
    }
    function media(query) {
        if (!query?.trim()) return true;
        return split(query.toLowerCase(), ',').some(q => condition(q.replace(/^only\s+/, ''), feature));
    }
    // CSS Color 4 named colors, encoded as sRGB (TR/css-color-4/#named-colors).
    const names = {
        aliceblue:'f0f8ff', antiquewhite:'faebd7', aqua:'00ffff', aquamarine:'7fffd4', azure:'f0ffff',
        beige:'f5f5dc', bisque:'ffe4c4', black:'000000', blanchedalmond:'ffebcd', blue:'0000ff',
        blueviolet:'8a2be2', brown:'a52a2a', burlywood:'deb887', cadetblue:'5f9ea0', chartreuse:'7fff00',
        chocolate:'d2691e', coral:'ff7f50', cornflowerblue:'6495ed', cornsilk:'fff8dc', crimson:'dc143c',
        cyan:'00ffff', darkblue:'00008b', darkcyan:'008b8b', darkgoldenrod:'b8860b', darkgray:'a9a9a9',
        darkgreen:'006400', darkkhaki:'bdb76b', darkmagenta:'8b008b', darkolivegreen:'556b2f',
        darkorange:'ff8c00', darkorchid:'9932cc', darkred:'8b0000', darksalmon:'e9967a',
        darkseagreen:'8fbc8f', darkslateblue:'483d8b', darkslategray:'2f4f4f', darkturquoise:'00ced1',
        darkviolet:'9400d3', deeppink:'ff1493', deepskyblue:'00bfff', dimgray:'696969', dodgerblue:'1e90ff',
        firebrick:'b22222', floralwhite:'fffaf0', forestgreen:'228b22', fuchsia:'ff00ff', gainsboro:'dcdcdc',
        ghostwhite:'f8f8ff', gold:'ffd700', goldenrod:'daa520', gray:'808080', green:'008000',
        greenyellow:'adff2f', honeydew:'f0fff0', hotpink:'ff69b4', indianred:'cd5c5c', indigo:'4b0082',
        ivory:'fffff0', khaki:'f0e68c', lavender:'e6e6fa', lavenderblush:'fff0f5', lawngreen:'7cfc00',
        lemonchiffon:'fffacd', lightblue:'add8e6', lightcoral:'f08080', lightcyan:'e0ffff',
        lightgoldenrodyellow:'fafad2', lightgray:'d3d3d3', lightgreen:'90ee90', lightpink:'ffb6c1',
        lightsalmon:'ffa07a', lightseagreen:'20b2aa', lightskyblue:'87cefa', lightslategray:'778899',
        lightsteelblue:'b0c4de', lightyellow:'ffffe0', lime:'00ff00', limegreen:'32cd32', linen:'faf0e6',
        magenta:'ff00ff', maroon:'800000', mediumaquamarine:'66cdaa', mediumblue:'0000cd',
        mediumorchid:'ba55d3', mediumpurple:'9370db', mediumseagreen:'3cb371', mediumslateblue:'7b68ee',
        mediumspringgreen:'00fa9a', mediumturquoise:'48d1cc', mediumvioletred:'c71585', midnightblue:'191970',
        mintcream:'f5fffa', mistyrose:'ffe4e1', moccasin:'ffe4b5', navajowhite:'ffdead', navy:'000080',
        oldlace:'fdf5e6', olive:'808000', olivedrab:'6b8e23', orange:'ffa500', orangered:'ff4500',
        orchid:'da70d6', palegoldenrod:'eee8aa', palegreen:'98fb98', paleturquoise:'afeeee',
        palevioletred:'db7093', papayawhip:'ffefd5', peachpuff:'ffdab9', peru:'cd853f', pink:'ffc0cb',
        plum:'dda0dd', powderblue:'b0e0e6', purple:'800080', rebeccapurple:'663399', red:'ff0000',
        rosybrown:'bc8f8f', royalblue:'4169e1', saddlebrown:'8b4513', salmon:'fa8072', sandybrown:'f4a460',
        seagreen:'2e8b57', seashell:'fff5ee', sienna:'a0522d', silver:'c0c0c0', skyblue:'87ceeb',
        slateblue:'6a5acd', slategray:'708090', snow:'fffafa', springgreen:'00ff7f', steelblue:'4682b4',
        tan:'d2b48c', teal:'008080', thistle:'d8bfd8', tomato:'ff6347', transparent:'00000000',
        turquoise:'40e0d0', violet:'ee82ee', wheat:'f5deb3', white:'ffffff', whitesmoke:'f5f5f5',
        yellow:'ffff00', yellowgreen:'9acd32'
    };
    const clamp = x => Math.max(0, Math.min(1, x));
    function hue(s) {
        if (s === 'none') return 0;
        const m = scalar.exec(s);
        return m ? +m[1] * ({deg:1, rad:180 / Math.PI, grad:.9, turn:360}[m[2] ?? 'deg'] ?? NaN) : NaN;
    }
    function channel(value, full = 1) {
        if (value === 'none') return 0;
        if (value.endsWith('%')) return Number(value.slice(0,-1)) / 100 * full;
        if (value.startsWith('calc(')) return length(value, 1, full);
        return Number(value);
    }
    function hsl(deg, sat, light) {
        const h = ((deg % 360 + 360) % 360) / 60;
        const chroma = (1 - Math.abs(2 * light - 1)) * sat;
        const x = chroma * (1 - Math.abs(h % 2 - 1));
        const rgb = [[chroma,x,0],[x,chroma,0],[0,chroma,x],[0,x,chroma],[x,0,chroma],[chroma,0,x]];
        return rgb[Math.floor(h)]?.map(v => v + light - chroma / 2);
    }
    // Keep floats until paint, including when color-mix() interpolates two
    // out-of-gamut stops. The GL target is sRGB, so clip only on packing.
    function srgb(n) {
        return Math.abs(n) <= .0031308 ? n * 12.92 : Math.sign(n) * (1.055 * Math.abs(n) ** (1 / 2.4) - .055);
    }
    function linear(n) {
        return Math.abs(n) <= .04045 ? n / 12.92 : Math.sign(n) * ((Math.abs(n) + .055) / 1.055) ** 2.4;
    }
    // Combined linear sRGB ↔ LMS ↔ OKLab matrices, D65 white point.
    function fromOKLab([l, a, b]) {
        const x = (l + .396337778 * a + .215803757 * b) ** 3;
        const y = (l - .105561346 * a - .063854173 * b) ** 3;
        const z = (l - .089484178 * a - 1.291485548 * b) ** 3;
        return [4.076741662 * x - 3.307711591 * y + .230969929 * z,
            -1.268438005 * x + 2.609757401 * y - .341319397 * z,
            -.004196086 * x - .703418615 * y + 1.707614701 * z].map(srgb);
    }
    function toOKLab(rgb) {
        const [r,g,b] = rgb.map(linear);
        const x = Math.cbrt(.412221471 * r + .536332536 * g + .051445993 * b);
        const y = Math.cbrt(.211903498 * r + .680699545 * g + .107396957 * b);
        const z = Math.cbrt(.088302462 * r + .281718838 * g + .629978701 * b);
        return [.210454255 * x + .793617785 * y - .004072047 * z,
            1.977998495 * x - 2.428592205 * y + .450593710 * z,
            .025904037 * x + .782771766 * y - .808675766 * z];
    }
    function mix(body, depth) {
        const args = split(body, ',');
        const space = args.shift();
        if (args.length !== 2 || !['in srgb','in srgb-linear','in oklab'].includes(space)) return;
        const stops = args.map(splitStop => {
            const terms = split(splitStop);
            if (terms[0]?.endsWith('%')) terms.reverse();
            const rgba = parseColor(terms[0], depth + 1);
            if (!rgba || terms.length > 2 || terms.length === 2 && !terms[1].endsWith('%')) return;
            const rgb = rgba.slice(0,3);
            return {channels:space === 'in oklab' ? toOKLab(rgb) : space === 'in srgb-linear' ? rgb.map(linear) : rgb,
                alpha:rgba[3], weight:terms.length === 2 ? channel(terms[1]) : null};
        });
        const [x,y] = stops;
        if (!x || !y) return;
        const a = x.weight ?? (1 - (y.weight ?? .5)), b = y.weight ?? 1 - a;
        if (a < 0 || b < 0 || a > 1 || b > 1 || a + b <= 0) return;
        const sum = a * x.alpha + b * y.alpha;
        if (!sum) return [0,0,0,0];
        const parts = x.channels.map((c,i) => (a * x.alpha * c + b * y.alpha * y.channels[i]) / sum);
        const rgb = space === 'in oklab' ? fromOKLab(parts) : space === 'in srgb-linear' ? parts.map(srgb) : parts;
        return [...rgb, sum / Math.max(1, a + b)];
    }
    function parseColor(text, depth = 0) {
        if (!text || depth > 16) return;
        let hex = text.startsWith('#') ? text.slice(1) : names[text.replace('grey','gray')];
        if (typeof hex === 'string' && /^([\da-f]{3,4}|[\da-f]{6}|[\da-f]{8})$/.test(hex)) {
            if (hex.length < 5) hex = hex.replace(/./g, '$&$&');
            const rgb = parseInt(hex.slice(0,6), 16);
            return [rgb >> 16, (rgb >> 8) & 255, rgb & 255, hex.length === 8 ? parseInt(hex.slice(6),16) : 255]
                .map(x => x / 255);
        }
        const fn = /^([-\w]+)\(([\s\S]*)\)$/.exec(text);
        if (!fn) return;
        const [, name, body] = fn;
        if (name === 'color-mix') return mix(body, depth);
        const args = split(body, '/');
        if (args.length > 2) return;
        const parts = split(args[0], ',');
        const values = parts.length === 1 ? split(parts[0]) : parts;
        const space = name === 'color' && values.shift();
        const alpha = args[1] ?? (parts.length === 4 ? values.pop() : '1');
        if (values.length !== 3) return;
        const [a,b,c] = values;
        let rgb;
        if (name === 'rgb' || name === 'rgba') rgb = values.map(v => clamp(channel(v,255) / 255));
        else if (name === 'hsl' || name === 'hsla') rgb = hsl(hue(a),clamp(channel(b)),clamp(channel(c)));
        else if (name === 'hwb') {
            const w = clamp(channel(b)), k = clamp(channel(c));
            rgb = hsl(hue(a),1,.5)?.map(v => w + k >= 1 ? w / (w + k) : w + v * (1 - w - k));
        } else if (name === 'oklab' || name === 'oklch') {
            const l = clamp(channel(a));
            if (l === 0 || l === 1) rgb = [l,l,l];
            else if (name === 'oklab') rgb = fromOKLab([l,channel(b,.4),channel(c,.4)]);
            else {
                const chroma = Math.max(0,channel(b,.4)), angle = hue(c) * Math.PI / 180;
                rgb = fromOKLab([l,chroma * Math.cos(angle),chroma * Math.sin(angle)]);
            }
        } else if (space === 'srgb' || space === 'srgb-linear') {
            rgb = values.map(v => space === 'srgb' ? channel(v) : srgb(channel(v)));
        }
        if (rgb) return [...rgb,clamp(channel(alpha))];
    }
    const palette = new Map();
    function packed(value) {
        if (palette.has(value)) return palette.get(value);
        const channels = parseColor(value.trim().toLowerCase());
        let result;
        if (channels?.every(Number.isFinite)) {
            const [r,g,b,a] = channels.map(x => Math.round(clamp(x) * 255));
            result = (a << 24) | (r << 16) | (g << 8) | b;
        }
        if (palette.size >= 512) palette.clear();
        palette.set(value, result);
        return result;
    }
    function isColor(value) {
        return packed(value.replace(/currentcolor/ig,'black')) !== undefined;
    }
    function color(value, opacity = 1) {
        if (!value || opacity <= 0) return 0;
        const argb = packed(value) ?? 0;
        return opacity >= 1 ? argb : (Math.round((argb >>> 24) * opacity) << 24) | (argb & 0xffffff);
    }
    return {until, split, uncomment, setRootSize, length, media, condition, color, isColor};
})()
