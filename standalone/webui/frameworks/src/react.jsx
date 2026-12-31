import React, {useLayoutEffect, useRef, useState, useSyncExternalStore} from 'react';
import {createRoot} from 'react-dom/client';
import {start} from './probe.js';

const listeners = new Set();
let count = 0;
const model = {
    subscribe(listener) {
        listeners.add(listener);
        return () => listeners.delete(listener);
    },
    read:() => count,
    set(value) {
        count = value;
        for (const notify of listeners) notify();
    },
    increment:() => model.set(count + 1)
};

function Counter({model,probe}) {
    const count = useSyncExternalStore(model.subscribe,model.read);
    const anchor = useRef(null);
    const [position,place] = useState(null);
    useLayoutEffect(() => probe.attach(anchor.current,model,place),[model,probe]);
    useLayoutEffect(() => probe.observe(anchor.current,model,count),[count,model,probe]);

    return <main id="card">
        <span id="badge">REACT</span>
        <h1>Shared counter</h1>
        <div id="controls">
            <button id="anchor" ref={anchor} onClick={probe.click}>
                <span id="label">Add one</span>
                <span id="count">{count}</span>
            </button>
        </div>
        {count > 0 && position && <div id="note" style={position}>{'Stored value · ' + count}</div>}
    </main>;
}

start('React',model,() => listeners.size,model.increment,(target,props) => {
    const root = createRoot(target);
    root.render(<Counter {...props}/>);
    return root;
},root => root.unmount());
