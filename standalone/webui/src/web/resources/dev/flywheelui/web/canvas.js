(createSurface => hooks => {
    'use strict';
    const {css, invalidate, source} = hooks;
    const proto = window.HTMLCanvasElement.prototype;
    const contexts = new WeakMap(), owners = new WeakMap();
    const token = Symbol('CanvasRenderingContext2D');
    const descriptor = {enumerable:true, configurable:true};
    const method = (name,value) => Object.defineProperty(proto,name,{...descriptor,writable:true,value});
    const composite = new Map([['copy',2],['source-over',3],['destination-over',4],['source-in',5],
        ['destination-in',6],['source-out',7],['destination-out',8],['source-atop',10],['destination-atop',11],['xor',12]]);
    const caps = ['butt','round','square'], joins = ['miter','round','bevel'];
    const error = (name,message) => new DOMException(message,name);
    const finite = args => args.every(Number.isFinite);
    const validSize = (w,h) => w > 0 && h > 0 && w <= 8192 && h <= 8192 && w*h <= 16777216;
    const gradients = new WeakMap();

    class CanvasGradient {
        constructor(secret,coords) {
            if (secret !== token) throw TypeError('Illegal constructor');
            if (!finite(coords) || coords.some(v => Math.abs(v) > 1e20)) throw error('NotSupportedError','Invalid gradient');
            if (coords.length === 6 && (coords[2] < 0 || coords[5] < 0)) throw error('IndexSizeError','Negative radius');
            gradients.set(this,[coords,[]]);
        }
        addColorStop(offset,value) {
            if (!(offset >= 0 && offset <= 1)) throw error('IndexSizeError','Invalid color stop');
            const color = String(value);
            if (!css.isColor(color)) throw error('SyntaxError','Invalid color');
            gradients.get(this)[1].push([+offset,css.color(color)]);
        }
    }
    class ImageData {
        constructor(data,width,height) {
            const supplied = data instanceof Uint8ClampedArray;
            if (!supplied) {
                height = width;
                width = data;
            }
            width = Number(width) >>> 0;
            const h = supplied && height === undefined ? data.length / (width * 4) : Number(height) >>> 0;
            if (!validSize(width,h) || !Number.isInteger(h) || supplied && data.length !== 4*width*h)
                throw error('IndexSizeError','Invalid ImageData dimensions');
            Object.defineProperties(this,{
                width:{value:width,enumerable:true},height:{value:h,enumerable:true},
                data:{value:supplied ? data : new Uint8ClampedArray(4*width*h),enumerable:true},
                colorSpace:{value:'srgb',enumerable:true}
            });
        }
    }

    function dimension(el, name, fallback) {
        const attr = el.getAttribute(name);
        return attr && /^\s*\d+\s*$/.test(attr) && +attr <= 0x7fffffff ? +attr : fallback;
    }
    function reset(el,ctx) {
        const width = el.width, height = el.height;
        const surface = createSurface(width,height);
        owners.set(ctx,{el,width,height,surface,painted:false,stack:[],style:{
            fillStyle:'#000000', strokeStyle:'#000000', globalAlpha:1, globalCompositeOperation:'source-over',
            imageSmoothingEnabled:true, lineCap:'butt', lineJoin:'miter', lineWidth:1, miterLimit:10,
            lineDashOffset:0, dash:[], font:'10px sans-serif', textAlign:'start', textBaseline:'alphabetic'
        }});
    }
    function state(ctx) {
        const current = owners.get(ctx);
        if (!current) throw TypeError('Not a CanvasRenderingContext2D');
        const {el,width,height} = current;
        if (el.width === width && el.height === height) return current;
        reset(el,ctx);
        return owners.get(ctx);
    }
    for (const [name,fallback] of [['width',300],['height',150]]) {
        Object.defineProperty(proto,name,{...descriptor,get() { return dimension(this,name,fallback); },
            set(value) { this.setAttribute(name,Number(value) >>> 0); }});
    }
    for (const name of ['setAttribute','removeAttribute']) {
        const original = proto[name];
        method(name,function(key,...args) {
            const result = original.call(this,key,...args);
            if (/^(width|height)$/i.test(key)) {
                if (contexts.has(this)) reset(this,contexts.get(this));
                invalidate(this,true);
            }
            return result;
        });
    }
    function stroke(s) {
        return [s.lineWidth,caps.indexOf(s.lineCap),joins.indexOf(s.lineJoin),s.miterLimit,s.dash,s.lineDashOffset];
    }
    const fontPattern = /^(.*?)\b(\d*\.?\d+)(px|pt|em|rem)(?:\/\S+)?\s+(.+)$/i;
    function font(style) {
        const [,flags,size,unit,list] = fontPattern.exec(style.font);
        const px = +size * ({px:1,pt:4/3,em:16,rem:16})[unit.toLowerCase()];
        const name = list.split(',')[0].trim().replace(/['"]/g,'');
        const family = ({'sans-serif':'SansSerif',serif:'Serif',monospace:'Monospaced'})[name] || name;
        return [family,px,Number(/bold|[6-9]00/i.test(flags)) + 2*Number(/italic|oblique/i.test(flags)),
            style.textAlign,style.textBaseline];
    }
    function paint(ctx,op,args) {
        const data = state(ctx), {el,surface,style} = data;
        if (!surface) return;
        const line = op.startsWith('stroke');
        const brush = line ? style.strokeStyle : style.fillStyle;
        const color = op === 'drawImage' || op === 'clearRect' ? 0 : gradients.get(brush) ?? css.color(brush);
        surface(op,composite.get(style.globalCompositeOperation),style.globalAlpha,color,line ? stroke(style) : null,...args);
        data.painted = true;
        invalidate(el,false);
    }
    function text(ctx,op,value,x,y,max = Infinity) {
        if (Number.isFinite(+x) && Number.isFinite(+y) && +max > 0)
            paint(ctx,op,[font(state(ctx).style),String(value),+x,+y,+max]);
    }
    class CanvasRenderingContext2D {
        constructor(secret) {
            if (secret !== token) throw TypeError('Illegal constructor');
        }
        get canvas() { return state(this).el; }
        save() {
            const {style,stack,surface} = state(this);
            stack.push({...style});
            surface?.('save');
        }
        restore() {
            const data = state(this);
            if (data.stack.length) {
                data.style = data.stack.pop();
                data.surface?.('restore');
            }
        }
        reset() { this.canvas.width = this.canvas.width; }
        resetTransform() { state(this).surface?.('identity'); }
        getTransform() {
            const m = state(this).surface?.('matrix') ?? [1,0,0,1,0,0];
            const a=m[0], b=m[1], c=m[2], d=m[3], e=m[4], f=m[5];
            return {a,b,c,d,e,f,m11:a,m12:b,m21:c,m22:d,m41:e,m42:f,is2D:true,
                isIdentity:a===1 && d===1 && !b && !c && !e && !f};
        }
        transform(...values) {
            values = values.map(Number);
            if (values.length === 6 && values.every(Number.isFinite)) state(this).surface?.('transform',...values);
        }
        setTransform(a,b,c,d,e,f) {
            if (a == null || typeof a === 'object') ({a=1,b=0,c=0,d=1,e=0,f=0} = a ?? {});
            this.resetTransform();
            this.transform(a,b,c,d,e,f);
        }
        translate(x,y) { this.transform(1,0,0,1,x,y); }
        scale(x,y) { this.transform(x,0,0,y,0,0); }
        rotate(r) { this.transform(Math.cos(r),Math.sin(r),-Math.sin(r),Math.cos(r),0,0); }
        beginPath() { state(this).surface?.('beginPath'); }
        closePath() { state(this).surface?.('closePath'); }
        arc(x,y,r,a,b,ccw = false) { this.ellipse(x,y,r,r,0,a,b,ccw); }
        ellipse(x,y,rx,ry,rotation,a,b,ccw = false) {
            if (!finite([+x,+y,+rx,+ry,+rotation,+a,+b])) return;
            if (rx < 0 || ry < 0) throw error('IndexSizeError','Negative radius');
            const turn = 2*Math.PI, delta = b-a;
            const sweep = ccw ? (delta <= -turn ? -turn : (delta%turn - turn)%turn)
                : (delta >= turn ? turn : (delta%turn + turn)%turn);
            state(this).surface?.('ellipse',+x,+y,+rx,+ry,+rotation,+a,sweep);
        }
        roundRect(x,y,w,h,radii = 0) {
            let r = Array.isArray(radii) ? radii.map(Number) : [Number(radii)];
            if (r.length < 1 || r.length > 4 || r.some(v => v < 0)) throw RangeError('Invalid corner radii');
            if (!finite([x=+x,y=+y,w=+w,h=+h,...r])) return;
            let [a,b=a,c=a,d=b] = r;
            if (w < 0) { x += w; w = -w; [a,b,c,d] = [b,a,d,c]; }
            if (h < 0) { y += h; h = -h; [a,b,c,d] = [d,c,b,a]; }
            const k = Math.min(1, w/(a+b) || 1, h/(b+c) || 1, w/(c+d) || 1, h/(d+a) || 1);
            this.moveTo(x+a*k,y);
            this.arcTo(x+w,y,x+w,y+h,b*k);
            this.arcTo(x+w,y+h,x,y+h,c*k);
            this.arcTo(x,y+h,x,y,d*k);
            this.arcTo(x,y,x+w,y,a*k);
            this.closePath();
            this.moveTo(x,y);
        }
        fill(rule) { paint(this,'fill',[rule === 'evenodd']); }
        stroke() { paint(this,'stroke',[]); }
        clip(rule) { state(this).surface?.('clip',rule === 'evenodd'); }
        isPointInPath(x,y,rule) { return !!state(this).surface?.('isPointInPath',+x,+y,rule === 'evenodd'); }
        isPointInStroke(x,y) {
            const {surface,style} = state(this);
            return !!surface?.('isPointInStroke',+x,+y,stroke(style));
        }
        setLineDash(input) {
            const values = Array.from(input,Number);
            if (values.every(n => Number.isFinite(n) && n >= 0))
                state(this).style.dash = values.length % 2 ? values.concat(values) : values;
        }
        getLineDash() { return state(this).style.dash.slice(); }
        createLinearGradient(x,y,u,v) { return new CanvasGradient(token,[+x,+y,+u,+v]); }
        createRadialGradient(x,y,r,u,v,q) { return new CanvasGradient(token,[+x,+y,+r,+u,+v,+q]); }
        fillText(value,x,y,max) { text(this,'fillText',value,x,y,max); }
        strokeText(value,x,y,max) { text(this,'strokeText',value,x,y,max); }
        measureText(value) {
            const {surface,style} = state(this);
            const v = surface?.('measureText',font(style),String(value)) ?? [0,0,0,0,0,0,0];
            return {width:v[0],actualBoundingBoxLeft:v[1],actualBoundingBoxRight:v[2],actualBoundingBoxAscent:v[3],
                actualBoundingBoxDescent:v[4],fontBoundingBoxAscent:v[5],fontBoundingBoxDescent:v[6]};
        }
        drawImage(el,...args) {
            if (!(el instanceof HTMLImageElement || el instanceof HTMLCanvasElement) || ![2,4,8].includes(args.length))
                throw TypeError('Expected an image or a canvas and 2, 4 or 8 coordinates');
            const pixels = source(el);
            if (!pixels) {
                if (el instanceof HTMLImageElement && el.complete)
                    throw error('InvalidStateError','Image unavailable');
                return;
            }
            if (args.length === 2) args.push(pixels[0],pixels[1]);
            if (args.length === 4) args.unshift(0,0,pixels[0],pixels[1]);
            const rect = args.map(Number);
            if (!finite(rect)) return;
            for (const i of [2,3,6,7]) {
                if (rect[i] === 0) return;
                if (rect[i] < 0) {
                    rect[i-2] += rect[i];
                    rect[i] = -rect[i];
                }
            }
            paint(this,'drawImage',[pixels,...rect,this.imageSmoothingEnabled]);
        }
        createImageData(w,h) {
            if (w instanceof ImageData) return new ImageData(w.width,w.height);
            return new ImageData(Math.abs(w|0),Math.abs(h|0));
        }
        getImageData(x,y,w,h) {
            x |= 0; y |= 0; w |= 0; h |= 0;
            const image = this.createImageData(w,h);
            state(this).surface?.('getImageData',image.data.buffer,0,image.width,image.height,
                x + Math.min(w,0) | 0,y + Math.min(h,0) | 0);
            return image;
        }
        putImageData(image,x,y,...dirty) {
            if (!(image instanceof ImageData)) throw TypeError('Expected ImageData');
            const {data,width,height} = image;
            const [dx,dy,dw,dh] = dirty.length ? dirty.map(v => v|0) : [0,0,width,height];
            if (dirty.length && dirty.length !== 4) throw TypeError('Expected a dirty rectangle');
            if (!data.byteLength) throw error('InvalidStateError','Detached image buffer');
            const left = Math.max(0,dx+Math.min(dw,0)), right = Math.min(width,dx+Math.max(dw,0));
            const top = Math.max(0,dy+Math.min(dh,0)), bottom = Math.min(height,dy+Math.max(dh,0));
            if (left >= right || top >= bottom) return;
            const target = state(this);
            if (!target.surface) return;
            target.surface('putImageData',data.buffer,data.byteOffset,width,height,x|0,y|0,left,top,right,bottom);
            target.painted = true;
            invalidate(target.el,false);
        }
    }
    for (const [name,count] of Object.entries({moveTo:2,lineTo:2,arcTo:5,rect:4,quadraticCurveTo:4,bezierCurveTo:6,
            clearRect:4,fillRect:4,strokeRect:4})) {
        Object.defineProperty(CanvasRenderingContext2D.prototype,name,{...descriptor,writable:true,value(...args) {
            const points = args.slice(0,count).map(Number);
            if (points.length < count || !finite(points)) return;
            if (name === 'arcTo' && points[4] < 0) throw error('IndexSizeError','Negative radius');
            if (name.endsWith('Rect')) paint(this,name,points);
            else state(this).surface?.(name,...points);
        }});
    }
    const property = (key,valid,convert = String) => Object.defineProperty(CanvasRenderingContext2D.prototype,key,
        {...descriptor,get() { return state(this).style[key]; },set(value) {
            const next = convert(value);
            if (valid(next)) state(this).style[key] = next;
        }});
    property('globalAlpha',v => v >= 0 && v <= 1,Number);
    property('globalCompositeOperation',v => composite.has(v));
    property('imageSmoothingEnabled',() => true,Boolean);
    for (const key of ['fillStyle','strokeStyle']) property(key,v => gradients.has(v) || css.isColor(v),
        value => gradients.has(value) ? value : String(value));
    for (const key of ['lineWidth','miterLimit']) property(key,v => v > 0 && v < 1e20,Number);
    property('lineDashOffset',Number.isFinite,Number);
    property('lineJoin',v => joins.includes(v));
    property('lineCap',v => caps.includes(v));
    property('font',v => fontPattern.test(v) && +fontPattern.exec(v)[2] > 0);
    property('textAlign',v => ['start','end','left','right','center'].includes(v));
    property('textBaseline',v => ['top','hanging','middle','alphabetic','ideographic','bottom'].includes(v));
    Object.assign(globalThis,{CanvasRenderingContext2D,CanvasGradient,ImageData,HTMLCanvasElement:window.HTMLCanvasElement});
    method('getContext',function(type) {
        if (type !== '2d') return null;
        if (!contexts.has(this)) {
            const ctx = new CanvasRenderingContext2D(token);
            reset(this,ctx);
            contexts.set(this,ctx);
        }
        return contexts.get(this);
    });
    method('toDataURL',function(type,quality) {
        const {surface} = state(this.getContext('2d'));
        if (!surface) return 'data:,';
        return surface('encode',String(type).toLowerCase() === 'image/jpeg',
            Number.isFinite(quality) && quality >= 0 && quality <= 1 ? quality : .92);
    });
    return el => {
        if (!contexts.has(el)) return null;
        const data = state(contexts.get(el));
        return data.painted ? data.surface?.('snapshot') : null;
    };
})
