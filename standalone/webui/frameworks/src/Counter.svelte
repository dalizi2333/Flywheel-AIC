<script>
    import {onMount} from 'svelte';

    let {model,probe} = $props();
    let anchor = $state();
    let position = $state(null);
    onMount(() => probe.attach(anchor,model,box => position = box));
    $effect(() => probe.observe(anchor,model,$model));
</script>

<main id="card">
    <span id="badge">SVELTE</span>
    <h1>Shared counter</h1>
    <div id="controls">
        <button id="anchor" bind:this={anchor} onclick={probe.click}>
            <span id="label">Add one</span>
            <span id="count">{$model}</span>
        </button>
    </div>
    {#if $model > 0 && position}
        <div id="note" style:left={position.left} style:top={position.top} style:width={position.width}>
            Stored value · {$model}
        </div>
    {/if}
</main>
