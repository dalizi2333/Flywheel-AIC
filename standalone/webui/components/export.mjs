import { copyFileSync, readFileSync } from 'node:fs'

const check = process.argv.includes('--check')
for (const [source, output] of [['index.html', 'MotionLab.html'], ['NOTICES.txt', 'MotionLab-NOTICES.txt']]) {
    const from = new URL('./dist/' + source, import.meta.url)
    const to = new URL('../src/desktop/' + output, import.meta.url)
    if (check) {
        // Windows working trees can use different line endings from Vite's output.
        const text = path => readFileSync(path, 'utf8').replaceAll('\r\n', '\n')
        if (text(from) !== text(to)) throw Error(output + ' is stale, run pnpm run export')
        console.log('PASS ' + output)
    } else {
        copyFileSync(from, to)
    }
}
