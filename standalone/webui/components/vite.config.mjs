import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import tailwind from '@tailwindcss/vite'
import { readFileSync } from 'node:fs'

// Ship one classic script and inline CSS. Vue comes from the page runtime, so
// Headless UI and the SFC share the same injection, ref and scheduler state.
export default defineConfig({
    plugins: [vue(), tailwind(), {
        name: 'flywheel-inline',
        enforce: 'post',
        generateBundle(_, files) {
            const chunks = Object.values(files).filter(f => f.type === 'chunk')
            const css = Object.values(files).filter(f => f.fileName.endsWith('.css'))
            if (chunks.length !== 1 || css.length !== 1 || chunks[0].dynamicImports.length)
                throw new Error('Expected one self-contained page with a single CSS asset')
            const script = chunks[0].code.replaceAll(/<\/script/gi, '<\\/script')
            const style = String(css[0].source).replaceAll(/<\/style/gi, '<\\/style')
            this.emitFile({ type: 'asset', fileName: 'index.html',
                source: `<!DOCTYPE html><html lang="en"><head><meta charset="utf-8"><title>Motion Lab</title>
<style>${style}</style></head><body><div id="app"></div>
<script>${script}</script></body></html>\n` })
            const notices = ['@headlessui/vue', '@floating-ui/dom', '@floating-ui/core', '@floating-ui/utils', 'tailwindcss']
            for (const [id, info] of Object.entries(chunks[0].modules)) {
                if (!info.renderedLength || !id.includes('/node_modules/')) continue
                const path = id.split('/node_modules/').at(-1)
                if (!notices.some(pkg => path.startsWith(pkg + '/')))
                    throw new Error('Review license for bundled dependency ' + path)
            }
            const entries = notices.map(pkg => pkg + '\n\n' +
                readFileSync(new URL(pkg === '@headlessui/vue' ? './LICENSE-headlessui.txt' :
                    './node_modules/' + pkg + '/LICENSE', import.meta.url), 'utf8'))
            this.emitFile({ type: 'asset', fileName: 'NOTICES.txt', source: entries.join('\n\n') })
        }
    }],
    define: { 'process.env.NODE_ENV': JSON.stringify('production') },
    build: {
        target: 'es2022',
        lib: { entry: 'src/main.ts', formats: ['iife'], name: 'MotionLab', fileName: () => 'motion.js' },
        cssMinify: false,
        rollupOptions: { external: ['vue'], output: { globals: { vue: 'Vue' } } }
    }
})
