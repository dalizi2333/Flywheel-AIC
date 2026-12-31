// Produce a classpath override for the built-in demo. Leave the runtime JAR intact.
import { compileTemplate } from '@vue/compiler-sfc'
import { readFileSync, writeFileSync, mkdirSync } from 'node:fs'

const path = 'dev/flywheelui/web/demo.html'
const original = new URL('../src/web/resources/' + path, import.meta.url)
const target = new URL('../build/template-classes/' + path, import.meta.url)
const html = readFileSync(original, 'utf8')
const template = /template: `([\s\S]*?)`/
const match = template.exec(html)
if (!match) throw Error('Expected inline Vue template in ' + original)
const out = compileTemplate({
    filename: 'demo.html', source: match[1], id: 'shape', isProd: true, transformAssetUrls: false,
    compilerOptions: {mode:'function', prefixIdentifiers:true, cacheHandlers:true, hoistStatic:true}
})
if (out.errors.length) throw Error(out.errors.join('\n'))
mkdirSync(new URL('.', target), {recursive:true})
writeFileSync(target, html.replace(template, () => 'render: (() => {\n' + out.code + '\n})()'))
console.log('Wrote ' + target.pathname)
