// Cascade, inheritance and the style-to-Taffy bridge. No DOM identity is kept
// in a computed style, so identical sibling styles and layout rows can be shared.
((values, selectors, grid, decorations) => {
    const {length, color, media, until, setRootSize} = values;
    const {rules, declarations, property, expand, affected, pseudoRelevant, matched, withInline, keyframes} = selectors;
    const inherited = ['color', 'font-size', 'font-family', 'font-weight', 'font-style', 'line-height',
        'text-align', 'white-space', 'pointer-events', 'visibility', 'cursor', 'letter-spacing', 'word-spacing',
        'text-transform', 'direction', 'user-select', 'fill', 'stroke', 'image-rendering'];
    const inheritedSet = new Set(inherited);
    const explicit = new WeakMap(), customs = new WeakMap(), priorities = new WeakMap();
    const unresolvedColors = new WeakMap();
    const initial = {
        color:'black', 'font-size':'16px', 'font-family':'sans-serif', 'font-weight':'normal',
        'font-style':'normal', 'line-height':'normal', 'text-align':'start', 'white-space':'normal',
        'pointer-events':'auto', visibility:'visible', cursor:'auto', direction:'ltr'
    };
    const hasVar = /var\(/i;
    const maxExpansion = 131072;
    function parts(value, depth = 0) {
        if (!hasVar.test(value)) return value;
        if (depth > 64) return null;
        const tokens = /\\.|"(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*'|var\(/gi;
        const result = [];
        let start = 0, found;
        while ((found = tokens.exec(value))) {
            if (found[0].toLowerCase() !== 'var(' || /[\w-]/.test(value[found.index - 1] || '')) continue;
            const end = until(value,tokens.lastIndex,')');
            if (end >= value.length) return null;
            const args = value.slice(tokens.lastIndex,end);
            const split = until(args,0,',');
            const name = args.slice(0,split).trim();
            if (!/^--[^\s,()]+$/.test(name)) return null;
            const fallback = split < args.length ? parts(args.slice(split + 1).trim(),depth + 1) : null;
            result.push(value.slice(start,found.index),{name,fallback});
            start = tokens.lastIndex = end + 1;
        }
        result.push(value.slice(start));
        return result;
    }
    function substitute(parsed, variables) {
        if (typeof parsed === 'string') return parsed;
        if (!parsed) return;
        let result = '';
        for (const part of parsed) {
            const chunk = typeof part === 'string' ? part : variables[part.name] ?? substitute(part.fallback,variables);
            if (chunk == null || result.length + chunk.length > maxExpansion) return;
            // var() replacement inserts tokens. It cannot turn var(--n)px
            // into a dimension or merge adjacent substitutions into a word.
            if (/[\w%.)-]$/.test(result) && /^[\w%.-]/.test(chunk)) result += ' ';
            result += chunk;
        }
        return result.trim();
    }
    function resolve(value, s) {
        return value && hasVar.test(value) ? substitute(parts(value),s) : value;
    }
    function parentCustoms(parent) {
        if (!parent) return null;
        if (customs.has(parent)) return customs.get(parent);
        // Animated styles can be clones from the timeline.
        let vars = null;
        for (const key in parent) if (key.startsWith('--')) (vars ??= Object.create(null))[key] = parent[key];
        customs.set(parent,vars);
        return vars;
    }
    function blocked(skip, key, layer, value) {
        // Reverting an important declaration also removes all intervening
        // layers down through this layer's normal declarations.
        const rank = layer.inline ? Infinity : layer.rank;
        if (rank >= skip[key]) return true;
        if (value !== 'revert-layer') return false;
        skip[key] = rank;
        return true;
    }
    function variables(groups, parent, registrations, important) {
        const inherited = parentCustoms(parent);
        if (!registrations.size && !groups.some(group => group.custom)) return inherited;
        const vars = Object.assign(Object.create(null),inherited);
        for (const [name,meta] of registrations)
            if (!meta.inherit || vars[name] == null) vars[name] = meta.initial;
        const seen = new Set(), skip = Object.create(null);
        const pending = new Map();
        for (const group of groups) {
            if (!group.custom) continue;
            for (const [key,v] of group.props) {
                if (!key.startsWith('--') || seen.has(key) || blocked(skip,key,group.layer,v)) continue;
                seen.add(key);
                if (group.important) important.add(key);
                if (v === 'inherit') vars[key] = inherited?.[key];
                else if (v === 'initial') vars[key] = registrations.get(key)?.initial;
                else if (v !== 'unset' && v !== 'revert') {
                    if (hasVar.test(v)) {
                        pending.set(key,{key,value:parts(v)});
                    } else vars[key] = v;
                }
            }
        }
        if (!pending.size) return vars;

        // Resolve SCCs in dependency order. A cycle invalidates precisely its
        // members, so an outside consumer can still select its own fallback.
        let serial = 0;
        const active = [];
        function visit(entry, depth) {
            entry.index = entry.low = ++serial;
            entry.active = true;
            active.push(entry);
            function dependencies(parsed) {
                if (!Array.isArray(parsed)) return;
                for (const part of parsed) {
                    if (typeof part === 'string') continue;
                    const next = pending.get(part.name);
                    if (next === entry) entry.self = true;
                    if (next && !next.index) {
                        if (depth >= 256) { entry.value = null; continue; }
                        visit(next,depth + 1);
                        entry.low = Math.min(entry.low,next.low);
                    } else if (next?.active) entry.low = Math.min(entry.low,next.index);
                    // Unused fallback paths introduce no edges (CSSWG #11500).
                    if (next?.active || vars[part.name] == null) dependencies(part.fallback);
                }
            }
            dependencies(entry.value);
            if (entry.low !== entry.index) return;
            const cycle = active[active.length - 1] !== entry || entry.self;
            let current;
            do {
                current = active.pop();
                current.active = false;
                const v = cycle ? undefined : substitute(current.value,vars);
                vars[current.key] = v ?? registrations.get(current.key)?.initial;
            } while (current !== entry);
        }
        for (const entry of pending.values()) if (!entry.index) visit(entry,0);
        return vars;
    }

    function inherit(key, parent) {
        if (parent && !inheritedSet.has(key)) {
            let keys = explicit.get(parent);
            if (!keys) explicit.set(parent,keys = new Set());
            keys.add(key);
        }
        return unresolvedColors.get(parent)?.[key] ?? parent?.[key] ?? initial[key];
    }
    function cascade(groups, parent, sheet) {
        const s = Object.create(null), skip = Object.create(null);
        const important = new Set();
        const vars = variables(groups,parent,sheet.registrations,important);
        if (vars) Object.assign(s,vars);
        customs.set(s,vars);
        let current, reset = false;
        function write(key,value) {
            if (key !== 'direction' && key !== 'unicode-bidi' &&
                (reset || (current.layer.inline ? Infinity : current.layer.rank) >= skip.all)) return;
            if (Object.hasOwn(s,key) || blocked(skip,key,current.layer,value)) return;
            if (current.important) important.add(key);
            if (key === 'all') {
                if (value === 'inherit' && parent) {
                    for (const prop in parent) if (!prop.startsWith('--') && !['direction','unicode-bidi','alpha',
                        'size','weight','family','line'].includes(prop)) write(prop,value);
                } else if (value === 'initial') {
                    for (const prop of inherited) if (prop !== 'direction') write(prop,value);
                } else if (value !== 'unset' && value !== 'revert') return;
                reset = true;
                return;
            }
            if (value === 'inherit' || (value === 'unset' || value === 'revert') && inheritedSet.has(key))
                s[key] = inherit(key,parent);
            else if (value === 'initial' || value === 'unset' || value === 'revert') s[key] = initial[key];
            else s[key] = value;
        }
        for (const group of groups) {
            current = group;
            for (const [key,value] of group.props) {
                if (key.startsWith('--')) continue;
                if (hasVar.test(value)) expand(key,resolve(value,s) ?? 'unset',write);
                else write(key,value);
            }
        }
        if (important.size) priorities.set(s,important);
        if (parent) for (const key of inherited) if (!Object.hasOwn(s,key) && parent[key] != null) s[key] = parent[key];
        return s;
    }
    function important(s,key) {
        const set = priorities.get(s);
        return !!set && (set.has(key) || set.has('all') && !key.startsWith('--'));
    }
    function inheritsChanged(before, after) {
        if (before === after) return false;
        if (!before || !after || before.alpha !== after.alpha) return true;
        for (const key of inherited) if (before[key] !== after[key]) return true;
        const keys = explicit.get(before);
        if (keys) for (const key of keys) if (before[key] !== after[key] ||
            unresolvedColors.get(before)?.[key] !== unresolvedColors.get(after)?.[key]) return true;
        const a = parentCustoms(before), b = parentCustoms(after);
        if (a !== b) {
            for (const key in a) if (a[key] !== b?.[key]) return true;
            for (const key in b) if (b[key] !== a?.[key]) return true;
        }
        return false;
    }

    const sides = ['left','top','right','bottom'];
    function border(s,side) {
        const style = s['border-' + side + '-style'];
        if (!style || style === 'none' || style === 'hidden') return 0;
        const width = s['border-' + side + '-width'] || 'medium';
        return ({thin:1,medium:3,thick:5})[width] ?? Math.max(0,length(width,s.size) || 0);
    }
    function applyCurrentColor(s,key,fg) {
        if (!s[key] || !/currentcolor/i.test(s[key])) return;
        // Explicit inheritance transfers the token. Resolve against the
        // receiving element's foreground, including inside color-mix().
        let tokens = unresolvedColors.get(s);
        if (!tokens) unresolvedColors.set(s,tokens = Object.create(null));
        tokens[key] = s[key];
        s[key] = s[key].replace(/currentcolor/ig,fg);
    }
    function compute(s,parent) {
        const parentSize = parent?.size ?? 16;
        const size = length(s['font-size'],parentSize,parentSize,parent ? undefined : 16);
        s.size = Number.isFinite(size) && size >= 0 ? size : parentSize;
        s['font-size'] = s.size + 'px';
        const weight = s['font-weight'];
        const inheritedWeight = parent?.weight ?? 400;
        s.weight = weight === 'bold' ? 700 : weight === 'bolder' ? (inheritedWeight < 350 ? 400 : inheritedWeight < 550 ? 700 : 900) :
            weight === 'lighter' ? (inheritedWeight < 550 ? 100 : inheritedWeight < 750 ? 400 : 700) : parseInt(weight) || 400;
        if (weight === 'bolder' || weight === 'lighter') s['font-weight'] = String(s.weight);
        const family = (s['font-family'] || 'sans-serif').split(',')[0].trim().replace(/['"]/g, '');
        s.family = ({'sans-serif':'SansSerif', 'serif':'Serif', 'monospace':'Monospaced'})[family] || family;
        const lh = s['line-height'];
        if (!lh || lh === 'normal') s.line = s.size * 1.3;
        else if (Number.isFinite(+lh)) s.line = Number(lh) * s.size;
        else {
            s.line = length(lh,s.size,s.size);
            if (!Number.isFinite(s.line)) s.line = s.size * 1.3;
            s['line-height'] = s.line + 'px';
        }
        const opacity = length(s.opacity,1,1);
        s.alpha = (parent?.alpha ?? 1) * (Number.isFinite(opacity) ? Math.max(0,Math.min(1,opacity)) : 1);
        if (/currentcolor/i.test(s.color)) s.color = s.color.replace(/currentcolor/ig,parent?.color || 'black');
        const fg = s.color || 'black';
        applyCurrentColor(s,'background-color',fg);
        for (const side of sides) {
            const key = 'border-' + side + '-color';
            const width = 'border-' + side + '-width';
            if (s[width] || s['border-' + side + '-style']) s[width] = border(s,side) + 'px';
            if (s[key]) applyCurrentColor(s,key,fg);
            else if (border(s,side)) s[key] = fg;
        }
        return s;
    }
    const computed = new WeakMap(), siblings = new WeakMap();
    const statesPerNode = 8;
    function same(a,b) {
        if (a === b) return true;
        if (a.length !== b.length) return false;
        for (let i = 0; i < a.length; i++) if (a[i] !== b[i]) return false;
        return true;
    }
    const invisible = new Set(['SCRIPT','STYLE','TEMPLATE','LINK','META','TITLE','HEAD']);
    function reusable(item,hidden,local,groups) {
        return item.hidden === hidden && item.local === local && same(item.groups,groups);
    }
    function style(node,parent,sheet) {
        const local = node.getAttribute('style'), svg = node.localName === 'svg';
        const hidden = node.hidden || invisible.has(node.tagName);
        // Re-test relational selectors before every lookup. CSS class strings
        // alone cannot identify a :has(), sibling or ancestor match.
        const groups = matched(node,sheet);
        if (svg) {
            const s = compute(cascade(withInline(groups,local),parent,sheet),parent);
            if (hidden) s.display = 'none';
            s.width ||= node.getAttribute('width') || '300px';
            s.height ||= node.getAttribute('height') || '150px';
            return s;
        }
        let history = computed.get(node);
        if (!history || history.sheet !== sheet || history.parent !== parent) {
            // A different inherited context retires the entire history,
            // including animated styles from the previous frame.
            history = {sheet,parent,items:[]};
            computed.set(node,history);
        }
        const items = history.items;
        for (let i = 0; i < items.length; i++) {
            const item = items[i];
            if (!reusable(item,hidden,local,groups)) continue;
            for (let j = i; j > 0; j--) items[j] = items[j - 1];
            items[0] = item;
            if (!parent) setRootSize(item.s.size);
            return item.s;
        }
        let item = parent && siblings.get(parent);
        if (!item || item.sheet !== sheet || !reusable(item,hidden,local,groups)) {
            const s = compute(cascade(withInline(groups,local),parent,sheet),parent);
            if (!parent) setRootSize(s.size);
            if (hidden) s.display = 'none';
            item = {sheet,hidden,local,groups,s};
            if (parent) siblings.set(parent,item);
        }
        if (items.length === statesPerNode) items.pop();
        items.unshift(item);
        return item.s;
    }

    const directions = ['row','column','row-reverse','column-reverse'];
    const justify = ['normal','flex-start','flex-end','center','space-between','space-around','space-evenly','stretch'];
    const align = ['normal','flex-start','flex-end','center','stretch','baseline'];
    const dimensions = ['width','height','min-width','min-height','max-width','max-height','flex-basis',
        'column-gap','row-gap'];
    function index(list, v) {
        if (v === 'start' || v === 'end') v = 'flex-' + v;
        return Math.max(0,list.indexOf(v));
    }
    const layoutRows = new WeakMap(), expressions = new WeakMap(), jobs = new WeakMap();
    let pending = false;
    function row(parent, s, leaf) {
        const cached = leaf ? null : layoutRows.get(s);
        if (cached && cached[0] === parent) return cached;
        const r = new Array(32).fill(0);
        r[0] = parent;
        r[7] = 1;
        r.fill(NaN,9,16);
        r.fill(NaN,26,30);
        if (leaf) {
            r[1] = 4;
            return r;
        }
        const flex = s.display === 'flex' || s.display === 'inline-flex';
        const isGrid = s.display === 'grid' || s.display === 'inline-grid';
        r[1] = ({relative:0, absolute:1, fixed:256}[s.position] ?? 128)
            | (flex || isGrid ? 0 : 8) | (s['box-sizing'] === 'border-box' ? 0 : 16)
            | (s['flex-wrap'] === 'wrap' ? 32 : s['flex-wrap'] === 'wrap-reverse' ? 64 : 0);
        r[2] = index(directions,s['flex-direction']);
        r[3] = index(justify,s['justify-content']);
        r[4] = index(align,s['align-items']);
        r[5] = index(align,s['align-self']);
        const grow = length(s['flex-grow']), shrink = length(s['flex-shrink']);
        r[6] = grow >= 0 ? grow : 0;
        r[7] = shrink >= 0 ? shrink : 1;
        let deferred = grid.row(r,s,index,align);
        const set = (i, v, extra = 0) => {
            if (extra) r[i] = extra;
            if (!v) return;
            if (v === 'auto') {
                if (i >= 22 && i <= 25) r[i] = NaN;
                return;
            }
            if (typeof v === 'string' && v.includes('%')) {
                if (!extra && v.endsWith('%') && Number.isFinite(Number(v.slice(0,-1)))) {
                    r[8] |= 1 << (i - 9);
                    r[i] = Number(v.slice(0,-1)) / 100;
                } else (deferred ??= []).push({slot:i, value:v, extra, em:s.size, rem:length('1rem')});
                return;
            }
            const n = length(v,s.size);
            if (Number.isFinite(n)) r[i] = extra + (i < 22 ? Math.max(0,n) : n);
        };
        for (let i = 0; i < dimensions.length; i++) set(9 + i,s[dimensions[i]]);
        for (let i = 0; i < 4; i++) {
            const side = sides[i];
            // The 32-word layout ABI combines padding and border in the
            // content inset. Paint and DOM APIs still see the two separately.
            set(18 + i,s['padding-' + side],border(s,side));
            set(22 + i,s['margin-' + side]);
            set(26 + i,s[side]);
        }
        if (s['aspect-ratio']) {
            const [a, b = 1] = s['aspect-ratio'].split('/');
            if (Number.isFinite(+a / +b) && +a / +b > 0) r[30] = +a / +b;
        }
        r[31] = index(justify,s['align-content']);
        layoutRows.set(s,r);
        if (deferred) {
            expressions.set(r,deferred);
            pending = true;
        }
        return r;
    }

    function sameExpressions(a,b) {
        if (a.grid !== b.grid && (!a.grid || !b.grid || !same(a.grid,b.grid))) return false;
        if (!pending || a === b) return true;
        const x = expressions.get(a), y = expressions.get(b);
        if (x === y) return true;
        if (!x || !y || x.length !== y.length) return false;
        return x.every((v,i) => v.slot === y[i].slot && v.axis === y[i].axis && v.value === y[i].value && v.extra === y[i].extra &&
            v.em === y[i].em && v.rem === y[i].rem);
    }
    // Pure percentages stay percentages in Taffy. Only mixed expressions
    // require measured containing blocks. The scene passes a fresh shallow
    // copy, retaining the original rows for future geometry comparisons.
    function resolveRows(rows,nodes,boxes) {
        if (!pending) return false;
        let targets = jobs.get(rows);
        if (!targets) {
            targets = [];
            for (let i = 0; i < rows.length; i++) if (expressions.has(rows[i])) targets.push(i);
            jobs.set(rows,targets);
        }
        if (!targets.length) return false;
        let changed = false;
        const sizes = new Map();
        function extent(index,vertical,absolute) {
            if (index < 0) return vertical ? innerHeight : innerWidth;
            const key = index * 4 + (vertical ? 2 : 0) + (absolute ? 1 : 0);
            if (sizes.has(key)) return sizes.get(key);
            let size = boxes[index * 4 + (vertical ? 3 : 2)];
            const r = rows[index];
            for (let i = vertical ? 1 : 0; i < 4; i += 2) {
                if (absolute) size -= border(nodes[index].s,sides[i]);
                else if (r[8] & (1 << (9 + i))) size -= r[18 + i] * extent(r[0],false,false);
                else size -= r[18 + i];
            }
            size = Math.max(0,size);
            sizes.set(key,size);
            return size;
        }
        for (const i of targets) {
            const original = rows[i];
            const list = expressions.get(original);
            if (!list) continue;
            let parent = original[0];
            const absolute = !!(original[1] & 1);
            if (original[1] & 256) parent = -1;
            else if (absolute) while (parent > 0 && rows[parent][1] & 128) parent = rows[parent][0];
            for (const {axis,slot,value,extra = 0,em,rem} of list) {
                const vertical = axis ? axis === 'rows' : slot === 10 || slot === 12 || slot === 14 || slot === 17 || slot === 27 ||
                    slot === 29 || slot === 15 && parent >= 0 && rows[parent][2] % 2 === 1;
                const ref = axis || slot === 16 || slot === 17 ? extent(i,vertical,false) : extent(parent,vertical,absolute);
                const n = length(value,em,ref,rem);
                const resolved = extra + (axis || slot < 22 ? Math.max(0,n) : n);
                if (!Number.isFinite(resolved) || (axis ? original.grid : original)[slot] === resolved) continue;
                if (rows[i] === original) {
                    rows[i] = original.slice();
                    if (original.grid) rows[i].grid = original.grid.slice();
                    expressions.set(rows[i],list);
                }
                (axis ? rows[i].grid : rows[i])[slot] = resolved;
                changed = true;
            }
        }
        return changed;
    }
    function corner(s,w,h) {
        const max = Math.min(w,h);
        const radius = Math.max(0,Math.min(max / 2,length(s['border-top-left-radius'],s.size,max) || 0));
        const shape = s['corner-shape'] || s['corner-top-left-shape'] || 'round';
        const power = /^superellipse\(([-+.\d]+)\)/.exec(shape)?.[1];
        const exponent = shape === 'squircle' ? 4 : shape === 'bevel' ? 1 :
            shape === 'square' ? 1024 : power != null ? 2 ** Math.max(0,Math.min(+power,30)) : 2;
        return [radius,exponent];
    }
    return {...decorations, rules, style, color, row, resolveRows, corner, media, declarations, property, keyframes, length, border,
        getInline:selectors.getInline, setInline:selectors.setInline, supports:selectors.supports, grid,
        compute, resolve, affected, pseudoRelevant, inheritsChanged, sameExpressions, important, isColor:values.isColor};
})
