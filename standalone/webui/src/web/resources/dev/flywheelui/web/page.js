((css, makeTimeline, makeApi, makeScene, makeImages) => {
    let lastX, lastY, pointerDown = false, canceledKey = null;
    let hover = null, pressed = null, focus = null, api, scene;
    window.aicSend = __send;
    window.Vue = Vue;
    globalThis.innerWidth = 960;
    globalThis.innerHeight = 540;
    globalThis.devicePixelRatio = 1;
    const timeline = makeTimeline({
        css, flush:() => scene.flush(), invalidate:node => scene.invalidate(node)
    });
    const images = makeImages({css,timeline,measure:node => api.measure(node),
        invalidate:(node,geometry) => { if (node.isConnected) scene.invalidate(node,1,geometry); }});
    scene = makeScene({css,timeline,images,getApi:() => api, refreshPseudos() {
        path(hover,'hover',false);
        path(pressed,'active',false);
    }});
    api = makeApi({
        css, invalidate:() => scene.invalidate(), flush:scene.flush, hit:scene.hit, focus:() => focus,
        setFocus, focusVisible:(el,on) => state(el,'focus-visible',on),
        measure:__measure, computedTransform:timeline.computedTransform, enqueue:timeline.enqueue
    });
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
            if (el.isConnected && before !== el.getAttribute('style')) scene.attribute(el, "style");
            return result;
        }
        const style = new Proxy(descriptor.get.call(el), {
            get(target, key) {
                if (key === 'setProperty' || key === 'removeProperty')
                    return (...args) => update(() => css.property(el,key,args));
                if (key === 'getPropertyValue' || key === 'getPropertyPriority')
                    return (...args) => css.property(el,key,args);
                return css.getInline(el,target,key);
            },
            set(target, key, value) {
                // Vue re-applies all fields of a bound style object. Identical declarations
                // must not serialize the CSS text or invalidate the scene a second time.
                if (typeof key === 'string' && key !== 'cssText' && !key.startsWith('--') &&
                    value != null && value !== '' && target[key] === value) return true;
                return update(() => css.setInline(el,target,key,value));
            }
        });
        styles.set(el, style);
        return style;
    }, set(value) { this.setAttribute('style',String(value ?? '')); }});


    function scripts() {
        images.scan(document);
        const result = [];
        for (const script of document.querySelectorAll('script')) {
            if (script.src || script.type === 'module') throw Error('Expected inline classic scripts');
            if (!script.type || /^(text|application)\/javascript$/.test(script.type)) result.push(script.textContent);
        }
        return result;
    }
    function ready() {
        document.dispatchEvent(new Event('DOMContentLoaded',{bubbles:true}));
        images.ready(() => window.dispatchEvent(new Event('load')));
    }
    function path(node, pseudo, notify = true) {
        const key = 'data-fw-' + pseudo;
        const old = __pointerStates[key];
        const next = __pointerStates[key] = new Set();
        for (let el = node; el; el = el.parentElement) next.add(el);
        if (!notify) return;
        if (old) for (const el of old) {
            if (!next.has(el) && scene.relevant(el,pseudo)) scene.attribute(el,key,true);
        }
        for (const el of next) {
            if (!old?.has(el) && scene.relevant(el,pseudo)) scene.attribute(el,key,true);
        }
    }
    function fire(target, type, fields = {}) {
        if (!target || !api.listens(type)) return true;
        const options = {bubbles:!['focus','blur','mouseenter','mouseleave'].includes(type),
            cancelable:!['focus','blur','focusin','focusout'].includes(type), ...fields};
        const constructor = type.startsWith('mouse') || type === 'click' ? window.MouseEvent
            : type.startsWith('key') ? window.KeyboardEvent : window.FocusEvent;
        const event = typeof constructor === 'function' ? new constructor(type, options) :
            Object.assign(new Event(type,options), fields);
        return target.dispatchEvent(event);
    }
    function move(x,y, target = scene.hit(x,y)) {
        lastX = x;
        lastY = y;
        const info = {clientX:x,clientY:y,buttons:pressed ? 1 : 0};
        if (target !== hover) {
            const old = hover;
            path(target, 'hover');
            if (old) {
                fire(old, 'mouseout', {...info,relatedTarget:target});
                fire(old, 'mouseleave', {...info,relatedTarget:target});
            }
            hover = target;
            if (target) {
                fire(target, 'mouseover', {...info,relatedTarget:old});
                fire(target, 'mouseenter', {...info,relatedTarget:old});
            }
        }
        const effective = api.pointer('pointermove',target,info);
        if (effective) fire(effective, 'mousemove', info);
        return target;
    }
    function state(el, pseudo, on) {
        const key = 'data-fw-' + pseudo;
        const set = __pointerStates[key] ??= new Set();
        if (set.has(el) === !!on) return;
        if (on) set.add(el);
        else set.delete(el);
        scene.attribute(el,key,true);
    }
    function setFocus(el) {
        if (focus === el) return;
        const old = focus;
        if (old) {
            api.blur?.(old);
            state(old,'focus',false);
            state(old,'focus-visible',false);
            focus = null;
            fire(old,'blur',{relatedTarget:el});
            fire(old,'focusout',{relatedTarget:el});
        }
        focus = el;
        if (el) {
            state(el,'focus',true);
            fire(el,'focus',{relatedTarget:old});
            fire(el,'focusin',{relatedTarget:old});
        }
    }
    const focusable = __selector('input,textarea,button,select,a[href],[tabindex],[contenteditable]:not([contenteditable=false])');
    function closest(node, test) {
        for (let el = node; el; el = el.parentElement) if (test(el)) return el;
        return null;
    }
    const disabled = el => el.hasAttribute('disabled');
    function mouse(x,y,down) {
        canceledKey = null;
        const physical = scene.hit(x,y);
        if (x !== lastX || y !== lastY || physical !== hover) move(x,y,physical);
        const info = {clientX:x,clientY:y,button:0,buttons:down ? 1 : 0};
        pointerDown = down;
        const el = api.pointer(down ? 'pointerdown' : 'pointerup',physical,info);
        if (down) {
            pressed = el || null;
            path(pressed,'active');
            if (!el) return;
            if (fire(el,'mousedown',info)) {
                const control = closest(el,focusable);
                setFocus(control?.disabled ? null : control);
                if (control && focus === control) api.startSelection(control,x,y);
            }
        } else {
            const before = pressed;
            path(null,'active');
            pressed = null;
            if (!el) return;
            fire(el,'mouseup',info);
            if (before === el && el.isConnected && !closest(el,disabled)) fire(el,'click',info);
        }
    }
    function cancelPointer() {
        canceledKey = null;
        if (pointerDown) {
            pointerDown = false;
            pressed = null;
            path(null,'active');
            api.pointer('pointercancel',hover,{buttons:0,clientX:lastX,clientY:lastY});
        }
        move(-1,-1);
    }
    function key(key,shiftKey=false,ctrlKey=false) {
        if (focus && !focus.isConnected) focus = null;
        const info = {key,shiftKey,ctrlKey};
        const el = focus || document.body;
        let handled = !fire(el,'keydown',info);
        // GLFW delivers committed characters separately. Suppress only a matching
        // printable character after a canceled keydown, never an IME composition.
        canceledKey = handled && !ctrlKey && Array.from(key).length === 1 ? key.toLowerCase() : null;
        if (!handled) {
            if (key === 'Tab') {
                api.tab(shiftKey);
                handled = true;
            } else if (api.edit(key,info) || api.editable(el)) {
                handled = true;
            } else if ((key === 'Enter' || key === ' ') && focus?.tagName === 'BUTTON' && !focus.disabled) {
                focus.click();
                handled = true;
            }
        }
        fire(focus || document.body,'keyup',info);
        return handled;
    }
    function input(text) {
        const skip = canceledKey;
        canceledKey = null;
        if (skip !== String(text).toLowerCase()) api.input(text);
    }
    function composition(type,data) {
        canceledKey = null;
        api.composition(type,data);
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
        scripts, ready, timeline, layout:scene.layout, move:traced(move), mouse:traced(mouse),
        cancelPointer:traced(cancelPointer), key:traced(key), input:traced(input), composition:traced(composition), wheel:traced(api.wheel),
        present:traced(json => window.aicRender(JSON.parse(json))),
        lighting:traced(json => window.aicLight?.(JSON.parse(json)))
    };
})
