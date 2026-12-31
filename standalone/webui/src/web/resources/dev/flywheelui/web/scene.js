// Retain one entry per rendered DOM node and one slot range per entry. Geometry
// remains in logical CSS pixels. Rebuild when the selector or tree dependency is
// non-local, otherwise replace only the affected slots.
(({ css, timeline, images, getApi, refreshPseudos }) => {
    const measurements = new Map();
    const edits = new Map();
    const changedText = new Set();
    let order = null, tree = [], rows = [], indices = new WeakMap(), sheets, boxes, offsets, htmlStyle;
    let width = 960, height = 540, scale = 1;
    let rebuild = true, announced = false, hitDirty = false, resolving = false;
    let observer;
    const isInput = node => node?.tagName === 'INPUT' || node?.tagName === 'TEXTAREA';
    const isSvg = node => node.localName === 'svg';

    function announce(affectsHit = true) {
        hitDirty ||= affectsHit;
        if (!announced) {
            announced = true;
            __invalidate();
        }
    }
    function invalidate(node, scope = 1, affectsHit = true) {
        if (!node || !indices.has(node) || scope === 3) rebuild = true;
        else if (scope > 0) edits.set(node, Math.max(scope, edits.get(node) || 0));
        announce(affectsHit);
    }
    function attribute(node, name, synthetic = false) {
        if (rebuild || !sheets) return invalidate();
        const scope = Math.max(name === 'inert' ? 2 : 0, css.affected(node,name,sheets));
        if (node === document.documentElement) {
            if (scope === 3) return invalidate();
            if (scope) {
                const next = css.style(node,null,sheets);
                if (scope > 1 || next !== htmlStyle) {
                    htmlStyle = next;
                    invalidate(document.body,2);
                }
            }
            return;
        }
        if (!indices.has(node)) {
            if (!node.isConnected) return;
            const svg = node.closest?.('svg');
            return svg ? invalidate(svg) : invalidate();
        }
        if (name === 'hidden' || isInput(node) && (name === 'value' || name === 'placeholder' || name === 'type')) return invalidate();
        if (scope || isSvg(node) || isInput(node) || images.replaced(node) && ['src','width','height'].includes(name))
            invalidate(node,scope || 1,!synthetic || sheets.hitStates.has(name));
    }
    function mutations(records) {
        for (const record of records) {
            if (rebuild) { announce(); return; }
            if (record.type === 'attributes') {
                attribute(record.target, record.attributeName);
                continue;
            }
            // LinkeDOM reports the observer root as childList.target. Recover the
            // old parent from retained identity, even for detached Vue text nodes.
            const removed = record.removedNodes?.[0];
            const source = removed || record.addedNodes?.[0] || record.target;
            const old = tree[indices.get(source)];
            const parent = old ? tree[old.parent]?.node : source.parentElement;
            const i = indices.get(parent);
            if (i != null && source.nodeType === 3 && tree[i].end === i + 2 && tree[i + 1].text &&
                    parent.childNodes.length === 1 && parent.firstChild.nodeType === 3) {
                changedText.add(i + 1);
                announce();
            } else {
                invalidate();
            }
        }
    }
    observer = new MutationObserver(mutations);
    observer.observe(document, {childList:true, subtree:true, attributes:true, characterData:true});

    function textValue(source, s) {
        const raw = source.textContent;
        return s['white-space']?.startsWith('pre') ? raw : raw.replace(/\s+/g, ' ').trim();
    }
    function textStyle(entry, maxWidth) {
        const s = entry.s;
        return [entry.text, s.family, s.size, s.weight, s.line,
            entry.singleLine || ['nowrap','pre'].includes(s['white-space']) ? Infinity : Math.max(1, maxWidth)];
    }
    function measure(entry, maxWidth) {
        const args = textStyle(entry, maxWidth);
        const key = JSON.stringify(args);
        let pair = measurements.get(key);
        if (!pair) {
            if (measurements.size >= 512) measurements.clear();
            const size = __measure(...args);
            measurements.set(key, pair = [size[0], size[1]]);
        }
        return pair;
    }
    function remeasure(entry) {
        // Replaying every request made by Taffy is safe even for wrapping text.
        // Identical answers imply identical layout decisions for an unchanged tree.
        if (entry.requests) for (const [limit, prior] of entry.requests) {
            const current = measure(entry, limit);
            if (prior[0] !== current[0] || prior[1] !== current[1]) return true;
        }
        return false;
    }
    function computeGeometry() {
        for (const entry of tree) if (entry.requests) entry.requests.clear();
        const measureLeaf = (index, knownW, knownH, availableW) => {
            const limit = Number.isFinite(knownW) ? knownW : availableW;
            const entry = tree[index];
            const pair = measure(entry, limit);
            (entry.requests ??= new Map()).set(limit, pair);
            return pair;
        };
        if (!tree.length) return 0;
        boxes = layoutTree(rows, width, height, measureLeaf);
        // A parent's own calc() can change the containing block of a percentage.
        // Bound convergence on cyclic or intrinsic-size dependencies.
        const resolved = rows.slice();
        let passes = 1;
        while (passes < 4 && css.resolveRows(resolved, tree, boxes)) {
            boxes = layoutTree(resolved, width, height, measureLeaf);
            passes++;
        }
        if (boxes.gridTracks) for (const [index,tracks] of boxes.gridTracks) tree[index].gridTracks = tracks;
        return passes;
    }

    function style(node, parent) {
        const base = css.style(node, parent, sheets);
        const current = timeline.style(node, base, parent, sheets);
        return images.replaced(node) ? images.style(node,current) : current;
    }
    function visit(source, parent, inherited, preserve = false) {
        if (tree.length >= 16384) throw Error('Page exceeds 16384 layout nodes');
        const index = tree.length;
        if (source.nodeType === 3) {
            const text = preserve ? source.textContent : textValue(source, inherited);
            if (!text) return;
            indices.set(source, index);
            tree.push({parent, source, text, s:inherited, end:index+1,
                singleLine:preserve && tree[parent].node.tagName === 'INPUT'});
            rows.push(css.row(parent, inherited, true));
            return;
        }
        if (source.nodeType !== 1) return;
        const s = style(source, inherited);
        if (s.display === 'none') return;
        indices.set(source, index);
        const entry = {parent, node:source, s};
        tree.push(entry);
        rows.push(css.row(parent, s, false));
        if (isInput(source)) {
            let value = source.value || source.placeholder;
            if (source.type === 'password' && source.value) value = '•'.repeat(Array.from(source.value).length);
            if (value) visit(document.createTextNode(value), index, s, true);
        } else if (!isSvg(source) && !images.replaced(source)) {
            for (const child of source.childNodes) visit(child, index, s);
        }
        entry.end = tree.length;
    }
    function sameFields(a,b) {
        if (a === b) return true;
        if (!css.sameExpressions(a,b)) return false;
        for (let i = 0; i < 32; i++) if (!Object.is(a[i], b[i])) return false;
        return true;
    }

    const positioned = s => s.position && s.position !== 'static';
    const level = s => /^[+-]?\d+$/.test(s['z-index']) ? Number(s['z-index']) : null;
    function isolates(s) {
        return s.position === 'fixed' || s.position === 'sticky' || s.isolation === 'isolate' ||
            s.opacity != null && parseFloat(s.opacity) < (String(s.opacity).endsWith('%') ? 100 : 1) ||
            ['transform','translate','rotate','scale','filter'].some(k => s[k] && s[k] !== 'none');
    }
    // Build separate paint order only for trees using explicit z-index. Geometry
    // and observer records remain in DOM order. Auto-positioned parents let a
    // numbered descendant participate in the nearest enclosing stacking context.
    function stacking() {
        const hadOrder = order != null;
        order = null;
        if (!tree.some(e => e.node && level(e.s) != null)) {
            if (hadOrder) for (const entry of tree) delete entry.slot;
            return;
        }
        const context = (i,z) => ({i,z,base:[],before:[],after:[]});
        const root = context(0,0);
        const contexts = [root], groups = [root.base];
        for (let i = 1; i < tree.length; i++) {
            const {parent, node, s} = tree[i];
            const owner = contexts[parent];
            const z = node && (positioned(s) || /(?:flex|grid)$/.test(tree[parent].s.display)) ? level(s) : null;
            if (node && (z != null || isolates(s))) {
                const child = context(i,z ?? 0);
                (child.z < 0 ? owner.before : owner.after).push(child);
                contexts[i] = child;
                groups[i] = child.base;
            } else {
                contexts[i] = owner;
                if (node && positioned(s)) {
                    const child = context(i,0);
                    owner.after.push(child);
                    groups[i] = child.base;
                } else {
                    groups[i] = groups[parent];
                    groups[i].push(i);
                }
            }
        }
        order = [];
        const compare = (a,b) => a.z - b.z || a.i - b.i;
        function flatten(group) {
            order.push(group.i);
            for (const child of group.before.sort(compare)) flatten(child);
            for (const i of group.base) order.push(i);
            for (const child of group.after.sort(compare)) flatten(child);
        }
        flatten(root);
        for (let i = 0; i < order.length; i++) tree[order[i]].slot = i;
    }

    function partial() {
        let reflow = false, reorder = false;
        const dirty = new Set(), roots = [];
        for (const [el, scope] of edits) {
            const i = indices.get(el);
            if (i == null) return null;
            roots.push([i,scope]);
        }
        roots.sort((a,b) => a[0]-b[0]);
        let last = -1;
        for (const [i, scope] of roots) {
            if (i < last) continue;
            const root = tree[i];
            let end = scope === 2 ? root.end : i+1;
            for (let j = i; j < end; j++) {
                const entry = tree[j], {node, parent, s:old} = entry;
                const inherited = parent < 0 ? htmlStyle : tree[parent].s;
                const next = node ? style(node, inherited) : inherited;
                if (node && next.display === 'none') return null;
                dirty.add(j);
                entry.s = next;
                if (next === old) continue;
                if (!node) {
                    if (next['white-space'] !== old['white-space']) return null;
                    if (old.size !== next.size || old.line !== next.line || old.family !== next.family ||
                            old.weight !== next.weight) reflow ||= remeasure(entry);
                    continue;
                }
                reorder ||= old['z-index'] !== next['z-index'] || order != null &&
                    (isolates(old) !== isolates(next) || old.position !== next.position || old.display !== next.display);
                const row = css.row(parent,next,false);
                reflow ||= !sameFields(rows[j],row) || old.overflow !== next.overflow ||
                    old['overflow-x'] !== next['overflow-x'] || old['overflow-y'] !== next['overflow-y'] ||
                    old.position !== next.position;
                rows[j] = row;
                if (j === i && root.end > end && (!css.inheritsChanged || css.inheritsChanged(old,next) ||
                        old.alpha !== next.alpha || old.transform !== next.transform ||
                        old.translate !== next.translate || old.rotate !== next.rotate || old.scale !== next.scale ||
                        old['transform-origin'] !== next['transform-origin'] ||
                        old.overflow !== next.overflow || old['overflow-x'] !== next['overflow-x'] ||
                        old['overflow-y'] !== next['overflow-y'])) end = root.end;
            }
            last = end;
        }
        for (const i of changedText) {
            const entry = tree[i], parent = tree[entry.parent].node;
            const source = parent.firstChild;
            if (parent.childNodes.length !== 1 || source?.nodeType !== 3) return null;
            const value = textValue(source, entry.s);
            if (!value) return null;
            indices.delete(entry.source);
            indices.set(source,i);
            entry.source = source;
            if (entry.text === value) continue;
            entry.text = value;
            reflow ||= remeasure(entry);
            dirty.add(i);
        }
        return {dirty, reflow, reorder};
    }

    function affine(s,x,y,w,h,ancestor) {
        if (!s.transform && !s.translate && !s.rotate && !s.scale) return ancestor;
        const local = timeline.matrix(s,x,y,w,h);
        if (!local || local[0] === 1 && local[1] === 0 && local[2] === 0 && local[3] === 1 &&
            local[4] === 0 && local[5] === 0) return ancestor;
        return ancestor ? timeline.multiply(ancestor, local) : local;
    }
    function bounds(x,y,w,h,m) {
        if (!m) return [x,y,x+w,y+h];
        const [a,b,c,d,e,f] = m, x0 = a*x+c*y+e, y0 = b*x+d*y+f;
        return [x0+Math.min(0,a*w)+Math.min(0,c*h),y0+Math.min(0,b*w)+Math.min(0,d*h),
            x0+Math.max(0,a*w)+Math.max(0,c*h),y0+Math.max(0,b*w)+Math.max(0,d*h)];
    }
    const clips = v => ['hidden','clip','auto','scroll'].includes(v);
    const sides = ['top','right','bottom','left'];
    function paintBorder(index,entry,clip) {
        const {s,x,y,w,h,m,r,n} = entry;
        if (!css.border) return 0;
        const widths = sides.map(side => css.border(s,side));
        if (!widths.some(v => v > 0)) return 0;
        const colors = sides.map(side => css.color(s['border-'+side+'-color'] || s.color, s.alpha));
        if (widths.every(v => v === widths[0]) && colors.every(v => v === colors[0])) {
            __paint(index,m,x,y,w,h,...clip,colors[0],r,n,widths[0]);
            return 1;
        }
        let count = 0;
        const [t,rt,b,l] = widths;
        const rects = [[x,y,w,t],[x+w-rt,y+t,rt,h-t-b],[x,y+h-b,w,b],[x,y+t,l,h-t-b]];
        for (let i = 0; i < 4; i++) {
            const rect = rects[i];
            if (rect[2] > 0 && rect[3] > 0 && colors[i] >>> 24)
                __paint(index + count++,m,...rect,...clip,colors[i],0,2);
        }
        return count;
    }
    function render(i, viewport, api) {
        const entry = tree[i], {node, parent, s} = entry;
        const p = tree[parent], fixed = node && s.position === 'fixed' && !p?.container;
        const clip = p && !fixed ? p.clip : viewport;
        entry.container = !!(p?.container || node && ((s.transform && s.transform !== 'none') ||
            (s.filter && s.filter !== 'none') || /(?:paint|layout|strict|content)/.test(s.contain)));
        const x = boxes[i*4] - (offsets?.[i*2] || 0);
        const y = boxes[i*4+1] - (offsets?.[i*2+1] || 0);
        const w = boxes[i*4+2], h = boxes[i*4+3];
        const parentMatrix = fixed ? null : p?.m || null;
        const m = node ? affine(s,x,y,w,h,parentMatrix) : parentMatrix;
        const rect = bounds(x,y,w,h,m);
        const [l,t,right,bottom] = rect;
        const cx = node && clips(s['overflow-x'] || s.overflow);
        const cy = node && clips(s['overflow-y'] || s.overflow);
        entry.clip = cx || cy ? [
            cx ? Math.max(l+css.border(s,'left'),clip[0]) : clip[0],
            cy ? Math.max(t+css.border(s,'top'),clip[1]) : clip[1],
            cx ? Math.min(right-css.border(s,'right'),clip[2]) : clip[2],
            cy ? Math.min(bottom-css.border(s,'bottom'),clip[3]) : clip[3]
        ] : clip;
        entry.x = x; entry.y = y; entry.w = w; entry.h = h; entry.m = m; entry.outerClip = clip;
        api.visual(i,l,t,right-l,bottom-t,clip);
        const start = (entry.slot ?? i) * 8;
        let count = 0;
        entry.inert = !!(p ? p.inert : document.documentElement.hasAttribute('inert')) || !!node?.hasAttribute('inert');
        entry.hit = false;
        if (s.visibility !== 'hidden' && w > 0 && h > 0 && l < clip[2] && t < clip[3] &&
                right > clip[0] && bottom > clip[1]) {
            if (entry.text) {
                const color = css.color(s.color || '#000', s.alpha);
                if (color >>> 24) __paint(start + count++,m,x,y,w,h,...clip,color,...textStyle(entry,w),s['text-align'] || 'left');
            } else {
                const [r,n] = css.corner(s,w,h);
                entry.r = r; entry.n = n;
                entry.hit = !entry.inert && s['pointer-events'] !== 'none';
                if (s['box-shadow'] && s['box-shadow'] !== 'none') count += css.shadow(entry,start+count,clip,r);
                const bg = css.color(s['background-color'], s.alpha);
                if (bg >>> 24) __paint(start + count++,m,x,y,w,h,...clip,bg,r,n);
                if (s['background-image'] && s['background-image'] !== 'none')
                    count += images.background(start+count,entry,clip) || css.gradient(entry,start+count,clip,r);
                if (isSvg(node) || images.replaced(node)) {
                    count += images.paint(start+count,entry,clip);
                } else if (isInput(node)) {
                    const marker = api.selectionPaint?.(node,x,y,w,h);
                    if (marker) __paint(start + count++,m,marker.x,marker.y,marker.w,marker.h,...clip,
                        css.color(marker.color,s.alpha),0,2);
                }
                count += paintBorder(start + count,entry,clip);
            }
        }
        for (let j = count; j < entry.count; j++) __paint(start + j);
        entry.count = count;
    }

    function contains(entry, px, py) {
        if (!entry.hit) return false;
        const {x,y,w,h,r,n,m,outerClip:clip} = entry;
        if (px < clip[0] || py < clip[1] || px >= clip[2] || py >= clip[3]) return false;
        if (m) {
            const [a,b,c,d,e,f] = m, det = a*d-b*c;
            if (Math.abs(det) < 1e-12) return false;
            const u = px-e, v = py-f;
            px = (d*u-c*v)/det;
            py = (a*v-b*u)/det;
        }
        if (px < x || py < y || px >= x+w || py >= y+h) return false;
        if (r > 0) {
            const dx = Math.max(0, r - Math.min(px-x, x+w-px));
            const dy = Math.max(0, r - Math.min(py-y, y+h-py));
            if ((dx/r)**n + (dy/r)**n > 1) return false;
        }
        return entry.node.isConnected;
    }
    function hit(px,py,all=false) {
        // The next input can arrive before draw(), including two clicks in
        // one worker batch. Refresh geometry and hit flags without delivering
        // observers or presenting an intermediate frame.
        if (hitDirty) flush();
        const matches = all ? [] : null;
        for (let i = tree.length - 1; i >= 0; i--) {
            const entry = tree[order ? order[i] : i];
            if (!contains(entry,px,py)) continue;
            if (!all) return entry.node;
            matches.push(entry.node);
        }
        return matches;
    }

    function flush() {
        if (resolving) return;
        mutations(observer.takeRecords());
        if (rebuild || edits.size || changedText.size) resolve(false);
    }

    function resolve(deliver) {
        const api = getApi();
        resolving = true;
        try {
            if (__profile) __profile(0);
            const patch = rebuild ? null : partial();
            if (!patch) {
                tree = []; rows = []; indices = new WeakMap();
                sheets = css.rules();
                refreshPseudos();
                htmlStyle = css.style(document.documentElement,null,sheets);
                if (document.body) visit(document.body,-1,htmlStyle);
            }
            if (!patch || patch.reorder) {
                stacking();
                __reset(tree.length);
            }
            const reflow = !patch || patch.reflow;
            if (__profile) __profile(1,patch ? patch.dirty.size : tree.length);
            rebuild = false;
            edits.clear();
            changedText.clear();
            announced = hitDirty = false;
            const calls = reflow ? computeGeometry() : 0;
            if (reflow) offsets = api.layout(tree, boxes || new Float32Array(0));
            if (__profile) __profile(2,calls);
            const viewport = [0,0,width,height];
            const repaint = reflow || patch.reorder;
            if (repaint) {
                for (let i = 0; i < tree.length; i++) render(i,viewport,api);
            } else {
                for (const i of patch.dirty) render(i,viewport,api);
            }
            if (__profile) __profile(3,repaint ? tree.length : patch.dirty.size);
        } catch (error) {
            rebuild = true;
            throw error;
        } finally {
            resolving = false;
        }
        if (deliver) {
            timeline.afterLayout();
            api.deliver();
        }
    }

    function layout(w,h,density) {
        if (width !== w || height !== h || density !== scale) {
            width = w;
            height = h;
            scale = density;
            rebuild = true;
        }
        const api = getApi();
        api.viewport(width,height,scale);
        mutations(observer.takeRecords());
        resolve(true);
        return timeline.pending();
    }
    return {layout, hit, flush, invalidate, attribute, relevant:(el,pseudo) => css.pseudoRelevant(el,pseudo,sheets)};
})
