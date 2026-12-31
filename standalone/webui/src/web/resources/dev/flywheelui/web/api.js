// DOM APIs for one trusted page. Keep LinkeDOM's nodes and expose snapshots of the
// host's actual layout, including its box transforms, clipping and input coordinates.
(hooks => {
    'use strict';
    const {css, enqueue, invalidate} = hooks;
    const G = globalThis;
    const {Event, EventTarget, CustomEvent, InputEvent, HTMLInputElement, HTMLTextAreaElement} = window;
    const element = Element.prototype;
    const html = HTMLElement.prototype;
    const clamp = (value, min, max) => Math.min(max, Math.max(min, value));
    const finite = value => Number.isFinite(+value) ? +value : 0;
    const requiredNumber = value => {
        const n = Number(value);
        if (!Number.isFinite(n)) throw TypeError('Expected a finite number');
        return n;
    };
    const requireElement = el => {
        if (!(el instanceof Element)) throw TypeError('Expected an Element');
    };
    const define = (object, name, get, set) =>
        Object.defineProperty(object, name, {configurable:true, enumerable:true, get, set});
    const method = (target, name, value) =>
        Object.defineProperty(target, name, {configurable:true, writable:true, value});
    const brand = ctor => method(ctor.prototype, Symbol.toStringTag, ctor.name);

    // Vue distinguishes host objects via Object.prototype.toString. A Proxy
    // around a DOM node would no longer be a key in the scene's identity map.
    // The worker intentionally constructs generic HTMLElements for some HTML
    // names, including div, span and the document's root and body elements.
    const htmlBrands = {html:'Html',body:'Body',head:'Head',div:'Div',span:'Span',form:'Form',
        p:'Paragraph',a:'Anchor',img:'Image',ul:'UList',ol:'OList',li:'LI',br:'BR',hr:'HR',label:'Label',
        table:'Table',tr:'TableRow',td:'TableCell',th:'TableCell',thead:'TableSection',tbody:'TableSection',
        tfoot:'TableSection',details:'Details',dialog:'Dialog',video:'Video',audio:'Audio'};
    Object.defineProperty(Node.prototype,Symbol.toStringTag,{configurable:true,get() {
        const name = this.constructor?.name;
        if (name === 'HTMLElement' && Object.hasOwn(htmlBrands,this.localName))
            return 'HTML' + htmlBrands[this.localName] + 'Element';
        return name || 'Node';
    }});
    method(window,Symbol.toStringTag,'Window');

    Object.assign(G, {EventTarget, CustomEvent, InputEvent, HTMLInputElement, HTMLTextAreaElement,
        self:window,navigator:window.navigator});
    for (const name of ['Document','HTMLDocument','NodeList','Text','Comment','DocumentFragment','DOMParser',
        'HTMLButtonElement','HTMLDivElement','HTMLSelectElement','HTMLFormElement','HTMLAnchorElement',
        'HTMLImageElement','HTMLLabelElement','HTMLMediaElement','HTMLIFrameElement','ShadowRoot','customElements']) {
        if (!G[name] && window[name]) G[name] = window[name];
    }
    // Svelte caches getters from Node.prototype and calls them directly.
    // LinkeDOM has no-op getters on that base, with real implementations on
    // ParentNode, Element and CharacterData. Resolve these once, before patching.
    for (const name of ['firstChild','lastChild','nextSibling','previousSibling']) {
        const descriptor = Object.getOwnPropertyDescriptor(Node.prototype,name);
        if (!descriptor?.get) continue;
        function getter(proto) {
            for (let p = proto; p && p !== Node.prototype; p = Object.getPrototypeOf(p)) {
                const get = Object.getOwnPropertyDescriptor(p,name)?.get;
                if (get) return get;
            }
            return descriptor.get;
        }
        const getters = {1:getter(element),3:getter(Text.prototype),8:getter(Comment.prototype),
            9:getter(Object.getPrototypeOf(document)),11:getter(DocumentFragment.prototype)};
        getters[4] = getters[3];
        Object.defineProperty(Node.prototype,name,{...descriptor,get() {
            return (getters[this.nodeType] || descriptor.get).call(this);
        }});
    }
    if (!G.DOMException) {
        const codes = {IndexSizeError:1, HierarchyRequestError:3, WrongDocumentError:4, InvalidCharacterError:5,
            NoModificationAllowedError:7, NotFoundError:8, NotSupportedError:9, InUseAttributeError:10,
            InvalidStateError:11, SyntaxError:12, InvalidModificationError:13, NamespaceError:14,
            InvalidAccessError:15, SecurityError:18, NetworkError:19, AbortError:20, URLMismatchError:21,
            QuotaExceededError:22, TimeoutError:23, InvalidNodeTypeError:24, DataCloneError:25};
        G.DOMException = class DOMException extends Error {
            constructor(message = '', name = 'Error') {
                super(message);
                this.name = String(name);
                this.code = codes[this.name] ?? 0;
            }
        };
        brand(DOMException);
        for (const [name, code] of Object.entries(codes)) {
            const constant = name.replace(/Error$/, 'Err').replace(/([a-z])([A-Z])/g,'$1_$2').toUpperCase();
            DOMException[constant] = DOMException.prototype[constant] = code;
        }
    }
    const exception = (name, message) => new DOMException(message, name);
    // LinkeDOM exposes a non-constructible Document facade. New, detached
    // documents still use its parser and node implementation, without a view.
    const documentPrototype = window.Document.prototype;
    G.Document = function Document() {
        if (!new.target) throw TypeError('Expected new Document()');
        return new DOMParser().parseFromString('','application/xml');
    };
    G.Document.prototype = documentPrototype;
    const implementation = {
        createHTMLDocument(title) {
            const doc = new DOMParser().parseFromString('<!doctype html><html><head></head><body></body></html>','text/html');
            if (title !== undefined) doc.title = String(title);
            return doc;
        },
        createDocument(namespace,name,doctype = null) {
            const doc = new Document();
            if (doctype) doc.appendChild(doctype);
            if (name) doc.appendChild(doc.createElementNS(namespace,name));
            return doc;
        },
        createDocumentType(name,publicId,systemId) { return document.createDocumentType(name,publicId,systemId); }
    };
    define(documentPrototype,'implementation',() => implementation);

    // LinkeDOM's worker EventTarget walks only the bubbling branch. Components
    // need capture, passive and abortable listeners as well as an immutable path.
    const listeners = new WeakMap(), activeEvents = new WeakSet(), passive = new WeakSet();
    // A bounded, conservative filter. Never retain targets or erase a bit on
    // removal, so detached nodes and listener mutation cannot give a false negative.
    const nativeTypes = new Set(['mousedown','mouseup','mousemove','mouseout','mouseover','mouseenter','mouseleave',
        'focus','blur','focusin','focusout','pointerdown','pointermove','pointerup','pointercancel',
        'pointerover','pointerout','pointerenter','pointerleave','gotpointercapture','lostpointercapture',
        'keydown','keyup','keypress','wheel','beforeinput','input','change','select','selectionchange',
        'compositionstart','compositionupdate','compositionend','scroll','scrollend','click','dblclick']);
    const unseen = new Set(nativeTypes);
    let pointerListeners = false;
    const listens = type => !unseen.has(type);
    const capture = options => typeof options === 'boolean' ? options : !!options?.capture;
    function remove(target, type, entry) {
        const list = listeners.get(target)?.get(type);
        if (!list || entry.removed) return;
        entry.removed = true;
        list.splice(list.indexOf(entry), 1);
        if (entry.abort) entry.signal.removeEventListener('abort', entry.abort);
        if (!list.length) listeners.get(target).delete(type);
    }
    function addEventListener(type, callback, options) {
        const useCapture = capture(options), once = !!options?.once, isPassive = !!options?.passive;
        const signal = options?.signal;
        if (signal !== undefined && !(G.AbortSignal && signal instanceof G.AbortSignal)) throw TypeError('Expected AbortSignal');
        if (callback == null) return;
        if (typeof callback !== 'function' && typeof callback !== 'object') throw TypeError('Invalid listener');
        type = String(type);
        if (signal?.aborted) return;
        if (nativeTypes.has(type) && type.includes('pointer')) pointerListeners = true;
        unseen.delete(type);
        let map = listeners.get(this);
        if (!map) listeners.set(this, map = new Map());
        let list = map.get(type);
        if (!list) map.set(type, list = []);
        if (list.some(l => l.callback === callback && l.capture === useCapture)) return;
        const entry = {callback, capture:useCapture, once, passive:isPassive, signal};
        list.push(entry);
        if (signal) {
            entry.abort = () => remove(this, type, entry);
            signal.addEventListener('abort', entry.abort, {once:true});
        }
    }
    function removeEventListener(type, callback, options) {
        type = String(type);
        const useCapture = capture(options);
        const entry = listeners.get(this)?.get(type)?.find(l => l.callback === callback && l.capture === useCapture);
        if (entry) remove(this, type, entry);
    }
    function invoke(event, target, useCapture) {
        const list = listeners.get(target)?.get(event.type);
        if (!list) return;
        event.currentTarget = target;
        for (const entry of list.slice()) {
            if (entry.removed || entry.capture !== useCapture || entry.signal?.aborted) continue;
            if (entry.once) remove(target, event.type, entry);
            if (entry.passive) passive.add(event);
            try {
                if (typeof entry.callback === 'function') entry.callback.call(target, event);
                else entry.callback.handleEvent(event);
            } finally {
                passive.delete(event);
            }
            if (event._stopImmediatePropagationFlag) break;
        }
    }
    function dispatchEvent(event) {
        if (!(event instanceof Event)) throw TypeError('Expected Event');
        if (activeEvents.has(event) || event._uninitialized)
            throw exception('InvalidStateError','Event is uninitialized or already being dispatched');
        activeEvents.add(event);
        const path = [this];
        if (this instanceof Node) {
            for (let node = this; node;) {
                node = node.parentNode || (event.composed && node.host) || null;
                if (node) path.push(node);
            }
            if (path.at(-1) === document && event.type !== 'load') path.push(window);
        }
        event.target = event.srcElement = this;
        event._path = path.map(currentTarget => ({currentTarget, target:this}));
        try {
            event.eventPhase = Event.CAPTURING_PHASE;
            for (let i = path.length - 1; i > 0 && !event.cancelBubble; i--) invoke(event,path[i],true);
            if (!event.cancelBubble) {
                event.eventPhase = Event.AT_TARGET;
                invoke(event,this,true);
                if (!event._stopImmediatePropagationFlag) invoke(event,this,false);
            }
            if (event.bubbles) {
                event.eventPhase = Event.BUBBLING_PHASE;
                for (let i = 1; i < path.length && !event.cancelBubble; i++) invoke(event,path[i],false);
            }
            return !event.defaultPrevented;
        } finally {
            event.currentTarget = null;
            event.eventPhase = Event.NONE;
            event._path = [];
            event.cancelBubble = event._stopImmediatePropagationFlag = false;
            activeEvents.delete(event);
        }
    }
    method(Event.prototype, 'isTrusted',false);
    method(Event.prototype, 'preventDefault', function() {
        if (this.cancelable && !passive.has(this)) this.defaultPrevented = true;
    });
    define(Event.prototype,'returnValue', function() { return !this.defaultPrevented; },
        function(value) { if (value === false) this.preventDefault(); });
    method(Event.prototype,'initEvent',function(type,bubbles = false,cancelable = false) {
        if (activeEvents.has(this)) return;
        this.type = String(type);
        this.bubbles = !!bubbles;
        this.cancelable = !!cancelable;
        this.defaultPrevented = this.cancelBubble = this._stopImmediatePropagationFlag = this._uninitialized = false;
        this.target = null;
    });
    method(CustomEvent.prototype,'initCustomEvent',function(type,bubbles,cancelable,detail) {
        if (!activeEvents.has(this)) { this.initEvent(type,bubbles,cancelable); this.detail = detail; }
    });
    const originalCreateEvent = document.createEvent.bind(document);
    document.createEvent = name => {
        const kind = String(name).toLowerCase();
        if (!['event','events','htmlevents','customevent'].includes(kind)) return originalCreateEvent(name);
        const event = kind === 'customevent' ? new CustomEvent('') : new Event('');
        event._uninitialized = true;
        return event;
    };
    // defaultView is a LinkeDOM Proxy with a private EventTarget. Bind the public
    // functions to the same Window identity that is present in composedPath().
    void window.addEventListener;
    for (const fn of [addEventListener,removeEventListener,dispatchEvent]) {
        method(EventTarget.prototype,fn.name,fn);
        window[fn.name] = G[fn.name] = fn.bind(window);
    }
    // A property listener occupies its own slot. Reassigning it must not move it
    // past later addEventListener registrations, even for the same callback.
    const propertyListeners = new WeakMap();
    function handler(proto, name) {
        const key = 'on' + name;
        if (Object.getOwnPropertyDescriptor(proto,key)?.configurable === false) return;
        define(proto,key,function() { return propertyListeners.get(this)?.get(name)?.fn ?? null; },function(fn) {
            let map = propertyListeners.get(this);
            const old = map?.get(name);
            if (typeof fn !== 'function') {
                if (old) {
                    this.removeEventListener(name,old);
                    map.delete(name);
                }
            } else if (old) old.fn = fn;
            else {
                if (!map) propertyListeners.set(this,map = new Map());
                const slot = {fn,handleEvent(event) {
                    if (this.fn.call(event.currentTarget,event) === false) event.preventDefault();
                }};
                map.set(name,slot);
                this.addEventListener(name,slot);
            }
        });
    }
    for (const type of ['resize','load']) handler(window,type);
    for (const type of ['load','error']) handler(window.HTMLImageElement.prototype,type);
    for (const type of nativeTypes) {
        handler(element,type);
        if (Object.hasOwn(html,'on' + type)) handler(html,type);
        handler(document,type);
        handler(window,type);
    }

    class UIEvent extends Event {
        constructor(type, init = {}) {
            super(type,init);
            this.view = init.view ?? null;
            this.detail = init.detail ?? 0;
            this.composed = !!init.composed;
        }
    }
    class MouseEvent extends UIEvent {
        constructor(type, init = {}) {
            super(type,init);
            Object.assign(this,{screenX:0, screenY:0, clientX:0, clientY:0, button:0, buttons:0,
                altKey:false, ctrlKey:false, metaKey:false, shiftKey:false, relatedTarget:null},init);
            this.x = this.clientX;
            this.y = this.clientY;
            this.pageX = this.clientX + G.scrollX;
            this.pageY = this.clientY + G.scrollY;
        }
    }
    class PointerEvent extends MouseEvent {
        constructor(type, init = {}) {
            super(type,{pointerId:0, pointerType:'', isPrimary:false, width:1, height:1, pressure:0,
                tiltX:0, tiltY:0, twist:0, tangentialPressure:0, ...init});
        }
        getCoalescedEvents() { return []; }
        getPredictedEvents() { return []; }
    }
    class WheelEvent extends MouseEvent {
        constructor(type, init = {}) { super(type,{deltaX:0,deltaY:0,deltaZ:0,deltaMode:0,...init}); }
    }
    for (const type of [WheelEvent,WheelEvent.prototype])
        Object.assign(type,{DOM_DELTA_PIXEL:0, DOM_DELTA_LINE:1, DOM_DELTA_PAGE:2});
    class CompositionEvent extends UIEvent {
        constructor(type,init = {}) { super(type,init); this.data = init.data ?? ''; }
    }
    class KeyboardEvent extends UIEvent {
        constructor(type, init = {}) {
            super(type,init);
            Object.assign(this,{key:'',code:'',location:0,repeat:false,isComposing:false,
                altKey:false,ctrlKey:false,metaKey:false,shiftKey:false},init);
        }
    }
    class FocusEvent extends UIEvent {
        constructor(type, init = {}) { super(type,init); this.relatedTarget = init.relatedTarget ?? null; }
    }
    const modifiers = new Map([['Alt','altKey'],['Control','ctrlKey'],['Meta','metaKey'],['Shift','shiftKey']]);
    for (const ctor of [MouseEvent,KeyboardEvent]) method(ctor.prototype,'getModifierState',function(name) {
        const key = modifiers.get(String(name));
        return key !== undefined && !!this[key];
    });
    Object.setPrototypeOf(InputEvent.prototype,UIEvent.prototype);
    method(InputEvent.prototype,'getTargetRanges',function() { return Array.from(this.ranges ?? []); });
    Object.assign(G,{UIEvent,MouseEvent,PointerEvent,WheelEvent,CompositionEvent,KeyboardEvent,FocusEvent});

    // CSSOM View. Taffy returns absolute unscrolled border boxes in CSS pixels.
    // Keep these separate from viewport-relative, transformed client rectangles.
    const rectData = Symbol('rectangle');
    class DOMRectReadOnly {
        constructor(x=0,y=0,width=0,height=0) { this[rectData] = [+x,+y,+width,+height]; }
        static fromRect(rect = {}) { return new this(rect.x,rect.y,rect.width,rect.height); }
        get x() { return this[rectData][0]; }
        get y() { return this[rectData][1]; }
        get width() { return this[rectData][2]; }
        get height() { return this[rectData][3]; }
        get left() { return Math.min(this.x,this.x+this.width); }
        get right() { return Math.max(this.x,this.x+this.width); }
        get top() { return Math.min(this.y,this.y+this.height); }
        get bottom() { return Math.max(this.y,this.y+this.height); }
        toJSON() {
            const {x,y,width,height,left,right,top,bottom} = this;
            return {x,y,width,height,left,right,top,bottom};
        }
    }
    class DOMRect extends DOMRectReadOnly {}
    for (const [i,name] of ['x','y','width','height'].entries())
        define(DOMRect.prototype,name,function() { return this[rectData][i]; },function(n) { this[rectData][i] = +n; });
    class DOMRectList {
        constructor(rects) {
            this.length = rects.length;
            for (let i = 0; i < rects.length; i++) this[i] = rects[i];
        }
        item(index) { return this[index >>> 0] ?? null; }
        *[Symbol.iterator]() { for (let i = 0; i < this.length; i++) yield this[i]; }
    }
    Object.assign(G,{DOMRectReadOnly,DOMRect,DOMRectList});
    for (const ctor of [DOMRectReadOnly,DOMRect,DOMRectList]) brand(ctor);

    let byNode = new WeakMap(), items = [], root, pendingScroll = new Set();
    const scrollPositions = new WeakMap();
    const sides = ['left','top','right','bottom'];
    const cssLength = css.length;
    const length = (s, key, base) => s[key] ? finite(cssLength(s[key],s.size || 16,base)) : 0;
    const scrollable = value => value === 'scroll' || value === 'auto' || value === 'hidden';
    const clips = value => scrollable(value) || value === 'clip';
    const rounding = value => Math.round(value) || 0;
    const fixedContainer = s => [s.transform,s.perspective,s.filter].some(v => v && v !== 'none') ||
        /(?:paint|layout|strict|content)/.test(s.contain) || /(?:transform|perspective|filter)/.test(s['will-change']);
    const position = el => scrollPositions.get(el);
    const rect = box => box ? new DOMRect(box.vx,box.vy,box.vw,box.vh) : new DOMRect();
    function measure(el) {
        hooks.flush();
        return byNode.get(el);
    }
    function record(entry, parent, x,y,w,h) {
        const {node,s} = entry;
        const base = parent?.cw ?? innerWidth;
        let bl=0, bt=0, br=0, bb=0, pl=0, pt=0, pr=0, pb=0;
        if (node) {
            bl = length(s,'border-left-width',base);
            bt = length(s,'border-top-width',base);
            br = length(s,'border-right-width',base);
            bb = length(s,'border-bottom-width',base);
            pl = length(s,'padding-left',base);
            pt = length(s,'padding-top',base);
            pr = length(s,'padding-right',base);
            pb = length(s,'padding-bottom',base);
        }
        const cw = Math.max(0,w - bl - br), ch = Math.max(0,h - bt - bb);
        const ox = node ? s['overflow-x'] || s.overflow || 'visible' : 'visible';
        const oy = node ? s['overflow-y'] || s.overflow || 'visible' : 'visible';
        const container = parent && (fixedContainer(parent.s) ? parent : parent.container);
        const fixed = !!node && s.position === 'fixed' && !container;
        return {node,s,entry,parent,x,y,w,h,cw,ch,bl,bt,br,bb,pl,pt,pr,pb,ox,oy,container,fixed,
            sw:cw,sh:ch,vx:x,vy:y,vw:w,vh:h,sx:0,sy:0,offsetX:0,offsetY:0};
    }
    function layout(nodes, boxes) {
        const oldRoot = root;
        const documentRoot = document.documentElement;
        const rootStyle = css.style(documentRoot,null,css.rules());
        root = record({node:documentRoot,s:rootStyle},null,0,0,innerWidth,innerHeight);
        root.cw = root.sw = innerWidth;
        root.ch = root.sh = innerHeight;
        root.ox = rootStyle['overflow-x'] || rootStyle.overflow || 'auto';
        root.oy = rootStyle['overflow-y'] || rootStyle.overflow || 'auto';
        byNode = new WeakMap([[documentRoot,root]]);
        items = new Array(nodes.length);
        const offsets = new Float64Array(nodes.length * 2);
        for (let i = 0; i < nodes.length; i++) {
            const entry = nodes[i], parent = items[entry.parent] ?? root;
            const j = i*4;
            const box = record(entry,parent,boxes[j],boxes[j+1],boxes[j+2],boxes[j+3]);
            if (entry.node || entry.source) byNode.set(entry.node ?? entry.source,box);
            items[i] = box;
        }
        // Accumulate positive overflow once, from each subtree into its parent.
        // Descendants of a clipping ancestor never extend its parent's scroll area.
        for (let i = items.length-1; i >= 0; i--) {
            const box = items[i], p = box.parent;
            if (box.fixed) continue;
            const right = Math.max(box.w, clips(box.ox) ? 0 : box.bl + box.sw);
            const bottom = Math.max(box.h, clips(box.oy) ? 0 : box.bt + box.sh);
            p.sw = Math.max(p.sw,box.x + right - p.x - p.bl + p.pr);
            p.sh = Math.max(p.sh,box.y + bottom - p.y - p.bt + p.pb);
        }
        function adjust(box) {
            const saved = position(box.node);
            if (!saved) return;
            box.sx = canScroll(box,true) ? clamp(saved.x,0,box.sw - box.cw) : 0;
            box.sy = canScroll(box,false) ? clamp(saved.y,0,box.sh - box.ch) : 0;
            if (saved.x !== box.sx || saved.y !== box.sy) {
                saved.x = box.sx;
                saved.y = box.sy;
                if (oldRoot) pendingScroll.add(box.node);
            }
        }
        adjust(root);
        root.vx = -root.sx;
        root.vy = -root.sy;
        for (let i = 0; i < items.length; i++) {
            const box = items[i], p = box.parent;
            if (box.node) adjust(box);
            if (box.fixed) continue;
            box.offsetX = offsets[i*2] = p.offsetX + p.sx;
            box.offsetY = offsets[i*2+1] = p.offsetY + p.sy;
            box.vx -= box.offsetX;
            box.vy -= box.offsetY;
        }
        return offsets;
    }
    function visual(i,x,y,w,h,clip) {
        const box = items[i];
        box.s = box.entry.s;
        if (box.entry.source) byNode.set(box.entry.source,box);
        box.vx = x;
        box.vy = y;
        box.vw = w;
        box.vh = h;
        box.clip = clip;
    }
    function offsetParent(box) {
        if (!box || box === root || box.node.localName === 'body') return null;
        const fixed = box.s.position === 'fixed';
        for (let p = box.parent; p; p = p.parent) {
            if (fixedContainer(p.s)) return p;
            if (!fixed && (p.s.position && p.s.position !== 'static' || p.node === document.body ||
                (box.s.position ?? 'static') === 'static' && /^(table|td|th)$/.test(p.node.localName))) return p;
        }
        return null;
    }
    function relative(box,horizontal) {
        if (!box || box.node === document.body) return 0;
        const p = offsetParent(box);
        return rounding(horizontal ? box.x - (p ? p.x+p.bl : 0) : box.y - (p ? p.y+p.bt : 0));
    }
    method(element,'getBoundingClientRect',function() { return rect(measure(this)); });
    method(element,'getClientRects',function() {
        const box = measure(this);
        return new DOMRectList(box ? [rect(box)] : []);
    });
    define(html,'offsetParent',function() { return offsetParent(measure(this))?.node ?? null; });
    define(html,'offsetLeft',function() { return relative(measure(this),true); });
    define(html,'offsetTop',function() { return relative(measure(this),false); });
    for (const [name,field] of Object.entries({offsetWidth:'w',offsetHeight:'h',clientWidth:'cw',clientHeight:'ch',
        clientLeft:'bl',clientTop:'bt',scrollWidth:'sw',scrollHeight:'sh'})) {
        define(name.startsWith('offset') ? html : element,name,function() { return rounding(measure(this)?.[field]); });
    }
    function elementsFromPoint(x,y) {
        x = requiredNumber(x);
        y = requiredNumber(y);
        if (x < 0 || y < 0 || x >= innerWidth || y >= innerHeight) return [];
        hooks.flush();
        const result = hooks.hit(x,y,true);
        const list = Array.isArray(result) ? result.slice() : result ? [result] : [];
        const doc = document.documentElement;
        if (doc && list.at(-1) !== doc) list.push(doc);
        return list;
    }
    method(document,'elementsFromPoint',elementsFromPoint);
    method(document,'elementFromPoint',(x,y) => elementsFromPoint(x,y)[0] ?? null);

    // Live CSSOM declarations. Values come from the cascade and used layout
    // dimensions, never by mutating CSS or creating a parallel style DOM.
    const defaults = {
        'object-fit':'fill', 'object-position':'50% 50%', 'image-rendering':'auto',
        'background-image':'none', 'background-size':'auto', 'background-position':'0% 0%',
        'background-repeat':'repeat', 'background-origin':'padding-box', 'background-clip':'border-box',
        display:'block', position:'static', 'box-sizing':'content-box', 'z-index':'auto',
        'pointer-events':'auto', visibility:'visible', opacity:'1', 'background-color':'transparent',
        color:'black', 'font-size':'16px', 'font-weight':'400', 'font-family':'sans-serif',
        'line-height':'normal', 'white-space':'normal', 'text-align':'start', 'overflow-x':'visible',
        'overflow-y':'visible', overflow:'visible', transform:'none', 'transform-origin':'50% 50%',
        'flex-direction':'row', 'flex-grow':'0', 'flex-shrink':'1', 'flex-wrap':'nowrap', 'flex-basis':'auto',
        'justify-content':'normal', 'align-items':'normal', 'align-self':'auto',
        'justify-items':'normal', 'justify-self':'auto', 'align-content':'normal',
        'grid-template-columns':'none', 'grid-template-rows':'none', 'grid-template-areas':'none',
        'grid-column-start':'auto', 'grid-column-end':'auto', 'grid-row-start':'auto', 'grid-row-end':'auto',
        'grid-auto-columns':'auto', 'grid-auto-rows':'auto', 'grid-auto-flow':'row',
        'column-gap':'normal', 'row-gap':'normal',
        'min-width':'auto', 'min-height':'auto', 'max-width':'none', 'max-height':'none',
        'writing-mode':'horizontal-tb', direction:'ltr', cursor:'auto', 'user-select':'auto', float:'none'
    };
    for (const side of sides) {
        defaults[side] = 'auto';
        defaults['padding-'+side] = defaults['margin-'+side] = defaults['border-'+side+'-width'] = '0px';
        defaults['border-'+side+'-color'] = 'currentcolor';
        defaults['border-'+side+'-style'] = 'none';
    }
    function styleOf(el) {
        const box = byNode.get(el);
        if (box) return box.s;
        return css.style(el,el.parentElement ? styleOf(el.parentElement) : null,css.rules());
    }
    function serializeColor(value) {
        const argb = css.color(value,1);
        const rgb = [(argb >>> 16)&255,(argb >>> 8)&255,argb&255].join(', ');
        const a = argb >>> 24;
        if (a === 255) return 'rgb(' + rgb + ')';
        let alpha = Math.round(a/255*100)/100;
        if (Math.round(alpha*255) !== a) alpha = Math.round(a/255*1000)/1000;
        return 'rgba(' + rgb + ', ' + alpha + ')';
    }
    const px = n => (Math.round(n*10000)/10000) + 'px';
    function used(style,box,key) {
        if (key.startsWith('--')) return style[key] ?? '';
        if (key.startsWith('grid-')) {
            if (/^grid-(?:(?:row|column)-)?gap$/.test(key)) key = key.slice(5);
            else {
                const tracks = style.display === 'grid' || style.display === 'inline-grid' ? box?.entry.gridTracks : null;
                const result = css.grid.used(style,tracks,key,px);
                if (result != null) return result;
            }
        }
        const value = style[key] ?? defaults[key] ?? '';
        if (key === 'row-gap' || key === 'column-gap') {
            const size = cssLength(value,style.size);
            return Number.isFinite(size) ? px(size) : value;
        }
        if (key === 'gap' || key === 'place-items' || key === 'place-self' || key === 'place-content') {
            const a = used(style,box,key === 'gap' ? 'row-gap' : key.replace('place','align'));
            const b = used(style,box,key === 'gap' ? 'column-gap' : key.replace('place','justify'));
            return a === b ? a : a + ' ' + b;
        }
        if (key === 'width' || key === 'height') {
            if (!box) return value || 'auto';
            const horizontal = key === 'width';
            if (style['box-sizing'] === 'border-box') return px(horizontal ? box.w : box.h);
            return px(Math.max(0,horizontal ? box.cw - box.pl - box.pr : box.ch - box.pt - box.pb));
        }
        if (key === 'transform' && hooks.computedTransform && box)
            return hooks.computedTransform(style,box.w,box.h);
        if (key === 'font-weight') return String(style.weight ?? value);
        if (key === 'line-height' && value !== 'normal' && style.line != null) return px(style.line);
        if (key === 'color' || key.endsWith('-color') && value)
            return serializeColor(value.toLowerCase() === 'currentcolor' ? style.color || 'black' : value);
        if (key === 'overflow-x' || key === 'overflow-y') return style[key] || style.overflow || 'visible';
        if (key === 'overflow') {
            const x = used(style,box,'overflow-x'), y = used(style,box,'overflow-y');
            return x === y ? x : x + ' ' + y;
        }
        if (key === 'padding' || key === 'margin') {
            const [t,r,b,l] = ['top','right','bottom','left'].map(side => used(style,box,key+'-'+side));
            return [t, ...(t !== r || t !== b || t !== l ? [r] : []),
                ...(t !== b || r !== l ? [b] : []), ...(r !== l ? [l] : [])].join(' ');
        }
        if (/^(padding|margin)-/.test(key) || /^border-\w+-width$/.test(key)) {
            const n = cssLength(value,style.size,box?.parent?.cw ?? innerWidth);
            if (Number.isFinite(n)) return px(n);
        }
        return typeof value === 'string' ? value : '';
    }
    const cssName = key => key === 'cssFloat' ? 'float' : key.startsWith('--') ? key :
        key.replace(/[A-Z]/g,c => '-' + c.toLowerCase());
    function readOnlyStyle() { throw exception('NoModificationAllowedError','Computed declarations are read-only'); }
    function getComputedStyle(el,pseudo = '') {
        requireElement(el);
        if (pseudo && /^::(?:part|slotted)\(/.test(pseudo)) throw TypeError('Unsupported pseudo element');
        function state() {
            hooks.flush();
            if (pseudo || !el.isConnected || el.ownerDocument !== document) return null;
            return styleOf(el);
        }
        function keys() {
            const s = state();
            if (!s) return [];
            return [...new Set(['width','height',...Object.keys(defaults),...Object.keys(s).filter(k =>
                typeof s[k] === 'string' && !['family','size','weight','line','alpha'].includes(k))])].sort();
        }
        function read(key) {
            const s = state();
            if (!s || ['family','size','weight','line','alpha'].includes(key)) return '';
            return used(s,byNode.get(el),key);
        }
        const declaration = {
            cssText:'', parentRule:null,
            getPropertyValue(key) { return read(String(key).startsWith('--') ? String(key) : String(key).toLowerCase()); },
            getPropertyPriority() { return ''; },
            setProperty:readOnlyStyle, removeProperty:readOnlyStyle,
            item(index) { return keys()[index >>> 0] ?? ''; },
            [Symbol.iterator]() { return keys()[Symbol.iterator](); },
            [Symbol.toStringTag]:'CSSStyleDeclaration'
        };
        return new Proxy(declaration,{
            get(target,key) {
                if (typeof key !== 'string' || key in target) return target[key];
                if (key === 'length') return keys().length;
                if (/^\d+$/.test(key)) return keys()[key];
                return read(cssName(key));
            },
            set:readOnlyStyle, deleteProperty:readOnlyStyle
        });
    }
    G.getComputedStyle = getComputedStyle;
    G.CSS ??= {};
    G.CSS.supports = css.supports;

    // Overflow and viewport scrolling. All public scroll values are CSS pixels.
    // The next layout subtracts each ancestor's offset exactly once, before hit testing.
    function canScroll(box,horizontal) {
        const mode = horizontal ? box.ox : box.oy;
        return scrollable(mode) || box === root && mode !== 'clip';
    }
    function changeScroll(box,left,top) {
        if (!box) return false;
        const x = canScroll(box,true) ? clamp(finite(left),0,box.sw-box.cw) : 0;
        const y = canScroll(box,false) ? clamp(finite(top),0,box.sh-box.ch) : 0;
        if (x === box.sx && y === box.sy) return false;
        box.sx = x;
        box.sy = y;
        scrollPositions.set(box.node,{x,y});
        pendingScroll.add(box.node);
        invalidate();
        return true;
    }
    function scrollTo(el,x,y,relative) {
        const box = measure(el);
        if (!box) return;
        if (x && typeof x === 'object') {
            if (x.behavior != null && !['auto','instant','smooth'].includes(x.behavior))
                throw TypeError('Invalid scroll behavior');
            y = x.top;
            x = x.left;
        }
        changeScroll(box,x == null ? box.sx : finite(x)+(relative ? box.sx : 0),
            y == null ? box.sy : finite(y)+(relative ? box.sy : 0));
    }
    define(element,'scrollTop',function() { return measure(this)?.sy ?? 0; },function(y) { scrollTo(this,null,y,false); });
    define(element,'scrollLeft',function() { return measure(this)?.sx ?? 0; },function(x) { scrollTo(this,x,null,false); });
    define(document,'scrollingElement',() => document.documentElement);
    for (const name of ['scrollTo','scroll','scrollBy']) {
        method(element,name,function(x,y) { scrollTo(this,x,y,name === 'scrollBy'); });
        method(G,name,(x,y) => scrollTo(document.documentElement,x,y,name === 'scrollBy'));
    }
    for (const name of ['scrollX','pageXOffset']) define(G,name,() => root?.sx ?? 0);
    for (const name of ['scrollY','pageYOffset']) define(G,name,() => root?.sy ?? 0);
    function alignScroll(mode,start,end,low,high) {
        if (mode === 'center') return (start+end-low-high)/2;
        if (mode === 'start') return start-low;
        if (mode === 'end') return end-high;
        if (start < low && end > high || start >= low && end <= high) return 0;
        return Math.abs(start-low) < Math.abs(end-high) ? start-low : end-high;
    }
    method(element,'scrollIntoView',function(options = {}) {
        const box = measure(this);
        if (!box || box.fixed) return;
        const block = options === false ? 'end' : options?.block || 'start';
        const inline = options?.inline || 'nearest';
        let x = box.vx, y = box.vy;
        for (let p = box.parent; p; p = p.parent) {
            const l = p === root ? 0 : p.vx + p.bl, t = p === root ? 0 : p.vy + p.bt;
            const dx = alignScroll(inline,x,x+box.vw,l,l+p.cw);
            const dy = alignScroll(block,y,y+box.vh,t,t+p.ch);
            const sx = p.sx, sy = p.sy;
            if (changeScroll(p,sx+dx,sy+dy)) {
                x -= p.sx-sx;
                y -= p.sy-sy;
            }
            if (p.fixed || options?.container === 'nearest' && (canScroll(p,true) || canScroll(p,false))) break;
        }
    });
    function wheel(x,y,dx,dy,mode = 0) {
        hooks.flush();
        const target = hooks.hit(x,y) || document.documentElement;
        if (listens('wheel')) {
            const event = new WheelEvent('wheel',{bubbles:true,cancelable:true,composed:true,view:window,
                clientX:x,clientY:y,deltaX:dx,deltaY:dy,deltaMode:mode});
            if (!target.dispatchEvent(event)) return false;
        }
        let box = measure(target);
        if (mode === 1) { dx *= box?.s.line || 16; dy *= box?.s.line || 16; }
        for (; box && (dx || dy); box = box.parent) {
            const xOK = canScroll(box,true) && box.ox !== 'hidden';
            const yOK = canScroll(box,false) && box.oy !== 'hidden';
            const sx = box.sx, sy = box.sy;
            changeScroll(box,sx+(xOK ? dx*(mode === 2 ? box.cw : 1) : 0),sy+(yOK ? dy*(mode === 2 ? box.ch : 1) : 0));
            const stop = axis => ['contain','none'].includes(box.s['overscroll-behavior-'+axis] || box.s['overscroll-behavior']);
            if (box.sx !== sx || xOK && stop('x')) dx = 0;
            if (box.sy !== sy || yOK && stop('y')) dy = 0;
            if (box.fixed) break;
        }
        return true;
    }

    const mediaListeners = new Set();
    class MediaQueryListEvent extends Event {
        constructor(type,init = {}) {
            super(type,init);
            this.media = String(init.media ?? '');
            this.matches = !!init.matches;
        }
    }
    class MediaQueryList extends EventTarget {
        constructor(query) {
            super();
            this.media = String(query).trim();
            this._matches = this.matches;
        }
        get matches() { return !!css.media(this.media); }
        addEventListener(name,fn,options) {
            super.addEventListener(name,fn,options);
            if (name === 'change' && listeners.get(this)?.has('change')) {
                if (!mediaListeners.has(this)) this._matches = this.matches;
                mediaListeners.add(this);
            }
        }
        removeEventListener(name,fn,options) {
            super.removeEventListener(name,fn,options);
            if (!listeners.get(this)?.has('change')) mediaListeners.delete(this);
        }
        addListener(fn) { this.addEventListener('change',fn); }
        removeListener(fn) { this.removeEventListener('change',fn); }
    }
    handler(MediaQueryList.prototype,'change');
    const matchMedia = query => new MediaQueryList(query);
    class VisualViewport extends EventTarget {
        get width() { return innerWidth; }
        get height() { return innerHeight; }
        get offsetLeft() { return 0; }
        get offsetTop() { return 0; }
        get pageLeft() { return scrollX; }
        get pageTop() { return scrollY; }
        get scale() { return 1; }
    }
    const visualViewport = new VisualViewport();
    Object.assign(G,{MediaQueryList,MediaQueryListEvent,matchMedia,VisualViewport,visualViewport});
    G.innerWidth ??= 960;
    G.innerHeight ??= 540;
    G.devicePixelRatio ??= 1;
    function viewport(width,height,scale) {
        if (width === innerWidth && height === innerHeight && scale === devicePixelRatio) return;
        Object.assign(G,{innerWidth:width,innerHeight:height,devicePixelRatio:scale});
        window.dispatchEvent(new Event('resize'));
        visualViewport.dispatchEvent(new Event('resize'));
        for (const list of [...mediaListeners]) {
            const matches = list.matches;
            if (matches !== list._matches) {
                list._matches = matches;
                list.dispatchEvent(new MediaQueryListEvent('change',{media:list.media,matches}));
            }
            if (!listeners.get(list)?.has('change')) mediaListeners.delete(list);
        }
    }

    // Registered observers hold their targets, and only observers with live
    // observations are retained. Callbacks enter through the host task queue,
    // giving Vue and Promise reactions a checkpoint between notifications.
    const resizers = new Set(), intersections = new Set();
    let serial = 0;
    function callback(fn) {
        if (typeof fn !== 'function') throw TypeError('Expected observer callback');
        return fn;
    }
    class ResizeObserverSize {
        constructor(width,height,vertical) {
            this.inlineSize = vertical ? height : width;
            this.blockSize = vertical ? width : height;
            Object.freeze(this);
        }
    }
    class ResizeObserverEntry {
        constructor(target,box) {
            this.target = target;
            const w = box ? Math.max(0,box.cw - box.pl - box.pr) : 0;
            const h = box ? Math.max(0,box.ch - box.pt - box.pb) : 0;
            const vertical = /^(vertical|sideways)/.test(box?.s['writing-mode']);
            const sizes = (width,height) => Object.freeze([new ResizeObserverSize(width,height,vertical)]);
            this.contentRect = new DOMRectReadOnly(box?.pl,box?.pt,w,h);
            this.contentBoxSize = sizes(w,h);
            this.borderBoxSize = sizes(box?.w || 0,box?.h || 0);
            this.devicePixelContentBoxSize = sizes(rounding(w*devicePixelRatio),rounding(h*devicePixelRatio));
            Object.freeze(this);
        }
    }
    const boxNames = new Map([['content-box','contentBoxSize'],['border-box','borderBoxSize'],
        ['device-pixel-content-box','devicePixelContentBoxSize']]);
    class ResizeObserver {
        constructor(fn) { this._notify = callback(fn); this._targets = new Map(); this._order = serial++; }
        observe(el,options = {}) {
            requireElement(el);
            const field = boxNames.get(options?.box ?? 'content-box');
            if (!field) throw TypeError('Invalid observed box');
            if (this._targets.get(el)?.field === field) return;
            this._targets.set(el,{field,last:null});
            resizers.add(this);
            invalidate();
        }
        unobserve(el) {
            requireElement(el);
            this._targets.delete(el);
            if (!this._targets.size) resizers.delete(this);
        }
        disconnect() { this._targets.clear(); resizers.delete(this); }
    }

    function margins(value) {
        const raw = String(value ?? '').trim();
        const list = raw ? raw.split(/\s+/) : ['0px'];
        if (list.length > 4 || !list.every(x => /^[-+]?(?:\d+\.?\d*|\.\d+)(px|%)$/i.test(x)))
            throw exception('SyntaxError','Expected up to four px or % margins');
        const [t,r=t,b=t,l=r] = list;
        return [t,r,b,l].map(v => parseFloat(v) + (v.endsWith('%') ? '%' : 'px'));
    }
    function expanded(bounds,margin) {
        const [t,r,b,l] = margin.map(v => parseFloat(v)*(v.endsWith('%') ? bounds.width/100 : 1));
        return new DOMRectReadOnly(bounds.x-l,bounds.y-t,bounds.width+l+r,bounds.height+t+b);
    }
    function paddingBox(box) {
        const kx = box.w ? box.vw/box.w : 1, ky = box.h ? box.vh/box.h : 1;
        return new DOMRectReadOnly(box.vx+box.bl*kx,box.vy+box.bt*ky,box.cw*kx,box.ch*ky);
    }
    class IntersectionObserverEntry {
        constructor(init) { Object.assign(this,init); Object.freeze(this); }
    }
    class IntersectionObserver {
        constructor(fn,opts = {}) {
            this._notify = callback(fn);
            this._targets = new Map();
            this._records = [];
            this._order = serial++;
            this.root = opts?.root ?? null;
            if (this.root !== null && !(this.root instanceof Element) && this.root.nodeType !== Node.DOCUMENT_NODE)
                throw TypeError('Expected Document or Element root');
            this._margin = margins(opts?.rootMargin);
            this._scrollMargin = margins(opts?.scrollMargin);
            this.rootMargin = this._margin.join(' ');
            this.scrollMargin = this._scrollMargin.join(' ');
            const input = opts?.threshold ?? 0;
            const thresholds = typeof input === 'object' && Symbol.iterator in input ?
                Array.from(input,requiredNumber) : [requiredNumber(input)];
            if (!thresholds.length) thresholds.push(0);
            if (thresholds.some(n => n < 0 || n > 1)) throw RangeError('Expected thresholds in [0,1]');
            this.thresholds = Object.freeze(thresholds.sort((a,b) => a-b));
        }
        observe(el) {
            requireElement(el);
            if (this._targets.has(el)) return;
            this._targets.set(el,{index:-1,visible:false});
            intersections.add(this);
            invalidate();
        }
        unobserve(el) {
            requireElement(el);
            this._targets.delete(el);
            if (!this._targets.size) intersections.delete(this);
        }
        disconnect() { this._targets.clear(); intersections.delete(this); }
        takeRecords() { return this._records.splice(0); }
    }
    Object.assign(G,{ResizeObserver,ResizeObserverSize,ResizeObserverEntry,IntersectionObserver,IntersectionObserverEntry});
    for (const ctor of [ResizeObserver,ResizeObserverSize,ResizeObserverEntry,IntersectionObserver,IntersectionObserverEntry])
        brand(ctor);

    function observeIntersection(observer,target,state) {
        const box = byNode.get(target), specified = observer.root;
        const implicit = !specified || specified === document;
        const container = implicit ? root : byNode.get(specified);
        const scrollport = container && (clips(container.ox) || clips(container.oy));
        let base = implicit ? new DOMRectReadOnly(0,0,innerWidth,innerHeight) :
            scrollport ? paddingBox(container) : rect(container);
        if (scrollport) base = expanded(base,observer._scrollMargin);
        const rootBounds = expanded(base,observer._margin);
        const targetRect = DOMRectReadOnly.fromRect(rect(box));
        let left = Math.max(rootBounds.left,targetRect.left), top = Math.max(rootBounds.top,targetRect.top);
        let right = Math.min(rootBounds.right,targetRect.right), bottom = Math.min(rootBounds.bottom,targetRect.bottom);
        let contained = !!box && !!container && (implicit || box !== container && specified.contains(target));
        if (contained && box !== root) {
            for (let p = box.fixed ? root : box.parent; p && p !== container; p = p.fixed ? root : p.parent) {
                if (p === root && !implicit) { contained = false; break; }
                if (!clips(p.ox) && !clips(p.oy)) continue;
                const clip = expanded(paddingBox(p),observer._scrollMargin);
                if (clips(p.ox)) { left = Math.max(left,clip.left); right = Math.min(right,clip.right); }
                if (clips(p.oy)) { top = Math.max(top,clip.top); bottom = Math.min(bottom,clip.bottom); }
            }
        }
        const visible = contained && right >= left && bottom >= top;
        const result = visible ? new DOMRectReadOnly(left,top,right-left,bottom-top) : new DOMRectReadOnly();
        const area = targetRect.width * targetRect.height;
        const ratio = area ? result.width*result.height / area : visible ? 1 : 0;
        let index = 0;
        while (index < observer.thresholds.length && observer.thresholds[index] <= ratio) index++;
        if (index !== state.index || visible !== state.visible) {
            state.index = index;
            state.visible = visible;
            observer._records.push(new IntersectionObserverEntry({target,time:performance.now(),rootBounds,
                boundingClientRect:targetRect,intersectionRect:result,isIntersecting:visible,intersectionRatio:ratio}));
        }
    }
    const ordered = set => [...set].sort((a,b) => a._order-b._order);
    function gatherIntersections() {
        let queued = false;
        for (const observer of ordered(intersections)) {
            for (const [target,state] of observer._targets) observeIntersection(observer,target,state);
            if (!observer._records.length) continue;
            queued = true;
            enqueue(() => {
                const records = observer.takeRecords();
                if (records.length) observer._notify(records,observer);
            });
        }
        return queued;
    }
    function gatherResize(depth = 0) {
        let next = Infinity, skipped = false;
        for (const observer of ordered(resizers)) {
            const batch = [];
            for (const [target,state] of observer._targets) {
                const entry = new ResizeObserverEntry(target,byNode.get(target));
                const size = entry[state.field][0];
                if (state.last && state.last.inlineSize === size.inlineSize && state.last.blockSize === size.blockSize) continue;
                let level = 1;
                for (let p = target.parentNode; p; p = p.parentNode) level++;
                if (level <= depth) { skipped = true; continue; }
                next = Math.min(next,level);
                batch.push({target,state,entry,size});
            }
            if (batch.length) enqueue(() => {
                const entries = [];
                for (const {target,state,entry,size} of batch) {
                    if (observer._targets.get(target) !== state) continue;
                    state.last = size;
                    entries.push(entry);
                }
                if (entries.length) observer._notify(entries,observer);
            });
        }
        if (next !== Infinity) {
            // A resize callback may mutate a descendant. Reflow before evaluating
            // its size or publishing an intersection that refers to the old box.
            enqueue(() => { hooks.flush(); gatherResize(next); });
            return true;
        }
        if (skipped) {
            const message = 'ResizeObserver loop completed with undelivered notifications.';
            enqueue(() => window.dispatchEvent(Object.assign(new Event('error'),{message})));
            requestAnimationFrame(() => invalidate());
        }
        return gatherIntersections() || skipped;
    }
    const controlsChanged = new Set();
    let selectionChanged = false;
    function hasObservers() {
        return !!(resizers.size || intersections.size || pendingScroll.size || controlsChanged.size || selectionChanged);
    }
    function deliver() {
        if (!hasObservers()) return false;
        let queued = false;
        for (const el of pendingScroll) {
            if (!listens('scroll')) continue;
            queued = true;
            enqueue(() => {
                if (el === document.documentElement) {
                    document.dispatchEvent(new Event('scroll',{bubbles:true}));
                    visualViewport.dispatchEvent(new Event('scroll'));
                } else el.dispatchEvent(new Event('scroll'));
            });
        }
        pendingScroll.clear();
        for (const el of controlsChanged) {
            if (!listens('select') && !listens('selectionchange')) continue;
            queued = true;
            enqueue(() => {
                if (listens('select')) el.dispatchEvent(new Event('select',{bubbles:true}));
                if (listens('selectionchange')) el.dispatchEvent(new Event('selectionchange',{bubbles:true}));
            });
        }
        controlsChanged.clear();
        if (selectionChanged) {
            selectionChanged = false;
            if (listens('selectionchange')) {
                queued = true;
                enqueue(() => document.dispatchEvent(new Event('selectionchange')));
            }
        }
        return gatherResize() || queued;
    }

    // Pointer capture uses a pending target, distinct from the active capture.
    // On transfer the next dispatch first reports loss, then the new capture.
    const pointers = new Map();
    let dragSelection = null;
    method(element,'setPointerCapture',function(id) {
        const state = pointers.get(Number(id));
        if (!state) throw exception('NotFoundError','Inactive pointer');
        if (!this.isConnected) throw exception('InvalidStateError','Disconnected element');
        if (state.buttons) state.pending = this;
    });
    method(element,'hasPointerCapture',function(id) { return pointers.get(Number(id))?.pending === this; });
    method(element,'releasePointerCapture',function(id) {
        const state = pointers.get(Number(id));
        if (!state) throw exception('NotFoundError','Inactive pointer');
        if (state.pending === this) state.pending = null;
    });
    function captureTarget(state,info) {
        if (state.pending && !state.pending.isConnected) state.pending = null;
        if (state.capture === state.pending) return;
        const old = state.capture, next = state.pending;
        state.capture = next;
        if (old && listens('lostpointercapture')) (old.isConnected ? old : document).dispatchEvent(new PointerEvent('lostpointercapture',
            {...info,cancelable:false}));
        if (next && listens('gotpointercapture')) next.dispatchEvent(new PointerEvent('gotpointercapture',{...info,cancelable:false}));
    }
    function boundary(state,target,info) {
        const old = state.over;
        if (old === target) return;
        state.over = target;
        if (old && listens('pointerout')) old.dispatchEvent(new PointerEvent('pointerout',{...info,relatedTarget:target}));
        if (old && listens('pointerleave')) {
            for (let p = old; p && !(target && p.contains(target)); p = p.parentElement)
                p.dispatchEvent(new PointerEvent('pointerleave',{...info,bubbles:false,cancelable:false,relatedTarget:target}));
        }
        if (target && listens('pointerover')) target.dispatchEvent(new PointerEvent('pointerover',{...info,relatedTarget:old}));
        if (target && listens('pointerenter')) {
            const entering = [];
            for (let p = target; p && !(old && p.contains(old)); p = p.parentElement) entering.push(p);
            for (const p of entering.reverse())
                p.dispatchEvent(new PointerEvent('pointerenter',{...info,bubbles:false,cancelable:false,relatedTarget:old}));
        }
    }
    function pointer(type,target,fields = {}) {
        const id = fields.pointerId ?? 1;
        let state = pointers.get(id);
        if (!state) {
            state = {buttons:0,pending:null,capture:null,over:null};
            pointers.set(id,state);
        }
        const end = type === 'pointerup' || type === 'pointercancel';
        if (type === 'pointerdown') state.buttons = fields.buttons || 1;
        if (type === 'pointermove' && dragSelection && state.buttons)
            updateSelection(fields.clientX,fields.clientY);
        if (end) {
            state.buttons = 0;
            dragSelection = null;
        }
        if (!pointerListeners && !state.capture && !state.pending) {
            state.over = target;
            return target;
        }
        const info = {view:window,bubbles:true,cancelable:type !== 'pointercancel',composed:true,pointerId:id,
            pointerType:'mouse',isPrimary:true,buttons:state.buttons,button:type === 'pointermove' ? -1 : 0,
            pressure:state.buttons ? .5 : 0,...fields};
        captureTarget(state,info);
        const effective = state.capture || target;
        boundary(state,effective,info);
        const allowed = !listens(type) || effective?.dispatchEvent(new PointerEvent(type,info));
        if (end) {
            state.pending = null;
            captureTarget(state,info);
            const leave = info.pointerType === 'touch' || type === 'pointercancel';
            boundary(state,leave ? null : target,info);
            if (leave) pointers.delete(id);
        }
        return allowed === false ? false : effective;
    }

    const focusable = 'input:not([type=hidden]),textarea,button,select,a[href],area[href],[tabindex],[contenteditable]:not([contenteditable=false])';
    const active = () => hooks.focus()?.isConnected ? hooks.focus() : null;
    const focusableElement = el => !!el?.isConnected && el.matches(focusable) && !el.disabled &&
        !el.closest('[disabled],[inert],[hidden]') && byNode.has(el) && byNode.get(el).s.visibility !== 'hidden';
    define(html,'inert',function() { return this.hasAttribute('inert'); },
        function(on) { this.toggleAttribute('inert',!!on); });
    define(document,'activeElement',() => active() || document.body || document.documentElement);
    method(document,'hasFocus',() => true);
    define(element,'tabIndex',function() {
        if (this.hasAttribute('tabindex')) return parseInt(this.getAttribute('tabindex'),10) || 0;
        return this.matches(focusable) ? 0 : -1;
    },function(n) { this.setAttribute('tabindex',String(n|0)); });
    function focusControl(el,visible,options) {
        if (!focusableElement(el)) return;
        const previous = active();
        if (previous && previous !== el) hooks.focusVisible?.(previous,false);
        hooks.focusVisible?.(el,visible || textControl(el));
        hooks.setFocus(el);
        if (!options?.preventScroll) el.scrollIntoView({block:'nearest',inline:'nearest'});
    }
    method(element,'focus',function(options) {
        hooks.flush();
        focusControl(this,options?.focusVisible ?? true,options);
    });
    method(html,'blur',function() { if (active() === this) hooks.setFocus(null); });
    function tab(backward = false) {
        hooks.flush();
        const list = [...document.querySelectorAll(focusable)].filter(el => focusableElement(el) && el.tabIndex >= 0);
        const order = el => el.tabIndex || Infinity;
        list.sort((a,b) => order(a)-order(b));
        const current = list.indexOf(active());
        const index = backward ? (current <= 0 ? list.length-1 : current-1) : (current+1)%list.length;
        if (list.length) focusControl(list[index],true);
        else hooks.setFocus(null);
    }

    // Text controls use UTF-16 offsets like the DOM. Keyboard deletion moves by
    // grapheme cluster where Intl.Segmenter is available, never half a surrogate.
    const selections = new WeakMap(), edits = new WeakMap();
    const textControl = el => el?.localName === 'textarea' || el?.localName === 'input' &&
        ['text','search','url','tel','password'].includes((el.type || 'text').toLowerCase());
    define(html,'isContentEditable',function() {
        const value = this.closest('[contenteditable]')?.getAttribute('contenteditable')?.toLowerCase();
        return value === '' || value === 'true' || value === 'plaintext-only';
    });
    const editingHost = el => !!el && (el.localName === 'input' || el.localName === 'textarea' || el.isContentEditable);
    const editable = el => (textControl(el) || el?.isContentEditable) && !el.disabled && !el.readOnly;
    const valueOf = el => textControl(el) ? el.value : el.textContent;
    // Contenteditable uses the document's real Selection. Resolve DOM boundaries
    // against the existing text nodes without rebuilding the host's subtree.
    function contentPoint(el,index) {
        let last;
        function walk(node) {
            if (isText(node)) {
                last = node;
                if (index <= node.data.length) return point(node,index);
                index -= node.data.length;
            } else for (const child of node.childNodes) {
                const found = walk(child);
                if (found) return found;
            }
        }
        return walk(el) || (last ? point(last,last.data.length) : point(el,0));
    }
    function contentOffsets(el) {
        function offset(node,i) {
            if (!node || node !== el && !el.contains(node)) return el.textContent.length;
            const before = new Range();
            before.selectNodeContents(el);
            before.setEnd(node,Math.min(i,count(node)));
            return before.toString().length;
        }
        const anchor = offset(selection.anchorNode,selection.anchorOffset);
        const focus = offset(selection.focusNode,selection.focusOffset);
        return {start:Math.min(anchor,focus),end:Math.max(anchor,focus),direction:selection.direction};
    }
    function replaceContent(el,start,end,text) {
        const a = contentPoint(el,start), b = contentPoint(el,end);
        const range = new Range();
        range.setStart(a.node,a.offset);
        range.setEnd(b.node,b.offset);
        range.deleteContents();
        if (text) {
            if (isText(a.node)) a.node.data = a.node.data.slice(0,a.offset)+text+a.node.data.slice(a.offset);
            else range.insertNode(document.createTextNode(text));
        }
        select(el,start+text.length,start+text.length);
    }
    function ranges(el) {
        if (!textControl(el) && el.isContentEditable) return contentOffsets(el);
        let range = selections.get(el);
        const length = el.value.length;
        if (!range) selections.set(el,range = {start:length,end:length,direction:'none'});
        range.start = Math.min(range.start,length);
        range.end = Math.min(range.end,length);
        return range;
    }
    function requireText(el) {
        if (!textControl(el)) throw exception('InvalidStateError','Control has no text selection');
    }
    function select(el,start,end,direction = 'none',notify = true) {
        if (!textControl(el) && el.isContentEditable) {
            const a = contentPoint(el,start), b = contentPoint(el,end);
            if (direction === 'backward') selection.setBaseAndExtent(b.node,b.offset,a.node,a.offset);
            else selection.setBaseAndExtent(a.node,a.offset,b.node,b.offset);
            return;
        }
        requireText(el);
        const length = el.value.length;
        const range = ranges(el);
        end = Math.min(end >>> 0,length);
        start = Math.min(start >>> 0,end);
        if (direction !== 'backward' && direction !== 'forward') direction = 'none';
        if (range.start === start && range.end === end && range.direction === direction) return;
        Object.assign(range,{start,end,direction});
        if (notify) controlsChanged.add(el);
        if (el.isConnected) invalidate();
    }
    function replace(el,replacement,start,end,mode) {
        requireText(el);
        const value = el.value;
        if (start > end) throw exception('IndexSizeError','Reversed replacement range');
        start = Math.min(value.length,start);
        end = Math.min(value.length,end);
        const before = {...ranges(el)};
        replacement = clean(el,replacement);
        el.value = value.slice(0,start) + replacement + value.slice(end);
        const after = start+replacement.length;
        const delta = after-end;
        if (mode === 'start') select(el,start,start);
        else if (mode === 'end') select(el,after,after);
        else if (mode === 'select') select(el,start,after);
        else {
            const a = before.start > end ? before.start+delta : before.start > start ? start : before.start;
            const b = before.end > end ? before.end+delta : before.end > start ? after : before.end;
            select(el,a,b,before.direction);
        }
    }
    function clean(el,value) {
        const text = String(value ?? '');
        return el.localName === 'input' ? text.replace(/[\r\n]/g,'') : text.replace(/\r\n?/g,'\n');
    }
    for (const ctor of [HTMLInputElement,HTMLTextAreaElement]) {
        const proto = ctor.prototype;
        const descriptor = Object.getOwnPropertyDescriptor(proto,'value');
        Object.defineProperty(proto,'value',{...descriptor,set(value) {
            const before = this.value;
            descriptor.set.call(this,textControl(this) ? clean(this,value) : value);
            if (this.value === before) return;
            selections.delete(this);
            if (this.isConnected) invalidate();
        }});
        define(proto,'readOnly',function() { return this.hasAttribute('readonly'); },
            function(value) { this.toggleAttribute('readonly',!!value); });
        define(proto,'selectionStart',function() { return textControl(this) ? ranges(this).start : null; },
            function(v) { const r = ranges(this); select(this,v,Math.max(v >>> 0,r.end),r.direction); });
        define(proto,'selectionEnd',function() { return textControl(this) ? ranges(this).end : null; },
            function(v) { const r = ranges(this); select(this,r.start,v,r.direction); });
        define(proto,'selectionDirection',function() { return textControl(this) ? ranges(this).direction : null; },
            function(v) { const r = ranges(this); select(this,r.start,r.end,v); });
        method(proto,'select',function() { if (textControl(this)) select(this,0,this.value.length); });
        method(proto,'setSelectionRange',function(start,end,direction) {
            if (arguments.length < 2) throw TypeError('Expected selection endpoints');
            select(this,start,end,direction);
        });
        method(proto,'setRangeText',function(text,start,end,mode = 'preserve') {
            if (arguments.length === 0 || arguments.length === 2) throw TypeError('Expected replacement or replacement and range');
            if (!['select','start','end','preserve'].includes(mode)) throw TypeError('Invalid selection mode');
            if (arguments.length === 1) ({start,end} = ranges(this));
            replace(this,String(text),start >>> 0,end >>> 0,mode);
        });
    }

    let composing = null, segmenter;
    function adjacent(value,index,backward) {
        if (backward && !index || !backward && index >= value.length) return index;
        if (G.Intl?.Segmenter) {
            segmenter ??= new Intl.Segmenter(undefined,{granularity:'grapheme'});
            const segment = segmenter.segment(value).containing(index-(backward ? 1 : 0));
            return segment ? segment.index+(backward ? 0 : segment.segment.length) : index;
        }
        return backward ? index - (value.slice(0,index).match(/.$/u)?.[0].length || 0)
            : index + (String.fromCodePoint(value.codePointAt(index) ?? 0).length);
    }
    function insert(el,text,type,begin,end,composed = false) {
        if (!editable(el)) return false;
        text = clean(el,text);
        const max = Number(el.getAttribute('maxlength'));
        if (textControl(el) && el.hasAttribute('maxlength') && max >= 0) {
            const remaining = Math.max(0,max-(el.value.length-end+begin));
            text = text.slice(0,remaining).replace(/[\uD800-\uDBFF]$/,'');
        }
        function dispatch(name) {
            const before = name === 'beforeinput';
            const ranges = [];
            if (before && !textControl(el)) {
                const a = contentPoint(el,begin), b = contentPoint(el,end);
                ranges.push(new StaticRange({startContainer:a.node,startOffset:a.offset,endContainer:b.node,endOffset:b.offset}));
            }
            const event = new InputEvent(name,{bubbles:true,cancelable:before && !composed,inputType:type,
                data:type.startsWith('delete') || type === 'insertLineBreak' ? null : text,
                dataTransfer:null,isComposing:composed,ranges});
            Object.assign(event,{composed:true,view:window,detail:0});
            return el.dispatchEvent(event);
        }
        if (listens('beforeinput') && !dispatch('beforeinput')) return false;
        if (active() !== el || !editable(el)) return false;
        if (textControl(el)) {
            if (!edits.has(el)) edits.set(el,el.value);
            replace(el,text,begin,end,'end');
        } else replaceContent(el,begin,end,text);
        if (listens('input')) dispatch('input');
        invalidate();
        return true;
    }
    function input(value) {
        const el = active();
        if (!editable(el) || composing) return;
        if (value === '\b') { edit('Backspace'); return; }
        const {start,end} = ranges(el);
        insert(el,value,'insertText',start,end);
    }
    function edit(key,options = {}) {
        const el = active();
        if ((!textControl(el) && !el?.isContentEditable) || el.disabled) return false;
        const {start,end,direction} = ranges(el);
        const value = valueOf(el);
        if (composing) return true;
        const ctrl = options.ctrlKey || options.metaKey;
        if (ctrl && key.toLowerCase() === 'a') { select(el,0,value.length); return true; }
        if (['ArrowLeft','ArrowRight','ArrowUp','ArrowDown','Home','End'].includes(key)) {
            const back = key === 'ArrowLeft' || key === 'Home' || key === 'ArrowUp';
            const head = direction === 'backward' ? start : end;
            const anchor = direction === 'backward' ? end : start;
            const begin = head === 0 ? 0 : value.lastIndexOf('\n',head-1)+1;
            const lineEnd = i => { const end = value.indexOf('\n',i); return end < 0 ? value.length : end; };
            let next;
            if (key === 'Home') next = ctrl ? 0 : begin;
            else if (key === 'End') next = ctrl ? value.length : lineEnd(head);
            else if (key === 'ArrowUp') next = begin < 2 ? 0 : Math.min(begin-1,value.lastIndexOf('\n',begin-2)+1+head-begin);
            else if (key === 'ArrowDown') {
                const first = lineEnd(head)+1;
                next = Math.min(lineEnd(first),first+head-begin);
            } else next = !options.shiftKey && start !== end ? back ? start : end : adjacent(value,head,back);
            if (/[\uDC00-\uDFFF]/.test(value[next] || '')) next--;
            if (!options.shiftKey) select(el,next,next);
            else select(el,Math.min(anchor,next),Math.max(anchor,next),next < anchor ? 'backward' : 'forward');
            return true;
        }
        if (!editable(el)) return false;
        if (key === 'Backspace' || key === 'Delete') {
            const back = key === 'Backspace';
            const a = back && start === end ? adjacent(value,start,true) : start;
            const b = !back && start === end ? adjacent(value,end,false) : end;
            if (a !== b) insert(el,'',back ? 'deleteContentBackward' : 'deleteContentForward',a,b);
            return true;
        }
        if (key === 'Enter' && (el.localName === 'textarea' || el.isContentEditable)) {
            insert(el,'\n','insertLineBreak',start,end);
            return true;
        }
        return false;
    }
    function composition(type,data = '') {
        const el = active();
        if (!editable(el)) return;
        data = String(data ?? '');
        if (!type.startsWith('composition')) type = 'composition' + type;
        const send = () => listens(type) && el.dispatchEvent(new CompositionEvent(type,{bubbles:true,composed:true,view:window,data}));
        if (type === 'compositionstart') {
            const {start,end} = ranges(el);
            composing = {el,start,end,before:valueOf(el).slice(start,end),data:''};
            send();
            return;
        }
        if (type !== 'compositionupdate' && type !== 'compositionend') throw TypeError('Invalid composition event');
        const state = composing;
        if (state?.el !== el) return;
        if (type === 'compositionupdate') send();
        const next = type === 'compositionend' && !data ? state.before : data;
        if (state.data !== next && insert(el,next,'insertCompositionText',state.start,state.end,true)) {
            state.end = ranges(el).end;
            state.data = next;
        }
        if (type === 'compositionend') {
            composing = null;
            send();
        }
    }
    function blur(el) {
        if (!el) return;
        if (dragSelection?.el === el) dragSelection = null;
        if (composing?.el === el) {
            const data = composing.data;
            composing = null;
            if (listens('compositionend')) el.dispatchEvent(new CompositionEvent('compositionend',{bubbles:true,composed:true,view:window,data}));
        }
        if (edits.has(el)) {
            const before = edits.get(el);
            edits.delete(el);
            if (before !== el.value && listens('change')) el.dispatchEvent(new Event('change',{bubbles:true}));
        }
        hooks.focusVisible?.(el,false);
    }
    function textWidth(style,value) {
        if (!value) return 0;
        return hooks.measure(value,style.family,style.size,style.weight,style.line,Infinity)[0];
    }
    function startSelection(el,x,y) {
        if ((!textControl(el) && !el?.isContentEditable) || el.disabled) return;
        hooks.focusVisible?.(el,true);
        const i = controlPoint(el,x,y);
        if (i === null) return;
        dragSelection = {el,anchor:i};
        select(el,i,i);
    }
    function updateSelection(x,y) {
        const {el,anchor} = dragSelection;
        if (active() !== el) { dragSelection = null; return; }
        const i = controlPoint(el,x,y);
        if (i !== null) select(el,Math.min(anchor,i),Math.max(anchor,i),i < anchor ? 'backward' : 'forward');
    }
    function controlPoint(el,x,y) {
        const box = byNode.get(el);
        if (!box || !hooks.measure) return null;
        const {s,bl,bt,pl,pt,pr,cw,entry} = box;
        const m = entry.m;
        if (m) {
            const [a,b,c,d,e,f] = m, det = a*d-b*c;
            if (Math.abs(det) < 1e-10) return null;
            const u = x-e,v = y-f;
            x = (d*u-c*v)/det;
            y = (a*v-b*u)/det;
        }
        const value = valueOf(el);
        const lines = value.split('\n');
        const line = clamp(Math.floor((y-entry.y-bt-pt)/s.line),0,lines.length-1);
        const display = str => el.type === 'password' ? '•'.repeat(Array.from(str).length) : str;
        const text = lines[line], free = cw-pl-pr-textWidth(s,display(text));
        const align = s['text-align'] === 'center' ? free/2 : ['right','end'].includes(s['text-align']) ? free : 0;
        const target = x-entry.x-bl-pl-align;
        let first = 0;
        for (let i = 0; i < line; i++) first += lines[i].length+1;
        const indices = [0];
        if (G.Intl?.Segmenter) {
            segmenter ??= new Intl.Segmenter(undefined,{granularity:'grapheme'});
            for (const part of segmenter.segment(text)) indices.push(part.index+part.segment.length);
        } else for (const part of text) indices.push(indices.at(-1)+part.length);
        let lo = 0, hi = indices.length-1;
        while (lo < hi) {
            const i = (lo+hi) >>> 1;
            const a = textWidth(s,display(text.slice(0,indices[i]))), b = textWidth(s,display(text.slice(0,indices[i+1])));
            if (target < (a+b)/2) hi = i;
            else lo = i+1;
        }
        return first+indices[lo];
    }
    function selectionPaint(el,x,y,w,h) {
        if (el !== active() || !textControl(el) || !hooks.measure) return null;
        const box = byNode.get(el);
        if (!box) return null;
        const {s,pl,pt,bl,bt,pr,pb,br,bb} = box;
        const {start,end} = ranges(el);
        const contents = el.value;
        const display = str => el.type === 'password' ? '•'.repeat(Array.from(str).length) : str;
        const lines = contents.slice(0,start).split('\n');
        const prefix = textWidth(s,display(lines.at(-1)));
        const selected = textWidth(s,display(contents.slice(start,end).split('\n')[0]));
        const available = w-pl-bl-pr-br;
        const line = display(contents.split('\n')[lines.length-1]);
        const leading = s['text-align'] === 'center' ? (available-textWidth(s,line))/2 :
            ['right','end'].includes(s['text-align']) ? available-textWidth(s,line) : 0;
        const left = x+pl+bl+clamp(leading+prefix,0,Math.max(0,available-1));
        const top = y+pt+bt+(lines.length-1)*s.line;
        const width = Math.min(Math.max(selected,1/devicePixelRatio),x+w-br-pr-left);
        const height = Math.min(s.line,y+h-pb-bb-top);
        if (width <= 0 || height <= 0) return null;
        return {x:left,y:top,w:width,h:height,color:start === end ? s['caret-color'] || s.color || '#111' : '#4088fa55'};
    }

    // One selection per page. Boundaries retain the original DOM nodes; geometry
    // uses the same text measurement callback and source nodes as the renderer.
    const nativeRange = document.createRange.bind(document);
    const isText = node => node.nodeType === 3 || node.nodeType === 4;
    const count = node => isText(node) || node.nodeType === 8 ? node.data.length : node.childNodes.length;
    function point(node,offset) {
        if (!(node instanceof Node)) throw TypeError('Expected Node');
        if (node.nodeType === 10) throw exception('InvalidNodeTypeError','DocumentType has no range boundary');
        offset >>>= 0;
        if (offset > count(node)) throw exception('IndexSizeError','Boundary outside node');
        return {node,offset};
    }
    function boundaryOf(node,after = false) {
        if (!node.parentNode) throw exception('InvalidNodeTypeError','Node has no parent');
        return point(node.parentNode,node.parentNode.childNodes.indexOf(node) + (after ? 1 : 0));
    }
    function parents(node) {
        const result = [];
        for (let el = node; el; el = el.parentNode) result.push(el);
        return result.reverse();
    }
    function compare(a,b) {
        if (a.node === b.node) return Math.sign(a.offset-b.offset);
        const first = parents(a.node), second = parents(b.node);
        if (first[0] !== second[0]) throw exception('WrongDocumentError','Different roots');
        let i = 1;
        while (first[i] && first[i] === second[i]) i++;
        const children = first[i-1].childNodes;
        if (!first[i]) return a.offset <= children.indexOf(second[i]) ? -1 : 1;
        if (!second[i]) return b.offset <= children.indexOf(first[i]) ? 1 : -1;
        return Math.sign(children.indexOf(first[i])-children.indexOf(second[i]));
    }
    function localText(range,node) {
        const n = count(node);
        const begin = range.startContainer === node ? range.startOffset : 0;
        const end = range.endContainer === node ? range.endOffset : n;
        return [Math.min(n,begin),Math.min(n,end)];
    }
    function rangeBoxes(range) {
        hooks.flush();
        const result = [];
        function walk(node) {
            if (isText(node)) {
                const box = byNode.get(node);
                if (!box) return;
                const [start,end] = localText(range,node);
                if (end < start || end === start && !range.collapsed) return;
                const k = box.w ? box.vw/box.w : 1;
                const x = textWidth(box.s,node.data.slice(0,start))*k;
                const last = textWidth(box.s,node.data.slice(0,end))*k;
                result.push(new DOMRect(box.vx+x,box.vy,Math.max(0,last-x),box.vh));
                return;
            }
            for (const child of node.childNodes) {
                if (!range.intersectsNode(child)) continue;
                const box = byNode.get(child);
                if (box && child instanceof Element && compare(range._start,boundaryOf(child)) <= 0 &&
                        compare(range._end,boundaryOf(child,true)) >= 0) result.push(rect(box));
                else walk(child);
            }
        }
        walk(range.commonAncestorContainer);
        return result;
    }
    function contents(range,remove,clone) {
        const fragment = document.createDocumentFragment();
        if (range.collapsed) return fragment;
        const jobs = [];
        function walk(node,parent) {
            if (isText(node)) {
                const [from,to] = localText(range,node);
                if (clone) parent.appendChild(document.createTextNode(node.data.slice(from,to)));
                if (remove) jobs.push(() => { node.data = node.data.slice(0,from) + node.data.slice(to); });
                return;
            }
            for (const child of node.childNodes) {
                if (!range.intersectsNode(child)) continue;
                if (compare(range._start,boundaryOf(child)) <= 0 && compare(range._end,boundaryOf(child,true)) >= 0) {
                    if (clone) parent.appendChild(child.cloneNode(true));
                    if (remove) jobs.push(() => child.remove());
                } else if (isText(child)) walk(child,parent);
                else walk(child,clone ? parent.appendChild(child.cloneNode(false)) : null);
            }
        }
        walk(range.commonAncestorContainer,fragment);
        if (remove) {
            for (const apply of jobs) apply();
            range.collapse(true);
        }
        return fragment;
    }
    class StaticRange {
        constructor({startContainer,startOffset,endContainer,endOffset}) {
            for (const node of [startContainer,endContainer]) {
                if (!(node instanceof Node)) throw TypeError('Expected Node');
                if (node.nodeType === 2 || node.nodeType === 10)
                    throw exception('InvalidNodeTypeError','Invalid static range boundary');
            }
            if (startOffset === undefined || endOffset === undefined) throw TypeError('Expected range offsets');
            Object.assign(this,{startContainer,startOffset:startOffset>>>0,endContainer,endOffset:endOffset>>>0});
            Object.freeze(this);
        }
        get collapsed() { return this.startContainer === this.endContainer && this.startOffset === this.endOffset; }
    }
    class Range {
        constructor() { this._start = this._end = point(document,0); }
        get startContainer() { return this._start.node; }
        get startOffset() { return this._start.offset; }
        get endContainer() { return this._end.node; }
        get endOffset() { return this._end.offset; }
        get collapsed() { return this.startContainer === this.endContainer && this.startOffset === this.endOffset; }
        get commonAncestorContainer() {
            const a = parents(this.startContainer), b = parents(this.endContainer);
            let i = 0;
            while (a[i+1] && a[i+1] === b[i+1]) i++;
            return a[i];
        }
        _set(start,value) {
            const other = start ? this._end : this._start;
            if (value.node.getRootNode() !== other.node.getRootNode() || (start ? compare(value,other) : compare(other,value)) > 0)
                this._start = this._end = value;
            else if (start) this._start = value;
            else this._end = value;
            if (selection._range === this) changeSelection();
        }
        setStart(node,offset) { this._set(true,point(node,offset)); }
        setEnd(node,offset) { this._set(false,point(node,offset)); }
        setStartBefore(node) { this._set(true,boundaryOf(node)); }
        setStartAfter(node) { this._set(true,boundaryOf(node,true)); }
        setEndBefore(node) { this._set(false,boundaryOf(node)); }
        setEndAfter(node) { this._set(false,boundaryOf(node,true)); }
        selectNode(node) { this.setStartBefore(node); this.setEndAfter(node); }
        selectNodeContents(node) { this.setStart(node,0); this.setEnd(node,count(node)); }
        collapse(toStart = false) { this._set(!toStart,toStart ? this._start : this._end); }
        cloneRange() {
            const range = new Range();
            range._start = this._start;
            range._end = this._end;
            return range;
        }
        compareBoundaryPoints(how,other) {
            const pair = [[this._start,other._start],[this._end,other._start],
                [this._end,other._end],[this._start,other._end]][how];
            if (!pair) throw exception('NotSupportedError','Unsupported comparison');
            return compare(...pair);
        }
        comparePoint(node,offset) {
            const value = point(node,offset);
            return compare(value,this._start) < 0 ? -1 : compare(value,this._end) > 0 ? 1 : 0;
        }
        isPointInRange(node,offset) {
            return this.startContainer.getRootNode() === node.getRootNode() && this.comparePoint(node,offset) === 0;
        }
        intersectsNode(node) {
            if (this.startContainer.getRootNode() !== node.getRootNode()) return false;
            if (!node.parentNode) return true;
            return compare(boundaryOf(node),this._end) < 0 && compare(boundaryOf(node,true),this._start) > 0;
        }
        getClientRects() { return new DOMRectList(rangeBoxes(this)); }
        getBoundingClientRect() {
            const boxes = rangeBoxes(this);
            const used = boxes.filter(r => r.width && r.height);
            if (!used.length) return boxes[0] ?? new DOMRect();
            const left = Math.min(...used.map(r => r.left)), top = Math.min(...used.map(r => r.top));
            return new DOMRect(left,top,Math.max(...used.map(r => r.right))-left,Math.max(...used.map(r => r.bottom))-top);
        }
        cloneContents() { return contents(this,false,true); }
        deleteContents() { contents(this,true,false); }
        extractContents() { return contents(this,true,true); }
        insertNode(node) {
            const start = this.startContainer;
            if (isText(start)) {
                if (!start.parentNode) throw exception('HierarchyRequestError','Detached text');
                const tail = document.createTextNode(start.data.slice(this.startOffset));
                start.data = start.data.slice(0,this.startOffset);
                start.parentNode.insertBefore(tail,start.nextSibling);
                start.parentNode.insertBefore(node,tail);
            } else start.insertBefore(node,start.childNodes[this.startOffset] ?? null);
            if (this.collapsed && node.parentNode) this.setEndAfter(node);
        }
        surroundContents(node) {
            const fragment = this.extractContents();
            node.replaceChildren(fragment);
            this.insertNode(node);
            this.selectNode(node);
        }
        createContextualFragment(markup) { return nativeRange().createContextualFragment(markup); }
        toString() {
            let text = '';
            const walk = node => {
                if (isText(node)) text += node.data.slice(...localText(this,node));
                else for (const child of node.childNodes) if (this.intersectsNode(child)) walk(child);
            };
            if (!this.collapsed) walk(this.commonAncestorContainer);
            return text;
        }
        detach() {}
    }
    for (const o of [Range,Range.prototype])
        Object.assign(o,{START_TO_START:0,START_TO_END:1,END_TO_END:2,END_TO_START:3});
    function changeSelection() {
        selectionChanged = true;
        invalidate();
    }
    class Selection {
        constructor() { this._range = null; this._backward = false; }
        get rangeCount() { return this._range ? 1 : 0; }
        get isCollapsed() { return !this._range || this._range.collapsed; }
        get type() { return !this._range ? 'None' : this.isCollapsed ? 'Caret' : 'Range'; }
        get direction() { return this.isCollapsed ? 'none' : this._backward ? 'backward' : 'forward'; }
        get anchorNode() { return !this._range ? null : this._backward ? this._range.endContainer : this._range.startContainer; }
        get focusNode() { return !this._range ? null : this._backward ? this._range.startContainer : this._range.endContainer; }
        get anchorOffset() { return !this._range ? 0 : this._backward ? this._range.endOffset : this._range.startOffset; }
        get focusOffset() { return !this._range ? 0 : this._backward ? this._range.startOffset : this._range.endOffset; }
        getRangeAt(i) {
            if (!this._range || i !== 0) throw exception('IndexSizeError','No range at requested index');
            return this._range;
        }
        _set(range,backward = false) {
            if (range && range.startContainer.getRootNode() !== document) return;
            this._range = range;
            this._backward = backward;
            changeSelection();
        }
        addRange(range) { if (!this._range) this._set(range); }
        removeRange(range) {
            if (range !== this._range) throw exception('NotFoundError','Range not selected');
            this.removeAllRanges();
        }
        removeAllRanges() { if (this._range) this._set(null); }
        empty() { this.removeAllRanges(); }
        setBaseAndExtent(anchor,a,focus,f) {
            const backward = compare(point(anchor,a),point(focus,f)) > 0;
            const range = new Range();
            range.setStart(backward ? focus : anchor,backward ? f : a);
            range.setEnd(backward ? anchor : focus,backward ? a : f);
            this._set(range,backward);
        }
        collapse(node,offset = 0) {
            if (node === null) this.removeAllRanges();
            else this.setBaseAndExtent(node,offset,node,offset);
        }
        setPosition(node,offset = 0) { this.collapse(node,offset); }
        collapseToStart() { const r = this.getRangeAt(0); this.collapse(r.startContainer,r.startOffset); }
        collapseToEnd() { const r = this.getRangeAt(0); this.collapse(r.endContainer,r.endOffset); }
        extend(node,offset = 0) {
            if (!this._range) throw exception('InvalidStateError','Empty selection');
            this.setBaseAndExtent(this.anchorNode,this.anchorOffset,node,offset);
        }
        selectAllChildren(node) { this.setBaseAndExtent(node,0,node,count(node)); }
        deleteFromDocument() { this._range?.deleteContents(); }
        containsNode(node,partial = false) {
            if (!this._range?.intersectsNode(node)) return false;
            if (partial) return true;
            return this._range.comparePoint(node,0) <= 0 && this._range.comparePoint(node,count(node)) >= 0 &&
                this._range.isPointInRange(node,0) && this._range.isPointInRange(node,count(node));
        }
        toString() { return this._range?.toString() ?? ''; }
    }
    const selection = new Selection();
    brand(Range);
    brand(StaticRange);
    brand(Selection);
    Object.assign(G,{Range,StaticRange,Selection,getSelection:() => selection});
    method(document,'createRange',() => new Range());
    method(document,'getSelection',G.getSelection);

    return {viewport,layout,visual,measure,hasObservers,deliver,matchMedia,wheel,pointer,listens,startSelection,
        tab,blur,input,edit,composition,selectionPaint,editable:editingHost};
})
