// Original CC0 test geometry. No mod textures, OBJ data or model bundles are read.
// node tools/skin-service/make-actors.mjs <empty server fixture directory>
import {mkdirSync, writeFileSync} from 'node:fs';
import {join} from 'node:path';
import assert from 'node:assert/strict';
import * as zlib from 'node:zlib';

const out = process.argv[2];
const source = process.argv[3] === '--source';
const legacy = process.argv[3] === '--legacy';
const articulated = process.argv[3] === '--lab-joints';
const steps = process.argv[3] === '--lab-steps' || articulated;
assert(out && process.argv.length === (source || legacy || steps ? 4 : 3),
    'Supply an output directory and optionally --source, --legacy, --lab-steps or --lab-joints');
mkdirSync(out, {recursive: true});
const ink = 0, trim = 1, shell = 2, glow = 3, glass = 4, white = 5;
const colors = [0x111934, 0xeab654, 0x18799b, 0x71ffef, 0x233668, 0xfff2d5];
const faces = [[0,2,3,1],[4,5,7,6],[0,4,6,2],[1,3,7,5],[0,1,5,4],[2,6,7,3]];
let parts = new Map();

function box(bone, color, x, y, z, w, h, d, angle = 0, scale = 16) {
    const points = Array.from({length: 8}, (_, i) => {
        const a = x + (i & 1 ? 1 : -1)*w/2;
        const b = y + (i & 2 ? 1 : -1)*h/2;
        return [(a*Math.cos(angle)-b*Math.sin(angle))/scale, (a*Math.sin(angle)+b*Math.cos(angle))/scale,
                (z + (i & 4 ? 1 : -1)*d/2)/scale];
    });
    if (!parts.has(bone)) parts.set(bone, []);
    for (const face of faces) parts.get(bone).push([color, face.map(i => points[i])]);
}

// Export the author's coordinates separately. Round-tripping these OBJ sources through
// PackParts must reproduce all three independently written FWS2 payloads byte for byte.
function authorFiles(name, data) {
    const dir = join(out, name);
    mkdirSync(dir, {recursive: true});
    const write = (file, bytes) => writeFileSync(join(dir, file), bytes, {flag: 'wx'});
    const scale = {bell: 1, courier: 16, jade: 160}[name];
    const lines = ['# CC0 test mesh for ' + name];
    let next = 1;
    for (const [bone, quads] of parts) {
        lines.push('g ' + bone);
        for (const [color, points] of quads) {
            const face = [];
            for (const [i, p] of points.entries()) {
                lines.push('v ' + p.map(n => n * scale).join(' '));
                lines.push('vt ' + (color + (i===1 || i===2 ? .9 : .1))/16 + ' ' + (1 - (i>=2 ? 64300 : 1200)/65535));
                face.push(next + '/' + next);
                next++;
            }
            lines.push('f ' + face.join(' '));
        }
    }
    write('model.obj', lines.join('\n') + '\n');
    const chunk = (kind, bytes) => {
        const packet = Buffer.alloc(12 + bytes.length);
        packet.writeUInt32BE(bytes.length);
        packet.write(kind, 4, 'ascii');
        bytes.copy(packet, 8);
        packet.writeUInt32BE(zlib.crc32(packet.subarray(4,-4)), packet.length - 4);
        return packet;
    };
    for (const [file, offset, size] of [['palette',4,16],['icon',1028,32],
            ['normal',data.length-2048,16],['specular',data.length-1024,16]]) {
        const head = Buffer.alloc(13);
        head.writeUInt32BE(size);
        head.writeUInt32BE(size,4);
        head[8] = 8;
        head[9] = 6;
        const raw = Buffer.alloc(size * (1 + size * 4));
        for (let i=0; i<size*size; i++) {
            const n = data.readUInt32BE(offset+i*4);
            raw.writeUInt32BE((n<<8 | n>>>24)>>>0, 4*i+1+Math.floor(i/size));
        }
        write(file+'.png', Buffer.concat([Buffer.from('89504e470d0a1a0a','hex'), chunk('IHDR',head),
                chunk('IDAT',zlib.deflateSync(raw)), chunk('IEND',Buffer.alloc(0))]));
    }
}

function save(name) {
    const buf = Buffer.alloc(180224);
    let pos = 0;
    const byte = n => pos = buf.writeUInt8(n, pos);
    const word = n => pos = buf.writeUInt16BE(n, pos);
    const rgba = n => pos = buf.writeUInt32BE(n >>> 0, pos);
    const map = fn => { for (let i = 0; i < 256; i++) rgba(fn(i%8, i>>4)); };
    rgba(legacy ? 0x46575331 : 0x46575332);
    map((i,y) => 0xff000000 | ((colors[i] ?? 0xababab) - (y === 1 || y === 14 ? 0x080808 : 0)));
    for (let y=0; y<32; ++y) for (let x=0; x<32; ++x) {
        const p = Math.abs(x-15) + Math.abs(y-15);
        rgba(p > 14 ? 0 : 0xff000000 | colors[p > 11 ? trim : p < 3 ? white : p < 6 ? glow : p < 9 ? shell : ink]);
    }
    byte(parts.size);
    for (const [bone, quads] of parts) {
        byte(bone.length);
        pos += buf.write(bone, pos, 'ascii');
        word(quads.length);
        for (const [color, points] of quads) points.forEach((p,i) => {
            for (const a of p) {
                assert(Math.abs(a) <= 2);
                pos = buf.writeInt16BE(Math.round(a*1024), pos);
            }
            word(Math.round(65535*(color+(i===1 || i===2 ? .9 : .1))/16));
            word(i>=2 ? 64300 : 1200);
        });
    }
    // A shallow embossed rim with a distinct normal and roughness per palette column.
    if (!legacy) map((i, y) => 0xff0000ff | ((121+i*2)<<16) | ((y===1 ? 112 : y===14 ? 144 : 128)<<8));
    // Mark three visible surfaces on the same mesh without changing the base image or geometry.
    // The disk inspector also needs a distinctive row. Vary only the unused swatches 6 and 7.
    if (steps && name === 'bell') map(i => i > white ? (0xff180b00 | (i << 16))
        : 0xff3d0a00 | (i === trim ? 255 : i === glass ? 160 : 0));
    else if (!legacy) map(i => i===trim ? 0xffd5e700 : i===glow ? 0xb1911100 : 0xff001000 | ((61+i*4)<<16));
    writeFileSync(join(out, name+'.fwskin'), buf.subarray(0,pos), {flag:'wx'});
    if (source) authorFiles(name, buf.subarray(0,pos));
    console.log(name, parts.size, 'groups', pos, 'bytes');
    parts = new Map();
}

// A brass clockwork bell, following the public head bone of a Doki host.
box('head', ink, 0, 1.02, 0, .56,.57,.49, 0, 1);
box('head', trim, 0, .78, 0, .69,.11,.61, 0, 1);
box('head', glass, 0, 1.07, 0, .59,.26,.52, 0, 1);
box('head', shell, 0, 1.28, 0, .52,.17,.46, 0, 1);
box('head', trim, 0, 1.44, 0, .15,.15,.12, 0, 1);
for (const i of [-1,1]) {
    box('head', glow, i*.115,1.08,0,.082,.15,.55,0,1);
    box('head', white, i*.32,1.26,0,.14,.17,.2,0,1);
    box('head', trim, i*.39,1.35,0,.092,.12,.16,0,1);
    box(i<0 ? 'leftfoot' : 'rightfoot', ink, i*.095,.22,0,.13,.26,.15,0,1);
}
box('body', shell, 0, .55, 0, .43,.43,.38,0,1);
box('body', trim, 0, .38, 0, .49,.09,.42,0,1);
if (articulated) {
    // A wind-up toy with separate counterweight, dial, crown and knee assemblies.
    // Only public Doki attachment names are used. All dimensions are in our own bell's rest space.
    box('root', trim, 0,.12,.18,.17,.06,.1,0,1);
    box('centroid', ink, 0,.33,0,.30,.09,.32,0,1);
    box('downbody', trim, 0,.48,-.195,.20,.07,.045,0,1);
    box('upperbody', glass, 0,.64,-.20,.22,.15,.055,0,1);
    box('allhead', trim, 0,1.50,0,.32,.046,.09,0,1);
    box('mhead', glow, 0,1.55,0,.09,.085,.09,0,1);
    box('leg1', shell, -.1,.31,0,.16,.13,.19,0,1);
    box('leg2', shell, .1,.31,0,.16,.13,.19,0,1);
    for (const i of [-1, 1]) {
        box(i < 0 ? 'leftlowerleg' : 'rightlowerleg', trim, i*.095,.22,0,.14,.09,.16,0,1);
    }
}
save('bell');

// A six-bone rose courier. Maid part coordinates are relative to each Bedrock pivot (+Y down).
colors[shell] = 0xa43062; colors[glow] = 0xff72ba;
box('head', shell,0,-3.8,0,8,7.5,7);
box('head', ink,0,-3.5,-3.5,7,4,.5);
box('head', trim,0,-6.5,0,9,1,8);
box('head', trim,0,-8,0,2,2,2);
box('body', ink,0,-3.8,0,6,7,4);
box('body', white,0,-4,-2,4,5,.5);
box('body', trim,0,-4,-2.35,2,2,.25);
box('body', shell,0,.5,0,9,3,6);
box('body', trim,0,2,0,10,1,7);
for (const i of [-1,1]) {
    const side = i < 0 ? 'Left' : 'Right';
    box('head', glow,i*1.6,-3.5,-3.9,1,2,.4);
    box('head', shell,i*4,-8,0,3,3,2);
    box('arm'+side, shell,1.2*i,1,0,3,4,4);
    box('arm'+side, white,1.2*i,5,0,2,4,2);
    box('arm'+side, trim,1.2*i,7,0,2.5,1,2.5);
    box('leg'+side, ink,0,4,0,2,8,2);
    box('leg'+side, trim,0,6,0,2.6,1,2.6);
    box('leg'+side, shell,0,8,-.5,3,2,4);
}
save('courier');

// Brass and jade sabre. Each public hardpoint has its own local coordinates.
colors[shell] = 0x198866; colors[glow] = 0x67ff90;
for (const part of ['blade','blade_damaged','blade_fragment','item_blade','item_damaged','item_bladens']) {
    const icon = part.startsWith('item');
    const k = icon ? .55 : 1;
    const shift = icon ? 107 : 0;
    const sword = (c,x,y,z,w,h,d) => box(part,c,(x+shift)*k,y*k,z*k,w*k,h*k,d*k,icon ? -.7854 : 0,160);
    if (part!=='blade_fragment') {
        sword(ink, 4,0,0,78,9,8);
        sword(trim,41,0,0,8,13,11);
        sword(trim,-35,0,0,10,39,25);
        sword(shell,-43,0,0,9,25,12);
    }
    const start = part==='blade_fragment' ? -115 : -47;
    const end = part.endsWith('damaged') ? -110 : -271;
    sword(shell,(start+end)/2,0,0,start-end,16,6);
    sword(white,(start+end)/2,-7,0,start-end,3,7);
    sword(trim,end-8,0,0,16,8,5);
    box(part+'_luminous',glow,((start+end)/2+shift)*k,1*k,0,(start-end-6)*k,4*k,7*k,icon ? -.7854 : 0,160);
}
// Under full LabPBR the thin luminous stripe can tone-map almost white.
// Also give the PBR fixture an opaque jade face so the display check has a diffuse witness.
box('sheath',steps ? shell : ink,-166,0,0,258,24,13,0,160);
for (const x of [-49,-69,-275,-289]) box('sheath',trim,x,0,0,9,28,15,0,160);
box('sheath_luminous',glow,-174,0,0,165,5,14,0,160);
save('jade');
