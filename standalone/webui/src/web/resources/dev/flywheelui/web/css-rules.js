// LinkeDOM supplies css-what tokens and css-select predicates. Keep cascade
// metadata separate from the compiled selector, which may reorder its tokens.
(({until, split, uncomment, condition, media, isColor}, grid) => {
    const sides = ['top','right','bottom','left'];
    const corners = ['top-left','top-right','bottom-right','bottom-left'];
    const pair = {
        gap:['row-gap','column-gap'], overflow:['overflow-x','overflow-y'],
        'place-items':['align-items','justify-items'], 'place-self':['align-self','justify-self'],
        'place-content':['align-content','justify-content']
    };
    const logical = {
        'grid-column-gap':'column-gap', 'grid-row-gap':'row-gap',
        'inline-size':'width', 'block-size':'height',
        'min-inline-size':'min-width', 'min-block-size':'min-height',
        'max-inline-size':'max-width', 'max-block-size':'max-height'
    };
    // Writing mode in the layout backend is horizontal, left-to-right.
    for (const prop of ['padding','margin','inset']) {
        const physical = side => prop === 'inset' ? side : prop + '-' + side;
        for (const axis of ['block','inline']) {
            const key = prop + '-' + axis;
            const start = physical(axis === 'block' ? 'top' : 'left');
            const end = physical(axis === 'block' ? 'bottom' : 'right');
            pair[key] = [start,end];
            logical[key + '-start'] = start;
            logical[key + '-end'] = end;
        }
    }
    const wide = /^(inherit|initial|unset|revert|revert-layer)$/i;
    const borderStyle = /^(none|hidden|solid|dotted|dashed|double|groove|ridge|inset|outset)$/;
    function expand(key, value, write) {
        if (Object.hasOwn(logical,key)) return write(logical[key],value);
        if (key === 'grid-gap') key = 'gap';
        else if (key === 'grid' || key.startsWith('grid-')) return grid.expand(key,value,write);
        if (key === 'display' && /^(?:(?:block|inline) )?(?:inline-)?grid$/i.test(value))
            return write(key,/^inline/i.test(value) ? 'inline-grid' : 'grid');
        if (Object.hasOwn(pair,key)) {
            const parts = split(value);
            if (parts.length < 1 || parts.length > 2) return;
            write(pair[key][0],parts[0]);
            write(pair[key][1],parts[1] ?? parts[0]);
        } else if (/^(padding|margin|inset|border-(radius|width|color|style)|corner-shape)$/.test(key)) {
            // The painter currently uses one circular corner radius.
            if (key === 'border-radius') value = split(value,'/')[0];
            const parts = split(value);
            if (parts.length < 1 || parts.length > 4) return;
            const [top,right = top,bottom = top,left = right] = parts;
            const vals = [top,right,bottom,left];
            for (let i = 0; i < 4; i++) {
                const side = sides[i];
                const prop = key === 'inset' ? side :
                    key === 'corner-shape' ? 'corner-' + corners[i] + '-shape' :
                    key === 'border-radius' ? 'border-' + corners[i] + '-radius' :
                    key.startsWith('border-') ? 'border-' + side + key.slice(6) : key + '-' + side;
                write(prop,vals[i]);
            }
        } else if (/^border(-top|-right|-bottom|-left)?$/.test(key)) {
            const reset = wide.test(value);
            let width = reset ? value : 'medium', style = reset ? value : 'none', color = reset ? value : 'currentColor';
            if (!reset) for (const part of split(value)) {
                if (borderStyle.test(part)) style = part;
                else if (isColor(part)) color = part;
                else width = part;
            }
            for (const side of key === 'border' ? sides : [key.slice(7)]) {
                write('border-' + side + '-width',width);
                write('border-' + side + '-style',style);
                write('border-' + side + '-color',color);
            }
        } else if (key === 'background') {
            // Split only at top-level separators. Data URLs can contain '/', ';' and ','.
            const reset = wide.test(value);
            const simple = reset || /^var\(/i.test(value) || isColor(value);
            let image, color = simple ? value : null;
            const position = [], size = [], repeat = [], boxes = [];
            if (!simple) {
                const parts = split(value,'/');
                for (let i = 0; i < parts.length; i++) for (const part of split(parts[i])) {
                    if (/^(url|[\w-]*gradient)\(/i.test(part)) image ??= part;
                    else if (isColor(part)) color = part;
                    else if (/^(repeat|no-repeat|repeat-x|repeat-y)$/.test(part)) repeat.push(part);
                    else if (/^(border|padding|content)-box$/.test(part)) boxes.push(part);
                    else if (!/^(none|fixed|local|scroll)$/.test(part)) (i ? size : position).push(part);
                }
            }
            write('background-color',color || 'transparent');
            write('background-image',reset ? value : image || 'none');
            write('background-position',reset ? value : position.join(' ') || '0% 0%');
            write('background-size',reset ? value : size.join(' ') || 'auto');
            write('background-repeat',reset ? value : repeat.join(' ') || 'repeat');
            write('background-origin',reset ? value : boxes[0] || 'padding-box');
            write('background-clip',reset ? value : boxes.at(-1) || 'border-box');
        } else if (key === 'flex') {
            let grow = value, shrink = value, basis = value;
            if (value === 'none') [grow,shrink,basis] = ['0','0','auto'];
            else if (value === 'auto') [grow,shrink,basis] = ['1','1','auto'];
            else if (!wide.test(value)) {
                const parts = split(value);
                if (parts.length > 3) return;
                [grow,shrink,basis] = ['1','1','0%'];
                if (Number.isFinite(+parts[0])) grow = parts.shift();
                if (Number.isFinite(+parts[0])) shrink = parts.shift();
                if (parts.length) basis = parts.shift();
                if (parts.length) return;
            }
            write('flex-grow',grow);
            write('flex-shrink',shrink);
            write('flex-basis',basis);
        } else if (key === 'flex-flow') {
            const parts = split(value);
            write('flex-direction',wide.test(value) ? value : parts.find(x => /^(row|column)/.test(x)) ?? 'row');
            write('flex-wrap',wide.test(value) ? value : parts.find(x => x.includes('wrap')) ?? 'nowrap');
        } else if (key === 'font') {
            const reset = wide.test(value);
            let size = value, family = value, style = value, weight = value, line = value;
            if (!reset) {
                const parts = split(value);
                const i = parts.findIndex(x => /^(?:\d*\.?\d+[a-z%]|calc\(|min\(|max\(|clamp\()/i.test(x));
                if (i < 0 || i + 1 >= parts.length) return;
                const prefix = parts.splice(0,i);
                weight = prefix.find(x => /^(bold(er)?|lighter|[1-9]\d*)$/.test(x)) || 'normal';
                style = prefix.find(x => /^(italic|oblique)$/.test(x)) || 'normal';
                const spec = parts.shift();
                [size,line] = split(spec,'/');
                if (spec.endsWith('/')) line = parts.shift();
                else if (parts[0]?.startsWith('/')) line = parts.shift().slice(1) || parts.shift();
                line ||= 'normal';
                family = parts.join(' ');
            }
            write('font-size',size);
            write('font-family',family);
            write('font-style',style);
            write('font-weight',weight);
            write('line-height',line);
        } else write(key,value);
    }

    function properties(text, defer = false) {
        const list = [];
        for (const part of split(text, ';')) {
            const colon = part.indexOf(':');
            if (colon < 1) continue;
            let key = part.slice(0,colon).trim(), value = part.slice(colon + 1).trim();
            if (!key.startsWith('--')) key = key.toLowerCase();
            const important = /!\s*important\s*$/i.test(value);
            if (important) value = value.replace(/!\s*important\s*$/i,'').trim();
            if (!value && !key.startsWith('--')) continue;
            if (key.startsWith('--') || defer && /var\(/i.test(value)) list.push([key,value,important]);
            else expand(key,value,(k,v) => list.push([k,v,important]));
        }
        return list;
    }
    function declarations(text) { return properties(uncomment(text)); }
    // LinkeDOM's element.style normalizes every name through camelCase and
    // drops the priority argument. A CSS custom property is case-sensitive.
    function property(el,method,args) {
        const canonical = name => name.startsWith('--') ? name : name.toLowerCase();
        const name = canonical(String(args[0]).trim());
        const kept = [];
        let previous = '', important = false, found = false;
        for (const declaration of split(uncomment(el.getAttribute('style') || ''),';')) {
            const i = declaration.indexOf(':');
            if (i < 1) continue;
            if (canonical(declaration.slice(0,i).trim()) !== name) {
                kept.push(declaration);
                continue;
            }
            const raw = declaration.slice(i + 1).trim();
            const priority = /!\s*important\s*$/i.test(raw);
            if (!important || priority) {
                previous = raw.replace(/!\s*important\s*$/i,'').trim();
                important = priority;
            }
            found = true;
        }
        if (method === 'getPropertyValue') return previous;
        if (method === 'getPropertyPriority') return important ? 'important' : '';
        const remove = method === 'removeProperty';
        const value = remove ? '' : String(args[1] ?? '').trim();
        if (value) {
            const priority = String(args[2] ?? '').toLowerCase();
            if (!name || /[\s:;{}]/.test(name) || priority && priority !== 'important' ||
                until(value,0,';!') !== value.length) return;
            kept.push(name + ':' + value + (priority ? ' !important' : ''));
        }
        if (found || value) el.setAttribute('style',kept.join(';'));
        if (remove) return previous;
    }
    function dashed(key) {
        if (key.startsWith('--')) return key;
        if (key === 'cssFloat') return 'float';
        return key.replace(/[A-Z]/g,c => '-' + c.toLowerCase()).replace(/^ms-/,'-ms-');
    }
    function getInline(el,target,key) {
        if (key === 'cssText') return el.getAttribute('style') || '';
        if (typeof key !== 'string') return target[key];
        if (key.startsWith('--')) return property(el,'getPropertyValue',[key]);
        const v = target[key];
        if (typeof v !== 'string' || !v || !/["'!\\]|url\(/i.test(v)) return v;
        return property(el,'getPropertyValue',[dashed(key)]);
    }
    function setInline(el,target,key,value) {
        if (typeof key !== 'string' || key === 'cssText') return Reflect.set(target,key,value);
        // Keep direct Vue writes on LinkeDOM's fast path. Its serializer
        // splits at every semicolon, even within strings and URLs.
        const raw = el.getAttribute('style');
        if (!key.startsWith('--') && !(raw && /["'!\\]|url\(/i.test(raw)) &&
            !(typeof value === 'string' && /[;!]/.test(value))) return Reflect.set(target,key,value);
        property(el,'setProperty',[dashed(key),value]);
        return true;
    }
    function group(text, layer, specificity, order) {
        const normal = [], priority = [];
        let custom = false;
        for (const property of properties(text,true)) {
            custom ||= property[0].startsWith('--');
            (property[2] ? priority : normal).push(property);
        }
        const groups = [];
        // Highest priority first, including later declarations in a block.
        if (priority.length) groups.push({layer,specificity,order,important:true,custom,props:priority.reverse()});
        if (normal.length) groups.push({layer,specificity,order,important:false,custom,props:normal.reverse()});
        return groups;
    }
    const inlineCache = new Map();
    const inlineLayer = {inline:true};
    function inline(text) {
        let groups = inlineCache.get(text);
        if (!groups) {
            groups = group(uncomment(text),inlineLayer,[0,0,0],0);
            if (inlineCache.size >= 256) inlineCache.clear();
            inlineCache.set(text,groups);
        }
        return groups;
    }

    const combinators = new Set(['child','descendant','sibling','adjacent','parent']);
    const states = new Set(['hover','active','focus','focus-visible','focus-within']);
    const compare = (a,b) => a[0] - b[0] || a[1] - b[1] || a[2] - b[2];
    function specificity(tokens) {
        const total = [0,0,0];
        for (const token of tokens) {
            const {type,name,data} = token;
            if (type === 'tag' || type === 'pseudo-element') total[2]++;
            else if (type === 'attribute') {
                // [id=x] is an attribute selector. Only #x has ID specificity.
                total[name === 'id' && token.ignoreCase === 'quirks' ? 0 : 1]++;
            } else if (type === 'pseudo' && name !== 'where') {
                if (Array.isArray(data) && ['is','not','has','matches'].includes(name)) {
                    let max = [0,0,0];
                    for (const option of data) {
                        const score = specificity(option);
                        if (compare(score,max) > 0) max = score;
                    }
                    for (let i = 0; i < 3; i++) total[i] += max[i];
                } else total[1]++;
            }
        }
        return total;
    }
    function priority(a,b) {
        if (a.important !== b.important) return a.important ? -1 : 1;
        if (a.layer !== b.layer) {
            if (a.layer.inline || b.layer.inline) return a.layer.inline ? -1 : 1;
            return a.important ? a.layer.rank - b.layer.rank : b.layer.rank - a.layer.rank;
        }
        return compare(b.specificity,a.specificity) || b.order - a.order;
    }
    function bucket(tokens) {
        let tag, klass;
        for (let i = tokens.length - 1; i >= 0; i--) {
            const t = tokens[i];
            if (combinators.has(t.type)) break;
            if (t.type === 'tag') tag = t.name.toLowerCase();
            if (t.type === 'pseudo' && t.name === 'root') tag = 'html';
            if (t.type !== 'attribute' || t.ignoreCase !== 'quirks') continue;
            if (t.name === 'id') return ['ids',t.value];
            if (t.name === 'class') klass = t.value;
        }
        return klass ? ['classes',klass] : tag ? ['tags',tag] : ['general','*'];
    }
    function indexDependencies(tokens, sheet, affectsHit, level = 1, outer = null) {
        // Keep the subject of each attribute test. For example, changing
        // body:hover cannot affect button:hover, even in a descendant rule.
        let end = tokens.length;
        while (end > 0) {
            let start = end;
            while (start && !combinators.has(tokens[start - 1].type)) start--;
            const guard = {level, tag:outer?.tag, klass:outer?.klass, id:outer?.id};
            for (let i = start; i < end; i++) {
                const t = tokens[i];
                if (t.type === 'tag') guard.tag = t.name.toLowerCase();
                if (t.type === 'attribute' && t.ignoreCase === 'quirks') {
                    if (t.name === 'class') guard.klass = t.value;
                    if (t.name === 'id') guard.id = t.value;
                }
            }
            for (let i = start; i < end; i++) dependency(tokens[i],sheet,guard,affectsHit);
            if (!start) return;
            // 1 is local, 2 can affect descendants, 3 crosses subtrees.
            const sibling = ['sibling','adjacent','parent'].includes(tokens[start - 1].type);
            level = Math.max(level,sibling ? 3 : 2);
            end = start - 1;
            outer = null;
        }
    }
    function depend(sheet,name,guard) {
        const byTag = sheet.deps[name] ??= new Map();
        const tag = guard.tag || '*';
        if (!byTag.has(tag)) byTag.set(tag,{level:0});
        const set = byTag.get(tag);
        // A class/id edit can also remove a previously matching token. Use
        // only the tag as a guard in that case, since the old value is gone.
        if (name === 'class' || name === 'id' || !guard.id && !guard.klass)
            set.level = Math.max(set.level,guard.level);
        else {
            const map = guard.id ? (set.ids ??= new Map()) : (set.classes ??= new Map());
            const key = guard.id || guard.klass;
            map.set(key,Math.max(map.get(key) || 0,guard.level));
        }
    }
    function dependency(t,sheet,guard,affectsHit) {
        if (t.type === 'pseudo' && t.name === 'focus-within') {
            // Reuse the existing focus marker for the element and descendants.
            t.name = 'is';
            t.data = __selectorTokens('[data-fw-focus], :has([data-fw-focus])');
        }
        if (t.type === 'pseudo' && states.has(t.name)) {
            t.type = 'attribute';
            t.name = 'data-fw-' + t.name;
            t.namespace = t.ignoreCase = null;
            t.action = 'exists';
            t.value = '';
        }
        if (t.type === 'attribute') {
            const name = t.name.toLowerCase();
            if (affectsHit && name.startsWith('data-fw-')) sheet.hitStates.add(name);
            depend(sheet,name,guard);
        } else if (t.type === 'pseudo') {
            if (Array.isArray(t.data)) {
                for (const sub of t.data) {
                    if (t.name === 'has') indexDependencies(sub,sheet,affectsHit,3);
                    else indexDependencies(sub,sheet,affectsHit,guard.level,guard);
                }
            } else if (['checked','selected','enabled','disabled','required','optional','read-only','read-write',
                'link','any-link','placeholder-shown'].includes(t.name)) {
                for (const attr of ['checked','selected','disabled','required','readonly','href','value','placeholder'])
                    depend(sheet,attr,{level:3});
            }
        }
    }
    function pseudoRelevant(node,pseudo,sheet) {
        if (!sheet) return true;
        const guards = sheet.deps['data-fw-' + pseudo];
        return !!guards && (guards.has('*') || guards.has(node.localName));
    }
    function scope(node,set) {
        if (!set) return 0;
        let level = set.level;
        if (set.ids) level = Math.max(level,set.ids.get(node.id) || 0);
        if (set.classes && level < 3) {
            const classes = node.getAttribute('class');
            if (classes) for (const name of classes.split(/\s+/)) level = Math.max(level,set.classes.get(name) || 0);
        }
        return level;
    }
    function affected(node, name, sheet) {
        if (!name || !sheet || node?.localName === 'style' || node?.ownerSVGElement || node?.localName === 'svg') return 3;
        name = name.toLowerCase();
        const level = ['style','hidden','value','placeholder','type'].includes(name) ? 1 : 0;
        const guards = sheet.deps[name];
        if (!guards) return level;
        return Math.max(level,scope(node,guards.get('*')),scope(node,guards.get(node.localName)));
    }
    function addRule(sheet, selectors, text, layer) {
        let alternatives;
        try { alternatives = __selectorTokens(selectors); }
        catch { return; }
        const order = sheet.count++;
        for (const tokens of alternatives) {
            if (tokens.some(t => t.type === 'pseudo-element')) continue;
            const score = specificity(tokens);
            const [map,key] = bucket(tokens);
            const groups = group(text,layer,score,order);
            // Painting a background, including shorthand resets, cannot move the next input target.
            // Keep the conservative path for variables, geometry and stacking.
            const affectsHit = groups.some(g => g.props.some(([name]) =>
                !/^(?:color|background(?:-(?:color|image|position|size|repeat|origin|clip))?|box-shadow|border-(?:top|right|bottom|left)-color)$/.test(name)));
            indexDependencies(tokens,sheet,affectsHit);
            const only = tokens.length === 1 && tokens[0];
            let test = null;
            if (!only || !['tag','universal'].includes(only.type) && only.ignoreCase !== 'quirks') {
                try { test = __selector([tokens]); }
                catch { continue; } // unsupported pseudo-class or namespace
            }
            let entries = sheet[map].get(key);
            if (!entries) sheet[map].set(key,entries = []);
            for (const entry of groups) {
                entry.test = test;
                entries.push(entry);
            }
        }
    }

    function candidates(node, sheet) {
        const tag = node.localName;
        const id = sheet.ids.size && sheet.ids.has(node.id) ? node.id : '';
        const classes = sheet.classes.size && node.getAttribute('class') || '';
        const key = tag + '\0' + id + '\0' + classes;
        let cached = sheet.candidates.get(key);
        if (!cached) {
            const entries = [...(sheet.general.get('*') ?? [])];
            const append = group => { if (group) for (const item of group) entries.push(item); };
            append(sheet.tags.get(tag));
            if (id) append(sheet.ids.get(id));
            if (classes) for (const token of new Set(classes.split(/\s+/))) append(sheet.classes.get(token));
            entries.sort(priority);
            cached = {entries, dynamic:entries.some(x => x.test !== null)};
            if (sheet.candidates.size >= 1024) sheet.candidates.clear();
            sheet.candidates.set(key,cached);
        }
        return cached;
    }
    function matched(node,sheet) {
        const {entries,dynamic} = candidates(node,sheet);
        return dynamic ? entries.filter(x => !x.test || x.test(node)) : entries;
    }
    function withInline(groups,local) {
        return local ? groups.concat(inline(local)).sort(priority) : groups;
    }

    // Yield declaration runs and nested blocks in their original order.
    function blocks(source, onRule, onText) {
        let pending = '';
        const flush = () => {
            if (pending && onText) onText(pending);
            pending = '';
        };
        for (let i = 0; i < source.length;) {
            const end = until(source,i,';{');
            const head = source.slice(i,end).trim();
            if (source[end] === '{') {
                const close = until(source,end + 1,'}');
                if (head.startsWith('--') && head.includes(':')) pending += source.slice(i,close + 1);
                else {
                    flush();
                    if (head) onRule(head,source.slice(end + 1,close));
                }
                i = close + 1;
            } else {
                if (head.startsWith('@')) {
                    flush();
                    onRule(head,null);
                } else if (head || pending) pending += head + ';';
                i = end + 1;
            }
        }
        flush();
    }
    function layer(parent, path) {
        let current = parent;
        for (const name of path ? path.split('.') : [Symbol()]) {
            if (!current.layers.has(name)) current.layers.set(name,{layers:new Map()});
            current = current.layers.get(name);
        }
        return current;
    }
    function nested(parent, selector) {
        const prefix = split(parent,',').length > 1 ? ':is(' + parent + ')' : parent;
        return split(selector,',').map(part => {
            let found = false;
            const replaced = part.replace(/\\.|"(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*'|&/g, token => {
                if (token !== '&') return token;
                found = true;
                return prefix;
            });
            return found ? replaced : prefix + ' ' + part;
        }).join(',');
    }
    function supports(expr) {
        const i = expr.indexOf(':');
        if (i < 1) return false;
        const name = expr.slice(0,i).trim(), v = expr.slice(i + 1).trim();
        if (/^(color|background-color)$/.test(name)) return isColor(v);
        if (name === 'display') return /^(none|block|flex|inline-flex|grid|inline-grid|block grid|inline grid)$/i.test(v);
        if (name === 'grid' || name.startsWith('grid-'))
            return /^grid-(?:(?:row|column)-)?gap$/.test(name) || grid.expand(name,v);
        return /^(--|margin|padding|inset|gap|flex|width|height|opacity|border|transform|translate|scale|rotate|font|transition|animation)/.test(name);
    }
    function parse(sheet, text, container, selector = null, depth = 0) {
        if (depth > 48) return;
        blocks(text,(head,body) => {
            if (!head.startsWith('@')) {
                if (body) parse(sheet,body,container,selector ? nested(selector,head) : head,depth + 1);
                return;
            }
            const type = /^@[-\w]+/.exec(head)?.[0].toLowerCase();
            if (!type) return;
            const value = head.slice(type.length).trim();
            if (type === '@layer') {
                if (body === null) for (const name of split(value,',')) layer(container,name);
                else parse(sheet,body,layer(container,value),selector,depth + 1);
            } else if (body !== null) {
                if (type === '@media' && media(value) || type === '@supports' && condition(value,supports))
                    parse(sheet,body,container,selector,depth + 1);
                else if (type === '@keyframes' || type === '@-webkit-keyframes')
                    sheet.frames.push({name:value.replace(/^['"]|['"]$/g,''),body,layer:container});
                else if (type === '@property' && value.startsWith('--')) {
                    const meta = Object.fromEntries(properties(body));
                    sheet.registrations.set(value,{inherit:meta.inherits !== 'false', initial:meta['initial-value']});
                }
            }
        },selector && (text => addRule(sheet,selector,text,container)));
    }
    let last;
    function rules() {
        const sources = [];
        for (const el of document.querySelectorAll('style')) {
            if (!el.disabled && media(el.getAttribute('media'))) sources.push(el.textContent);
        }
        if (last && last.width === innerWidth && last.height === innerHeight && last.scale === devicePixelRatio &&
            sources.length === last.sources.length && sources.every((s,i) => s === last.sources[i])) return last;
        const sheet = {width:innerWidth, height:innerHeight, scale:devicePixelRatio, sources,
            ids:new Map(), classes:new Map(), tags:new Map(), general:new Map(), candidates:new Map(),
            deps:Object.create(null), hitStates:new Set(), count:0, frames:[], keyframes:new Map(), parsedFrames:new Map(),
            registrations:new Map()};
        const root = {layers:new Map()};
        for (const source of sources) parse(sheet,uncomment(source),root);
        let rank = 0;
        function order(container) {
            for (const inner of container.layers.values()) order(inner);
            container.rank = rank++; // unlayered author rules come last
        }
        order(root);
        sheet.frames.sort((a,b) => a.layer.rank - b.layer.rank);
        for (const frame of sheet.frames) sheet.keyframes.set(frame.name,frame.body);
        last = sheet;
        return sheet;
    }
    function keyframes(sheet, name) {
        if (sheet.parsedFrames.has(name)) return sheet.parsedFrames.get(name);
        const entries = new Map();
        blocks(sheet.keyframes.get(name) ?? '',(head,text) => {
            for (const pos of split(head.toLowerCase(),',')) {
                const offset = pos === 'from' ? 0 : pos === 'to' ? 1 :
                    pos.endsWith('%') ? Number(pos.slice(0,-1)) / 100 : NaN;
                if (!(offset >= 0 && offset <= 1)) continue;
                if (!entries.has(offset)) entries.set(offset,{offset});
                const frame = entries.get(offset);
                for (const [key,value,important] of declarations(text))
                    if (!important && key !== 'offset') frame[key] = value;
            }
        });
        const result = [...entries.values()].sort((a,b) => a.offset - b.offset);
        sheet.parsedFrames.set(name,result);
        return result;
    }
    return {rules, declarations, property, getInline, setInline, expand, affected, pseudoRelevant, matched, withInline,
        keyframes,supports:(property,value) => value === undefined ?
            condition(String(property).trim(),supports) : supports(property + ':' + value)};
})
