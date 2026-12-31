import { readFileSync, readdirSync, writeFileSync } from 'node:fs'
import { join } from 'node:path'

// The two Java probes only write ASCII identifiers and plain numeric fields.
// Every opening retains all cold samples. Only the first 20 are excluded from steady state.
const folder = process.argv[2] ?? 'build/reports/latency'
const sources = readdirSync(folder).filter(f => /^([a-z][\w.-]*)-(\d+)\.csv$/i.test(f)).sort()
if (!sources.length) throw Error('Expected <variant>-<round>.csv files in ' + folder)
const groups = new Map()
function add(variant, round, row) {
    const key = [variant,round,row.open,row.case].join(',')
    if (!groups.has(key)) groups.set(key,[])
    groups.get(key).push(row)
}
for (const file of sources) {
    const [,variant,round] = /^([a-z][\w.-]*)-(\d+)\.csv$/i.exec(file)
    const [header,...lines] = readFileSync(join(folder,file), 'utf8').trim().split(/\r?\n/)
    const fields = header.split(',')
    if (fields[0] !== 'open' || !fields.includes('total_ns')) throw Error('Unexpected header in ' + file)
    const sequence = new Map()
    for (const line of lines) {
        const values = line.split(',')
        if (values.length !== fields.length || values.some(value => !value.trim())) throw Error(file + ': incomplete row')
        const row = Object.fromEntries(fields.map((name,i) => [name,name === 'case' ? values[i] : Number(values[i])]))
        if (fields.some(k => k !== 'case' && (!Number.isSafeInteger(row[k]) || row[k] < 0)))
            throw Error(file + ': invalid measurement in ' + line)
        if (row.first_ns > row.total_ns) throw Error(file + ': first frame after settled')
        const key = row.open + row.case
        if (row.index && row.index !== (sequence.get(key) || 0) + 1) throw Error(file + ': out of sequence ' + key)
        sequence.set(key,row.index)
        if (row.index === 1) {
            add(variant,round,{...row,case:row.case+'-first'})
            add(variant,'all',{...row,case:row.case+'-first'})
        }
        if (row.index > 0 && row.index <= 20) continue
        add(variant,round,row)
        add(variant,'all',row)
    }
    const expected = sequence.get('1click')
    const paths = ['1click','1hover','2click','2hover']
    if (sequence.has('3motion')) paths.push('3motion')
    if (sequence.has('1select') || sequence.has('2select')) paths.push('1select','2select')
    if (!(expected > 20) || paths.some(key => sequence.get(key) !== expected))
        throw Error('Incomplete openings or uneven sample counts in ' + file)
}
const quantile = (sorted, q) => q === .5
    ? (sorted[Math.floor((sorted.length-1)/2)] + sorted[Math.floor(sorted.length/2)]) / 2
    : sorted[Math.ceil(sorted.length*q)-1]
const format = n => Number(n.toFixed(4))
const columns = ['total_ns','first_ns','queue_ns','worker_ns','handoff_ns','event_ns','checkpoint_ns','vue_ns',
    'style_ns','layout_ns','measure_ns','emit_ns','paint_bridge_ns','raster_ns','text_raster_ns','svg_raster_ns',
    'callbacks_ns','submit_ns','commands','measures','layouts','visits','painted','passes','batches','frames',
    'allocated_B','draws','upload_B']
const result = ['variant,round,open,case,metric,n,min,median,p95,p99,max,mean']
const compact = ['variant,round,open,case,n,min_ms,p50_ms,p95_ms,p99_ms,max_ms,first_frame_ms,alloc_B,upload_B']
for (const [key,rows] of [...groups].sort(([a],[b]) => a.localeCompare(b,'en',{numeric:true}))) {
    const n = rows.length, summary = {}
    for (const column of columns) {
        if (!Object.hasOwn(rows[0],column)) continue
        const values = rows.map(r => r[column] / (column.endsWith('_ns') ? 1e6 : 1)).sort((a,b) => a-b)
        if (values.some(v => !Number.isFinite(v))) throw Error('Mixed schemas for ' + key)
        const median = format(quantile(values,.5))
        const stats = [n,format(values[0]),median,n >= 20 ? format(quantile(values,.95)) : '',
            n >= 100 ? format(quantile(values,.99)) : '',format(values.at(-1))]
        summary[column] = {median,stats}
        result.push([key,column.replace(/_ns$/,'_ms'),...stats,format(values.reduce((a,b) => a+b,0) / n)].join(','))
    }
    compact.push([key,...summary.total_ns.stats,summary.first_ns?.median,summary.allocated_B?.median,
        summary.upload_B?.median].join(','))
}
writeFileSync(join(folder,'phases.csv'),result.join('\n')+'\n')
writeFileSync(join(folder,'summary.csv'),compact.join('\n')+'\n')
console.log('Wrote ' + sources.length + ' runs to ' + join(folder,'summary.csv') + ' and phases.csv')
console.log(compact.filter(line => line.startsWith('variant,') || line.includes(',all,')).join('\n'))
