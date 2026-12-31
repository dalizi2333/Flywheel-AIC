// This is a page-local scheduler. Returning to Java between callbacks lets GraalJS
// drain the same job queue used by promises, LinkeDOM and Vue's nextTick().
((makeTransforms, makeEffects) => hooks => {
    const {css, invalidate} = hooks;
    const transforms = makeTransforms(css);
    const maxId = 0x7fffffff;
    const limit = 65536;
    let now = 0, host = 0, paused = false, closed = false;
    const clock = () => now;
    const error = (name, message) => typeof DOMException === 'function'
        ? new DOMException(message, name) : Object.assign(new Error(message), {name});
    const callable = cb => {
        if (typeof cb !== 'function') throw new TypeError('Expected a function');
        return cb;
    };
    function register(map, value) {
        if (closed) throw error('InvalidStateError', 'Closed page');
        if (map.size >= limit) throw new RangeError('Too many pending callbacks');
        let id = map.lastId || 0;
        do id = id === maxId ? 1 : id + 1;
        while (map.has(id));
        map.lastId = id;
        map.set(id, value);
        return id;
    }
    const timers = new Map(), frames = new Map(), idle = new Map();
    // Timer IDs are implementation-defined. Keep normal timer handles apart
    // from the sequential rAF handles, whose first value must be one.
    timers.lastId = 0x40000000;
    const tasks = [], notifications = [];
    let sequence = 0, nesting = 0, phase = 0, batch, index, budget = 0, delivered = 0;
    // Indexed binary heap. Clearing a distant timer also releases its closure
    // immediately. The sequence number is distinct from the public timer ID.
    const earlier = (a, b) => a.due < b.due || (a.due === b.due && a.sequence < b.sequence);
    function exchange(i, j) {
        const a = tasks[i], b = tasks[j];
        tasks[i] = b;
        tasks[j] = a;
        b.index = i;
        a.index = j;
    }
    function sift(i) {
        while (i && earlier(tasks[i], tasks[(i - 1) >> 1])) {
            exchange(i, (i - 1) >> 1);
            i = (i - 1) >> 1;
        }
        for (let child = i * 2 + 1; child < tasks.length; child = i * 2 + 1) {
            if (child + 1 < tasks.length && earlier(tasks[child + 1], tasks[child])) child++;
            if (!earlier(tasks[child], tasks[i])) break;
            exchange(i, child);
            i = child;
        }
    }
    function remove(task) {
        const i = task.index;
        if (i < 0) return;
        const last = tasks.pop();
        if (last !== task) {
            tasks[i] = last;
            last.index = i;
            sift(i);
        }
        task.index = -1;
    }
    function schedule(task) {
        task.due = now + Math.max(task.delay, task.depth > 5 ? 4 : 0);
        task.sequence = ++sequence;
        task.index = tasks.length;
        tasks.push(task);
        sift(task.index);
    }
    function timer(handler, delay, args, repeat) {
        if (typeof handler !== 'function') {
            const source = String(handler);
            handler = () => (0, eval)(source);
        }
        const task = {handler, args, repeat, delay: Math.max(0, delay | 0), depth: nesting};
        task.id = register(timers, task);
        schedule(task);
        return task.id;
    }
    function clear(id) {
        const task = timers.get(id | 0);
        if (task) {
            remove(task);
            timers.delete(task.id);
        }
    }
    // Posted messages use the task queue but cannot be cancelled with clearTimeout().
    function post(handler, delay = 0) {
        if (tasks.length >= limit) throw new RangeError('Too many pending tasks');
        if (!closed) schedule({handler, delay, depth: -1, args: []});
    }
    function runTask(task) {
        remove(task);
        if (!task.repeat && task.id) timers.delete(task.id);
        nesting = task.depth + 1;
        try {
            task.handler.apply(window, task.args);
        } finally {
            nesting = 0;
            if (task.repeat && timers.get(task.id) === task) {
                task.depth++;
                schedule(task);
            }
        }
    }
    function enqueue(callback) {
        if (notifications.length >= limit) throw new RangeError('Too many pending notifications');
        if (!closed) notifications.push(callable(callback));
    }
    function report(reason) {
        const event = Object.assign(new Event('error', {cancelable: true}),
            {message: String(reason?.message ?? reason), error: reason});
        if (window.dispatchEvent(event) && window.onerror?.(event.message, '', 0, 0, reason) !== true) throw reason;
    }
    const resolved = Promise.resolve();
    function queueMicrotask(callback) {
        callable(callback);
        resolved.then(() => {
            if (!closed) {
                try { callback(); }
                catch (reason) { enqueue(() => { throw reason; }); }
            }
        });
    }
    // LinkeDOM 0.18 only emits childList records for CharacterData writes. A
    // characterData-only observer (also used as a microtask fallback by older
    // frameworks) would never run. Append to its normal pending record queue so
    // takeRecords() and disconnect() remain synchronous. Leave observers using
    // LinkeDOM's mixed childList mode, including the scene, untouched.
    function observeCharacterData() {
        const targets = new WeakMap(), subscriptions = new WeakMap();
        const proto = MutationObserver.prototype;
        const observe = proto.observe, disconnect = proto.disconnect;
        const character = Object.getPrototypeOf(Object.getPrototypeOf(document.createTextNode('')));
        const data = Object.getOwnPropertyDescriptor(character, 'data');
        if (!data?.set) return;
        proto.observe = function(node, options = {}) {
            const settings = {...options};
            if (settings.characterDataOldValue && settings.characterData == null) settings.characterData = true;
            observe.call(this, node, settings);
            targets.get(node)?.delete(this);
            if (settings.characterData && !settings.childList) {
                if (!targets.has(node)) targets.set(node, new Map());
                targets.get(node).set(this, settings);
                if (!subscriptions.has(this)) subscriptions.set(this, new Set());
                subscriptions.get(this).add(node);
            }
        };
        proto.disconnect = function() {
            for (const node of subscriptions.get(this) || []) targets.get(node)?.delete(this);
            subscriptions.delete(this);
            disconnect.call(this);
        };
        Object.defineProperty(character, 'data', {...data, set(value) {
            const oldValue = data.get.call(this);
            data.set.call(this, value);
            const listeners = new Map();
            for (let n = this; n; n = n.parentNode) {
                const registered = targets.get(n);
                if (!registered) continue;
                for (const [observer, opts] of registered) {
                    if (n === this || opts.subtree)
                        listeners.set(observer, listeners.get(observer) || !!opts.characterDataOldValue);
                }
            }
            for (const [observer, keepOld] of listeners) {
                observer.records.push({type:'characterData', target:this, oldValue:keepOld ? oldValue : null,
                    addedNodes:[], removedNodes:[], nextSibling:null, previousSibling:null,
                    attributeName:null, attributeNamespace:null});
                if (!observer.scheduled) {
                    observer.scheduled = true;
                    queueMicrotask(() => {
                        observer.scheduled = false;
                        const records = observer.takeRecords();
                        if (records.length) observer.callback.call(observer, records, observer);
                    });
                }
            }
        }});
    }
    observeCharacterData();
    function requestIdleCallback(callback, options = {}) {
        const timeout = options.timeout == null ? Infinity : Math.max(0, +options.timeout);
        return register(idle, {callback: callable(callback), expires: now + timeout});
    }
    const entries = [];
    const latestMark = name => {
        const mark = entries.findLast(e => e.entryType === 'mark' && e.name === name);
        if (!mark) throw error('SyntaxError', 'Unknown performance mark');
        return mark.startTime;
    };
    function addEntry(name, entryType, startTime, end, detail) {
        const entry = Object.freeze({name: String(name), entryType, startTime, duration: end - startTime, detail});
        if (entries.length >= 1024) entries.shift();
        entries.push(entry);
        return entry;
    }
    function clearEntries(type, name) {
        for (let i = entries.length - 1; i >= 0; i--) {
            const entry = entries[i];
            if (entry.entryType === type && (name === undefined || name === entry.name)) entries.splice(i, 1);
        }
    }
    const performance = {
        timeOrigin: Date.now(), now: clock,
        mark(name, options = {}) {
            const start = options.startTime ?? now;
            return addEntry(name, 'mark', start, start, options.detail ?? null);
        },
        measure(name, start, end) {
            const options = typeof start === 'object' ? start : {start, end};
            const at = point => typeof point === 'string' ? latestMark(point) : point;
            const stop = at(options.end) ?? now;
            const from = at(options.start) ?? (options.duration == null ? 0 : stop - options.duration);
            return addEntry(name, 'measure', from, options.duration == null ? stop : from + options.duration, options.detail ?? null);
        },
        clearMarks(name) { clearEntries('mark', name); },
        clearMeasures(name) { clearEntries('measure', name); },
        getEntries() { return entries.slice().sort((a, b) => a.startTime - b.startTime); },
        getEntriesByName(name, type) { return this.getEntries().filter(e => e.name === name && (!type || type === e.entryType)); },
        getEntriesByType(type) { return this.getEntries().filter(e => e.entryType === type); }
    };
    Object.defineProperty(globalThis, 'performance', {value: performance, configurable: true, writable: true});
    Object.assign(globalThis, {
        queueMicrotask,
        setTimeout(handler, delay, ...args) { return timer(handler, delay, args, false); },
        setInterval(handler, delay, ...args) { return timer(handler, delay, args, true); },
        clearTimeout: clear, clearInterval: clear,
        requestAnimationFrame(callback) { return register(frames, callable(callback)); },
        cancelAnimationFrame(id) { frames.delete(id >>> 0); },
        requestIdleCallback,
        cancelIdleCallback(id) { idle.delete(id >>> 0); }
    });
    Object.defineProperties(document, {
        hidden: {configurable: true, get: () => paused},
        visibilityState: {configurable: true, get: () => paused ? 'hidden' : 'visible'}
    });

    // Event handler properties live in the same listener list as addEventListener.
    function handlers(prototype, ...events) {
        for (const type of events) {
            const assigned = new WeakMap();
            Object.defineProperty(prototype, 'on' + type, {
                configurable: true, enumerable: true,
                get() { return assigned.get(this)?.value ?? null; },
                set(value) {
                    const listener = assigned.get(this);
                    if (typeof value !== 'function') {
                        if (listener) this.removeEventListener(type, listener);
                        assigned.delete(this);
                    } else if (listener) {
                        listener.value = value;
                    } else {
                        const receive = event => receive.value.call(this, event);
                        receive.value = value;
                        assigned.set(this, receive);
                        this.addEventListener(type, receive);
                        if (type === 'message') this.start();
                    }
                }
            });
        }
    }
    const token = Symbol('internal');
    const signals = new WeakMap();
    function abort(signal, reason = error('AbortError', 'The operation was aborted')) {
        if (signal.aborted) return;
        // Assign the reasons first. Listeners on a source can inspect a dependent
        // signal synchronously, before its own abort event has been dispatched.
        const pending = new Set([signal]);
        for (const current of pending) {
            const state = signals.get(current);
            state.reason = reason;
            for (const dependent of state.dependents) if (!dependent.aborted) pending.add(dependent);
            state.dependents.clear();
            for (const source of state.sources) signals.get(source).dependents.delete(current);
            state.sources.clear();
        }
        for (const current of pending) current.dispatchEvent(Object.assign(new Event('abort'), {isTrusted:true}));
    }
    class AbortSignal extends EventTarget {
        constructor(key) {
            if (key !== token) throw new TypeError('Illegal constructor');
            super();
            signals.set(this, {reason: undefined, dependents: new Set(), sources: new Set()});
        }
        get reason() { return signals.get(this).reason; }
        get aborted() { return this.reason !== undefined; }
        throwIfAborted() { if (this.aborted) throw this.reason; }
        static abort(reason) {
            const signal = new AbortSignal(token);
            abort(signal, reason);
            return signal;
        }
        static timeout(ms) {
            ms = Math.trunc(+ms);
            if (!Number.isSafeInteger(ms) || ms < 0) throw new TypeError('Invalid timeout');
            const signal = new AbortSignal(token);
            post(() => abort(signal, error('TimeoutError', 'The operation timed out')), ms);
            return signal;
        }
        static any(list) {
            const sources = [...list];
            if (sources.some(s => !signals.has(s))) throw new TypeError('Expected AbortSignal');
            const first = sources.find(s => s.aborted);
            if (first) return AbortSignal.abort(first.reason);
            const signal = new AbortSignal(token);
            for (const s of sources) {
                signals.get(s).dependents.add(signal);
                signals.get(signal).sources.add(s);
            }
            return signal;
        }
    }
    handlers(AbortSignal.prototype, 'abort');
    class AbortController {
        #signal = new AbortSignal(token);
        get signal() { return this.#signal; }
        abort(reason) { abort(this.signal, reason); }
    }

    const endpoints = new WeakMap();
    const dataError = () => error('DataCloneError', 'Value cannot be cloned or transferred');
    function clone(value, transfer = [], sender = null) {
        const copies = new Map(), moved = new Set(), ports = [];
        for (const item of transfer) {
            if (moved.has(item) || item === sender) throw dataError();
            moved.add(item);
            if (item instanceof MessagePort && endpoints.has(item)) {
                const next = new MessagePort(token);
                copies.set(item, next);
                ports.push(next);
            } else if (!(item instanceof ArrayBuffer) || typeof item.transfer !== 'function' || item.detached) {
                throw dataError();
            }
        }
        function copy(input) {
            if (typeof input === 'symbol' || typeof input === 'function') throw dataError();
            if (input === null || typeof input !== 'object') return input;
            if (copies.has(input)) return copies.get(input);
            let output;
            if (input === globalThis || input === window || input instanceof EventTarget ||
                input instanceof Promise || input instanceof WeakMap || input instanceof WeakSet) throw dataError();
            if (input instanceof Date) output = new Date(+input);
            else if (input instanceof RegExp) output = new RegExp(input.source, input.flags);
            else if (input instanceof ArrayBuffer) {
                if (input.detached) throw dataError();
                output = input.slice(0);
            } else if (ArrayBuffer.isView(input)) {
                const buffer = copy(input.buffer);
                output = input instanceof DataView ? new DataView(buffer, input.byteOffset, input.byteLength) :
                    new input.constructor(buffer, input.byteOffset, input.length);
            } else if (input instanceof Error) {
                output = new Error(input.message);
                output.name = input.name;
            } else if (input instanceof Map) output = new Map();
            else if (input instanceof Set) output = new Set();
            else if (Array.isArray(input)) output = new Array(input.length);
            else if (Object.prototype.toString.call(input) === '[object Object]') output = {};
            else throw dataError();
            copies.set(input, output);
            if (input instanceof Map) {
                for (const [key, item] of input) output.set(copy(key), copy(item));
            } else if (input instanceof Set) {
                for (const item of input) output.add(copy(item));
            } else if (input instanceof Error) {
                if ('cause' in input) output.cause = copy(input.cause);
            } else if (Array.isArray(input) || Object.getPrototypeOf(output) === Object.prototype) {
                for (const key of Object.keys(input)) {
                    Object.defineProperty(output, key, {value: copy(input[key]), writable: true, enumerable: true, configurable: true});
                }
            }
            return output;
        }
        const data = copy(value);
        // Commit transfers only after serializing the entire graph successfully.
        for (const item of moved) {
            if (item instanceof ArrayBuffer) item.transfer();
            else {
                const endpoint = endpoints.get(item);
                endpoint.port = copies.get(item);
                endpoint.started = false;
                endpoints.delete(item);
                endpoints.set(endpoint.port, endpoint);
            }
        }
        return {data, ports};
    }
    class MessageEvent extends Event {
        constructor(type, init = {}) {
            super(type, init);
            this.data = 'data' in init ? init.data : null;
            this.origin = init.origin ?? '';
            this.lastEventId = init.lastEventId ?? '';
            this.source = init.source ?? null;
            this.ports = Object.freeze(Array.from(init.ports ?? []));
        }
    }
    function deliver(endpoint, packet) {
        if (endpoint.port == null) return;
        if (endpoint.started) {
            post(() => {
                if (endpoint.started) endpoint.port.dispatchEvent(Object.assign(new MessageEvent('message', packet), {isTrusted:true}));
                else if (endpoint.port) endpoint.waiting.push(packet);
            });
        } else {
            if (endpoint.waiting.length >= limit) throw new RangeError('Too many queued messages');
            endpoint.waiting.push(packet);
        }
    }
    class MessagePort extends EventTarget {
        constructor(key) {
            if (key !== token) throw new TypeError('Illegal constructor');
            super();
        }
        start() {
            const endpoint = endpoints.get(this);
            if (!endpoint || endpoint.started) return;
            endpoint.started = true;
            for (const packet of endpoint.waiting) deliver(endpoint, packet);
            endpoint.waiting.length = 0;
        }
        postMessage(value, options = {}) {
            const endpoint = endpoints.get(this);
            const packet = clone(value, Array.isArray(options) ? options : options?.transfer, this);
            if (endpoint?.peer && !packet.ports.includes(endpoint.peer.port)) deliver(endpoint.peer, packet);
        }
        close() {
            const endpoint = endpoints.get(this);
            if (!endpoint) return;
            if (endpoint.peer) endpoint.peer.peer = null;
            endpoint.peer = endpoint.port = null;
            endpoint.started = false;
            endpoint.waiting.length = 0;
            endpoints.delete(this);
        }
    }
    handlers(MessagePort.prototype, 'message', 'messageerror');
    class MessageChannel {
        constructor() {
            const a = new MessagePort(token), b = new MessagePort(token);
            const left = {port: a, waiting: [], started: false}, right = {port: b, waiting: [], started: false};
            left.peer = right;
            right.peer = left;
            endpoints.set(a, left);
            endpoints.set(b, right);
            Object.defineProperties(this, {port1: {value: a}, port2: {value: b}});
        }
    }
    Object.assign(globalThis, {AbortController, AbortSignal, MessageChannel, MessagePort, MessageEvent,
        structuredClone(value, options) { return clone(value, options?.transfer).data; }});

    const effects = makeEffects({css, transforms, clock, invalidate, enqueue, error, handlers, flush: hooks.flush});
    function elapsed(value) {
        value = +value;
        if (!Number.isFinite(value) || value < host) throw new RangeError('Expected nondecreasing host milliseconds');
        const delta = value - host;
        host = value;
        return delta;
    }
    function sync(value) {
        if (closed) throw error('InvalidStateError', 'Closed page');
        const delta = elapsed(value);
        if (!paused) now += delta;
    }
    function begin(value) {
        sync(value);
        if (paused) return;
        phase = 1;
        batch = null;
        budget = 256;
        delivered = 0;
    }
    function pump() {
        if (closed || paused) return false;
        if (notifications.length && delivered < 512) {
            delivered++;
            notifications.shift()();
            return true;
        }
        if (phase === 1) {
            if (budget > 0 && tasks.length && tasks[0].due <= now) {
                budget--;
                runTask(tasks[0]);
                return true;
            }
            phase = 2;
            // Allow finished/ready promise jobs to run before animation events.
            if (effects.tick()) return true;
        }
        if (phase === 2) {
            // Snapshot only handles. An earlier callback or its microtasks can
            // still cancel a later callback. Nested rAF waits for the next frame.
            if (!batch) {
                batch = [...frames.keys()];
                index = 0;
            }
            while (index < batch.length) {
                const id = batch[index++], callback = frames.get(id);
                if (callback) {
                    frames.delete(id);
                    callback.call(window, now);
                    return true;
                }
            }
            phase = 3;
            batch = [...idle.keys()];
            index = 0;
        }
        if (phase === 3) {
            while (index < batch.length) {
                const id = batch[index++], job = idle.get(id);
                if (job) {
                    idle.delete(id);
                    const didTimeout = job.expires <= now;
                    job.callback.call(window, {didTimeout, timeRemaining: () => didTimeout ? 0 : 5});
                    return true;
                }
            }
            phase = 0;
            batch = null;
        }
        return false;
    }
    function step() {
        try { return pump(); }
        catch (reason) {
            report(reason);
            return true;
        }
    }
    function next() {
        if (closed || paused) return Infinity;
        if (notifications.length || frames.size || idle.size) return 0;
        const timerDelay = tasks.length ? Math.max(0, tasks[0].due - now) : Infinity;
        return Math.min(timerDelay, effects.next());
    }
    function pause() {
        if (paused || closed) return;
        paused = true;
        phase = 0;
        batch = null;
        document.dispatchEvent(new Event('visibilitychange'));
    }
    function resume(value = host) {
        if (!paused || closed) return;
        elapsed(value);
        paused = false;
        document.dispatchEvent(new Event('visibilitychange'));
    }
    function close() {
        if (closed) return;
        closed = true;
        effects.close();
        batch = null;
        timers.clear();
        frames.clear();
        idle.clear();
        tasks.length = notifications.length = entries.length = 0;
    }
    return {
        begin, sync, step, next, pause, resume, close, enqueue,
        pending:() => notifications.length > 0,
        style: effects.style, afterLayout: effects.afterLayout, hasEffects: effects.hasEffects,
        matrix: transforms.matrix, multiply: transforms.multiply, computedTransform: transforms.computedTransform
    };
})
