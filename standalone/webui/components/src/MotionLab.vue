<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, ref } from 'vue'
import { Switch } from '@headlessui/vue'
import { computePosition, flip, offset, shift } from '@floating-ui/dom'

const presets = [400, 800, 1200] as const
type Duration = typeof presets[number]
const duration = ref<Duration>(800)
const open = ref(false)
const repeat = ref(false)
const playing = ref(false)
const progress = ref(0.4)
const anchor = ref<HTMLButtonElement>()
const popup = ref<HTMLDivElement>()
const left = ref(0), top = ref(0)
const send = (value: string) => window.aicSend?.(value)
const curve = (t: number) => t * t * (3 - 2 * t)
const marker = computed(() => ({
    transform: `translate(${progress.value * 332}px, ${-curve(progress.value) * 160}px)`
}))
let frame = 0, origin = 0, positionVersion = 0
let observer: ResizeObserver | undefined

async function positionMenu() {
    const version = ++positionVersion
    if (!open.value || !anchor.value || !popup.value) return
    const point = await computePosition(anchor.value, popup.value, {
        placement: 'bottom-end', strategy: 'fixed',
        middleware: [offset(8), flip(), shift({ padding: 12 })]
    })
    if (!open.value || version !== positionVersion) return
    left.value = Math.round(point.x)
    top.value = Math.round(point.y)
}

async function toggleMenu() {
    open.value = !open.value
    await nextTick()
    if (open.value) await positionMenu()
}

function select(value: Duration) {
    duration.value = value
    open.value = false
    anchor.value?.focus()
    send('duration:' + value)
}
function setRepeat(value: boolean) {
    repeat.value = value
    send('repeat:' + value)
}
function step(time: number) {
    const phase = (time - origin) / duration.value
    progress.value = repeat.value ? phase % 1 : Math.min(1, phase)
    if (progress.value < 1) frame = requestAnimationFrame(step)
    else {
        playing.value = false
        send('finished')
    }
}
function togglePlayback() {
    cancelAnimationFrame(frame)
    playing.value = !playing.value
    if (playing.value) {
        progress.value = 0
        origin = performance.now()
        frame = requestAnimationFrame(step)
    }
    send(playing.value ? 'play' : 'stop')
}
onMounted(() => {
    observer = new ResizeObserver(() => { void positionMenu() })
    observer.observe(anchor.value!)
    window.addEventListener('resize', positionMenu)
})
onUnmounted(() => {
    observer?.disconnect()
    window.removeEventListener('resize', positionMenu)
    cancelAnimationFrame(frame)
})
</script>

<template>
    <main class="studio flex items-center justify-center">
        <section class="shell flex">
            <section class="plot relative">
                <div class="plot-top flex items-center justify-between">
                    <span class="kicker">MOTION LAB</span>
                    <span class="signal flex items-center gap-2"><i class="led"></i> LIVE PREVIEW</span>
                </div>
                <div class="graph absolute">
                    <svg width="356" height="184" viewBox="0 0 356 184">
                        <path stroke="#354c52" stroke-width="1" fill="none"
                            d="M12 12H344M12 52H344M12 92H344M12 132H344M12 172H344 M12 12V172 M95 12V172 M178 12V172 M261 12V172 M344 12V172" />
                        <path stroke="#b4efca" stroke-width="3" fill="none" d="M12 172C122.67 172 233.33 12 344 12"/>
                        <circle cx="12" cy="172" r="5" fill="#b4efca"/>
                        <circle cx="344" cy="12" r="5" fill="#b4efca"/>
                    </svg>
                    <div id="marker" class="marker absolute" :style="marker"></div>
                </div>
                <div class="plot-bottom flex items-center justify-between">
                    <span>Ease in-out</span><span class="time">{{ duration }} ms</span>
                </div>
            </section>
            <aside class="settings">
                <div class="kicker">PLAYBACK</div>
                <h1>Curve editor</h1>
                <div class="label">DURATION</div>
                <button id="duration" ref="anchor" class="select flex items-center justify-between w-full"
                    :aria-expanded="open" @click="toggleMenu">
                    <span>{{ duration }} ms</span>
                    <svg width="14" height="10" viewBox="0 0 14 10">
                        <path stroke="#244449" stroke-width="2" fill="none" d="M1 2L7 8L13 2"/>
                    </svg>
                </button>
                <div class="row flex items-center justify-between">
                    <span>Loop playback</span>
                    <Switch id="repeat" :model-value="repeat" aria-label="Loop playback" class="toggle relative"
                        :class="{ active: repeat }" @update:model-value="setRepeat">
                        <span id="knob" class="knob absolute"></span>
                    </Switch>
                </div>
                <button id="play" class="play flex items-center justify-center w-full" @click="togglePlayback">
                    {{ playing ? 'Stop playback' : 'Play motion' }}
                </button>
            </aside>
        </section>
        <div v-if="open" ref="popup" id="options" class="menu fixed"
            :style="{ left: left + 'px', top: top + 'px' }">
            <button v-for="value in presets" :key="value" :id="'duration-' + value"
                class="option flex items-center justify-between w-full"
                :class="{ chosen: duration === value }" @click="select(value)">
                <span>{{ value }} ms</span><span v-if="duration === value">✓</span>
            </button>
        </div>
    </main>
</template>
