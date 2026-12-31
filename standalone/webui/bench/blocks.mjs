import { readFileSync, writeFileSync, readdirSync } from 'node:fs'
import { join } from 'node:path'

// In the dedicated long series, compare equal-sized consecutive windows.
// Use the same first 20 warm-ups and nearest-rank tails as summarize.mjs.
const folder = process.argv[2]
if (!folder) throw Error('Pass the 600-sample GL directory')
const windows = new Map()
const runs = readdirSync(folder).filter(f => /^(default|quick)-\d+\.csv$/.test(f)).sort()
if (!runs.length) throw Error('No input files')
for (const file of runs) {
    const [header,...rows] = readFileSync(join(folder,file),'utf8').trim().split(/\r?\n/)
    if (!header.startsWith('open,case,index,total_ns,')) throw Error('Unexpected format ' + file)
    const byCase = new Map()
    for (const line of rows) {
        const [page,kind,rawIndex,rawTime] = line.split(',')
        const i = Number(rawIndex), ns = Number(rawTime)
        if (i === 0) continue
        const key = [file.split('-')[0],page,kind].join(',')
        if (!Number.isSafeInteger(ns) || ns < 0 || i !== 1 + (byCase.get(key) ?? 0))
            throw Error('Invalid sequence in ' + file)
        byCase.set(key, i)
        if (i <= 20) continue
        const id = key + ',' + Math.ceil((i - 20)/120)
        if (!windows.has(id)) windows.set(id,[])
        windows.get(id).push(ns)
    }
    if (byCase.size !== 5 || [...byCase.values()].some(n=>n !== 620)) throw Error('Incomplete ' + file)
}
const data = ['variant,open,case,block,n,p50_ms,p95_ms,p99_ms,max_ms']
for (const [id,ns] of [...windows].sort(([a],[b])=>a.localeCompare(b,'en'))) {
    const n = ns.length
    ns.sort((a,b)=>a-b)
    const stats = [(ns[n/2-1]+ns[n/2])/2,ns[Math.ceil(n*.95)-1],ns[Math.ceil(n*.99)-1],ns.at(-1)]
    data.push([id,n,...stats.map(x=>Number((x/1e6).toFixed(4)))].join(','))
}
writeFileSync(join(folder,'blocks.csv'), data.join('\n')+'\n')
console.log('PASS', windows.size, 'windows from', runs.length, 'JVMs')
