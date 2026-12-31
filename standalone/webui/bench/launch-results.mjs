import { readFileSync, writeFileSync } from 'node:fs'
import { join } from 'node:path'

// Pair the preheat cost with the *same process* that opened the page. In
// particular median(warm + startup) need not equal median(warm) + median(startup).
const folder = process.argv[2]
if (!folder) throw Error('Pass the output directory of launch.ps1')
const read = file => readFileSync(join(folder, file), 'utf8')
const [head, ...lines] = read('summary.csv').trim().split(/\r?\n/)
const fields = head.split(',')
const rows = lines.map(line => {
    const values = line.split(',')
    if (values.length !== fields.length) throw Error('Partial summary row')
    return Object.fromEntries(fields.map((field, i) => [field, values[i]]))
})
const find = (profile, round, page, kind) => {
    const selected = rows.filter(r => r.variant === profile && r.round === round && r.open === page && r.case === kind)
    if (selected.length !== 1) throw Error('Missing or duplicate ' + [profile, round, page, kind])
    if ((kind === 'startup' || kind === 'click-first') && selected[0].n !== '1')
        throw Error('Expected one cold sample for ' + [profile, round, page, kind])
    return selected[0]
}
const median = values => {
    const ordered = [...values].sort((a,b) => a-b)
    if (!ordered.length || ordered.some(x => !Number.isFinite(x) || x < 0)) throw Error('Invalid sample')
    const i = (ordered.length - 1) / 2
    return Number(((ordered[Math.floor(i)] + ordered[Math.ceil(i)]) / 2).toFixed(4))
}
const out = ['profile,round,open,processes,warm_count,warm_ms,warm_alloc_MiB,open_ms,ready_ms,first_click_ms,ready_plus_first_ms,n,click_p50_ms,click_p95_ms,click_p99_ms,hover_p50_ms,hover_p95_ms,hover_p99_ms,click_alloc_B,click_upload_B']
for (const profile of new Set(rows.map(r => r.variant))) {
    const rounds = [...new Set(rows.filter(r => r.variant === profile && r.round !== 'all').map(r => r.round))]
    if (!rounds.length) throw Error('Missing runs for ' + profile)
    const warm = rounds.map(round => {
        const log = read(profile + '-' + round + '.log')
        if (!/^PASS /m.test(log)) throw Error('Incomplete run ' + profile + '-' + round)
        const m = /^Warm-up (\d+) clicks: ([\d.]+) ms, ([\d.]+) MiB allocated on worker/m.exec(log)
        const mode = profile.replace(/^previous-/, '')
        const expected = Number(/^(?:quick|default)(\d+)$/.exec(mode)?.[1] ?? 0)
        if (Number(m?.[1] ?? 0) !== expected) throw Error('Unexpected preheat in ' + profile)
        return m ? m.slice(1).map(Number) : [0,0,0]
    })
    for (const page of ['1','2']) {
        const timing = rounds.map((round,i) => {
            const [count, wait, allocated] = page === '1' ? warm[i] : [0,0,0]
            const open = Number(find(profile,round,page,'startup').p50_ms)
            const first = Number(find(profile,round,page,'click-first').p50_ms)
            return [count, wait, allocated, open, wait + open, first, wait + open + first]
        })
        for (const [i,round] of [...rounds,'all'].entries()) {
            const group = round === 'all' ? timing : [timing[i]]
            const cost = group[0].map((_,c) => median(group.map(sample => sample[c])))
            const click = find(profile,round,page,'click')
            const hover = find(profile,round,page,'hover')
            if (click.n !== hover.n || !Number.isSafeInteger(Number(click.n)) || Number(click.n) < 100)
                throw Error('Incomplete series')
            const tail = row => [row.p50_ms, row.p95_ms, row.p99_ms]
            out.push([profile,round,page,group.length,...cost,click.n,...tail(click),...tail(hover),
                click.alloc_B,click.upload_B].join(','))
        }
    }
}
writeFileSync(join(folder,'launch.csv'),out.join('\n')+'\n')
console.log(out.filter(row => row.includes(',all,') || row.startsWith('profile,')).join('\n'))
