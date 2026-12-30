// LinkeDOM owns selectors and parses declarations, including CSS shorthands.
// Only properties translated here participate in Flywheel layout and paint.
(() => {
    const inherited = ['color', 'font-size', 'font-family', 'font-weight', 'line-height',
        'text-align', 'white-space', 'pointer-events', 'visibility'];
    const sides = ['left', 'top', 'right', 'bottom'];
    const names = {
        transparent: '#0000', white: '#fff', black: '#000', red: '#f00', blue: '#00f',
        green: '#008000', lime: '#0f0', orange: '#ffa500', yellow: '#ff0', gray: '#808080',
        grey: '#808080', purple: '#800080', teal: '#008080', navy: '#000080', pink: '#ffc0cb',
        aqua: '#0ff', cyan: '#0ff', magenta: '#f0f', silver: '#c0c0c0', maroon: '#800000'
    };
    function color(value, opacity) {
        let s = (value || 'transparent').trim().toLowerCase();
        s = names[s] ?? s;
        let rgba;
        if (/^#([a-f\d]{3,4}|[a-f\d]{6}|[a-f\d]{8})$/.test(s)) {
            if (s.length <= 5) s = '#' + s.slice(1).replace(/./g, '$&$&');
            rgba = s.slice(1).match(/../g).map(v => parseInt(v, 16));
        } else if (/^rgba?\(/.test(s)) {
            rgba = s.slice(s.indexOf('(') + 1, -1).split(/[\s,/]+/).filter(Boolean).map((v, i) =>
                Math.max(0, Math.min(255, parseFloat(v) * (v.endsWith('%') ? 2.55 : i === 3 ? 255 : 1))));
        } else return 0;
        const [r, g, b, a = 255] = rgba.map(Math.round);
        return (Math.round(a * opacity) << 24) | (r << 16) | (g << 8) | b;
    }

    function declarations(style) {
        return Array.from(style, key => [key, style.getPropertyValue(key).trim(),
            style.getPropertyPriority(key) === 'important' ? 1e9 : 0]);
    }
    const parsedSheets = new WeakMap();
    function parse(sheet) {
        if (parsedSheets.has(sheet)) return parsedSheets.get(sheet);
        const rules = [];
        for (const rule of sheet.cssRules) {
            if (!rule.selectorText) continue;
            const properties = declarations(rule.style);
            for (let selector of rule.selectorText.split(',')) {
                // ID, class/attribute/pseudo-class, type. Ties use source order.
                const score = (selector.match(/#/g)?.length || 0) * 10000
                    + (selector.match(/[.:\[]/g)?.length || 0) * 100
                    + (selector.match(/(?:^|[\s>+~])[a-zA-Z]/g)?.length || 0);
                selector = selector.trim().replace(/:(hover|active|focus)\b/g, '[data-fw-$1]');
                rules.push({matches:__selector(selector), score, properties});
            }
        }
        parsedSheets.set(sheet, rules);
        return rules;
    }
    function rules() {
        return Array.from(document.querySelectorAll('style')).flatMap(el => parse(el.sheet));
    }
    const inlineCache = new Map();
    function inline(css) {
        if (!inlineCache.has(css)) {
            if (inlineCache.size >= 256) inlineCache.clear();
            // Color and opacity updates on existing elements need no shorthand expansion.
            const simple = /^\s*(background-color|color|opacity)\s*:\s*([#\w.,%() /-]+?)\s*;?\s*$/.exec(css);
            if (simple) {
                inlineCache.set(css, [[simple[1], simple[2], 0]]);
            } else {
                const el = __styleElement();
                el.textContent = 'x{' + css + '}';
                const rule = el.sheet.cssRules[0];
                inlineCache.set(css, rule ? declarations(rule.style) : []);
            }
        }
        return inlineCache.get(css);
    }
    const computed = new WeakMap();
    function style(node, parent, sheets) {
        const matched = sheets.filter(rule => rule.matches(node));
        const local = node.getAttribute('style');
        const cached = computed.get(node);
        if (cached && cached.parent === parent && cached.local === local && cached.hidden === node.hidden &&
            cached.width === innerWidth && cached.height === innerHeight && matched.length === cached.matched.length &&
            matched.every((rule, i) => rule === cached.matched[i])) return cached.s;
        const s = Object.create(null), priority = Object.create(null);
        const put = (properties, score) => {
            for (const [key, value, important] of properties) {
                if ((priority[key] ?? -1) <= score + important) {
                    s[key] = value;
                    priority[key] = score + important;
                }
            }
        };
        for (const rule of matched) put(rule.properties, rule.score);
        if (local) put(inline(local), 1e8);
        if (parent) {
            for (const key of inherited) if (!s[key] || s[key] === 'inherit') s[key] = parent[key];
            for (const key in parent) if (key.startsWith('--')) s[key] ??= parent[key];
        }
        for (const key in s) {
            let value = s[key];
            for (let i = 0; i < 8 && value?.includes('var('); i++)
                value = value.replace(/var\(\s*(--[\w-]+)\s*(?:,\s*([^)]*))?\)/g, (_, k, d) => s[k] ?? d ?? '');
            s[key] = value;
        }
        if (node.hidden || ['SCRIPT','STYLE','TEMPLATE','LINK','META','TITLE','HEAD'].includes(node.tagName))
            s.display = 'none';
        const parentSize = parent?.size ?? 16;
        s.size = length(s['font-size'], parentSize, parentSize) || parentSize;
        s['font-size'] = s.size + 'px';
        s.weight = s['font-weight'] === 'bold' ? 700 : parseInt(s['font-weight']) || 400;
        const family = (s['font-family'] || 'sans-serif').split(',')[0].trim().replace(/['"]/g, '');
        s.family = ({'sans-serif':'SansSerif', 'serif':'Serif', 'monospace':'Monospaced'})[family] || family;
        const lh = s['line-height'];
        s.line = !lh || lh === 'normal' ? s.size * 1.3 :
            isFinite(+lh) ? +lh * s.size : length(lh, s.size, s.size);
        s.alpha = (parent?.alpha ?? 1) * Math.max(0, Math.min(1, Number(s.opacity ?? 1)));
        if (node.localName === 'svg') {
            s.width ||= node.getAttribute('width') || '300px';
            s.height ||= node.getAttribute('height') || '150px';
        } else {
            computed.set(node, {s, parent, matched, local, hidden:node.hidden, width:innerWidth, height:innerHeight});
        }
        return s;
    }
    function length(value, em, reference = NaN) {
        if (!value || value === 'auto' || value === 'none') return NaN;
        const n = parseFloat(value);
        if (value.endsWith('%')) return n * .01 * reference;
        if (value.endsWith('rem')) return n * 16;
        if (value.endsWith('em')) return n * em;
        if (value.endsWith('vw')) return n * .01 * innerWidth;
        if (value.endsWith('vh')) return n * .01 * innerHeight;
        return n;
    }
    const directions = ['row','column','row-reverse','column-reverse'];
    const justify = ['normal','flex-start','flex-end','center','space-between','space-around','space-evenly','stretch'];
    const align = ['normal','flex-start','flex-end','center','stretch','baseline'];
    function index(list, v) {
        if (v === 'start' || v === 'end') v = 'flex-' + v;
        return Math.max(0, list.indexOf(v));
    }
    const layoutRows = new WeakMap();
    function row(parent, s, leaf) {
        const cached = leaf ? null : layoutRows.get(s);
        if (cached && cached[0] === parent) return cached;
        const r = new Array(32).fill(0);
        r[0] = parent;
        r[7] = 1;
        r.fill(NaN, 9, 16);
        r.fill(NaN, 26, 30);
        if (leaf) {
            r[1] = 4;
            return r;
        }
        const flex = s.display === 'flex' || s.display === 'inline-flex';
        r[1] = ({relative:0, absolute:1, fixed:256}[s.position] ?? 128)
            | (flex ? 0 : 8) | (s['box-sizing'] === 'border-box' ? 0 : 16)
            | (s['flex-wrap'] === 'wrap' ? 32 : s['flex-wrap'] === 'wrap-reverse' ? 64 : 0);
        r[2] = index(directions, s['flex-direction']);
        r[3] = index(justify, s['justify-content']);
        r[4] = index(align, s['align-items']);
        r[5] = index(align, s['align-self']);
        r[6] = Number(s['flex-grow'] ?? 0);
        r[7] = Number(s['flex-shrink'] ?? 1);
        const set = (i, v) => {
            if (!v) return;
            if (v.endsWith('%')) {
                r[8] |= 1 << (i - 9);
                r[i] = parseFloat(v) / 100;
            } else if (v === 'auto' || Number.isFinite(length(v, s.size))) r[i] = length(v, s.size);
        };
        ['width','height','min-width','min-height','max-width','max-height','flex-basis',
            'column-gap','row-gap'].forEach((key,i) => set(9+i, s[key]));
        if (s.gap) {
            const [y,x = y] = s.gap.split(/\s+/);
            set(16, x);
            set(17, y);
        }
        sides.forEach((side,i) => {
            set(18+i, s['padding-' + side]);
            set(22+i, s['margin-' + side]);
            set(26+i, s[side]);
        });
        if (s['aspect-ratio']) {
            const [a, b = 1] = s['aspect-ratio'].split('/');
            r[30] = +a / +b || 0;
        }
        r[31] = index(justify, s['align-content']);
        layoutRows.set(s, r);
        return r;
    }
    function corner(s, w, h) {
        const max = Math.min(w, h);
        const radius = Math.max(0, Math.min(max / 2, length(s['border-top-left-radius'], s.size, max) || 0));
        const shape = s['corner-shape'] || s['corner-top-left-shape'] || 'round';
        const power = /^superellipse\(([-+.\d]+)\)/.exec(shape)?.[1];
        const exponent = shape === 'squircle' ? 4 : shape === 'bevel' ? 1 :
            shape === 'square' ? 1024 : power != null ? 2 ** Math.max(0, Math.min(+power, 30)) : 2;
        return [radius, exponent];
    }
    return {rules, style, color, row, corner};
})()
