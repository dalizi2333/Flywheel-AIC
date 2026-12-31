// The two fixtures share the host contract and visual design. Each framework
// owns its render tree, event handling, subscription and teardown.
export function start(name, model, subscriptions, increment, mount, unmount) {
    const root = document.getElementById('app');
    let instance, anchor, previous;
    const probe = {
        name, mounts:0, cleanups:0, clicks:0, observed:[], stable:true,
        get subscribers() { return subscriptions(); },
        get connected() { return !!anchor?.isConnected; },
        get replaced() { return !!previous && !previous.isConnected && previous !== anchor; },
        increment,
        mount() {
            if (instance) throw Error('Already mounted');
            instance = mount(root,{model,probe});
        },
        dispose() {
            if (!instance) throw Error('No active root');
            const handle = instance;
            instance = undefined;
            return unmount(handle);
        },
        detachedClick() {
            if (!previous || previous.isConnected) throw Error('Anchor did not detach');
            previous.dispatchEvent(new MouseEvent('click',{bubbles:true,cancelable:true}));
        },
        observe(node, store, count) {
            probe.stable &&= store === model && (!anchor || node === anchor);
            if (probe.observed.at(-1) !== count) probe.observed.push(count);
        },
        click(event) {
            if (!anchor || event.currentTarget !== anchor || !anchor.contains(event.target))
                throw Error('Unexpected event path');
            probe.clicks++;
            window.aicSend(name + '/' + event.target.id + '/' + event.currentTarget.id);
            increment();
        },
        attach(node, store, place) {
            if (anchor || node !== root.querySelector('#anchor') || store !== model)
                throw Error('Incorrect mount identity');
            anchor = node;
            probe.mounts++;
            let frame;
            const measure = () => {
                cancelAnimationFrame(frame);
                frame = requestAnimationFrame(() => {
                    const r = node.getBoundingClientRect();
                    place({left:r.left + 'px', top:r.bottom + 8 + 'px', width:r.width + 'px'});
                });
            };
            window.addEventListener('resize',measure);
            measure();
            return () => {
                cancelAnimationFrame(frame);
                window.removeEventListener('resize',measure);
                previous = node;
                anchor = undefined;
                probe.cleanups++;
            };
        }
    };
    // Host snapshots update the same external store, even when no component
    // is mounted. They do not synthesize click messages.
    window.aicRender = ({count}) => model.set(count);
    window.fixture = probe;
    probe.mount();
}
