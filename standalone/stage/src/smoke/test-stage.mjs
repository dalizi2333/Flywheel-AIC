// node standalone/stage/src/smoke/test-stage.mjs <project> [--window|--hidden] [--models=<V10 snapshot root>]
// Run against an unpacked Stage distribution. Only the private project copy is edited.
import { spawn } from 'node:child_process';
import { createInterface } from 'node:readline';
import path from 'node:path';
import os from 'node:os';
import fs from 'node:fs';
import { fileURLToPath } from 'node:url';
import assert from 'node:assert/strict';
import { once } from 'node:events';

const project = path.resolve(process.argv[2]);
const game = fs.existsSync(path.join(project,'game.json'));
const library = fs.existsSync(path.join(project,"dialogue"));
const video = game && fs.readFileSync(path.join(project,'pages.js'),'utf8').includes('"set_window"');
const display = game && fs.readFileSync(path.join(project,'pages.js'),'utf8').includes('"set_display"');
const lights = fs.existsSync(path.join(project, 'shaders', 'light', 'labpbr.glsl'));
const filters = fs.existsSync(path.join(project, 'shaders', 'ui.glsl'));
const mount = process.argv.find(arg => arg.startsWith('--models='))?.slice(9);
const hidden = process.argv.includes('--hidden');
const windowed = hidden || process.argv.includes('--window');
const page = 'flywheel.html';
const target = process.env.STAGE_HOME ?? fileURLToPath(new URL('../../build/install/stage/', import.meta.url));
const javaHome = process.env.GRAALVM_HOME ?? process.env.JAVA_HOME;
const java = javaHome ? path.join(javaHome, 'bin', process.platform === 'win32' ? 'java.exe' : 'java') : 'java';
const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'flywheel-stage-'));
try {
    for (const file of mount ? ['game.json','cast.json','pages.js','locales','shaders','motion.js']
        : ['model', 'mare-io.fwskin', 'mare-faces.json', 'cast.json',
        ...(fs.existsSync(path.join(project, page)) ? [page] : []),
        ...(library ? ['dialogue','shaders',...(fs.existsSync(path.join(project,'voices')) ? ['voices'] : [])] : []),
        ...(game ? ['game.json','locales','pages.js','rehearsal.js','sunset.js'] : ['story.js'])]) {
        fs.cpSync(path.join(project, file), path.join(dir, file), { recursive: true, dereference: true });
    }
    // This document must never be parsed or executed by the Stage host.
    fs.writeFileSync(path.join(dir, 'ui.html'), '<script>throw Error("legacy page executed")</script>');
    await testStage(false);
    if (game && !mount) await testStage(true);
    assert.equal(fs.readFileSync(path.join(dir, 'ui.html'), 'utf8'), '<script>throw Error("legacy page executed")</script>');
} finally {
    fs.rmSync(dir, {recursive: true, force: true, maxRetries: 3});
}

async function testStage(second) {
    const file = path.join(dir, game ? 'game.json' : 'story.js');
    const ui = path.join(dir, page);
    const source = fs.readFileSync(file, 'utf8');
    const html = fs.existsSync(ui) ? fs.readFileSync(ui, 'utf8') : null;
    const child = spawn(java, [
        '--enable-native-access=ALL-UNNAMED', '-Dstdout.encoding=UTF-8', '-Dstderr.encoding=UTF-8',
        ...(mount ? ['-Daic.modelRoot=' + path.resolve(mount)] : []),
        ...(hidden ? ['-Daic.hidden=true', '-Daic.mute=true'] : []),
        '-Daic.saves=' + path.join(dir,'saves'), '-cp', path.join(target, 'lib', '*'),
        'dev.engine_room.flywheel.stage.Stage', '--debug', '--console', file, ...(windowed ? [] : ['--headless'])
    ], {windowsHide: true, stdio: ['pipe', 'pipe', 'inherit']});
    const exit = once(child, 'exit');
    const timer = setTimeout(() => child.kill(), 120000);
    const lines = createInterface({input: child.stdout});
    function readLine(prefix) {
        return new Promise((resolve, reject) => {
            const close = () => reject(new Error('Stage closed before ' + prefix));
            const match = line => {
                if (!line.startsWith(prefix)) return;
                lines.off('line', match);
                lines.off('close', close);
                resolve(line);
            };
            lines.on('line', match);
            lines.once('close', close);
        });
    }

    let url, counter = 0;
    async function rpc(method, params = {}) {
        const msg = {jsonrpc: '2.0', method, params};
        if (!method.startsWith('notifications/')) msg.id = ++counter;
        const response = await fetch(url, {
            method: 'POST',
            headers: {'Content-Type': 'application/json', Accept: 'application/json, text/event-stream',
                'MCP-Protocol-Version': '2025-11-25'},
            body: JSON.stringify(msg)
        });
        const raw = await response.text();
        if (!msg.id) return assert.equal(response.status, 202);
        assert.equal(response.status, 200, raw);
        const sse = response.headers.get('content-type').startsWith('text/event-stream');
        assert.equal(sse, method === 'tools/call');
        const body = JSON.parse(sse ? raw.split('\n').find(line => line.startsWith('data: ')).slice(6) : raw);
        assert.equal(body.id, msg.id);
        assert.ok(!body.error, raw);
        return body.result;
    }
    async function call(name, args = {}, fail = false) {
        const result = await rpc('tools/call', {name, arguments: args});
        assert.equal(result.isError, fail, result.content[0].text);
        return result.structuredContent;
    }
    async function waitForView(expected = windowed ? 'flywheel' : 'headless') {
        for (let i = 0; i < 450; i++) {
            if ((await call('state')).view === expected) return;
            await new Promise(resolve => setTimeout(resolve, 100));
        }
        throw Error('Stage view not ready: ' + expected);
    }

    try {
        url = (await readLine('STAGE_MCP ')).split(' ')[1];
        assert.ok(url.startsWith('http://127.0.0.1:'));
        const info = await rpc('initialize', {protocolVersion: '2025-11-25', capabilities: {},
            clientInfo: {name: 'stage-smoke', version: '1'}});
        assert.equal(info.protocolVersion, '2025-11-25');
        await rpc('notifications/initialized');
        if (mount) {
            await waitForView();
            await testMotion(call);
            console.log('STAGE_MOTION_PASS', (await call('state')).view, 'actors=2 clips=24 steps=7');
            return;
        }
        if (game) {
            assert.equal(info.capabilities.tools.listChanged, true);
            await waitForView();
            const uiState = await call('state');
            if (html === null) {
                assert.equal(uiState.ui, 'builtin');
                assert.match(uiState.uiMigration, /flywheel\.html/);
                console.log('LEGACY_PAGE_IGNORED_PASS');
            } else {
                assert.equal(path.basename(uiState.ui), page);
                assert.equal(uiState.uiMigration, undefined);
            }
            if (windowed && !second) {
                // Exercise native recovery through the real project reload path.
                fs.writeFileSync(ui, '<html><body><script>throw Error("intentional Stage UI fault")</script></body></html>');
                await call('reload');
                await waitForView('native');
                assert.equal(path.basename((await call('state')).ui), page);
                if (html === null) fs.unlinkSync(ui);
                else fs.writeFileSync(ui, html);
                await call('reload');
                await waitForView();
                assert.equal((await call('state')).ui, uiState.ui);
                console.log('NATIVE_RECOVERY_PASS');
            }
            await testGame(call, rpc, second);
            assert.equal((await call('state')).view, windowed ? 'flywheel' : 'headless');
            console.log(video ? "VN9_E2E_PASS" : display ? "VN8_E2E_PASS" : lights ? "VN7_E2E_PASS" : filters ? "VN6_E2E_PASS" : library ? "VN5_E2E_PASS" : "VN4_E2E_PASS", (await call('state')).view, second ? "restore" : "play");
            return;
        }
        assert.deepEqual((await rpc('tools/list')).tools.map(t => t.name).sort(),
            ['actor', 'back', 'choose', 'next', 'pause', 'reload', 'restart', 'state']);
        await waitForView();

        const initial = await call('state');
        assert.equal(initial.actors.length, 2);
        const consoleState = readLine('{"project":');
        child.stdin.write('state\n');
        assert.equal(JSON.parse(await consoleState).dialogue.text, initial.dialogue.text);
        const preview = await call('actor', {id: 'mare', pose: 'nod', expression: 'wink', equipment: 'default',
            placement: {x: 520, y: 400, height: 340, yaw: 25}});
        assert.equal(preview.placement.x, 520);
        assert.equal(preview.pose, 'nod');
        await call('actor', {id: 'mare', expression: 'garbage'}, true);
        assert.equal((await call('actor', {id: 'mare'})).expression, 'wink');
        await call('next');
        assert.equal((await call('next')).dialogue.choices.length, 2);
        await call('next', {}, true);
        const pick = await call('choose', {index: 0});
        assert.equal(pick.actors[0].equipment, 'default');

        fs.writeFileSync(file, 'const = ;');
        await call('reload', {}, true);
        assert.equal((await call('state')).dialogue.text, pick.dialogue.text);
        fs.writeFileSync(file, source.replace('正好。', '热重载成功。'));
        if (html !== null) fs.writeFileSync(ui, html.replace('GOLDEN HOUR', 'EVENING'));
        assert.ok((await call('reload')).dialogue.text.startsWith('热重载成功'));
        await waitForView();
        await call('back');
        assert.equal((await call('choose', {index: 1})).actors[0].expression, 'surprised');
        fs.writeFileSync(file, source);
        if (html !== null) fs.writeFileSync(ui, html);
        assert.equal((await call('restart')).dialogue.step, 1);
        await waitForView();
        console.log('VN3_E2E_PASS', (await call('state')).view);
    } finally {
        if (child.stdin.writable) child.stdin.end('quit\n');
        const [code] = await exit;
        clearTimeout(timer);
        assert.equal(code, 0);
    }
}


async function testMotion(call) {
    const states = async () => (await call('state')).actors;
    const enabled = async () => (await states()).map(a => a.physicsActive);
    await call('start');
    const [a,b] = await states();
    for (const actor of [a,b]) {
        assert.equal(actor.poses.filter(id => id.startsWith('ysm:')).length,12);
        assert.ok(actor.constrained && actor.physics && actor.physicsActive);
    }
    assert.equal(a.pose,'ysm:extra:welcome');
    assert.equal(b.pose,'ysm:main:fly');
    await call('actor',{id:a.id,pose:'ysm:main:missing',physics:false},true);
    await call('actor',{id:a.id,physics:'false'},true);
    assert.deepEqual(await enabled(),[true,true]);
    await call('next');
    assert.deepEqual(await enabled(),[false,false]);
    assert.ok((await states()).every(a => a.pose === 'ysm:extra:a_pose' && a.physics));
    await call('next');
    assert.deepEqual(await enabled(),[true,true]);
    await call('pause',{paused:true});
    await call('actor',{id:b.id,physics:false});
    assert.deepEqual(await enabled(),[true,false]);
    await call('actor',{id:b.id,physics:true});
    await call('pause',{paused:false});
    await call('next');
    assert.equal((await states())[0].pose,'ysm:main:run');
    await call('next');
    assert.deepEqual(await enabled(),[false,true]);
    await call('reload');
    assert.deepEqual(await enabled(),[false,true]);
    await call('next');
    assert.deepEqual(await enabled(),[true,true]);
    await call('next');
    assert.equal((await states())[0].pose,'ysm:main:idle');
    await call('back');
    assert.equal((await states())[0].pose,'ysm:main:run');
}

// A fresh process after saving must still restore the previous choice in the selected language.
async function testGame(call, rpc, second) {
    const tools = async () => (await rpc('tools/list')).tools.map(t => t.name);
    const initial = await call('state');
    assert.equal(initial.page, 'title');
    assert.equal(initial.actors.length, 0);
    const menu = ['chapters','reload','saves','settings','start','state','history','search_text','lighting'];
    if (library) menu.push('journal');
    if (windowed) menu.push('reload_shaders', 'ui_filter');
    assert.deepEqual((await tools()).sort(), menu.sort());
    if (display) {
        if (video) assert.deepEqual(initial.window,{fullscreen:false,resolution:second?'1280x720':'auto'});
        assert.deepEqual(initial.display, second ? {sync:"vrr",fps:120,backgroundFps:30} : {sync:"vsync",fps:60,backgroundFps:15});
        assert.deepEqual(initial.screen.display,initial.display);
        assert.equal(!!initial.displayStatus,windowed);
    }
    if (lights) {
        const preview = await call("lighting", {direction:[-2,0,0], radiance:[2,1.2,.6], ambient:.3});
        assert.deepEqual(preview.direction, [-1,0,0]);
        const changed = await call('state');
        assert.deepEqual(changed.lighting, changed.screen.lighting);
        assert.deepEqual(preview, changed.lighting);
        assert.equal(changed.revision, initial.revision);
        for (const bad of [{direction:[0,0,0]}, {radiance:[1,2]}, {ambient:-.1}, {pbr:"true"}, {reset:true,pbr:true}])
            await call('lighting',bad,true);
        assert.deepEqual(await call('lighting'),preview);
        assert.equal((await call('lighting',{pbr:false})).pbr,false);
        assert.deepEqual(await call('lighting',{reset:true}),initial.lighting);
        console.log('LIGHTING_PASS');
    }
    if (library) {
        assert.equal(initial.catalogLines, 24);
        assert.equal((await call('search_text',{query:second?'Trainer':'训练员'})).lines.length, 2);
        assert.equal(initial.voiceEnabled, true);
        if (windowed && !second) {
            assert.ok(initial.shaders.actor && initial.shaders.scene,JSON.stringify(initial.shaders));
            const targets = ['actor.glsl','scene.frag'];
            if (filters) {
                targets.push('ui.glsl');
                assert.equal(initial.shaders.ui, true);
                assert.deepEqual(initial.shaders.filter, {mode:1, strength:0.9});
                const blue = await call('ui_filter', {mode:2, strength:0.8});
                assert.equal(blue.preview, true);
                assert.deepEqual(blue.filter, {mode:2, strength:0.8});
                await call('ui_filter', {strength:1.2}, true);
                await call('ui_filter', {mode:-1}, true);
                assert.deepEqual((await call('ui_filter')).filter, blue.filter);
                assert.equal((await call('ui_filter',{mode:0})).filter.mode, 0);
                const restored = await call('ui_filter', {reset:true});
                assert.equal(restored.preview, false);
                assert.deepEqual(restored.filter, initial.shaders.filter);
                console.log('UI_FILTER_PASS');
            }
            for (const target of targets) {
                const file = path.join(dir,'shaders',target);
                const valid = fs.readFileSync(file,'utf8');
                fs.writeFileSync(file, 'invalid glsl');
                const failed = await call('reload_shaders');
                assert.ok(failed.actor && failed.scene && failed.diagnostic.length > 0);
                if (filters) assert.equal(failed.ui, true);
                fs.writeFileSync(file, valid);
                assert.equal((await call('reload_shaders')).diagnostic, '');
            }
            console.log('SHADER_RELOAD_PASS');
        }
        if (!second) {
            const chapter = path.join(dir,'dialogue/rehearsal.jsonl');
            const original = fs.readFileSync(chapter,'utf8');
            fs.writeFileSync(chapter,original+'{invalid');
            await call('reload',{},true);
            assert.equal((await call('search_text',{query:'训练员'})).lines.length,2);
            fs.writeFileSync(chapter,original);
            await call('reload');
        }
    }
    if (second) {
        assert.equal(initial.screen.locale, 'en-US');
        assert.equal(initial.screen.scale, 1.15);
        await call('saves');
        const restored = await call('slot_1');
        assert.equal(restored.dialogue.step, 4);
        assert.equal(restored.actors[0].equipment, 'default');
        assert.match(restored.dialogue.text, /^Look/);
        if (library) assert.equal(restored.recording, 'voices/en-US/line6.wav');
        await call('next');
        await call('next');
        assert.equal((await call('next')).dialogue.ended, true);
        await call('home');
        await call('chapters');
        const warm = await call('chapter_sunset');
        const cold = await call('next');
        if (lights) {
            assert.ok(warm.lighting.direction[0] > 0 && cold.lighting.direction[0] < 0);
            assert.deepEqual(cold.screen.lighting, cold.lighting);
            assert.deepEqual((await call('back')).lighting, warm.lighting);
            await call('next');
        }
        await call('next');
        assert.equal((await call('next')).dialogue.ended, true);
        return;
    }
    await call('chapters');
    const list = await tools();
    assert.ok(!list.includes('start') && list.includes('chapter_info'));
    const info = await call('chapter_info', {id: 'sunset'});
    assert.equal(info.title, '看台上的约定');
    await call('play_chapter', {id: '../bad.js'}, true);
    assert.equal((await call('play_chapter', {id:'rehearsal'})).actors.length, 2);
    if (library) {
        const firstLine = await call('state');
        assert.equal(firstLine.lineId,'line1');
        if (windowed && filters) assert.deepEqual(firstLine.shaders.filter, {mode:1, strength:0.65});
        assert.equal((await call('history')).history.length, 1);
        if (windowed && !hidden && fs.existsSync(path.join(dir,'voices'))) {
            await call('replay_voice');
            let status;
            for (let i = 0; i < 100; i++) {
                status = (await call('state')).voiceStatus;
                if (status === 'ended' || status.startsWith('error')) break;
                await new Promise(resolve => setTimeout(resolve,100));
            }
            console.log('VOICE_OUTPUT',status);
            assert.equal(status,'ended');
        }
    }
    assert.ok((await tools()).includes('actor'));
    await call('next');
    await call('next');
    const line = await call('choose', {index:0});
    assert.equal(line.actors[0].equipment, 'default');
    await call('save_menu');
    await call('slot_1');
    const slot = await call('slot_info', {slot:'1'});
    assert.equal(slot.save.step, 4);
    assert.equal((await call('slot_1')).page, 'overwrite_1');
    await call('cancel');
    await call('return');
    await call('preferences');
    if (library) {
        assert.equal((await call('voice')).voiceEnabled,false);
        assert.equal((await call('voice')).voiceEnabled,true);
    }
    if (display) {
        assert.equal((await call('display')).page,'display');
        assert.equal((await call('cycle_fps')).display.fps,90);
        assert.equal((await call('cycle_background')).display.backgroundFps,30);
        assert.equal((await call('cycle_sync')).display.sync,'vrr');
        await call('set_display',{sync:'off',fps:'999',background_fps:'15'},true);
        const set = async (sync,fps,background_fps='15') => {
            await call('set_display',{sync,fps,background_fps});
            if (windowed && process.argv.includes('--timing')) {
                await new Promise(resolve => setTimeout(resolve,2300));
                const live = (await call('state')).displayStatus;
                console.log('DISPLAY_RATE',sync,fps,JSON.stringify(live));
                assert.equal(live.sync,sync);
                assert.equal(live.requestedSwapInterval,sync==='off'?0:1);
                const cap = sync==='vrr' ? Math.min(+fps||Infinity,live.refreshHz>3?live.refreshHz-3:60) : +fps;
                assert.equal(live.softwareLimit,live.focused?cap:Math.min(+background_fps,cap||Infinity));
            }
        };
        if (windowed && process.argv.includes('--timing')) {
            await set('vsync','60');
            await set('off','30');
            await set('off','90');
            await set('vrr','0');
            await set('vsync','0');
        }
        await set('vrr','120','30');
        if (video) {
            const switched = async fullscreen => {
                if (!windowed) return;
                for (let i=0; i<80; ++i) {
                    const status = (await call('state')).windowStatus;
                    if (status?.fullscreen === fullscreen && status.viewportWidth > 0 && status.uiWidth >= 960 && status.uiHeight * 16 === status.uiWidth * 9) return;
                    await new Promise(resolve => setTimeout(resolve,50));
                }
                assert.fail('No live viewport for fullscreen=' + fullscreen);
            };
            assert.equal((await call('video')).page,'video');
            await call('set_window',{fullscreen:'false',resolution:'bad'},true);
            assert.equal((await call('cycle_resolution')).window.resolution,'960x540');
            await call('set_window',{fullscreen:'true',resolution:'1280x720'});
            await switched(true);
            assert.equal((await call('toggle_fullscreen')).window.fullscreen,false);
            await switched(false);
            assert.equal((await call('return')).page,'display');
            console.log('WINDOW_SETTINGS_PASS');
        }
        const prefs = await call('return');
        assert.deepEqual(prefs.display,{sync:'vrr',fps:120,backgroundFps:30});
        assert.equal(prefs.page,'settings');
        console.log('DISPLAY_SETTINGS_PASS');
    }
    await call('set_language', {locale:'en-US'});
    await call('text_size');
    const lineEn = await call('return');
    assert.match(lineEn.dialogue.text, /^Look/);
    assert.equal(lineEn.dialogue.step, line.dialogue.step);
    await call('back');
    await call('choose', {index:1});
    await call('next');
    await call('next');
    assert.equal((await call('next')).dialogue.ended, true);
    await call('home');
    if (library) {
        const latest = await call('journal');
        assert.ok(latest.screen.journal.achievements.includes('rehearsal_clear'));
        assert.equal(latest.screen.journal.history.length, 3);
        await call('history_1');
        assert.equal((await call('older')).screen.journal.offset, 3);
        await call('return');
    }
    const pages = path.join(dir, 'pages.js');
    const source = fs.readFileSync(pages, 'utf8');
    const priorTitle = (await call('state')).screen.title;
    assert.ok(priorTitle.length > 0);
    fs.writeFileSync(pages, 'const = ;');
    await call('reload', {}, true);
    assert.equal((await call('state')).screen.title, priorTitle);
    fs.writeFileSync(pages, source.replace('return home;', 'tool("check_page","Test",{},()=>({result:{page:state.page}})); return home;'));
    await call('reload');
    assert.equal((await call('check_page')).page, 'title');
    fs.writeFileSync(pages, source);
    await call('reload');
    assert.ok(!(await tools()).includes('check_page'));
}
