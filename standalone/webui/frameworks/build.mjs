import { mkdir, readFile, writeFile } from 'node:fs/promises';
import { build } from 'vite';
import { svelte } from '@sveltejs/vite-plugin-svelte';

const css = await readFile('src/probe.css', 'utf8');
for (const [name, entry] of [['React', 'react.jsx'], ['Svelte', 'svelte.js']]) {
    const id = name.toLowerCase();
    const outDir = 'build/' + id;
    await mkdir(outDir, {recursive:true});
    const result = await build({
        configFile:false,
        publicDir:false,
        plugins:id === 'svelte' ? [svelte({configFile:false,emitCss:false})] : [],
        define:{'process.env.NODE_ENV':'"production"'},
        build:{
            target:'es2022',
            outDir,
            emptyOutDir:false,
            license:{fileName:'LICENSES.md'},
            lib:{entry:'src/' + entry, formats:['iife'], name:'Flywheel' + name, fileName:() => 'fixture.js'}
        }
    });
    const chunks = [result].flat().flatMap(bundle => bundle.output).filter(file => file.type === 'chunk');
    if (chunks.length !== 1 || chunks[0].imports.length || chunks[0].dynamicImports.length)
        throw new Error(name + ' must be one self-contained classic script');
    const script = chunks[0].code.replace(/<\/script/gi,'<\\/script');
    const document = '<!doctype html><html lang="en"><head><meta charset="utf-8"><title>' + name +
        ' counter</title><style>' + css + '</style></head><body class="' + id + '"><div id="app"></div><script>' +
        script + '</script></body></html>\n';
    await writeFile(outDir + '/index.html',document);
    const license = await readFile(outDir + '/LICENSES.md', 'utf8');
    if (!license.includes(id)) throw new Error('Missing bundled licenses for ' + name);
}
