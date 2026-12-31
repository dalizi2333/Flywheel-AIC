// CSS 2D matrices map a point to (a*x + c*y + e, b*x + d*y + f).
// Percent translations and origins are resolved against the final border box,
// after layout, even if the box's own width or height is changing.
(css => {
    const identity = Object.freeze([1, 0, 0, 1, 0, 0]);
    const cache = new Map();
    const plans = Symbol('transform interpolation');
    const turn = Math.PI * 2;
    const mix = (a, b, t) => a + (b - a) * t;
    const neat = value => +value.toFixed(10);
    const matrixString = m => 'matrix(' + m.map(neat).join(', ') + ')';
    const all = ['translate', 'rotate', 'scale', 'transform'];
    function multiply(left, right) {
        if (!left || left === identity) return right || identity;
        if (!right || right === identity) return left;
        const [a, b, c, d, x, y] = left, [p, q, r, s, u, v] = right;
        return [a*p + c*q, b*p + d*q, a*r + c*s, b*r + d*s, a*u + c*v + x, b*u + d*v + y];
    }
    // Split only at the top level, preserving calc(), cubic-bezier() and
    // quoted animation names. A comma and whitespace are different grammars.
    function split(input, separator = ' ') {
        const tokens = [];
        let start = 0, quote = '', depth = 0;
        for (let i = 0; i <= input.length; i++) {
            const c = input[i];
            if (c === '\\') { i++; continue; }
            if (quote && c === quote) quote = '';
            else if (!quote) {
                if (c === '"' || c === "'") quote = c;
                else if (c === '(') depth++;
                else if (c === ')') depth--;
                else if (!depth && (c === undefined || (separator === ' ' ? /\s/.test(c) : c === separator))) {
                    const part = input.slice(start, i).trim();
                    if (part) tokens.push(part);
                    start = i + 1;
                }
            }
        }
        return tokens;
    }
    function list(text) {
        if (!text || text === 'none') return [];
        if (cache.has(text)) return cache.get(text);
        let i = 0;
        const out = [];
        while (i < text.length) {
            const match = /^\s*([a-z0-9]+)\(/i.exec(text.slice(i));
            if (!match) return null;
            i += match[0].length;
            const start = i;
            let depth = 1;
            while (depth && i < text.length) {
                if (text[i] === '(') depth++;
                if (text[i] === ')') depth--;
                i++;
            }
            if (depth) return null;
            const args = text.slice(start, i - 1);
            const comma = split(args, ',');
            out.push([match[1].toLowerCase(), comma.length > 1 ? comma : split(args)]);
        }
        if (cache.size >= 512) cache.clear();
        cache.set(text, out);
        return out;
    }
    function angle(raw) {
        const match = /^([+-]?(?:\d*\.)?\d+(?:e[+-]?\d+)?)(deg|turn|grad|rad)?$/i.exec(raw);
        if (!match) return NaN;
        const unit = match[2]?.toLowerCase();
        if (!unit && +match[1] !== 0) return NaN;
        return +match[1] * ({deg: turn / 360, turn, grad: turn / 400, rad: 1}[unit] ?? 0);
    }
    const ratio = v => v?.endsWith('%') ? parseFloat(v) / 100 : +v;
    const length = (raw, s, reference) => css.length(raw, s.size ?? 16, reference);
    function primitive(name, args, s, w, h) {
        const [x, y, z] = args;
        switch (name) {
            case 'translatex': return ['t', length(x, s, w), 0];
            case 'translatey': return ['t', 0, length(x, s, h)];
            case 'translatez': return parseFloat(x) === 0 ? ['t', 0, 0] : null;
            case 'translate3d':
                if (parseFloat(z) !== 0) return null;
                // fall through
            case 'translate': return ['t', length(x, s, w), length(y ?? '0px', s, h)];
            case 'scalex': return ['s', ratio(x), 1];
            case 'scaley': return ['s', 1, ratio(x)];
            case 'scale': case 'scale3d': return ['s', ratio(x), ratio(y ?? x)];
            case 'rotate': case 'rotatez': return ['r', angle(x)];
            case 'rotate3d':
                if (+x || +y || !+z) return null;
                return ['r', Math.sign(+z) * angle(args[3])];
            case 'skewx': return ['k', angle(x), 0];
            case 'skewy': return ['k', 0, angle(x)];
            case 'skew': return ['k', angle(x), angle(y ?? '0')];
            case 'matrix': return args.length === 6 ? ['m', ...args.map(Number)] : null;
            case 'matrix3d':
                if (args.length !== 16 || +args[3] || +args[7] || +args[15] !== 1) return null;
                return ['m', +args[0], +args[1], +args[4], +args[5], +args[12], +args[13]];
            default: return null;
        }
    }
    function resolve(key, value, s, w, h) {
        if (!value || value === 'none') return [];
        let chain;
        if (key === 'transform') chain = list(value);
        else {
            const args = split(value);
            if (key === 'rotate' && args.length > 1) {
                if (args.length === 4) chain = [['rotate3d', args]];
                else if (args[0] === 'z' || args[1] === 'z') chain = [['rotate', args.filter(v => v !== 'z')]];
                else return [];
            } else chain = [[key, args]];
        }
        if (!chain) return [];
        const result = [];
        for (const [name, args] of chain) {
            const component = primitive(name, args, s, w, h);
            if (!component || !component.slice(1).every(Number.isFinite)) return [];
            result.push(component);
        }
        return result;
    }
    function rotation(r) {
        const c = Math.cos(r), s = Math.sin(r);
        return [c, s, -s, c, 0, 0];
    }
    function toMatrix(component) {
        const [type, a, b] = component;
        switch (type) {
            case 't': return [1, 0, 0, 1, a, b];
            case 's': return [a, 0, 0, b, 0, 0];
            case 'r': return rotation(a);
            case 'k': return [1, Math.tan(b), Math.tan(a), 1, 0, 0];
            case 'm': return component.slice(1);
        }
    }
    function compose(chain, from = 0) {
        let result = identity;
        for (let i = from; i < chain.length; i++) result = multiply(result, toMatrix(chain[i]));
        return result;
    }
    // Factor an affine transform into translation, rotation, shear and signed
    // scale. Keeping rotation separate avoids a singular halfway matrix between
    // two opposite orientations. Singular endpoints use discrete interpolation.
    function decompose([a, b, c, d, x, y]) {
        const det = a*d - b*c;
        if (!det) return null;
        const sx = Math.hypot(a, b) * (det < 0 && a < d ? -1 : 1);
        return {sx, sy: det / sx, shear: (a*c + b*d) / det, angle: Math.atan2(b / sx, a / sx), x, y};
    }
    function blendMatrices(from, to, t) {
        const a = decompose(from), b = decompose(to);
        if (!a || !b) return t < .5 ? from : to;
        if (a.sx * b.sx < 0 && a.sy * b.sy < 0) {
            a.sx *= -1;
            a.sy *= -1;
            a.angle += Math.PI;
        }
        if (a.angle - b.angle > Math.PI) a.angle -= turn;
        if (b.angle - a.angle > Math.PI) b.angle -= turn;
        const sx = mix(a.sx, b.sx, t), sy = mix(a.sy, b.sy, t);
        const r = rotation(mix(a.angle, b.angle, t));
        r[4] = mix(a.x, b.x, t);
        r[5] = mix(a.y, b.y, t);
        return multiply(r, [sx, 0, sy * mix(a.shear, b.shear, t), sy, 0, 0]);
    }
    const neutral = {t: ['t',0,0], s: ['s',1,1], r: ['r',0], k: ['k',0,0], m: ['m', ...identity]};
    function blend(from, to, t) {
        let result = identity;
        for (let i = 0; i < Math.max(from.length, to.length); i++) {
            const a = from[i] || neutral[to[i][0]], b = to[i] || neutral[from[i][0]];
            if (a[0] !== b[0]) {
                return multiply(result, blendMatrices(compose(from, i), compose(to, i), t));
            }
            const part = a[0] === 'm' ? blendMatrices(a.slice(1), b.slice(1), t) :
                toMatrix(a.map((value, j) => j ? mix(value, b[j], t) : value));
            result = multiply(result, part);
        }
        return result;
    }
    function origin(value, s, w, h) {
        let [x = 'center', y] = split(value || '');
        if (x === 'top' || x === 'bottom' || y === 'left' || y === 'right') [x, y] = [y ?? 'center', x];
        const at = (v, size) => {
            if (v === 'left' || v === 'top') return 0;
            if (v === 'right' || v === 'bottom') return size;
            const px = v && v !== 'center' ? length(v, s, size) : NaN;
            return Number.isFinite(px) ? px : size / 2;
        };
        return [at(x, w), at(y, h)];
    }
    function value(s, key, w, h) {
        const plan = s[plans]?.[key];
        const read = raw => key === 'transform-origin' ? origin(raw, s, w, h) : resolve(key, raw, s, w, h);
        if (plan) {
            const from = read(plan.from), to = read(plan.to);
            if (key === 'transform-origin') return from.map((p, i) => mix(p, to[i], plan.t));
            return blend(from, to, plan.t);
        }
        const parsed = read(s[key]);
        return key === 'transform-origin' ? parsed : compose(parsed);
    }
    function interpolate(s, key, from, to, t) {
        if (!s[plans]) s[plans] = {};
        s[plans][key] = {from, to, t};
        // A CSSOM read before layout uses any known absolute dimensions. Both
        // geometric consumers below recompute from the real box after layout.
        const w = length(s.width ?? '0px', s, 0) || 0, h = length(s.height ?? '0px', s, 0) || 0;
        const m = value(s, key, w, h);
        if (key === 'transform-origin') return m.map(n => neat(n) + 'px').join(' ');
        if (key === 'translate') return neat(m[4]) + 'px ' + neat(m[5]) + 'px';
        if (key === 'rotate') return neat(Math.atan2(m[1], m[0]) * 360 / turn) + 'deg';
        if (key === 'scale') return neat(m[0]) + ' ' + neat(m[3]);
        return matrixString(m);
    }
    function computedTransform(s, w, h) {
        return !s.transform || s.transform === 'none' ? 'none' : matrixString(value(s, 'transform', w, h));
    }
    function matrix(s, x, y, w, h) {
        let m = identity;
        for (const key of all) {
            if (s[key] && s[key] !== 'none') m = multiply(m, value(s, key, w, h));
        }
        if (m === identity) return m;
        const [ox, oy] = value(s, 'transform-origin', w, h);
        const px = x + ox, py = y + oy, [a, b, c, d, tx, ty] = m;
        return [a, b, c, d, tx + px - a*px - c*py, ty + py - b*px - d*py];
    }
    return {matrix, multiply, computedTransform, split, interpolate};
})
