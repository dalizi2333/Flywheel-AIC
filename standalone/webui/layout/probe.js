(base64, handle, measureText) => {
    'use strict';
    function row(parent = -1, width = NaN, height = NaN) {
        const values = new Float32Array(32);
        values[0] = parent;
        values[7] = 1;
        values.fill(NaN, 9, 16);
        values.fill(NaN, 26, 30);
        values[9] = width;
        values[10] = height;
        return values;
    }

    function box(rects, i, ...expected) {
        const actual = rects.slice(4 * i, 4 * i + 4);
        if (actual.length !== 4 || !actual.every((v, j) => Math.abs(v - expected[j]) < 0.001)) {
            throw new Error('Box ' + i + ' expected ' + expected + ', got ' + actual);
        }
    }

    function rejects(work, pattern) {
        try {
            work();
        } catch (error) {
            if (pattern.test(error.message)) return;
            throw error;
        }
        throw new Error('Missing exception ' + pattern);
    }

    function font(text) {
        const root = row();
        root[4] = 1;
        const label = row(0);
        label[1] = 4;
        return layoutTree([root, label], 512, 128, (index, kw, kh, aw, ah) => {
            if (index !== 1 || [kw, kh, aw, ah].some(v => typeof v !== 'number')) {
                throw new Error('Unexpected measurement request');
            }
            const size = measureText(text);
            return [size[0], size[1]];
        }).slice(6, 8);
    }

    // Keep one hand-encoded row here. This also catches a coordinated change
    // in css-grid.js and Rust that would silently change the Wasm interface.
    function grid() {
        const container = row();
        container[1] = 512 | 1024;
        container[16] = container[17] = 10;
        container.grid = [
            0,0,0,0,0, 0,0,             // item defaults, justify-items, auto-flow
            1,3,1, 1,0,5,1, 0,0,         // repeat(3,minmax(0,1fr))
            1,2,1, 1,0,5,1, 0,0,         // repeat(2,minmax(0,1fr))
            0,0,0                         // auto columns/rows, named areas
        ];
        const wide = row(0), tall = row(0);
        wide[1] = tall[1] = 1024;
        wide.grid = [0,2,2,0,0,0];       // column span 2
        tall.grid = [0,1,3,0,1,1,1,-1];  // last column, row 1 / -1
        const rows = [container,wide,tall,row(0)];
        const retained = layoutTree(rows,320,210);
        box(retained,1,0,0,210,100);
        box(retained,2,220,0,100,210);
        box(retained,3,0,110,100,100);
        box(layoutTree(rows,620,110),2,420,0,200,110);
        const broken = row();
        broken[1] = 512 | 1024;
        rejects(() => layoutTree([broken],320,210),/Missing grid/);
        broken.grid = container.grid.slice(0,-1);
        rejects(() => layoutTree([broken],320,210),/Invalid/);
        broken.grid = [...container.grid,0];
        rejects(() => layoutTree([broken],320,210),/Invalid/);
        broken.grid = [NaN];
        rejects(() => layoutTree([broken],320,210),/Invalid/);
        handle.release();
        const used = retained.gridTracks.get(0);
        if (used.columns.join() !== '100,100,100' || used.rows.join() !== '100,100')
            throw new Error('Lost used tracks after releasing layout memory');
        box(layoutTree(rows,320,210),3,0,110,100,100);
    }

    function check() {
        const root = row();
        root[4] = 3; // align-items:center
        root[16] = 10;
        root.set([10, 8, 10, 8], 18);
        const fixed = row(0, 40, 30);
        const percent = row(0, 0.25, 20);
        percent[8] = 1;
        percent[11] = 50;
        percent[13] = 70;
        percent[22] = 5;
        const grow = row(0, NaN, 20);
        grow[6] = 1;
        grow[15] = 0;
        const absolute = row(3);
        absolute[1] = 1;
        absolute[8] = 1 << (26 - 9);
        absolute.set([0.1, 3, 4, 5], 26);
        const hidden = row(0, 500, 500);
        hidden[1] = 2;
        const rows = [root, fixed, percent, grow, absolute, hidden];
        const retained = layoutTree(rows, 320, 120);
        box(retained, 0, 0, 0, 320, 120);
        box(retained, 1, 10, 45, 40, 30);
        box(retained, 2, 65, 50, 70, 20);
        box(retained, 3, 145, 50, 165, 20);
        box(retained, 4, 161.5, 53, 144.5, 12);
        box(retained, 5, 0, 0, 0, 0);
        box(layoutTree(rows, 200, 80), 2, 65, 30, 50, 20);
        box(layoutTree(rows, 246, 80), 2, 65, 30, 56.5, 20);

        const heavy = row(0, 100, 20);
        heavy[7] = 3;
        box(layoutTree([row(), row(0, 100, 20), heavy], 100, 20), 2, 75, 0, 25, 20);
        const col = row();
        col[2] = 1;
        col[3] = 4;
        col[4] = 2;
        box(layoutTree([col, fixed, fixed], 100, 120), 2, 60, 90, 40, 30);
        const content = row(0, 20, 10);
        content[1] = 16;
        content.fill(2, 18, 22);
        box(layoutTree([row(), content], 64, 64), 1, 0, 0, 24, 14);
        const wrap = row();
        wrap[1] = 32;
        wrap[17] = 5;
        wrap[31] = 1;
        box(layoutTree([wrap, fixed, fixed], 60, 100), 2, 0, 35, 40, 30);
        const block = row();
        block[1] = 8;
        box(layoutTree([block, fixed, fixed], 100, 90), 2, 0, 30, 40, 30);

        const body = row();
        body[1] = 16 | 128; // content-box, static
        body.set([10, 8, 10, 8], 18);
        body.set([5, 3, 5, 3], 22);
        const parent = row(0, 200, 60);
        parent[22] = 4;
        const wrapper = row(1, 60, 40);
        wrapper[1] = 128;
        wrapper.set([15, 5], 22);
        wrapper[26] = 300; // ignored on static boxes
        const badge = row(2, 30, 10);
        badge[1] = 1;
        badge.set([7, 9], 26);
        const overlay = row(2, 30, 10);
        overlay[1] = 256;
        overlay.set([10, 5], 28);
        const placed = layoutTree([body, parent, wrapper, badge, overlay], 320, 100);
        box(placed, 0, 5, 3, 310, 94);
        box(placed, 1, 19, 11, 200, 60);
        box(placed, 2, 34, 16, 60, 40);
        box(placed, 3, 26, 20, 30, 10);
        box(placed, 4, 280, 85, 30, 10);
        body[9] = 120;
        box(layoutTree([body], 320, 100), 0, 5, 3, 140, 94);
        grid();

        rejects(() => layoutTree([root, row(1)], 10, 10), /Invalid/);
        rejects(() => layoutTree([root], NaN, 10), /Invalid/);
        rejects(() => layoutTree([row(-1, Infinity)], 10, 10), /Invalid/);
        rejects(() => layoutTree([[1]], 10, 10), /32 fields/);
        rejects(() => layoutTree({ length: 16385 }, 10, 10), /16384/);
        const deep = Array.from({length: 49}, (_, i) => row(i - 1, 32, 8));
        box(layoutTree(deep, 32, 8), 48, 0, 0, 32, 8);
        rejects(() => layoutTree(Array.from({length: 50}, (_, i) => row(i - 1)), 10, 10), /Invalid/);
        const leaf = row(0);
        leaf[1] = 4;
        rejects(() => layoutTree([root, leaf], 100, 100, () => [NaN, 1]), /measured size/);
        rejects(() => layoutTree([root, leaf], 100, 100,
            () => layoutTree([root], 32, 32)), /Reentrant/);
        box(layoutTree([root, leaf], 100, 100, () => [25, 8]), 1, 10, 46, 25, 8);

        const before = handle.memoryBytes();
        const many = Array(16384).fill(row(0, 1, 1));
        many[0] = row();
        box(layoutTree(many, 16383, 1), 16383, 16382, 0, 1, 1);
        const after = handle.memoryBytes();
        if (after <= before) throw new Error('Memory growth path was not exercised');
        handle.release();
        box(layoutTree(rows, 320, 120), 3, 145, 50, 165, 20);
        box(retained, 4, 161.5, 53, 144.5, 12);
        return 'flex, block, grid, %, wrap, absolute, fixed, static, resize, error recovery, ownership, growth ' +
            before + ' → ' + after + ' B';
    }

    // A separate instance isolates typed-array copies from layout and row packing.
    const module = new WebAssembly.Module(Uint8Array.fromBase64(base64));
    const imports = WebAssembly.Module.imports(module).map(i => i.module + '.' + i.name);
    const exports = WebAssembly.Module.exports(module).map(i => i.name);
    const api = new WebAssembly.Instance(module, {flywheel: {measure() {
        throw new Error('Unexpected intrinsic measurement in benchmark');
    }}}).exports;
    const count = 129;
    const rows = Array(count).fill(row(0, 2, 4));
    rows[0] = row();
    const packed = new Float32Array(count * 32);
    rows.forEach((r, i) => packed.set(r, 32 * i));
    const input = api.input(count);
    new Float32Array(api.memory.buffer, input, packed.length).set(packed);
    const output = api.layout(512, 16);
    const src = new Float32Array(api.memory.buffer, input, packed.length);
    const dst = new Float32Array(api.memory.buffer, output, count * 4);
    const copy = new Float32Array(dst.length);
    box(dst, count - 1, 254, 0, 2, 4);

    function verify(sum, iterations) {
        // Root width alternates 512/513. The last child starts at x=254.
        if (sum !== (512 + 254) * iterations + Math.floor(iterations / 2)) {
            throw new Error('Stale layout benchmark data');
        }
        return sum;
    }

    return {
        abi: 'imports [' + imports + '], exports [' + exports + ']',
        check, font, count,
        copy(iterations) {
            let sum = 0;
            for (let i = 0; i < iterations; i++) {
                packed[9] = 512 + (i & 1);
                src.set(packed);
                copy.set(dst);
                sum += src[9] + copy[copy.length - 4];
            }
            return verify(sum, iterations);
        },
        frame(iterations) {
            let sum = 0;
            for (let i = 0; i < iterations; i++) {
                const rects = layoutTree(rows, 512 + (i & 1), 16);
                sum += rects[2] + rects[rects.length - 4];
            }
            return verify(sum, iterations);
        },
        close() {
            api.release();
            if (api.layout(512, 16) !== 0) throw new Error('Released input still usable');
        }
    };
}
