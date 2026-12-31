// Web Animations timing is shared by script effects, CSS animations and CSS
// transitions. Nothing here writes element.style while sampling an effect.
(({css, transforms, clock, invalidate, enqueue, error, handlers, flush}) => {
    const {split} = transforms;
    const beforeStyles = new WeakMap(), states = new WeakMap();
    const running = new Set(), targets = new Set();
    let syncing = false, closed = false;
    const clamp = n => Math.max(0, Math.min(1, n));
    const number = n => +n.toFixed(8);
    const mix = (a, b, t) => a + (b - a) * t;
    const same = (a, b) => a === b || Math.abs(a - b) < 1e-9;
    const comma = text => split(text || '', ',');
    const dash = name => name.startsWith('--') ? name : name.replace(/[A-Z]/g, c => '-' + c.toLowerCase());
    const camel = name => name.startsWith('--') ? name : name.replace(/-([a-z])/g, (_, c) => c.toUpperCase());
    const requireFinite = n => {
        n = +n;
        if (!Number.isFinite(n)) throw new TypeError('Expected a finite number');
        return n;
    };
    const oneOf = (v, values) => {
        if (!values.includes(v)) throw new TypeError('Invalid animation value ' + v);
        return v;
    };
    function deferred() {
        let resolve, reject;
        const promise = new Promise((ok, fail) => { resolve = ok; reject = fail; });
        // Cancelling an animation need not require its creator to read finished.
        promise.catch(() => {});
        return {promise, resolve, reject};
    }

    // Easing ---------------------------------------------------------------
    const easings = new Map();
    function bezier(x1, y1, x2, y2) {
        if (x1 < 0 || x2 < 0 || x1 > 1 || x2 > 1) throw new TypeError('Invalid cubic-bezier control point');
        const curve = (t, a, b) => ((1 - 3*b + 3*a)*t*t + 3*(b - 2*a)*t + 3*a)*t;
        return x => {
            if (x === 0 || x === 1) return x;
            if (x < 0) return x * (x1 ? y1/x1 : x2 ? y2/x2 : 0);
            if (x > 1) return 1 + (x - 1) * (x2 < 1 ? (1-y2)/(1-x2) : x1 < 1 ? (1-y1)/(1-x1) : 0);
            let left = 0, right = 1, t = x;
            for (let i = 0; i < 28; i++) {
                const d = curve(t, x1, x2) - x;
                if (Math.abs(d) < 1e-9) break;
                if (d > 0) right = t;
                else left = t;
                t = (left + right) / 2;
            }
            return curve(t, y1, y2);
        };
    }
    function linearStops(input) {
        const stops = [];
        for (const point of comma(input)) {
            const [output, ...positions] = split(point);
            if (positions.length > 2) throw new TypeError('Invalid linear() stop');
            if (!positions.length) stops.push([null, requireFinite(output)]);
            for (const position of positions) {
                if (!position.endsWith('%')) throw new TypeError('Expected a percentage stop');
                stops.push([requireFinite(position.slice(0,-1)) / 100, requireFinite(output)]);
            }
        }
        if (stops.length < 2) throw new TypeError('Expected at least two easing stops');
        stops[0][0] ??= 0;
        stops.at(-1)[0] ??= 1;
        let prev = 0;
        for (let i = 1; i < stops.length; i++) {
            if (stops[i][0] == null) continue;
            stops[i][0] = Math.max(stops[i][0], stops[prev][0]);
            for (let j = prev + 1; j < i; j++) stops[j][0] = mix(stops[prev][0], stops[i][0], (j-prev)/(i-prev));
            prev = i;
        }
        return x => {
            let i = 1;
            while (i < stops.length - 1 && x >= stops[i][0]) i++;
            const [a, p] = stops[i-1], [b, q] = stops[i];
            return b === a ? x < a ? p : q : mix(p, q, (x-a)/(b-a));
        };
    }
    const presets = {ease:[.25,.1,.25,1], 'ease-in':[.42,0,1,1], 'ease-out':[0,0,.58,1], 'ease-in-out':[.42,0,.58,1]};
    const easingName = /^(?:linear|ease(?:-in-out|-in|-out)?|step-start|step-end|(?:linear|cubic-bezier|steps)\(.*\))$/i;
    function easing(input) {
        input = String(input).trim().toLowerCase();
        if (easings.has(input)) return easings.get(input);
        let fn;
        if (input === 'linear') fn = x => x;
        else if (Object.hasOwn(presets, input)) fn = bezier(...presets[input]);
        else if (input.startsWith('linear(') && input.endsWith(')')) fn = linearStops(input.slice(7,-1));
        else if (input.startsWith('cubic-bezier(') && input.endsWith(')')) {
            const args = comma(input.slice(13,-1)).map(requireFinite);
            if (args.length === 4) fn = bezier(...args);
        } else {
            const match = /^steps\(\s*(\d+)\s*(?:,\s*(start|end|jump-start|jump-end|jump-both|jump-none)\s*)?\)$/.exec(input);
            const n = match ? +match[1] : /^step-(start|end)$/.test(input) ? 1 : 0;
            const mode = (match ? match[2] || 'end' : input.slice(5)).replace(/^jump-/, '');
            const jumps = n + (mode === 'both' ? 1 : mode === 'none' ? -1 : 0);
            if (n && jumps > 0) fn = (x, before = false) => {
                let step = Math.floor(x * n) + (mode === 'start' || mode === 'both' ? 1 : 0);
                if (before && Number.isInteger(x * n)) step--;
                if (x >= 0) step = Math.max(0, step);
                if (x <= 1) step = Math.min(jumps, step);
                return step / jumps;
            };
        }
        if (!fn) throw new TypeError('Invalid timing function ' + input);
        if (easings.size >= 256) easings.clear();
        easings.set(input, fn);
        return fn;
    }

    // Keyframe interpolation ---------------------------------------------
    const transformNames = new Set(['transform', 'transform-origin', 'rotate', 'scale', 'translate']);
    const numbers = new Set(['opacity','flex-grow','flex-shrink','font-weight','z-index','order','fill-opacity','stroke-opacity']);
    const lengths = /^(?:(?:min-|max-)?(?:width|height)|(?:margin|padding|inset|border)(?:-[a-z-]+)?|(?:column-|row-)?gap|top|right|bottom|left|font-size|line-height|letter-spacing|word-spacing|outline-width|flex-basis|stroke-width)$/;
    const colors = /(?:^|-)color$|^(?:fill|stroke)$/;
    const numeric = /^([+-]?(?:\d*\.)?\d+(?:e[+-]?\d+)?)([a-z]*|%)$/i;
    const animatable = key => transformNames.has(key) || numbers.has(key) || colors.test(key) ||
        lengths.test(key) || key === 'visibility';
    // CSSNumberish for the millisecond document timeline. Preserve dimensions
    // on typed values; never accept an angle or a percentage as elapsed time.
    const units = new Map();
    for (const [kind, group] of Object.entries({
        time:{ms:1,s:1000}, angle:{deg:1,grad:.9,turn:360,rad:180/Math.PI},
        length:{px:1,in:96,cm:96/2.54,mm:96/25.4,q:96/101.6,pt:96/72,pc:16},
        frequency:{hz:1,khz:1000}, resolution:{dpi:1,dppx:96,dpcm:2.54}
    })) for (const [unit, scale] of Object.entries(group)) units.set(unit, {kind, scale});
    for (const unit of ['number','percent','fr','em','rem','ex','ch','vw','vh','vmin','vmax'])
        units.set(unit, {kind:unit, scale:1});
    class CSSNumericValue {
        constructor() {
            if (new.target === CSSNumericValue) throw new TypeError('Illegal constructor');
        }
        static parse(text) {
            const result = numeric.exec(String(text).trim());
            const unit = result?.[2] === '%' ? 'percent' : result?.[2].toLowerCase() || 'number';
            if (!result || !units.has(unit)) throw error('SyntaxError', 'Expected a single CSS number or dimension');
            return new CSSUnitValue(+result[1], unit);
        }
        to(requested) {
            const unit = String(requested).toLowerCase(), from = units.get(this.unit), to = units.get(unit);
            if (!to || from.kind !== to.kind) throw new TypeError('Incompatible CSS units');
            return new CSSUnitValue(this.value * from.scale / to.scale, unit);
        }
        equals(...values) {
            return values.every(v => {
                if (typeof v === 'number') return this.unit === 'number' && v === this.value;
                if (!(v instanceof CSSUnitValue) || units.get(v.unit).kind !== units.get(this.unit).kind) return false;
                return same(v.to(this.unit).value, this.value);
            });
        }
    }
    class CSSUnitValue extends CSSNumericValue {
        #value;
        constructor(value, unit) {
            super();
            unit = String(unit).toLowerCase();
            if (!units.has(unit)) throw new TypeError('Invalid CSS unit');
            Object.defineProperty(this, 'unit', {value:unit});
            this.value = value;
        }
        get value() { return this.#value; }
        set value(v) { this.#value = requireFinite(v); }
        toString() { return this.value + (this.unit === 'number' ? '' : this.unit === 'percent' ? '%' : this.unit); }
    }
    const timeValue = value => value instanceof CSSNumericValue ?
        value.unit === 'number' ? value.value : value.to('ms').value : requireFinite(value);
    function initial(key, base) {
        if (base[key] != null) return base[key];
        if (key === 'opacity' || key === 'flex-shrink' || key.endsWith('-opacity')) return '1';
        if (key === 'transform-origin') return '50% 50%';
        if (transformNames.has(key)) return 'none';
        if (key === 'color') return '#000';
        if (colors.test(key)) return 'transparent';
        if (key === 'visibility') return 'visible';
        if (key === 'font-weight') return '400';
        if (numbers.has(key)) return '0';
        if (lengths.test(key) && !/^(?:top|left|bottom|right|.*width|.*height|flex-basis)$/.test(key)) return '0px';
        return 'auto';
    }
    function blendColor(a, b, t, s) {
        const parse = raw => css.color(/^currentcolor$/i.test(raw) ? s.color || 'black' : raw, 1);
        const x = parse(a), y = parse(b), alpha = mix(x >>> 24, y >>> 24, t);
        const result = [16,8,0].map(shift => {
            const premult = mix(((x >>> shift) & 255) * (x >>> 24), ((y >>> shift) & 255) * (y >>> 24), t);
            return alpha <= 0 ? 0 : Math.round(Math.max(0, Math.min(255, premult / alpha)));
        });
        if (alpha >= 255) return 'rgb(' + result.join(', ') + ')';
        return 'rgba(' + result.join(', ') + ', ' + number(clamp(alpha / 255)) + ')';
    }
    function scalar(a, b, t, s) {
        const x = numeric.exec(a), y = numeric.exec(b);
        if (!x || !y) return null;
        if (x[2] === y[2] || !+x[1] || !+y[1]) {
            return number(mix(+x[1], +y[1], t)) + (x[2] === y[2] || !+y[1] ? x[2] : y[2]);
        }
        const px = raw => css.length(raw, s.size ?? 16);
        if (x[2] === '%' || y[2] === '%') {
            const percent = x[2] === '%' ? +x[1]*(1-t) : +y[1]*t;
            const absolute = x[2] === '%' ? px(b)*t : px(a)*(1-t);
            if (!Number.isFinite(absolute)) return null;
            return 'calc(' + number(percent) + '% ' + (absolute < 0 ? '- ' : '+ ') + number(Math.abs(absolute)) + 'px)';
        }
        const value = mix(px(a), px(b), t);
        return Number.isFinite(value) ? number(value) + 'px' : null;
    }
    function interpolate(key, from, to, t, s) {
        if (transformNames.has(key)) return transforms.interpolate(s, key, from, to, t);
        if (from === to || t === 0) return from;
        if (t === 1) return to;
        if (colors.test(key)) return blendColor(from, to, t, s);
        if (key === 'visibility' && (from === 'visible' || to === 'visible')) return t <= 0 ? from : t >= 1 ? to : 'visible';
        if (numbers.has(key) && Number.isFinite(+from) && Number.isFinite(+to)) {
            let result = mix(+from, +to, t);
            if (key.endsWith('opacity')) result = clamp(result);
            if (key === 'order' || key === 'z-index') result = Math.round(result);
            return String(number(result));
        }
        if (lengths.test(key)) {
            const a = split(from), b = split(to);
            if (a.length === b.length) {
                const parts = a.map((x, i) => scalar(x, b[i], t, s));
                if (parts.every(v => v != null)) return parts.join(' ');
            }
        }
        return t < .5 ? from : to;
    }

    function distribute(frames) {
        if (!frames.length) return frames;
        let prev = 0, last = -1;
        for (const keyframe of frames) {
            const offset = keyframe.offset;
            if (offset != null) {
                if (offset < 0 || offset > 1 || offset < last) throw new TypeError('Invalid keyframe offset');
                last = offset;
            }
            keyframe.computedOffset = offset;
        }
        if (frames.length > 1) frames[0].computedOffset ??= 0;
        frames.at(-1).computedOffset ??= 1;
        for (let i = 1; i < frames.length; i++) {
            if (frames[i].computedOffset == null) continue;
            for (let j = prev + 1; j < i; j++) {
                frames[j].computedOffset = mix(frames[prev].computedOffset, frames[i].computedOffset, (j-prev)/(i-prev));
            }
            prev = i;
        }
        return frames;
    }
    const metadata = new Set(['offset', 'computedOffset', 'easing', 'composite']);
    const list = value => Array.isArray(value) ? value : [value];
    const at = (array, i, fallback) => array.length ? array[i % array.length] ?? fallback : fallback;
    // WebIDL dictionary members are read first. Do not invoke getters for
    // unrecognized or non-animatable keys, including dashed CSS spellings.
    function properties(frame) {
        return Object.keys(frame).filter(raw => {
            if (raw.startsWith('--')) return true;
            if (metadata.has(raw) || raw.includes('-')) return false;
            const key = dash(raw);
            return animatable(key) || ['background','display','filter','box-shadow','css-float'].includes(key);
        }).sort();
    }
    function normalize(keyframes) {
        if (keyframes == null) return [];
        if (typeof keyframes !== 'object') throw new TypeError('Expected keyframes');
        let frames;
        const iterator = keyframes[Symbol.iterator];
        if (iterator != null) frames = [...{[Symbol.iterator]:() => iterator.call(keyframes)}];
        else {
            const composites = list(keyframes.composite), eases = list(keyframes.easing), offsets = list(keyframes.offset);
            const points = new Map();
            for (const property of properties(keyframes)) {
                const values = list(keyframes[property]);
                for (let i = 0; i < values.length; i++) {
                    const offset = values.length === 1 ? 1 : i / (values.length - 1);
                    if (!points.has(offset)) points.set(offset, {});
                    points.get(offset)[property] = values[i];
                }
            }
            for (const value of eases) if (value !== undefined) easing(value);
            frames = [...points.keys()].sort((a,b) => a-b).map((offset,i) => ({
                ...points.get(offset), offset: offsets[i], easing: at(eases, i, 'linear'),
                composite: at(composites, i, 'auto')
            }));
        }
        return distribute(frames.map(frame => {
            frame ??= {};
            if (typeof frame !== 'object' && typeof frame !== 'function') throw new TypeError('Expected keyframe object');
            const {composite, easing:curve, offset} = frame;
            const item = {
                offset: offset == null ? null : requireFinite(offset),
                easing: String(curve ?? 'linear'),
                composite: oneOf(composite ?? 'auto', ['auto','replace','add','accumulate'])
            };
            easing(item.easing);
            for (const raw of properties(frame)) {
                const value = frame[raw];
                if (value == null || Array.isArray(value) && value.length !== 1) continue;
                const key = dash(raw);
                if (key === 'background') item['background-color'] = String(value);
                else if (key === 'border-radius') {
                    for (const pos of ['top-left','top-right','bottom-left','bottom-right'])
                        item['border-' + pos + '-radius'] = String(value);
                } else {
                    const text = String(value);
                    item[key] = colors.test(key) && /^rgba?\(/.test(text) ? text.replace(/\s*,\s*/g, ', ') : text;
                }
            }
            return item;
        }));
    }
    function tracksFor(frames) {
        const tracks = new Map();
        for (const frame of frames) {
            for (const key in frame) {
                if (metadata.has(key)) continue;
                if (!tracks.has(key)) tracks.set(key, []);
                tracks.get(key).push({at: frame.computedOffset, value: frame[key], ease: easing(frame.easing), composite: frame.composite});
            }
        }
        for (const track of tracks.values()) {
            if (track[0].at !== 0) track.unshift({at:0, ease:easing('linear')});
            if (track.at(-1).at !== 1) track.push({at:1, ease:easing('linear')});
        }
        return tracks;
    }
    function sampleProperty(track, key, progress, s, composite = 'replace') {
        let i = 0;
        while (i < track.length - 2 && track[i+1].at <= progress) i++;
        const a = track[i], b = track[i+1];
        const t = a.at === b.at ? +(progress >= b.at) : a.ease((progress - a.at) / (b.at - a.at));
        const base = initial(key, s);
        const get = frame => {
            if (frame.value == null) return base;
            const value = frame.value.includes('var(') ? css.resolve(frame.value, s) ?? base : frame.value;
            const op = frame.composite === 'auto' ? composite : frame.composite;
            if (op === 'add' || op === 'accumulate') {
                if (key === 'transform') return [base, value].filter(v => v !== 'none').join(' ') || 'none';
                const x = numeric.exec(base), y = numeric.exec(value);
                if (x && y && x[2] === y[2]) return number(+x[1] + +y[1]) + x[2];
            }
            return value;
        };
        return interpolate(key, get(a), get(b), t, s);
    }

    // Active intervals and iteration timing --------------------------------
    const defaults = {delay:0, endDelay:0, fill:'auto', iterationStart:0, iterations:1,
        duration:'auto', direction:'normal', easing:'linear'};
    const directions = ['normal', 'reverse', 'alternate', 'alternate-reverse'];
    const fills = ['none', 'forwards', 'backwards', 'both', 'auto'];
    function timing(input = {}, previous = defaults) {
        if (typeof input === 'number') input = {duration:input};
        const result = {...previous};
        for (const key in defaults) {
            if (input?.[key] !== undefined) result[key] = input[key];
        }
        for (const key of ['delay','endDelay','iterationStart']) result[key] = requireFinite(result[key]);
        if (result.duration !== 'auto') result.duration = +result.duration;
        result.iterations = +result.iterations;
        if ((result.duration !== 'auto' && !(result.duration >= 0)) || !(result.iterations >= 0) || result.iterationStart < 0)
            throw new TypeError('Invalid duration or iteration count');
        oneOf(result.direction, directions);
        oneOf(result.fill, fills);
        easing(result.easing);
        return result;
    }
    const duration = t => t.duration === 'auto' ? 0 : t.duration;
    const activeDuration = t => !duration(t) || !t.iterations ? 0 : t.iterations * duration(t);
    const endTime = t => Math.max(0, t.delay + activeDuration(t) + t.endDelay);
    function sample(timing, localTime, rate) {
        const d = duration(timing), active = activeDuration(timing), end = endTime(timing);
        const {delay, iterationStart, iterations, direction} = timing;
        const fill = timing.fill === 'auto' ? 'none' : timing.fill;
        const start = Math.max(0, Math.min(delay, end));
        const stop = Math.max(0, Math.min(delay + active, end));
        const before = localTime < start || (rate < 0 && localTime === start);
        const after = localTime > stop || (rate >= 0 && localTime === stop);
        const phase = localTime == null ? 'idle' : before ? 'before' : after ? 'after' : 'active';
        const result = {...timing, duration:d, fill, endTime:end, activeDuration:active,
            localTime, currentIteration:null, progress:null};
        if (localTime == null || (before && fill !== 'backwards' && fill !== 'both') ||
                (after && fill !== 'forwards' && fill !== 'both')) return {phase, result};
        const elapsed = Math.max(0, Math.min(active, localTime - delay));
        const total = iterationStart + (d === 0 ? before ? 0 : iterations : elapsed / d);
        let part = (Number.isFinite(total) ? total : iterationStart) % 1;
        if (!before && iterations && same(elapsed, active) && (same(part, 0) || same(part, 1))) part = 1;
        const iteration = part === 1 ? Math.round(total) - 1 : Math.floor(total);
        const reverse = direction === 'reverse' || (direction === 'alternate' && iteration % 2 === 1) ||
            (direction === 'alternate-reverse' && iteration % 2 === 0);
        result.progress = easing(timing.easing)(reverse ? 1 - part : part, reverse ? after : before);
        result.currentIteration = iteration;
        return {phase, result};
    }

    class AnimationTimeline {
        get currentTime() { return null; }
        get duration() { return null; }
    }
    class DocumentTimeline extends AnimationTimeline {
        constructor(options = {}) { super(); this._origin = requireFinite(options.originTime ?? 0); }
        get currentTime() { return clock() - this._origin; }
    }
    const timeline = new DocumentTimeline();
    Object.defineProperty(document, 'timeline', {value:timeline, configurable:true});

    class AnimationEffect {
        constructor(options) {
            this._timing = timing(options);
            this._animation = null;
        }
        getTiming() { return {...this._timing}; }
        updateTiming(options) {
            const position = this._animation?.currentTime;
            this._timing = timing(options, this._timing);
            if (position != null) this._animation._seek(position);
            else this._animation?._changed();
        }
        getComputedTiming() {
            const a = this._animation;
            return sample(this._timing, a?.currentTime ?? null, a?.playbackRate ?? 1).result;
        }
    }
    class KeyframeEffect extends AnimationEffect {
        constructor(target, keyframes, options) {
            const copy = target instanceof KeyframeEffect ? target : null;
            super(copy?.getTiming() ?? options);
            this._target = copy ? copy.target : target;
            this.composite = copy?.composite ?? options?.composite ?? 'replace';
            this.pseudoElement = copy?.pseudoElement ?? options?.pseudoElement ?? null;
            this.setKeyframes(copy ? copy.getKeyframes() : keyframes);
        }
        get target() { return this._target; }
        set target(node) {
            const a = this._animation;
            if (a) detach(a);
            this._target = node;
            a?._changed();
        }
        get composite() { return this._composite; }
        set composite(value) {
            this._composite = oneOf(value, ['replace','add','accumulate']);
            this._animation?._changed();
        }
        getKeyframes() {
            return this._frames.map(frame => Object.fromEntries(Object.entries(frame).map(([key,v]) => [camel(key), v])));
        }
        setKeyframes(keyframes) {
            const frames = normalize(keyframes);
            this._frames = frames;
            this._tracks = tracksFor(frames);
            this._animation?._changed();
        }
    }
    class AnimationPlaybackEvent extends Event {
        constructor(type, init = {}) {
            super(type, init);
            this.currentTime = init.currentTime ?? null;
            this.timelineTime = init.timelineTime ?? null;
        }
    }
    class AnimationEvent extends Event {
        constructor(type, init = {}) {
            super(type, init);
            this.animationName = init.animationName ?? '';
            this.elapsedTime = init.elapsedTime ?? 0;
            this.pseudoElement = init.pseudoElement ?? '';
        }
    }
    class TransitionEvent extends Event {
        constructor(type, init = {}) {
            super(type, init);
            this.propertyName = init.propertyName ?? '';
            this.elapsedTime = init.elapsedTime ?? 0;
            this.pseudoElement = init.pseudoElement ?? '';
        }
    }
    function changed(node) {
        if (!syncing && !closed && node?.isConnected) invalidate(node);
    }
    function state(node) {
        let record = states.get(node);
        if (!record) {
            record = {animations:[], transitions:new Map(), scripts:new Set()};
            states.set(node, record);
        }
        return record;
    }
    function detach(a) {
        const node = a.effect?.target;
        if (!node) return;
        states.get(node)?.scripts.delete(a);
        changed(node);
    }
    function attach(a) {
        const node = a.effect?.target;
        if (!node) return;
        const record = state(node);
        if (!a._kind) record.scripts.add(a);
        targets.add(node);
        changed(node);
    }
    function animationEvent(a, type, milliseconds) {
        const target = a.effect?.target;
        if (!a._kind || !target) return;
        const init = {bubbles:true, elapsedTime:milliseconds / 1000, animationName:a.animationName, propertyName:a.transitionProperty};
        const event = a._kind === 'transition' ? new TransitionEvent('transition' + type, init) :
            new AnimationEvent('animation' + type, init);
        enqueue(() => target.dispatchEvent(event));
    }
    function playbackEvent(a, type) {
        const event = new AnimationPlaybackEvent(type, {currentTime:a.currentTime, timelineTime:a.timeline?.currentTime});
        enqueue(() => a.dispatchEvent(event));
    }
    function progressEvents(a, phase, result) {
        if (!a._kind) return;
        const previous = a._phase, t = result;
        const start = Math.min(t.activeDuration, Math.max(0, -t.delay));
        const end = Math.min(t.activeDuration, Math.max(0, t.endTime - t.delay));
        if (!previous && a._kind === 'transition') animationEvent(a, 'run', start);
        if ((!previous || previous === 'before') && phase !== 'before') animationEvent(a, 'start', start);
        if (previous === 'after' && phase !== 'after') animationEvent(a, 'start', end);
        if (a._kind === 'animation' && previous === 'active' && phase === 'active' &&
                a._iteration !== t.currentIteration) {
            animationEvent(a, 'iteration', t.duration * (t.currentIteration + (a._iteration > t.currentIteration ? 1 : 0)));
        }
        if (previous !== 'after' && phase === 'after') animationEvent(a, 'end', end);
        if (previous && previous !== 'before' && phase === 'before') animationEvent(a, 'end', start);
        a._phase = phase;
        a._iteration = t.currentIteration;
    }

    class Animation extends EventTarget {
        constructor(effect = null, time = timeline) {
            super();
            this.id = '';
            this._time = time;
            this._rate = 1;
            this._hold = null;
            this._start = null;
            this._pending = null;
            this._ready = Promise.resolve(this);
            this._finished = false;
            this._done = deferred();
            this._idle = true;
            this._paused = false;
            this._phase = null;
            this._lastProgress = null;
            this._effect = null;
            this.effect = effect;
        }
        get effect() { return this._effect; }
        set effect(value) {
            if (value === this._effect) return;
            if (value != null && !(value instanceof AnimationEffect)) throw new TypeError('Expected AnimationEffect');
            if (value?._animation) value._animation.effect = null;
            if (this._effect) {
                detach(this);
                this._effect._animation = null;
            }
            this._effect = value;
            if (value) value._animation = this;
            this._changed();
        }
        get timeline() { return this._time; }
        set timeline(value) {
            const position = this.currentTime;
            this._time = value;
            if (position != null) this._seek(position);
        }
        get playbackRate() { return this._rateBeforeUpdate ?? this._rate; }
        set playbackRate(rate) {
            const position = this.currentTime;
            this._rate = requireFinite(rate);
            this._rateBeforeUpdate = null;
            if (position != null) this._seek(position);
        }
        get _timing() { return this.effect?._timing ?? defaults; }
        get _end() { return endTime(this._timing); }
        get pending() {
            if (this._kind && !syncing) flush?.();
            return !!this._pending;
        }
        get ready() { return this._ready; }
        get finished() { return this._done.promise; }
        get startTime() { return this._pending ? this._pendingStart : this._start; }
        set startTime(value) {
            const paused = this._paused;
            if (value == null) {
                this._hold = this.currentTime;
                this._start = null;
                this._paused = !this._idle;
            } else {
                this._start = timeValue(value);
                this._idle = this._paused = false;
                if (this._rate) {
                    const position = (this.timeline?.currentTime - this._start) * this._rate;
                    this._hold = this._outside(position) ? position : null;
                }
            }
            if (!syncing && this._kind === 'animation' && this._paused !== paused) this._cssOverride = true;
            this._resolveReady();
            this._changed();
        }
        get currentTime() {
            if (this._hold != null) return this._hold;
            if (this._idle || this._start == null || this._time?.currentTime == null) return null;
            const value = (this._time.currentTime - this._start) * this._rate;
            return this._rate > 0 ? Math.min(value, this._end) : Math.max(0, value);
        }
        set currentTime(value) {
            if (value == null) {
                if (this.currentTime != null) throw new TypeError('Cannot unset a resolved animation time');
                return;
            }
            const position = timeValue(value);
            if (this._idle) this._paused = true;
            if (this._paused) this._resolveReady();
            this._seek(position);
        }
        get playState() {
            if (this._kind && !syncing) flush?.();
            return this._state();
        }
        _state() {
            if (this._idle) return 'idle';
            if (this._paused) return 'paused';
            const time = this.currentTime;
            if (time != null && (this._rate > 0 && time >= this._end || this._rate < 0 && time <= 0)) return 'finished';
            return 'running';
        }
        get overallProgress() {
            return this.currentTime == null ? null : this._end === 0 ? 1 : clamp(this.currentTime / this._end);
        }
        _outside(position) {
            return this._rate > 0 && position > this._end || this._rate < 0 && position < 0;
        }
        _seek(position) {
            this._idle = false;
            if (this._paused || !this._rate || this._time?.currentTime == null) {
                this._hold = position;
                this._start = null;
            } else {
                // An explicit seek can cross the natural end. Keep that exact
                // value until a playback direction or duration change frees it.
                this._hold = this._outside(position) ? position : null;
                this._start = this._time.currentTime - position / this._rate;
            }
            this._changed();
        }
        _changed() {
            if (this._idle || closed) return;
            if (this._finished && this._state() !== 'finished') {
                this._done = deferred();
                this._finished = false;
            }
            this._needsTick = true;
            running.add(this);
            attach(this);
            if (!this._pending && !this._finished && this._state() === 'finished') {
                queueMicrotask(() => {
                    if (!this._finished && !this._pending && this._state() === 'finished') this._tick();
                });
            }
        }
        _scheduleReady() {
            if (!this._pending) {
                this._pendingStart = this._start;
                this._pending = deferred();
                this._ready = this._pending.promise;
            }
        }
        _resolveReady() {
            this._rateBeforeUpdate = null;
            this._pending?.resolve(this);
            this._pending = null;
        }
        _tick() {
            if (this.timeline?.currentTime == null) {
                running.delete(this);
                return;
            }
            this._needsTick = false;
            this._resolveReady();
            const {phase, result} = sample(this._timing, this.currentTime, this._rate);
            if (this._lastProgress !== result.progress) {
                changed(this.effect?.target);
                this._lastProgress = result.progress;
            }
            progressEvents(this, phase, result);
            if (this._state() === 'finished') {
                if (!this._finished) {
                    this._finished = true;
                    this._done.resolve(this);
                    playbackEvent(this, 'finish');
                }
                if (result.progress == null && !this._kind) detach(this);
            }
            if (this._state() !== 'running' || !this._rate || this.timeline?.currentTime == null) running.delete(this);
        }
        _initial() {
            const {phase, result} = sample(this._timing, this.currentTime, this._rate);
            this._lastProgress = result.progress;
            progressEvents(this, phase, result);
        }
        _next() {
            if (this._needsTick || this._pending || this._state() === 'finished') return 0;
            const t = this._timing, position = this.currentTime;
            if (position == null || !this._rate || this._paused) return Infinity;
            if (this._rate > 0 && position < t.delay) return Math.max(0, Math.min(this._end, t.delay) - position) / this._rate;
            const stop = t.delay + activeDuration(t);
            if (this._rate > 0 && position >= stop) return Math.max(0, this._end - position) / this._rate;
            if (this._rate < 0 && position > stop) return Math.max(0, position - Math.max(stop, 0)) / -this._rate;
            if (this._rate < 0 && position <= t.delay) return Math.max(0, position) / -this._rate;
            return 0;
        }
        play() {
            let position = this.currentTime;
            const rewind = this._state() === 'finished';
            if (this._rate < 0 && (position == null || position <= 0 || position > this._end)) {
                if (!Number.isFinite(this._end)) throw error('InvalidStateError', 'Cannot rewind an infinite effect');
                position = this._end;
            } else if (position == null || this._rate > 0 && (position < 0 || position >= this._end)) position = 0;
            else if (this._state() === 'running' && !this._pending) return;
            if (!syncing && this._kind === 'animation') this._cssOverride = true;
            this._paused = false;
            this._scheduleReady();
            if (rewind) this._pendingStart = null;
            this._seek(position);
        }
        pause() {
            if (!syncing && this._kind === 'animation') this._cssOverride = true;
            if (this._paused) return;
            const position = this.currentTime ?? (this._rate < 0 ? this._end : 0);
            if (!Number.isFinite(position)) throw error('InvalidStateError', 'Cannot pause at infinity');
            this._paused = true;
            this._scheduleReady();
            this._seek(position);
        }
        reverse() {
            if (this.timeline?.currentTime == null || this._rate > 0 && !(this.currentTime > 0) && !Number.isFinite(this._end))
                throw error('InvalidStateError', 'Cannot reverse animation');
            const wasPaused = this._paused, override = this._cssOverride;
            this.updatePlaybackRate(-this._rate || 0);
            this.play();
            if (!wasPaused) this._cssOverride = override;
        }
        updatePlaybackRate(value) {
            const previous = this.playbackRate;
            const defer = this.pending || this._state() === 'running';
            this.playbackRate = value;
            if (defer) {
                this._scheduleReady();
                this._rateBeforeUpdate = previous;
            }
        }
        finish() {
            if (!this._rate || this._rate > 0 && !Number.isFinite(this._end))
                throw error('InvalidStateError', 'Animation has no finite finish');
            this._paused = false;
            this._seek(this._rate < 0 ? 0 : this._end);
            this._tick();
        }
        cancel() {
            if (this._idle) return;
            const t = this._timing;
            if (this._phase !== 'after') {
                const ms = Math.max(0, Math.min(activeDuration(t), this.currentTime - t.delay));
                animationEvent(this, 'cancel', ms);
            }
            const reason = error('AbortError', 'Animation cancelled');
            if (this._pending) {
                this._pending.reject(reason);
                this._pending = null;
                this._ready = Promise.resolve(this);
            }
            this._done.reject(reason);
            this._done = deferred();
            this._finished = this._paused = false;
            this._idle = true;
            this._rateBeforeUpdate = null;
            this._phase = this._start = this._hold = this._lastProgress = null;
            running.delete(this);
            detach(this);
            playbackEvent(this, 'cancel');
        }
        commitStyles() {
            const node = this.effect?.target;
            if (!node) throw error('NoModificationAllowedError', 'Animation has no target');
            const base = beforeStyles.get(node) ?? {};
            const values = {...base};
            const t = this._timing;
            const progress = sample({...t, fill:'both'}, this.currentTime, this._rate).result.progress;
            if (progress == null) return;
            for (const [key, track] of this.effect._tracks)
                node.style.setProperty(key, sampleProperty(track, key, progress, values, this.effect.composite));
        }
    }
    handlers(Animation.prototype, 'finish', 'cancel', 'remove');
    class CSSAnimation extends Animation {
        constructor(effect, name) {
            super(effect);
            this._kind = 'animation';
            this.animationName = name;
        }
    }
    class CSSTransition extends Animation {
        constructor(effect, property) {
            super(effect);
            this._kind = 'transition';
            this.transitionProperty = property;
        }
    }
    Object.assign(globalThis, {CSSNumericValue, CSSUnitValue, AnimationTimeline, DocumentTimeline, AnimationEffect, KeyframeEffect,
        Animation, CSSAnimation, CSSTransition, AnimationEvent, TransitionEvent, AnimationPlaybackEvent});
    for (const type of [CSSNumericValue,CSSUnitValue,AnimationTimeline,DocumentTimeline,AnimationEffect,KeyframeEffect,Animation,
        CSSAnimation,CSSTransition,AnimationEvent,TransitionEvent,AnimationPlaybackEvent]) {
        Object.defineProperty(type.prototype, Symbol.toStringTag, {value:type.name, configurable:true});
    }
    Element.prototype.animate = function(keyframes, options) {
        const effect = new KeyframeEffect(this, keyframes, options);
        const value = options?.timeline;
        const animation = new Animation(effect, value === undefined ? timeline : value);
        animation.id = String(options?.id ?? '');
        animation.play();
        return animation;
    };

    // CSS declarations ----------------------------------------------------
    const timePattern = /^[+-]?(?:\d*\.)?\d+(ms|s)$/i;
    const millis = value => !timePattern.test(value) ? 0 : parseFloat(value) * (/ms$/i.test(value) ? 1 : 1000);
    function unescapeName(value) {
        return value.replace(/\\([0-9a-f]{1,6})\s?|\\(.)/ig, (_, hex, literal) => {
            if (literal) return literal;
            const code = parseInt(hex,16);
            return !code || code > 0x10ffff || code >= 0xd800 && code <= 0xdfff ? '\ufffd' : String.fromCodePoint(code);
        });
    }
    function shorthand(text, animation) {
        const result = {name:animation ? 'none' : 'all', duration:'0s', delay:'0s',
            easing:'ease', direction:'normal', fill:'none', state:'running', iterations:'1'};
        let times = 0;
        for (const word of split(unescapeName(text))) {
            if (timePattern.test(word)) result[times++ ? 'delay' : 'duration'] = word;
            else if (easingName.test(word)) result.easing = word;
            else if (animation && (word === 'infinite' || Number.isFinite(+word))) result.iterations = word;
            else if (animation && directions.includes(word)) result.direction = word;
            else if (animation && fills.includes(word)) result.fill = word;
            else if (animation && (word === 'paused' || word === 'running')) result.state = word;
            else if (!animation && (word === 'normal' || word === 'allow-discrete')) result.behavior = word;
            else result.name = word;
        }
        return result;
    }
    function definitions(s, prefix) {
        const animation = prefix === 'animation';
        const short = comma(s[prefix]).map(v => shorthand(v, animation));
        const field = suffix => comma(s[prefix + '-' + suffix]);
        const explicit = field(animation ? 'name' : 'property');
        const names = explicit.length ? explicit : short.length ? short.map(v => v.name) : [animation ? 'none' : 'all'];
        const result = [];
        const fallback = shorthand('', animation);
        for (let i = 0; i < names.length; i++) {
            const item = at(short, i, fallback);
            const get = (suffix, key = suffix) => at(field(suffix), i, item[key]);
            const name = unescapeName(names[i]).replace(/^(['"])(.*)\1$/, '$2');
            if (name === 'none') continue;
            const iterations = get('iteration-count', 'iterations');
            const timing = {
                duration:Math.max(0, millis(get('duration'))),
                delay:millis(get('delay')), easing:get('timing-function', 'easing'),
                fill:animation ? get('fill-mode', 'fill') : 'backwards',
                iterations:iterations === 'infinite' ? Infinity : Math.max(0, +iterations),
                direction:get('direction')
            };
            if (Number.isNaN(timing.iterations) || !directions.includes(timing.direction) || !fills.includes(timing.fill)) continue;
            try { easing(timing.easing); }
            catch { continue; }
            result.push({name, timing, paused:get('play-state','state') === 'paused',
                discrete:get('behavior') === 'allow-discrete'});
        }
        return result;
    }
    function cssAnimations(node, s, sheets, record) {
        const list = [], old = record.animations.slice();
        // CSS animation timing applies separately to each keyframe interval.
        const specs = definitions(s, 'animation');
        for (let i = specs.length - 1; i >= 0; i--) {
            const {name, timing, paused} = specs[i];
            const frames = css.keyframes(sheets, name);
            if (!frames?.length && !sheets.keyframes.has(name)) continue;
            const keys = frames.map(frame => {
                const key = Object.fromEntries(Object.entries(frame).map(([name,value]) => [camel(name),value]));
                key.easing = frame['animation-timing-function'] || timing.easing;
                return key;
            });
            timing.easing = 'linear';
            const index = old.findLastIndex(a => a.animationName === name);
            let a;
            if (index < 0) {
                a = new CSSAnimation(new KeyframeEffect(node, keys, timing), name);
                a.play();
                if (paused) a.pause();
            } else {
                a = old.splice(index, 1)[0];
                if (a._spec !== JSON.stringify(timing)) a.effect.updateTiming(timing);
                if (a._keys !== JSON.stringify(keys)) a.effect.setKeyframes(keys);
                if (!a._cssOverride && paused !== a._cssPaused) paused ? a.pause() : a.play();
            }
            a._spec = JSON.stringify(timing);
            a._keys = JSON.stringify(keys);
            a._cssPaused = paused;
            if (a._needsTick && !a._idle) a._initial();
            list.unshift(a);
        }
        for (const a of old) a.cancel();
        record.animations = list;
    }
    function matchesProperty(name, key) {
        return name === 'all' || name === key || name === 'background' && key === 'background-color' ||
            name === 'border-radius' && /^border-.*-radius$/.test(key) ||
            /^(?:margin|padding|border)$/.test(name) && key.startsWith(name + '-');
    }
    function transitions(node, s, before, record) {
        if (!before || before.display === 'none') return;
        const definitionsList = definitions(s, 'transition');
        const keys = new Set([...record.transitions.keys(), ...Object.keys(before), ...Object.keys(s)]);
        for (const key of keys) {
            const prior = record.transitions.get(key);
            const def = definitionsList.findLast(v => matchesProperty(v.name, key));
            if (!def) {
                if (prior) {
                    prior.cancel();
                    record.transitions.delete(key);
                }
                continue;
            }
            if (!animatable(key) && !(def.discrete && key === 'display')) continue;
            const start = String(initial(key,before)), end = String(initial(key,s));
            if (start === end) continue;
            let from = start, factor = 1, reverse = from;
            if (prior) {
                const progress = prior.effect?.getComputedTiming().progress;
                if (progress != null) {
                    from = sampleProperty(prior._sourceTrack, key, progress, {...before});
                    if (end === prior._reverse) {
                        factor = clamp(Math.abs(progress * prior._factor + 1 - prior._factor));
                        reverse = prior._to;
                    }
                }
                prior.cancel();
                record.transitions.delete(key);
            }
            const settings = {...def.timing};
            settings.duration *= factor;
            if (settings.delay < 0) settings.delay *= factor;
            if (from === end || settings.duration + settings.delay <= 0) continue;
            if (!def.discrete && lengths.test(key) && (from === 'auto' || end === 'auto')) continue;
            const effect = new KeyframeEffect(node, [{[camel(key)]:from}, {[camel(key)]:end}], settings);
            if (!effect._tracks.has(key)) continue;
            const transition = new CSSTransition(effect, key);
            transition._sourceTrack = effect._tracks.get(key);
            transition._to = end;
            transition._factor = factor;
            transition._reverse = reverse;
            record.transitions.set(key, transition);
            transition.play();
            transition._initial();
        }
    }

    function cancelCss(record) {
        for (const a of record.animations) a.cancel();
        for (const a of record.transitions.values()) a.cancel();
        record.animations.length = 0;
        record.transitions.clear();
    }
    function visible(a) {
        if (a._idle || !a.effect) return false;
        return a._state() !== 'finished' || a.effect.getComputedTiming().progress != null;
    }
    function style(node, base, parent, sheets) {
        const before = beforeStyles.get(node);
        beforeStyles.set(node, base);
        let record = states.get(node);
        const hasAnimations = base.animation || base['animation-name'];
        const hasTransitions = base.transition || base['transition-duration'];
        if (!record && !hasAnimations && !hasTransitions) return base;
        record ??= state(node);
        syncing = true;
        try {
            if (base.display === 'none') {
                cancelCss(record);
                return base;
            }
            if (before !== base || record.sheets !== sheets) {
                if (hasAnimations || record.animations.length) cssAnimations(node, base, sheets, record);
                if (hasTransitions || record.transitions.size) transitions(node, base, before, record);
                record.sheets = sheets;
            }
            let result = base, derive = false;
            function apply(a) {
                if (!a.effect || a._idle) return;
                const {progress} = a.effect.getComputedTiming();
                if (progress == null) return;
                for (const [key, track] of a.effect._tracks) {
                    if (a._kind !== 'transition' && css.important?.(base, key)) continue;
                    if (result === base) result = {...base};
                    result[key] = sampleProperty(track, key, progress, result, a.effect.composite);
                    if (key === 'opacity' || key.startsWith('font-') || key === 'line-height') derive = true;
                }
            }
            for (const a of record.animations) apply(a);
            for (const a of record.scripts) apply(a);
            for (const [key, a] of record.transitions) {
                if (a._idle || a._finished) record.transitions.delete(key);
                else apply(a);
            }
            if (derive) css.compute(result, parent);
            return result;
        } finally {
            syncing = false;
        }
    }
    function relevant(node) {
        const record = states.get(node);
        if (!record) return [];
        return [...record.transitions.values(), ...record.animations, ...record.scripts].filter(visible);
    }
    Element.prototype.getAnimations = function(options = {}) {
        flush?.();
        const list = relevant(this);
        if (options.subtree) for (const child of this.querySelectorAll('*')) list.push(...relevant(child));
        return list;
    };
    document.getAnimations = function() {
        flush?.();
        return Array.from(document.querySelectorAll('*')).flatMap(relevant);
    };

    function afterLayout() {
        if (!targets.size) return;
        syncing = true;
        try {
            for (const target of targets) {
                const record = states.get(target);
                let removed = !target.isConnected;
                for (let p = target; !removed && p; p = p.parentElement) removed = beforeStyles.get(p)?.display === 'none';
                if (removed) {
                    cancelCss(record);
                    beforeStyles.delete(target);
                }
                if (removed || !relevant(target).length) targets.delete(target);
            }
        } finally {
            syncing = false;
        }
    }
    function tick() {
        if (!running.size) return false;
        for (const a of running) a._tick();
        return true;
    }
    function next() {
        let delay = Infinity;
        for (const a of running) {
            delay = Math.min(delay, a._next());
            if (!delay) break;
        }
        return delay;
    }
    function close() {
        closed = true;
        running.clear();
        targets.clear();
    }
    return {style, afterLayout, tick, next, close, hasEffects:() => targets.size > 0 || running.size > 0};
})
