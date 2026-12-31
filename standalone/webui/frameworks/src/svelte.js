import {mount, unmount} from 'svelte';
import {writable} from 'svelte/store';
import Counter from './Counter.svelte';
import {start} from './probe.js';

let active = 0;
const model = writable(0,() => {
    active++;
    return () => active--;
});

start('Svelte',model,() => active,() => model.update(n => n + 1),
    (target,props) => mount(Counter,{target,props}),unmount);
