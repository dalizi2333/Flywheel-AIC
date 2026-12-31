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

// The menu stays measurable while closed. Only viewport or control size
// changes need Floating UI. A click only changes visibility and focus.
async function positionMenu() {
    const version = ++positionVersion
    if (!anchor.value || !popup.value) return
    const point = await computePosition(anchor.value, popup.value, {
        placement: 'bottom-end', strategy: 'fixed',
        middleware: [offset(8), flip(), shift({ padding: 12 })]
    })
    if (version !== positionVersion) return
    left.value = Math.round(point.x)
    top.value = Math.round(point.y)
}

function toggleMenu() {
    open.value = !open.value
}

function closeMenu() {
    open.value = false
    if (document.activeElement !== anchor.value) anchor.value?.focus({ preventScroll: true })
}

function menuKeys(event: KeyboardEvent) {
    const { key } = event
    if (open.value && (key === 'Escape' || key === 'Tab')) {
        if (key === 'Escape') event.preventDefault()
        // Tab's default action runs before Vue patches the closed menu.
        // Exclude its buttons now, including reverse traversal from the trigger.
        else popup.value!.inert = true
        closeMenu()
        return
    }
    if (key !== 'ArrowDown' && key !== 'ArrowUp' && !(open.value && (key === 'Home' || key === 'End'))) return
    event.preventDefault()
    const buttons = Array.from(popup.value!.querySelectorAll('button'))
    const current = buttons.indexOf(document.activeElement as HTMLButtonElement)
    const next = key === 'Home' ? 0 : key === 'End' ? buttons.length - 1
        : current < 0 ? (key === 'ArrowDown' ? 0 : buttons.length - 1)
        : (current + (key === 'ArrowDown' ? 1 : -1) + buttons.length) % buttons.length
    open.value = true
    void nextTick(() => {
        if (open.value) buttons[next]?.focus({ preventScroll: true })
    })
}

function select(value: Duration) {
    duration.value = value
    closeMenu()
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
    observer.observe(popup.value!)
    window.addEventListener('resize', positionMenu)
})
onUnmounted(() => {
    observer?.disconnect()
    window.removeEventListener('resize', positionMenu)
    cancelAnimationFrame(frame)
})
</script>

<template>
    <main class="studio flex items-center justify-center" @mousedown="open = false">
        <section class="shell flex">
            <section class="plot relative" v-memo="[duration, progress]">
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
                    <span>Ease in-out</span>
                    <span class="time relative" v-memo="[duration]">
                        <span v-for="value in presets" :key="value" class="value" :aria-hidden="duration !== value">{{ value }} ms</span>
                    </span>
                </div>
            </section>
            <aside class="settings">
                <div class="kicker">PLAYBACK</div>
                <h1>Curve editor</h1>
                <div class="label">DURATION</div>
                <button id="duration" ref="anchor" class="select flex items-center justify-between w-full"
                    :aria-expanded="open" aria-controls="options" @mousedown.stop @keydown="menuKeys" @click="toggleMenu">
                    <span class="labels relative" v-memo="[duration]">
                        <span v-for="value in presets" :key="value" class="value" :aria-hidden="duration !== value">{{ value }} ms</span>
                    </span>
                    <svg width="14" height="10" viewBox="0 0 14 10">
                        <path stroke="#244449" stroke-width="2" fill="none" d="M1 2L7 8L13 2"/>
                    </svg>
                </button>
                <div class="row flex items-center justify-between">
                    <span>Loop playback</span>
                    <Switch id="repeat" v-memo="[repeat]" :model-value="repeat" aria-label="Loop playback" class="toggle relative"
                        :class="{ active: repeat }" @update:model-value="setRepeat">
                        <span id="knob" class="knob absolute"></span>
                    </Switch>
                </div>
                <button id="play" v-memo="[playing]" class="play flex items-center justify-center w-full" @click="togglePlayback">
                    {{ playing ? 'Stop playback' : 'Play motion' }}
                </button>
            </aside>
        </section>
        <div ref="popup" id="options" class="menu fixed" :class="{ closed: !open }"
            @mousedown.stop.prevent @keydown="menuKeys" :aria-hidden="!open" :inert="open ? undefined : true"
            :style="{ left: left + 'px', top: top + 'px' }">
            <button v-for="value in presets" :key="value" v-memo="[duration === value]"
                :id="'duration-' + value" :aria-pressed="duration === value"
                class="option flex items-center justify-between w-full"
                :class="{ chosen: duration === value }" @click="select(value)">
                <span>{{ value }} ms</span><span class="tick" aria-hidden="true">✓</span>
            </button>
        </div>
    </main>
</template>
