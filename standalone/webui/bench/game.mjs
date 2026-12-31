import { existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs'
import { join, resolve } from 'node:path'

// Run from standalone/webui. Each file belongs to one real client, never a mock host.
const folder = process.argv[2] ?? '../../neoforge/build/reports/webui'
const out = ['config,host,event,n,metric,min_ms,median_ms,p95_ms,p99_ms,max_ms,first_draw_settled,median_gl_draws,median_upload_B,p95_upload_B']
const fmt = time => Math.round(time / 100) / 10000
function summarize(config,host,kind,rows) {
    const n = rows.length
    const single = rows.filter(r => r.draws === 1 && r.stable_composite_ns === r.first_composite_ns).length
    const counts = rows.map(r => r.total_gl_draw_calls).sort((a,b)=>a-b)
    const bytes = rows.map(r => r.total_upload_bytes).sort((a,b)=>a-b)
    const half = values => (values[Math.floor((n-1)/2)]+values[Math.floor(n/2)])/2
    const gl = counts.every(Number.isFinite) && bytes.every(Number.isFinite)
        ? [half(counts),half(bytes),n >= 20 ? bytes[Math.ceil(n*.95)-1] : ''] : ['','','']
    const metrics = {
        firstComposite: r => r.first_composite_ns - r.input_ns,
        stableComposite: r => r.stable_composite_ns - r.input_ns,
        firstDraw: r => r.first_draw_end_ns - r.input_ns,
        firstQueue: r => r.first_start_ns - r.input_ns,
        firstWorker: r => r.first_ready_ns - r.first_start_ns,
        firstHandoff: r => r.first_received_ns - r.first_ready_ns,
        firstSubmit: r => r.first_draw_end_ns - r.first_draw_start_ns,
        lastVue: r => r.last_vue_ns,
        lastStyle: r => r.last_style_ns,
        lastLayout: r => r.last_layout_ns,
        lastEmit: r => r.last_emit_ns
    }
    for (const [metric,read] of Object.entries(metrics)) {
        const times = rows.map(read).sort((a,b) => a-b)
        if (!times.length || times.some(t => !Number.isFinite(t) || t < 0))
            throw Error('Invalid timing ' + [config,host,kind,metric])
        const p = q => fmt(times[Math.ceil(q*n)-1])
        out.push([config,host,kind,n,metric,fmt(times[0]),fmt((times[Math.floor((n-1)/2)]+times[Math.floor(n/2)])/2),
            n>=20 ? p(.95) : '',n>=100 ? p(.99) : '',fmt(times.at(-1)),single,...gl].join(','))
    }
}
function read(path) {
    const [header,...lines] = readFileSync(path,'utf8').trim().split(/\r?\n/)
    const keys = header.split(',')
    return lines.map(line => {
        const values = line.split(',')
        if (values.length !== keys.length || values.some(value => !value.trim()))
            throw Error('Incomplete sample ' + path)
        const row = Object.fromEntries(keys.map((key,i) => [key,i<2 ? values[i] : Number(values[i])]))
        if (!(row.first_draw_start_ns >= row.input_ns && row.first_draw_end_ns >= row.first_draw_start_ns &&
            row.first_composite_ns >= row.first_draw_end_ns && row.stable_composite_ns >= row.first_composite_ns))
            throw Error('Host clock mismatch in ' + path)
        return row
    })
}
const sources = process.argv.slice(3)
const multiple = sources.length > 0
const startup = []
if (multiple) {
    if (sources.some(source => resolve(source) === resolve(folder))) throw Error('Use a separate output folder')
    if (sources.length < 2) throw Error('Pass an output folder followed by two or more complete runs')
    const seen = new Set()
    for (const [index,source] of sources.entries()) {
        const raw = readFileSync(join(source,'startup.csv'),'utf8').trim().split(/\r?\n/)
        const [header,...entries] = raw
        if (index === 0) startup.push('round,' + header)
        if (entries.length !== 6 || 'round,' + header !== startup[0])
            throw Error('Expected six consistent startup records under ' + source)
        for (const entry of entries) {
            const [config,host,warm] = entry.split(',')
            const key = [index,config,host].join(',')
            const profile = {default:'0',preheat32:'32',preheat256:'256'}
            if (!Object.hasOwn(profile,config) || profile[config] !== warm ||
                !['native','sodium-iris'].includes(host) || seen.has(key))
                throw Error('Unexpected or duplicate startup record ' + key)
            startup.push((index+1) + ',' + entry)
            seen.add(key)
        }
    }
} else sources.push(folder)

const interactions = new Set()
const modes = ['default','preheat32','preheat256']
if (!multiple) modes.push('preheat32-mixed')
for (const config of modes) {
    if (!multiple && !existsSync(join(folder,config))) continue
    for (const [host,prefix] of [['native','webUiTest'], ['sodium-iris','webUiTestCompat']]) {
        if (config === 'preheat32-mixed' && host === 'native') continue // same raw run as preheat32
        const groups = {cold:[],second:[],enter:[],reopen:[],click:[],hover:[]}
        for (const source of sources) {
            const path = join(source,config)
            const warm = read(join(path,prefix+'-latency.csv'))
            const early = read(join(path,prefix+'-early.csv'))
            if (early.map(r => r.mode).join(',') !== 'click,click,enter,click')
                throw Error('Expected click, click, Enter, reopened click')
            if (multiple) {
                // Avoid counting copied logs twice as independent client starts.
                const id = [config,host,early[0].input_ns].join(',')
                if (interactions.has(id)) throw Error('Repeated client ' + id)
                interactions.add(id)
            }
            early.forEach((row,i) => groups[['cold','second','enter','reopen'][i]].push(row))
            for (const kind of ['click','hover']) {
                const rows = warm.filter(row => row.phase === 'sample' && row.mode === kind)
                if (warm.length !== 280 || rows.length !== 120 ||
                    warm.filter(r => r.phase === 'warmup' && r.mode === kind).length !== 20)
                    throw Error('Expected 20 + 120 samples for ' + kind)
                groups[kind].push(...rows)
            }
        }
        for (const [kind,rows] of Object.entries(groups)) summarize(config,host,kind,rows)
    }
}
if (out.length === 1) throw Error('Expected default/, preheat32/ or preheat256/ under ' + folder)
if (multiple) {
    mkdirSync(folder, {recursive:true})
    writeFileSync(join(folder,'startup.csv'), startup.join('\n')+'\n')
}
writeFileSync(join(folder,'game-timings.csv'),out.join('\n')+'\n')
console.log(out.filter(row => /^config|,(cold|reopen|click|hover),\d+,(firstComposite|stableComposite),/.test(row)).join('\n'))
