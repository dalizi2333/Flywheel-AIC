// Evaluating this file yields an initializer. The host passes a trusted, bundled Wasm module.
(base64 => {
    'use strict';
    const module = new WebAssembly.Module(Uint8Array.fromBase64(base64));
    const imports = WebAssembly.Module.imports(module);
    if (imports.length !== 1 || imports[0].module !== 'flywheel' ||
        imports[0].name !== 'measure' || imports[0].kind !== 'function') {
        throw new Error('Unexpected Flywheel layout imports');
    }

    let busy = false;
    let callback;
    let failure;
    const flywheel = {
        measure(index, knownW, knownH, availableW, availableH, ptr) {
            if (failure) return;
            // Keep user exceptions inside JS until Rust has dropped its tree and borrows.
            try {
                const [w, h] = callback(index, knownW, knownH, availableW, availableH);
                if (!Number.isFinite(w) || !Number.isFinite(h) || w < 0 || h < 0) {
                    throw new RangeError('Expected a finite nonnegative measured size');
                }
                const size = new Float32Array(api.memory.buffer, ptr, 2);
                size[0] = w;
                size[1] = h;
            } catch (error) {
                failure = { error };
            }
        }
    };
    function instantiate() {
        return new WebAssembly.Instance(module, { flywheel }).exports;
    }
    let api = instantiate();

    // Taffy returns the sizes of all used tracks. A sparse list after the
    // sizes holds named lines so unnamed grids never encode any strings.
    function readTracks(ptr) {
        const data = new Float32Array(api.memory.buffer,ptr);
        let cursor = 1;
        function axis() {
            const count = data[cursor++];
            const sizes = data.slice(cursor,cursor + count);
            cursor += count;
            const groups = data[cursor++];
            for (let i = 0; i < groups; i++) {
                const index = data[cursor++], names = data[cursor++];
                const list = [];
                for (let j = 0; j < names; j++) {
                    const length = data[cursor++];
                    list.push(String.fromCharCode(...data.subarray(cursor,cursor + length)));
                    cursor += length;
                }
                (sizes.lines ??= new Map()).set(index,list);
            }
            return sizes;
        }
        const tracks = new Map();
        while (cursor < data[0]) {
            const index = data[cursor++];
            tracks.set(index,{columns:axis(),rows:axis()});
        }
        return tracks;
    }

    function layoutTree(rows, width, height, measure) {
        if (busy) throw new Error('Reentrant layout');
        const count = rows.length;
        if (count === 0) return new Float32Array();
        if (!Number.isInteger(count) || count < 1 || count > 16384) {
            throw new RangeError('Expected 1 to 16384 layout rows');
        }
        busy = true;
        callback = measure;
        try {
            const input = api.input(count);
            if (!input) throw new Error('Unable to allocate layout input');
            const buffer = new Float32Array(api.memory.buffer, input, count * 32);
            let extra, words = 0, grid = false;
            for (let i = 0; i < count; i++) {
                const row = rows[i];
                if (row.length !== 32) throw new TypeError('Expected 32 fields in row ' + i);
                buffer.set(row, i * 32);
                if (row[1] & 512) grid = true;
                if (row[1] & 1024) {
                    if (!row.grid?.length) throw new TypeError('Missing grid style in row ' + i);
                    words += row.grid.length;
                    (extra ??= []).push(row.grid);
                }
            }
            if (words) {
                if (!Number.isSafeInteger(words) || words > 1048576) throw new RangeError('Grid input too large');
                const address = api.grid_input(words);
                if (!address) throw new RangeError('Unable to allocate grid input');
                const data = new Float32Array(api.memory.buffer,address,words);
                let offset = 0;
                for (const style of extra) {
                    data.set(style,offset);
                    offset += style.length;
                }
            }
            const output = api.layout(width, height);
            if (failure) throw failure.error;
            if (!output) throw new RangeError('Invalid viewport, tree or layout result');
            // layout may grow linear memory. Reacquire the buffer, then return a JS-owned copy.
            const boxes = new Float32Array(api.memory.buffer, output, count * 4).slice();
            if (grid) boxes.gridTracks = readTracks(api.grid_output());
            return boxes;
        } catch (error) {
            if (error instanceof WebAssembly.RuntimeError) api = instantiate();
            throw error;
        } finally {
            callback = undefined;
            failure = undefined;
            busy = false;
        }
    }
    globalThis.layoutTree = layoutTree;

    // The host can release retained vectors between pages. The page never sees a raw pointer.
    return {
        memoryBytes: () => api.memory.buffer.byteLength,
        release() {
            if (busy) throw new Error('Cannot release during layout');
            api.release();
        }
    };
})
