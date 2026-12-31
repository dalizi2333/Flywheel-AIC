// Embedded image resources are page-local. JS owns the lifetimes of the native
// pixel handles. Never hand the host an arbitrary URL for resolution.
((decode, makeCanvas) => hooks => {
    'use strict';
    const {css, timeline, invalidate, measure} = hooks;
    const proto = window.HTMLImageElement.prototype;
    const images = new WeakMap(), cache = new Map();
    const descriptor = {configurable:true, enumerable:true};
    const method = (name,value) => Object.defineProperty(proto,name,{...descriptor,writable:true,value});
    const isImage = el => el.tagName === 'IMG';
    const replaced = el => isImage(el) || el.tagName === 'CANVAS';
    const loaded = el => isImage(el) ? request(el).pixels : canvas(el);
    const canvas = makeCanvas({css,invalidate,source:loaded});
    let cached = 0, pending = 0;

    function resource(url) {
        if (url.length > 24 * 1024 * 1024 || !/^data:image\/(?:png|jpe?g)[;,]/i.test(url)) return null;
        const hit = cache.get(url);
        if (hit) return hit.pixels;
        const pixels = decode(url);
        if (!pixels) return null;
        const cost = 4 * pixels[0] * pixels[1] + 2 * url.length;
        const budget = 32 * 1024 * 1024;
        if (cost <= budget) {
            while (cache.size >= 128 || cached + cost > budget) {
                const first = cache.keys().next().value;
                cached -= cache.get(first).cost;
                cache.delete(first);
            }
            cache.set(url,{pixels,cost});
            cached += cost;
        }
        return pixels;
    }
    function request(el, force = false) {
        const src = el.getAttribute('src');
        const old = images.get(el);
        if (old && old.src === src && !force) return old;
        const url = src?.trim() || '';
        const pixels = url ? resource(url) : null;
        const current = {src,url,pixels,complete:!url};
        images.set(el,current);
        if (src != null) {
            pending++;
            timeline.enqueue(() => {
                pending--;
                if (images.get(el) !== current || el.getAttribute('src') !== src) return;
                current.complete = true;
                const event = new Event(pixels ? 'load' : 'error');
                event.isTrusted = true;
                el.dispatchEvent(event);
            });
        }
        return current;
    }
    function scan(root) {
        if (root.nodeType === 1 && isImage(root)) request(root);
        else for (const el of root.querySelectorAll('img[src]')) request(el);
    }
    function ready(callback) {
        if (pending) timeline.enqueue(() => ready(callback));
        else callback();
    }
    for (const name of ['setAttribute','removeAttribute']) {
        const original = proto[name];
        method(name,function(key,...args) {
            const result = original.call(this,key,...args);
            const k = String(key).toLowerCase();
            if (k === 'src') request(this,true);
            if (k === 'src' || k === 'width' || k === 'height') invalidate(this,true);
            return result;
        });
    }
    Object.defineProperties(proto,{
        src:{...descriptor,get() { return this.getAttribute('src') ?? ''; },
            set(value) { this.setAttribute('src',String(value)); }},
        currentSrc:{...descriptor,get() { return request(this).url; }},
        complete:{...descriptor,get() { return request(this).complete; }},
        naturalWidth:{...descriptor,get() { return request(this).pixels?.[0] ?? 0; }},
        naturalHeight:{...descriptor,get() { return request(this).pixels?.[1] ?? 0; }}
    });
    method('decode',function() {
        const expected = request(this);
        return Promise.resolve().then(() => {
            if (!expected.pixels || expected !== request(this))
                throw new DOMException('Image unavailable or source changed','EncodingError');
        });
    });
    function hint(el,key) {
        const value = el.getAttribute(key)?.trim();
        return value && /^(?:\d+|\d*\.\d+)%?$/.test(value) ? value : undefined;
    }
    for (const [key,index] of [['width',0],['height',1]]) {
        Object.defineProperty(proto,key,{...descriptor,get() {
            const box = this.isConnected && measure(this);
            if (box) return Math.max(0,Math.round(index ? box.ch-box.pt-box.pb : box.cw-box.pl-box.pr));
            const attr = hint(this,key);
            return attr && !attr.endsWith('%') ? Math.floor(Number(attr)) : request(this).pixels?.[index] ?? 0;
        },set(value) { this.setAttribute(key,Number(value) >>> 0); }});
    }

    // Taffy can resolve the other axis from the intrinsic ratio, including
    // percentage sizes, min/max constraints and flex or grid placement. Never
    // mutate a base style shared by selector-equivalent siblings.
    function style(el, base) {
        const s = {...base};
        const image = isImage(el);
        const w = image ? el.naturalWidth : el.width, h = image ? el.naturalHeight : el.height;
        if (image) for (const key of ['width','height']) s[key] ??= hint(el,key);
        const auto = v => !v || v === 'auto';
        if (auto(s.width) && auto(s.height)) s.width = w + 'px';
        if (w && h) {
            if (auto(s['aspect-ratio'])) s['aspect-ratio'] = w + '/' + h;
        } else if (auto(s.height)) s.height = h + 'px';
        return s;
    }

    function position(spec,em,dx,dy) {
        const terms = (spec || '50% 50%').toLowerCase().match(/calc\([^)]*\)|[^\s]+/g) || [];
        const horizontal = v => v === 'left' || v === 'right';
        const vertical = v => v === 'top' || v === 'bottom';
        const length = (v,extra) => {
            if (v === 'left' || v === 'top') return 0;
            if (v === 'right' || v === 'bottom') return extra;
            const n = css.length(v,em,extra);
            return Number.isFinite(n) ? n : extra / 2;
        };
        if (terms.length > 2) {
            let x = dx / 2, y = dy / 2;
            for (let i = 0; i < terms.length; i++) {
                const edge = terms[i];
                if (!horizontal(edge) && !vertical(edge)) continue;
                const extra = horizontal(edge) ? dx : dy;
                const delta = css.length(terms[i+1],em,extra);
                const value = Number.isFinite(delta) ? (i++,delta) : 0;
                if (horizontal(edge)) x = edge === 'left' ? value : dx - value;
                else y = edge === 'top' ? value : dy - value;
            }
            return [x,y];
        }
        let [x,y] = terms;
        if (vertical(x) || horizontal(y)) [x,y] = [y,x];
        return [length(x,dx),length(y,dy)];
    }
    function fit(s, w, h, iw, ih) {
        const mode = s['object-fit'];
        if (!['cover','contain','scale-down','none'].includes(mode)) return [0,0,w,h];
        const sx = w / iw, sy = h / ih;
        const k = mode === 'none' ? 1 : mode === 'cover' ? Math.max(sx,sy)
            : Math.min(sx,sy,mode === 'scale-down' ? 1 : Infinity);
        const [x,y] = position(s['object-position'],s.size,w-iw*k,h-ih*k);
        return [x,y,iw*k,ih*k];
    }
    function area(b,box) {
        if (box === 'border-box') return [0,0,b.w,b.h];
        if (box === 'content-box') return [b.bl+b.pl,b.bt+b.pt,b.cw-b.pl-b.pr,b.ch-b.pt-b.pb];
        return [b.bl,b.bt,b.cw,b.ch];
    }
    const nearest = s => ['pixelated','crisp-edges'].includes(s['image-rendering']);
    function background(slot,entry,clip) {
        const {node,s,m,x,y,r,n} = entry;
        const match = /^url\(\s*(['"]?)(.*?)\1\s*\)$/is.exec(s['background-image']);
        if (!match) return 0;
        const pixels = resource(match[2].trim());
        if (!pixels) return 0;
        const b = measure(node);
        const [cx,cy,w,h] = area(b,s['background-clip'] || 'border-box');
        const [ox,oy,ow,oh] = area(b,s['background-origin'] || 'padding-box');
        if (w <= 0 || h <= 0 || ow <= 0 || oh <= 0) return 0;
        const size = s['background-size'] || 'auto';
        const iw = pixels[0], ih = pixels[1];
        let sw, sh;
        if (size === 'cover' || size === 'contain') {
            const k = (size === 'cover' ? Math.max : Math.min)(ow/iw,oh/ih);
            sw = iw*k;
            sh = ih*k;
        } else {
            const [u,v] = size.match(/calc\([^)]*\)|[^\s]+/g) || [];
            sw = css.length(u,s.size,ow);
            sh = css.length(v,s.size,oh);
            if (!Number.isFinite(sw)) sw = Number.isFinite(sh) ? iw*sh/ih : iw;
            if (!Number.isFinite(sh)) sh = ih*sw/iw;
        }
        if (!(sw > 0 && sh > 0)) return 0;
        const [px,py] = position(s['background-position'] || '0% 0%',s.size,ow-sw,oh-sh);
        const [rx,ry = rx] = (s['background-repeat'] || 'repeat').split(/\s+/);
        const repeat = (rx === 'repeat' || rx === 'repeat-x' ? 1 : 0) | (ry === 'repeat' || ry === 'repeat-y' ? 2 : 0);
        const view = [ox-cx+px,oy-cy+py,sw,sh,repeat];
        __paint(slot,m,x+cx,y+cy,w,h,...clip,css.color('white',s.alpha),pixels,view,
            Math.max(0,r - Math.max(cx,cy)),n,nearest(s));
        return 1;
    }
    function svg(el,s) {
        // Stage icon sheets use <use href="#id"> with a symbol in a sibling
        // SVG. Give the isolated SVG parser only the referenced local symbols.
        const definitions = new Map();
        for (const use of el.querySelectorAll('use')) {
            const href = use.getAttribute('href') || use.getAttribute('xlink:href');
            if (!href?.startsWith('#') || definitions.has(href)) continue;
            const symbol = document.getElementById(href.slice(1));
            if (symbol?.localName === 'symbol' && !el.contains(symbol)) definitions.set(href,symbol.outerHTML);
        }
        const props = ['fill','stroke','stroke-width','stroke-linejoin','stroke-linecap','fill-opacity','stroke-opacity'];
        if (props.some(key => s[key])) {
            el = el.cloneNode(true);
            for (const key of props) if (s[key]) el.setAttribute(key,s[key]);
        }
        let xml = el.outerHTML;
        if (definitions.size) xml = xml.replace('>',() => '><defs>' + [...definitions.values()].join('') + '</defs>');
        return xml.replace(/currentColor/gi, () => s.color || '#000');
    }
    function paint(slot, entry, clip) {
        const {node,s,m,x,y,r,n} = entry;
        const vector = node.localName === 'svg';
        const pixels = vector ? null : loaded(node);
        if (!vector && !pixels) return 0;
        const b = measure(node);
        const left = b.bl + b.pl, top = b.bt + b.pt;
        const w = b.cw - b.pl - b.pr, h = b.ch - b.pt - b.pb;
        const tint = css.color('white',s.alpha);
        if (!(w > 0 && h > 0 && tint >>> 24)) return 0;
        if (vector) {
            __paint(slot,m,x+left,y+top,w,h,...clip,tint,svg(node,s));
        } else {
            const view = fit(s,w,h,pixels[0],pixels[1]);
            const radius = Math.max(0,r - Math.max(left,top));
            __paint(slot,m,x+left,y+top,w,h,...clip,tint,pixels,view,radius,n,nearest(s));
        }
        return 1;
    }
    return {replaced,style,paint,background,scan,ready};
})
