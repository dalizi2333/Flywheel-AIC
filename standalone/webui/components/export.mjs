import { copyFileSync } from 'node:fs'

for (const [source, output] of [['index.html', 'MotionLab.html'], ['NOTICES.txt', 'MotionLab-NOTICES.txt']]) {
    copyFileSync(new URL('./dist/' + source, import.meta.url), new URL('../src/desktop/' + output, import.meta.url))
}
