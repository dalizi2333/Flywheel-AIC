// CSS Grid Level 1 grammar and encoding for Taffy. The same validators run
// for @supports and declarations, before specificity can discard a fallback.
// Track lists use the existing CSS tokenizer so var(), calc() and quoted
// template areas stay intact when splitting on whitespace, commas or slashes.
(({split, length}) => {
    const limit = 1024;
    const wide = /^(inherit|initial|unset|revert|revert-layer)$/i;
    const isName = v => v && v.length <= 256 && /^-?(?:[_a-z\u0080-\uffff]|-)[-\w\u0080-\uffff]*$/i.test(v)
        && !/^(auto|span|default)$/i.test(v) && !wide.test(v);
    const lineKeys = ['grid-row-start','grid-column-start','grid-row-end','grid-column-end'];
    const templateKeys = ['grid-template-rows','grid-template-columns','grid-template-areas'];
    const autoKeys = ['grid-auto-rows','grid-auto-columns','grid-auto-flow'];
    const shorthands = {
        'grid-row':[lineKeys[0],lineKeys[2]], 'grid-column':[lineKeys[1],lineKeys[3]],
        'grid-area':lineKeys, 'grid-template':templateKeys, grid:[...templateKeys,...autoKeys]
    };
    const flow = ['row','column','row dense','column dense'];
    const dimension = /^\+?(?:\d+(?:\.\d*)?|\.\d+)(?:e[+-]?\d+)?([a-z]+|%)?$/i;
    function name(words, id) {
        words.push(id.length);
        for (let i = 0; i < id.length; i++) words.push(id.charCodeAt(i));
    }
    function placement(value) {
        if (!value || /^auto$/i.test(value)) return [0];
        let span = false, index, id;
        for (const part of split(value)) {
            if (/^span$/i.test(part) && !span) span = true;
            else if (index == null && /^[+-]?\d+$/.test(part)) {
                index = Number(part);
                if (index === 0 || Math.abs(index) > limit + 1) return;
            } else if (!id && isName(part)) id = part;
            else return;
        }
        if (!index && !id || span && (index < 0 || index > limit)) return;
        const words = [(span ? 2 : 1) + (id ? 2 : 0),index ?? 0];
        if (id) name(words,id);
        return words;
    }

    // A breadth is a (unit, value) pair. Mixed percentage calculations are
    // evaluated in the same bounded layout passes as percentage box sizes.
    function breadth(raw, em, mode) {
        const v = raw.toLowerCase();
        if (v === 'auto') return [0,0];
        if (v === 'min-content') return [3,0];
        if (v === 'max-content') return [4,0];
        if (mode === 'single' && v.startsWith('fit-content(') && v.endsWith(')')) {
            const size = breadth(v.slice(12,-1).trim(),em,'min');
            if (size && (size[0] === 1 || size[0] === 2)) return [size[0] + 5,size[1]];
            return;
        }
        const match = dimension.exec(v);
        if (match) {
            const unit = match[1];
            const n = Number(unit ? v.slice(0,-unit.length) : v);
            if (!Number.isFinite(Math.fround(n)) || !unit && n) return;
            if (unit === 'fr') return mode === 'min' ? undefined : [5,n];
            if (unit === '%') return [2,n / 100];
        } else if (!/^(?:calc|min|max|clamp)\(/.test(v)) return;
        const n = length(v,em,0);
        if (Number.isFinite(Math.fround(n))) return [1,v.includes('%') ? v : Math.max(0,n)];
    }
    function track(v, em) {
        if (/^minmax\(/i.test(v) && v.endsWith(')')) {
            const pair = split(v.slice(7,-1),',');
            if (pair.length !== 2) return;
            const min = breadth(pair[0],em,'min'), max = breadth(pair[1],em,'max');
            return min && max && [...min,...max];
        }
        const x = breadth(v,em,'single');
        return x && [...(x[0] >= 5 ? [0,0] : x),...x];
    }
    function tracks(value, em, mode) {
        if (mode === 'template' && (!value || value === 'none')) return {words:[0,0]};
        if (!value) return {words:[0]};
        const words = [0], names = new Map();
        let count = 0, expanded = 0, automatic = false, fixed = true, nestedNames = false;
        for (const v of split(value.replace(/\[[^\]]*\]/g,' $& '))) {
            if (v[0] === '[' && v.endsWith(']') && mode !== 'auto') {
                const group = split(v.slice(1,-1));
                if (group.length > 256 || !group.every(isName) || names.has(count)) return;
                names.set(count,group);
                continue;
            }
            if (mode === 'template' && /^repeat\(/i.test(v) && v.endsWith(')')) {
                const args = split(v.slice(7,-1),',');
                if (args.length !== 2 || !args[1]) return;
                const spec = args[0].toLowerCase();
                const repeat = spec === 'auto-fill' ? -1 : spec === 'auto-fit' ? -2 :
                    /^\+?\d+$/.test(spec) && +spec <= limit ? +spec : 0;
                if (!repeat || repeat < 0 && automatic) return;
                automatic ||= repeat < 0;
                const body = tracks(args[1],em,'repeat');
                if (!body) return;
                expanded += Math.max(1,repeat) * body.count;
                fixed &&= body.fixed;
                nestedNames ||= body.named;
                words.push(repeat);
                for (const word of body.words) words.push(word);
            } else {
                const x = track(v,em);
                if (!x) return;
                fixed &&= x[0] === 1 || x[0] === 2 || x[2] === 1 || x[2] === 2;
                if (mode === 'template') words.push(0);
                words.push(...x);
                expanded++;
            }
            if (expanded > limit) return;
            count++;
        }
        if (!count || automatic && !fixed) return;
        words[0] = count;
        const named = names.size > 0 || nestedNames;
        if (mode !== 'auto') {
            // Taffy walks repetitions while visiting each outer line group,
            // including empty groups when only the repeated lines are named.
            words.push(named ? count + 1 : 0);
            if (named) for (let i = 0; i <= count; i++) {
                const list = names.get(i);
                words.push(list?.length ?? 0);
                if (list) for (const id of list) name(words,id);
            }
        }
        return {words,count,fixed,named};
    }

    // Convert each rectangular named area into its four one-based grid lines.
    // Bounding box area must match occurrence count; holes and L shapes fail.
    function areas(value) {
        if (!value || value === 'none') return {words:[0],text:'none'};
        const items = new Map(), lines = [];
        let cols = 0;
        for (const raw of split(value.replace(/(["'])(.*?)\1/g,' $& '))) {
            if (!/^(["']).*\1$/.test(raw)) return;
            const cells = split(raw.slice(1,-1).replace(/\.+/g,' . '));
            cols ||= cells.length;
            if (!cols || cols > limit || cells.length !== cols || lines.length >= limit) return;
            const row = lines.push('"' + cells.join(' ') + '"');
            for (let j = 0; j < cols; j++) {
                const id = cells[j];
                if (id === '.') continue;
                if (!isName(id)) return;
                let item = items.get(id);
                if (!item) items.set(id,item = {r:row,c:j+1,n:0});
                item.rEnd = row + 1;
                item.c = Math.min(item.c,j + 1);
                item.cEnd = Math.max(item.cEnd ?? 0,j + 2);
                item.n++;
            }
        }
        if (!lines.length) return;
        const words = [lines.length,cols,items.size];
        for (const [id,item] of items) {
            if (item.n !== (item.rEnd-item.r) * (item.cEnd-item.c)) return;
            name(words,id);
            words.push(item.r,item.rEnd,item.c,item.cEnd);
        }
        return {words,text:lines.join(' ')};
    }
    function template(value, full) {
        const result = ['none','none','none','auto','auto','row'];
        if (value === 'none') return result;
        const axes = split(value,'/');
        if (axes.length > 2 || axes.some(v => !v) || value.trim().endsWith('/')) return;
        const axis = axes.findIndex(x => /(?:^|\s)auto-flow(?:$|\s)/.test(x));
        if (axis >= 0) {
            if (!full || axes.length !== 2) return;
            const tokens = split(axes[axis]);
            const dense = tokens.includes('dense');
            const auto = tokens.filter(t => t !== 'dense' && t !== 'auto-flow');
            if (auto.length + (dense ? 2 : 1) !== tokens.length) return;
            result[1-axis] = axes[1-axis];
            result[3+axis] = auto.join(' ') || 'auto';
            result[5] = (axis ? 'column' : 'row') + (dense ? ' dense' : '');
        } else if (/["']/.test(axes[0])) {
            const rows = [], strings = [], parts = split(axes[0].replace(/\[[^\]]*\]|(["'])(.*?)\1/g,' $& '));
            for (let i = 0; i < parts.length; i++) {
                const part = parts[i];
                if (part[0] === '[') rows.push(part);
                else if (/^["']/.test(part)) {
                    strings.push(part);
                    rows.push(parts[i+1] && !/^["'\[]/.test(parts[i+1]) ? parts[++i] : 'auto');
                } else return;
            }
            result[0] = rows.join(' ');
            result[1] = axes[1] ?? 'none';
            result[2] = strings.join(' ');
        } else {
            if (axes.length !== 2) return;
            [result[0],result[1]] = axes;
        }
        return result;
    }

    function longhand(key,value) {
        if (!value) return;
        if (lineKeys.includes(key)) return placement(value) && split(value).join(' ');
        if (key === 'grid-template-areas') return areas(value)?.text;
        if (key === 'grid-auto-flow') {
            const normalized = split(value.toLowerCase()).join(' ').replace(/^dense (row|column)$/,'$1 dense');
            if (normalized === 'dense') return 'row dense';
            if (flow.includes(normalized)) return normalized;
            return;
        }
        const mode = autoKeys.includes(key) ? 'auto' : templateKeys.includes(key) ? 'template' : null;
        if (mode && tracks(value,16,mode)) return value;
    }
    function implied(start) { return isName(start) ? start : 'auto'; }
    function expand(key,value,write) {
        if (!Object.hasOwn(shorthands,key) && !lineKeys.includes(key) &&
            !templateKeys.includes(key) && !autoKeys.includes(key)) return false;
        const keys = Object.hasOwn(shorthands,key) ? shorthands[key] : [key];
        let parts;
        if (wide.test(value)) parts = keys.map(() => value.toLowerCase());
        else {
            if (keys.length === 1) parts = [value];
            else if (key === 'grid' || key === 'grid-template') {
                parts = template(value,key === 'grid');
                if (!parts) return false;
            } else {
                parts = split(value,'/');
                if (parts.length > keys.length || parts.some(x => !x) || value.endsWith('/')) return false;
                parts[1] ??= implied(parts[0]);
                if (key === 'grid-area') {
                    parts[2] ??= implied(parts[0]);
                    parts[3] ??= implied(parts[1]);
                }
            }
            for (let i = 0; i < keys.length; i++) {
                parts[i] = longhand(keys[i],parts[i]);
                if (!parts[i]) return false;
            }
        }
        if (write) for (let i = 0; i < keys.length; i++) write(keys[i],parts[i]);
        return true;
    }

    function row(r, s, index, align) {
        const container = s.display === 'grid' || s.display === 'inline-grid';
        if (!container && !s['justify-self'] && !s['grid-column-start'] && !s['grid-column-end'] &&
                !s['grid-row-start'] && !s['grid-row-end']) return;
        r[1] |= 1024 | (container ? 512 : 0);
        const words = r.grid = [index(align,s['justify-self'])];
        for (const k of ['grid-column-start','grid-column-end','grid-row-start','grid-row-end'])
            words.push(...(placement(s[k]) || [0]));
        if (!container) return;
        words.push(index(align,s['justify-items']),Math.max(0,flow.indexOf(s['grid-auto-flow'])));
        let deferred;
        for (const mode of ['template','auto']) for (const axis of ['columns','rows']) {
            const v = s['grid-' + mode + '-' + axis];
            const parsed = tracks(v,s.size,mode) || tracks('',s.size,mode);
            let reference;
            for (const word of parsed.words) {
                if (typeof word === 'number') words.push(word);
                else {
                    (deferred ??= []).push({axis,slot:words.length,value:word,em:s.size,rem:length('1rem')});
                    // A zero-width first pass would temporarily create 10,000
                    // tracks for repeat(auto-fit,minmax(min(100%,90px),1fr)).
                    // Seed auto-repeat with the best available extent. The
                    // subsequent pass uses the measured content box.
                    if (reference == null) {
                        reference = 0;
                        if (/repeat\(\s*auto-/i.test(v)) {
                            const width = axis === 'columns';
                            const viewport = width ? innerWidth : innerHeight;
                            const size = length(width ? s.width : s.height,s.size,viewport);
                            reference = size > 0 ? size : viewport;
                        }
                    }
                    words.push(Math.max(0,length(word,s.size,reference)));
                }
            }
        }
        for (const word of areas(s['grid-template-areas'])?.words ?? [0]) words.push(word);
        return deferred;
    }

    function usedAxis(sizes, px) {
        if (!sizes.length) return 'none';
        const parts = [];
        for (let i = 0; i <= sizes.length; i++) {
            const names = sizes.lines?.get(i);
            if (names) parts.push('[' + names.join(' ') + ']');
            if (i < sizes.length) parts.push(px(sizes[i]));
        }
        return parts.join(' ');
    }
    function used(s, tracks, key, px) {
        if (key === 'grid-auto-columns' || key === 'grid-auto-rows') {
            return split(s[key] || 'auto').map(v => {
                const size = length(v,s.size);
                return Number.isFinite(size) ? px(size) : v;
            }).join(' ');
        }
        if (key === 'grid-template-columns' || key === 'grid-template-rows') {
            if (tracks) return usedAxis(key.endsWith('columns') ? tracks.columns : tracks.rows,px);
            return s[key] || 'none';
        }
        if (key === 'grid-row' || key === 'grid-column' || key === 'grid-area') {
            const parts = shorthands[key].map(k => s[k] || 'auto');
            const first = implied(parts[0]);
            if (parts.length === 4 && parts[3] === implied(parts[1])) {
                parts.pop();
                if (parts[2] === first) parts.pop();
            }
            if (parts.length === 2 && parts[1] === first) parts.pop();
            return parts.join(' / ');
        }
        if (key === 'grid-template' && (!s['grid-template-areas'] || s['grid-template-areas'] === 'none')) {
            const rows = used(s,tracks,'grid-template-rows',px);
            const cols = used(s,tracks,'grid-template-columns',px);
            return rows === 'none' && cols === 'none' ? 'none' : rows + ' / ' + cols;
        }
    }
    return {expand,row,used};
})
