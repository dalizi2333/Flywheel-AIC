(css => {
    const hitList = [];
    let hover = null, pressed = null, focus = null;
    window.aicSend = __send;
    window.Vue = Vue;
    globalThis.innerWidth = 960;
    globalThis.innerHeight = 540;
    globalThis.devicePixelRatio = 1;
    // LinkeDOM rewrites an existing style attribute in place. Those writes do not
    // reach MutationObserver. Track the public CSS declaration API as well.
    const styles = new WeakMap();
    let owner = HTMLElement.prototype;
    while (owner && !Object.hasOwn(owner, 'style')) owner = Object.getPrototypeOf(owner);
    const descriptor = Object.getOwnPropertyDescriptor(owner, 'style');
    Object.defineProperty(owner, 'style', {...descriptor, get() {
        if (styles.has(this)) return styles.get(this);
        const el = this;
        function update(write) {
            const before = el.getAttribute('style');
            const result = write();
            if (el.isConnected && before !== el.getAttribute('style')) __invalidate();
            return result;
        }
        const style = new Proxy(descriptor.get.call(el), {
            get(target, key) {
                if (key === 'setProperty' || key === 'removeProperty')
                    return (...args) => update(() => target[key](...args));
                return target[key];
            },
            set(target, key, value) {
                return update(() => Reflect.set(target, key, value));
            }
        });
        styles.set(el, style);
        return style;
    }});
    const observer = new MutationObserver(__invalidate);
    observer.observe(document, {childList:true, subtree:true, attributes:true, characterData:true});

    function scripts() {
        const result = [];
        for (const script of document.querySelectorAll('script')) {
            if (script.src || script.type === 'module') throw Error('Expected inline classic scripts');
            if (!script.type || /^(text|application)\/javascript$/.test(script.type)) result.push(script.textContent);
        }
        return result;
    }
    function textStyle(entry, width) {
        const s = entry.s;
        return [entry.text, s.family, s.size, s.weight, s.line,
            ['nowrap','pre'].includes(s['white-space']) ? Infinity : Math.max(1, width)];
    }
    // A tint or an interaction pseudo-class often changes only paint. Reuse layout
    // only when every Taffy field and every text measurement input is identical.
    const measurements = new Map();
    let previous = null;
    function sameGeometry(rows, nodes, width, height) {
        if (!previous || width !== previous.width || height !== previous.height || rows.length !== previous.rows.length)
            return false;
        for (let i = 0; i < rows.length; i++) {
            for (let k = 0; k < 32; k++) if (!Object.is(rows[i][k], previous.rows[i][k])) return false;
            const entry = nodes[i], old = previous.nodes[i];
            if (old.text !== entry.text) return false;
            if (entry.text && (old.s.family !== entry.s.family || old.s.weight !== entry.s.weight ||
                old.s.size !== entry.s.size || old.s.line !== entry.s.line ||
                old.s['white-space'] !== entry.s['white-space'])) return false;
        }
        return true;
    }
    function layout(width, height, scale) {
        if (__profile) __profile(0);
        if (width !== innerWidth || height !== innerHeight || scale !== devicePixelRatio) {
            globalThis.innerWidth = width;
            globalThis.innerHeight = height;
            globalThis.devicePixelRatio = scale;
            window.dispatchEvent(new Event('resize'));
        }
        const sheets = css.rules(), nodes = [], rows = [];
        function visit(node, parent, inherited) {
            if (nodes.length >= 16384) throw Error('Page exceeds 16384 layout nodes');
            if (node.nodeType === Node.TEXT_NODE) {
                let text = node.textContent;
                if (!inherited['white-space']?.startsWith('pre')) text = text.replace(/\s+/g,' ').trim();
                if (text) {
                    nodes.push({parent, text, s:inherited});
                    rows.push(css.row(parent, inherited, true));
                }
                return;
            }
            if (node.nodeType !== Node.ELEMENT_NODE) return;
            const s = css.style(node, inherited, sheets);
            if (s.display === 'none') return;
            const i = nodes.length;
            nodes.push({parent, node, s});
            rows.push(css.row(parent, s, false));
            if (node.localName === 'svg') return;
            if (node.tagName === 'INPUT') {
                const value = node.value || node.placeholder;
                if (value) visit(document.createTextNode(value), i, s);
            } else {
                for (const child of node.childNodes) visit(child, i, s);
            }
        }
        hitList.length = 0;
        visit(document.body, -1, css.style(document.documentElement, null, sheets));
        if (!rows.length) return;
        const same = sameGeometry(rows, nodes, width, height);
        if (__profile) __profile(1, nodes.length);
        const boxes = same ? previous.boxes :
            layoutTree(rows, width, height, (index, knownW, knownH, availableW) => {
                const max = Number.isFinite(knownW) ? knownW : availableW;
                const args = textStyle(nodes[index], max);
                const key = JSON.stringify(args);
                if (!measurements.has(key)) {
                    if (measurements.size >= 512) measurements.clear();
                    const size = __measure(...args);
                    measurements.set(key, [size[0], size[1]]);
                }
                return measurements.get(key);
            });

        if (__profile) __profile(2, same ? 0 : 1);
        previous = {rows, nodes, boxes, width, height};
        const viewport = [0, 0, width, height];
        for (let i = 0; i < nodes.length; i++) {
            const entry = nodes[i], {parent, node, s} = entry;
            const clip = parent < 0 ? viewport : nodes[parent].clip;
            const [x, y, w, h] = boxes.subarray(i * 4, i * 4 + 4);
            entry.clip = clip;
            if (node && [s.overflow, s['overflow-x'], s['overflow-y']].some(v => ['hidden','clip'].includes(v)))
                entry.clip = [Math.max(x,clip[0]), Math.max(y,clip[1]), Math.min(x+w,clip[2]), Math.min(y+h,clip[3])];
            if (s.visibility === 'hidden' || w <= 0 || h <= 0 ||
                x >= clip[2] || y >= clip[3] || x+w <= clip[0] || y+h <= clip[1]) continue;
            if (entry.text) {
                const color = css.color(s.color || '#000', s.alpha);
                if (color >>> 24) __paint(x,y,w,h,...clip,color,...textStyle(entry,w),s['text-align'] || 'left');
                continue;
            }
            const [r, n] = css.corner(s, w, h);
            const bg = css.color(s['background-color'], s.alpha);
            if (bg >>> 24) __paint(x,y,w,h,...clip,bg,r,n);
            if (node.localName === 'svg') {
                const markup = node.outerHTML.replace(/currentColor/gi, s.color || '#000');
                __paint(x,y,w,h,...clip,css.color('white', s.alpha),markup);
            }
            if (s['pointer-events'] !== 'none') hitList.push({node,x,y,w,h,clip,r,n});
        }
        if (__profile) __profile(3, nodes.length);
    }
    function hit(px, py) {
        for (let i = hitList.length - 1; i >= 0; i--) {
            const {node,x,y,w,h,clip,r,n} = hitList[i];
            if (px < Math.max(x,clip[0]) || px >= Math.min(x+w,clip[2]) ||
                py < Math.max(y,clip[1]) || py >= Math.min(y+h,clip[3])) continue;
            if (r > 0) {
                const dx = Math.max(0, r - Math.min(px-x, x+w-px));
                const dy = Math.max(0, r - Math.min(py-y, y+h-py));
                if ((dx/r)**n + (dy/r)**n > 1) continue;
            }
            if (node.isConnected) return node;
        }
        return null;
    }
    function path(node, pseudo, on) {
        for (let el = node; el; el = el.parentElement) el.toggleAttribute('data-fw-' + pseudo, on);
    }
    function fire(target, type, fields) {
        if (target) return target.dispatchEvent(Object.assign(new Event(type, {bubbles:true, cancelable:true}), fields));
    }
    function move(x, y) {
        const target = hit(x, y);
        if (target !== hover) {
            path(hover, 'hover', false);
            fire(hover, 'mouseout', {clientX:x, clientY:y});
            hover = target;
            path(hover, 'hover', true);
            fire(hover, 'mouseover', {clientX:x, clientY:y});
        }
        fire(target, 'mousemove', {clientX:x, clientY:y});
        return target;
    }
    function setFocus(el) {
        if (focus === el) return;
        focus?.removeAttribute('data-fw-focus');
        fire(focus, 'blur');
        focus = el;
        focus?.setAttribute('data-fw-focus', '');
        fire(focus, 'focus');
    }
    function mouse(x, y, down) {
        const el = move(x, y);
        const info = {clientX:x, clientY:y, button:0};
        if (down) {
            path(pressed, 'active', false);
            pressed = el;
            path(pressed, 'active', true);
            setFocus(el?.closest('input,button,[tabindex]') ?? null);
            fire(el, 'mousedown', info);
        } else {
            const previous = pressed;
            path(pressed, 'active', false);
            pressed = null;
            fire(el, 'mouseup', info);
            if (previous && previous === el && el.isConnected && !el.closest('[disabled]')) fire(el, 'click', info);
        }
    }
    function input(value) {
        if (focus?.tagName !== 'INPUT' || focus.disabled || focus.readOnly) return;
        focus.value = value === '\b' ? [...focus.value].slice(0,-1).join('') : focus.value + value;
        fire(focus, 'input', {data:value});
        __invalidate();
    }
    function key(key) {
        if (focus && !focus.isConnected) focus = null;
        if (focus && !fire(focus,'keydown',{key})) return;
        if (key === 'Tab') {
            const controls = hitList.map(e => e.node).filter(n => n.matches('input,button,[tabindex]') && !n.disabled);
            setFocus(controls[(controls.indexOf(focus) + 1) % controls.length] ?? null);
        } else if (key === 'Backspace') input('\b');
        else if (key === 'Enter' || key === ' ') {
            if (focus?.tagName === 'BUTTON' && !focus.disabled) focus.click();
        }
    }
    function traced(fn) {
        if (!__profile) return fn;
        return (...args) => {
            const result = fn(...args);
            __profile(4);
            return result;
        };
    }
    return {
        scripts, layout, move:traced(move), mouse:traced(mouse), key:traced(key), input:traced(input),
        present(json) { window.aicRender(JSON.parse(json)); __invalidate(); },
        lighting(json) { window.aicLight?.(JSON.parse(json)); }
    };
})
