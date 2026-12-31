import { strict as assert } from 'node:assert'
import { execFileSync } from 'node:child_process'
import { createHash } from 'node:crypto'
import { copyFileSync, mkdtempSync, readFileSync, readdirSync, rmdirSync, unlinkSync, mkdirSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

// Validate the *unpacked final* package. Only the numeric reports and logs go
// into scratch space. No script is loaded from the supplied data directory.
const root = resolve(process.argv[2] ?? '.')
const read = name => readFileSync(join(root, name), 'utf8')
const names = new Set()
const hash = path => createHash('sha256').update(readFileSync(path)).digest('hex').toUpperCase()
const clean = name => name.split('/').every(part => part && part !== '.' && part !== '..') && !/[\\:]/.test(name)
for (const row of read('SHA256SUMS').trimEnd().split(/\r?\n/)) {
    const match = /^([0-9A-F]{64})  (.+)$/.exec(row)
    assert(match && clean(match[2]) && !names.has(match[2]), 'Malformed or duplicate path in SHA256SUMS')
    names.add(match[2])
    assert.equal(hash(join(root, match[2])), match[1], 'Hash mismatch at ' + match[2])
}
function inventory(path = '') {
    for (const entry of readdirSync(join(root, path), {withFileTypes:true})) {
        const name = path + entry.name
        if (entry.isDirectory()) inventory(name + '/')
        else assert(entry.isFile() && (name === 'SHA256SUMS' || names.has(name)), 'Extra entry ' + name)
    }
}
inventory()
console.log('PASS', names.size, 'files checked against SHA256SUMS')

const temp = mkdtempSync(join(tmpdir(), 'flywheel reports-'))
const files = [], dirs = []
const make = path => {
    const full = join(temp, path)
    mkdirSync(full)
    dirs.push(full)
    return full
}
const copy = (source, to) => {
    assert(names.has(source), 'Missing input ' + source)
    copyFileSync(join(root,source), to)
    files.push(to)
}
function regenerate(script, folder, outputs, sources = []) {
    const local = fileURLToPath(new URL(script, import.meta.url))
    files.push(...outputs.map(name => join(folder,name)))
    execFileSync(process.execPath, [local, folder, ...sources], {stdio:['ignore','ignore','inherit']})
}
function compare(derived, expected) {
    assert.equal(hash(derived), hash(join(root, expected)), 'Regenerated data differ at ' + expected)
}
const rawRuns = name => readdirSync(join(root, name)).filter(s => /^([\w.-]+)-(\d+)\.csv$/.test(s))
try {
    const runtime = read('cpu/processes.log').match(/^Runtime SHA256 ([0-9A-F]{64})$/m)?.[1]
    assert(runtime, 'Missing runtime identifier')
    const html = hash(join(root,'demo/MotionLab.html'))
    const previous = hash(join(root,'demo/reference/MotionLab.html'))
    let n = 0
    const counts = {cpu:25,menu:16,gl:9,long:4,'menu-gl':4,async:3}
    for (const [type,count] of Object.entries(counts)) {
        const scratch = make(type)
        const runs = rawRuns(type)
        assert.equal(runs.length, count, 'Unexpected number of samples in ' + type)
        const history = read(type + '/processes.log')
        if (type !== 'async') assert(history.includes('Runtime SHA256 ' + runtime), 'Different runtime in ' + type)
        if (['menu','gl','long','menu-gl'].includes(type))
            assert(history.includes('Current HTML ' + html), 'Different component in ' + type)
        if (type === 'menu') assert(history.includes('Reference HTML ' + previous), 'Different reference page')
        for (const raw of runs) {
            for (const name of [raw, raw.replace(/\.csv$/,'.log')]) copy(type + '/' + name, join(scratch,name))
        }
        regenerate('summarize.mjs', scratch, ['summary.csv','phases.csv'])
        for (const name of ['summary.csv','phases.csv']) compare(join(scratch,name), type + '/' + name)
        if (['gl','long','menu','menu-gl'].includes(type)) {
            const kind = type.startsWith('menu') ? 'select' : 'motion'
            const selected = readFileSync(join(scratch,'summary.csv'),'utf8').split('\n')
                .filter(row => row.startsWith('variant,') || row.includes(',' + kind + ','))
            assert.equal(selected.join('\n')+'\n',read('bench/results/final-' + type + '-' + kind + '.csv'))
        }
        if (type === 'long') {
            regenerate('blocks.mjs', scratch, ['blocks.csv'])
            compare(join(scratch,'blocks.csv'), 'long/blocks.csv')
            compare(join(scratch,'blocks.csv'), 'bench/results/final-long-blocks.csv')
        }
        if (type !== 'async') {
            regenerate('launch-results.mjs', scratch, ['launch.csv'])
            compare(join(scratch,'launch.csv'), type + '/launch.csv')
        }
        compare(join(scratch, type === 'async' ? 'summary.csv' : 'launch.csv'), 'bench/results/final-' + type + '.csv')
        console.log('PASS', type, runs.length, 'JVMs, aggregate and phase data')
        n += runs.length
    }
    const game = make('neoforge')
    const series = []
    for (let i = 1; i <= 3; i++) {
        const run = 'neoforge/round-' + i
        const local = make(run)
        series.push(local)
        copy(run + '/startup.csv', join(local,'startup.csv'))
        for (const config of ['default','preheat32','preheat256']) {
            const prefix = run + '/' + config
            const out = make(prefix)
            assert(read(prefix + '/runtime.txt').includes(runtime), 'Different game runtime in ' + prefix)
            assert.equal(read(prefix + '/comparison.txt').match(/changed 0\//g)?.length, 2,
                'Panel pixel differences in ' + prefix)
            for (const suffix of ['', 'Compat']) {
                const base = 'webUiTest' + suffix
                for (const ending of ['-early.csv','-latency.csv']) copy(prefix + '/' + base + ending, join(out,base+ending))
                const status = read(prefix + '/' + base + '.txt')
                assert(status.startsWith('PASS') && status.includes('shutdown=complete'), 'Incomplete game ' + base)
                assert(status.includes('Sodium+Iris=' + Boolean(suffix)), 'Wrong host in ' + prefix + '/' + base)
                const warm = config === 'default' ? '0' : config.slice('preheat'.length)
                assert(status.includes('preheat=' + warm + ','), 'Unexpected preheat ' + prefix + '/' + base)
            }
        }
        regenerate('game.mjs', local, ['game-timings.csv'])
        compare(join(local,'game-timings.csv'),run + '/game-timings.csv')
    }
    for (const suffix of ['', 'Compat']) {
        const status = read('neoforge/webUiMotionTest' + suffix + '.txt')
        assert(status.includes('PASS Motion Lab') && status.includes(html) && status.includes('shutdown=complete'),
            'Incomplete Motion Lab ' + suffix)
    }
    assert.equal(read('neoforge/motion-comparison.txt').match(/^(open|menu|switch|finished), .*changed 0\//gm)?.length, 4)
    regenerate('game.mjs', game, ['game-timings.csv','startup.csv'], series)
    compare(join(game,'game-timings.csv'),'neoforge/game-timings.csv')
    compare(join(game,'game-timings.csv'),'bench/results/final-game.csv')
    compare(join(game,'startup.csv'),'neoforge/startup.csv')
    compare(join(game,'startup.csv'),'bench/results/final-startup.csv')
    const stage = JSON.parse(read('stage/ready-verification.json'))
    assert.equal(stage.glTests.failures + stage.glTests.errors, 0)
    assert.equal(stage.glTests.total, stage.glTests.passed + stage.glTests.skipped)
    assert.equal(stage.motion.pageSha256, html)
    assert.equal(stage.motion.idleActions + stage.motion.idlePaints, 0)
    assert.equal(stage.fixedV9MatchesBaseline, true)
    for (const [path, expected] of Object.entries(stage.screenshots)) {
        assert(names.has('stage/' + path))
        assert.equal(hash(join(root, 'stage', path)), expected)
    }
    const sweepChecks = JSON.parse(read('stage/ready-quick/checks.json'))
    assert.equal(sweepChecks.stageZipSha256, stage.stageZipSha256)
    assert.deepEqual(sweepChecks.checks, [])
    const samples = 'stage/ready-quick/results.jsonl'
    compare(join(root,samples),'bench/results/final-stage.jsonl')
    const rows = read(samples).trimEnd().split(/\r?\n/).map(line => JSON.parse(line))
    assert.deepEqual(rows.map(r=>r.sweepHz), [30,0])
    for (const row of rows) {
        assert.equal(row.uiBackend, 'flywheel')
        assert.equal(row.frames, sweepChecks.frames)
        assert.equal(row.gpuSamples, row.frames)
        assert.equal(row.gpuRingWaits, 0)
        assert.equal(row.flywheelDrawCalls, row.uiRepaints)
        assert.equal(row.flywheelBytes, row.uiRepaints * 468)
        if (row.sweepHz === 0) assert.equal(row.uiRepaints + row.lightUpdates, 0)
        else assert(row.uiRepaints >= sweepChecks.minimumRepaints)
    }
    for (const [series, count] of [['pages',15], ['components',14]]) {
        const original = readdirSync(join(root, 'pixels', series)).filter(s => s.endsWith('.png'))
        assert.equal(original.length, count)
        for (const file of original) compare(join(root,'pixels',series,file), 'pixels/' + series + '33/' + file)
    }
    console.log('PASS', n, 'desktop runs, 18 game runs, 2 Motion Lab clients, Stage and 29 GL image pairs')
} finally {
    for (const file of files) {
        try { unlinkSync(file) } catch (err) { if (err.code !== 'ENOENT') throw err }
    }
    for (const dir of dirs.reverse()) rmdirSync(dir)
    rmdirSync(temp)
}
