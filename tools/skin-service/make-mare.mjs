// SPDX-License-Identifier: MIT
// Mare-io · Sunshine Derby. Original decorative voxel item for the three-part render fixture.
// Artwork uses a warm chestnut mane, white blaze, sunflowers, ribbons and a pixel crab charm.
import {mkdirSync, writeFileSync} from 'node:fs';
import {join} from 'node:path';
import {createHash} from 'node:crypto';
import assert from 'node:assert/strict';

const colors = {
  ink:0x241927, cocoa:0x422b36, velvet:0x674044, wine:0x982f35, rust:0xb34a2e,
  copper:0xe06432, peach:0xff9a59, yellow:0xffc33e, brass:0xc57a2c, gold:0xffd464,
  cream:0xfff5da, snow:0xfffafa, silk:0xe2c4c0, pink:0xff9383, skin:0xffd4b6, glow:0xfff49b,
  amber:0xff820d, blue:0x64d8de, night:0x1c3852
};
const pbr = process.argv[3] === '--pbr';
const source = process.argv[4] === '--source' && process.argv[5];
assert(process.argv.length <= 3 || (pbr && (process.argv.length === 4 || (source && process.argv.length === 6))),
    'Usage: make-mare.mjs output.fwskin [--pbr [--source directory]]');
const palette=[], materials=[], groups = {rim:[],plate:[],axle:[]};
const shade = (name,f) => [16,8,0].reduce((v,s)=> v | Math.min(255,Math.round((colors[name]>>s&255)*f))<<s,0);
const faces=[[0,2,3,1],[4,5,7,6],[0,4,6,2],[1,3,7,5],[0,1,5,4],[2,6,7,3]];
let part='rim';
function box(x,y,z,w,h,d,name,angle=0) {
  assert(name in colors);
  const c=Math.cos(angle),s=Math.sin(angle);
  const corners=Array.from({length:8},(_,i)=>{
    const dx=(i&1?w:-w)*.5,dy=(i&2?h:-h)*.5;
    return [x+c*dx-s*dy,y+s*dx+c*dy,z+(i&4?d:-d)*.5];
  });
  for(let i=0;i<6;i++) {
    const rgb=shade(name,[1,1,.76,.86,.61,1.10][i]);
    let slot=palette.indexOf(rgb);
    if(slot<0){
      slot=palette.push(rgb)-1;
      materials.push({name,face:i});
    }
    const u=(slot%16+.5)/16, v=(Math.floor(slot/16)+.5)/16;
    groups[part].push(faces[i].map(k=>[...corners[k],u,v]));
  }
}
const pair=(x,y,z,w,h,d,c,a=0)=>{for(const sign of [-1,1])box(x,y,z*sign,w,h,d,c,a)};
function flower(x,y,z,r){
  for(let i=0;i<8;i++){
    const a=i*Math.PI/4;
    pair(x+r*.64*Math.cos(a),y+r*.64*Math.sin(a),z,r*.78,r*.32,.16,i%2?'yellow':'gold',a);
  }
  pair(x,y,z+.12,r*.67,r*.67,.18,'amber',.7854);
  pair(x-.055,y+.08,z+.225,r*.2,r*.2,.05,'glow');
}
// Toy silhouette with bright enamel, stepped bands, and a star on both ends.
box(-.4,-.3,0,14.6,2.75,2.6,'ink');
box(-.65,-.14,0,13.8,2.45,2.85,'cocoa');
box(-1.1,1,0,12.3,.48,2.7,'brass');
box(-1.3,1.26,0,11.4,.21,2.45,'gold');
box(-1.5,-1.58,0,10,.31,2.78,'yellow');
pair(-2.2,-.17,1.48,8.15,1.55,.24,'cream');
pair(-2.45,.57,1.63,7.75,.19,.11,'peach');
pair(-2.45,-.88,1.63,7.75,.19,.11,'brass');
for(let i=0;i<5;i++) pair(-5.25+i*.76,-.18,1.64,.34,.48,.16,i%2?'copper':'amber',.68);
pair(-.9,-.2,1.64,.65,.65,.2,'yellow',Math.PI/4);
for(const [x,w,h,d,col] of [[-7.8,1.9,3.45,3.55,'rust'],[-8.8,.5,3.8,3.8,'gold'],[-8.4,.4,3.55,3.6,'amber'],[-7.18,.8,3.65,3.7,'copper'],[-6.57,.44,3.52,3.6,'gold'],[5.8,1.4,3.1,3.05,'rust'],[6.55,.4,3.18,3.25,'gold']])
  box(x,-.23,0,w,h,d,col);
box(-9.14,-.23,0,.27,2.7,2.7,'cocoa');
box(-9.32,-.23,0,.19,1.65,1.65,'gold');
box(-9.44,-.23,0,.15,1.15,1.15,'glow');
box(-9.53,-.23,0,.15,1.73,.48,'cream');
box(-9.53,-.23,0,.15,.48,1.73,'cream');
box(4.58,-3.23,0,2.68,5.28,2.37,'ink',.30);
box(4.66,-3.1,0,2.27,4.92,2.54,'rust',.3);
pair(4.7,-3.5,1.32,1.67,3.36,.13,'cocoa',.30);
box(5.32,-5.42,0,3.19,.54,2.78,'gold',.30);
box(5.46,-5.89,0,2.94,.53,2.55,'velvet',.30);
for(let j=0;j<3;j++)pair(4.39+.27*j,-2.69-.85*j,1.43,.54,.54,.13,'yellow',1.08);
part='plate';
// Large layered rosette, ribbon streamers and asymmetric white flounce.
pair(2,-.25,1.68,3.8,2.62,.3,'ink');
for(let i=-1;i<=1;i+=2){
  pair(2+i*1.33,-.29,1.97,1.85,1.46,.22,'copper',.29*i);
  pair(2+i*1.59,-.26,2.13,.52,1.4,.10,'peach',.29*i);
  pair(2+i*.48,-1.72,1.78,.88,2.1,.19,'rust',.36*i);
  pair(2+i*.78,-2.44,1.9,.94,.26,.19,'gold',.36*i);
}
flower(2,-.22,2.24,1.01);
for(let i=0;i<4;i++)pair(-4.25+i*.69,-1.79,1.21,.72,.77,.38,'cream',.16);
pair(-3.16,-1.58,1.56,2.96,.21,.2,'peach');
// Ribbon tail
for(let i=0;i<6;i++){
  box(6.28+i*.46,1.0-.12*i+.28*Math.sin(i),0,1.23,1.13-i*.08,1.14,'copper',-.17*i);
  pair(6.35+i*.46,1.25-.12*i+.28*Math.sin(i),.63,1,.28,.15,'peach',-.17*i);
}
// Crab charm, purposely separate from the main silhouette.
for(let i=0;i<5;i++)pair(-3.4,-2.26-.36*i,1.45,.2,.33,.2,'yellow',i%2?.38:-.38);
pair(-3.4,-4.38,1.42,2.23,1.39,.33,'ink');
pair(-3.4,-4.38,1.64,1.93,1.09,.18,'amber');
for(let i of [-1,1]){
  pair(-3.4+i*.46,-4.26,1.77,.22,.32,.09,'ink');
  pair(-3.4+i*1.15,-4.02,1.45,.49,.42,.41,'copper');
  pair(-3.4+i*1.33,-3.64,1.48,.56,.6,.38,'amber');
  for(let j=0;j<2;j++)pair(-3.4+i*(.36+.5*j),-5.09,1.45,.3,.4,.26,'copper');
}
part='axle';
// Mare-io chibi relief, mirrored to keep both sides readable in the host's pose.
const headX=1.8;
box(headX,3.18,0,4.06,3.76,3.5,'rust');
box(headX,4.88,0,3.63,.69,3.2,'copper');
pair(headX,2.99,1.79,3.36,2.68,.34,'skin');
for(let i of [-1,1]){
  box(headX+i*1.31,5.58,0,.91,2.06,1.12,'rust',-.20*i);
  box(headX+i*1.51,6.53,0,.56,.63,.94,'copper',-.20*i);
  pair(headX+i*1.37,5.89,.59,.43,1.13,.14,'cream',-.20*i);
  pair(headX+i*1.76,3.11,1.9,.65,3.02,.45,'copper',.10*i);
  pair(headX+i*1.82,2.25,2.13,.31,1.18,.12,'peach',.10*i);
  pair(headX+i*.83,2.99,2.00,.72,.81,.15,'cream');
  pair(headX+i*.77,3.02,2.13,.46,.76,.13,'cocoa');
  pair(headX+i*.77,2.82,2.23,.38,.26,.10,'amber');
  pair(headX+i*.69,3.17,2.24,.14,.18,.09,'snow');
  pair(headX+i*.83,3.43,2.10,.95,.18,.18,'ink');
  pair(headX+i*1.12,2.46,2.04,.46,.19,.12,'pink');
}
pair(headX,4.26,1.99,3.27,.96,.36,'copper');
pair(headX-.88,4.07,2.18,1.37,.84,.29,'rust',.29);
pair(headX+.88,4.07,2.18,1.50,.86,.29,'rust',-.25);
pair(headX-.18,4.19,2.35,.54,1.65,.25,'cream',.32);
pair(headX,2.22,2.03,.5,.12,.12,'rust');
flower(headX+1.68,4.55,2.45,.81);
flower(-7.72,-.15,1.97,.83);
// A horizontal icon composed at 32px with a white blaze and orange sun.
const icon=new Uint32Array(32*32);
function rect(x,y,w,h,c){for(let j=y;j<y+h;j++)for(let i=x;i<x+w;i++)icon[j*32+i]=0xff000000|colors[c]}
rect(2,12,28,7,'ink');rect(3,13,25,4,'copper');rect(6,14,13,2,'cream');
rect(2,11,5,9,'gold');rect(3,12,3,7,'rust');rect(3,14,3,3,'glow');
for(let i=0;i<8;i++){rect(19+Math.floor(i/3),19+i,7,1,'ink');rect(20+Math.floor(i/3),19+i,4,1,'cocoa')}
rect(21,26,7,2,'gold');rect(16,6,10,8,'rust');rect(16,2,2,5,'copper');rect(23,2,2,5,'copper');
rect(17,8,8,5,'skin');rect(19,6,2,3,'cream');rect(18,9,1,2,'ink');rect(23,9,1,2,'ink');
rect(15,15,10,3,'gold');rect(19,13,3,7,'yellow');rect(19,15,3,3,'amber');
rect(10,18,1,5,'brass');rect(8,22,5,3,'amber');rect(9,23,1,1,'ink');rect(11,23,1,1,'ink');
const data=Buffer.alloc(180224);
let off=0;
const byte=x=>off=data.writeUInt8(x,off), word=x=>off=data.writeUInt16BE(x,off);
const int=x=>off=data.writeUInt32BE(x>>>0,off);
int(pbr ? 0x46575332 : 0x46575331);
assert(palette.length<=256);
for(let i=0;i<256;i++)int(0xff000000|(palette[i]??0));
for(let v of icon)int(v);
byte(3);
let quads=0;
for(const [name,faces] of Object.entries(groups)){
 byte(name.length);off+=data.write(name,off,'ascii');word(faces.length);quads+=faces.length;
 const pivot={rim:0,plate:.5,axle:1}[name];
 for(const face of faces)for(const [x,y,z,u,v] of face){
   for(let q of [x,-y,z-pivot])off=data.writeInt16BE(Math.round(q*64),off);
   word(Math.round(u*65535));word(Math.round(v*65535));
 }
}
if (pbr) {
  // The original palette UVs select one swatch per face. Keep the same albedo, icon and mesh.
  // LabPBR: XY, AO, height in _n. Smoothness, F0 / metal id, porosity, emission in _s.
  const metal = {gold:231, brass:255, copper:234, night:230, ink:230};
  for (let i=0;i<256;i++) {
    const {name,face}=materials[i]??{};
    const bevel = name in metal ? 14 : 5;
    const dx = face===2 ? -bevel : face===3 ? bevel : 0;
    const dy = face===4 ? bevel : face===5 ? -bevel : 0;
    int(0xff000000 | (128+dx)<<16 | (128+dy)<<8 | (face===4 ? 218 : 255));
  }
  for (let i=0;i<256;i++) {
    const {name}=materials[i]??{};
    const glow = name==='glow' ? 214 : name==='amber' ? 108 : 0;
    const smooth = name==='gold' ? 226 : name in metal ? 182 : name==='silk' ? 109 : 52;
    int(glow<<24 | smooth<<16 | (metal[name]??10)<<8);
  }
}
const asset=data.subarray(0,off);
if (source) {
  // Generate the same original test geometry as a TaCZ server pack. Do not copy the network asset.
  const {deflateSync,crc32} = await import('node:zlib');
  mkdirSync(source,{recursive:true});
  const save=(name,bytes)=>writeFileSync(join(source,name),bytes);
  function chunk(type,body) {
    const result=Buffer.alloc(body.length+12);
    result.writeUInt32BE(body.length);
    result.write(type,4,'ascii');
    body.copy(result,8);
    result.writeUInt32BE(crc32(result.subarray(4,-4)),result.length-4);
    return result;
  }
  function png(name,start,side){
    const header=Buffer.alloc(13);
    header.writeUInt32BE(side);header.writeUInt32BE(side,4);
    header[8]=8;header[9]=6;
    const pixels=Buffer.alloc(side*(1+side*4));
    for(let i=0;i<side*side;i++){
      const argb=data.readUInt32BE(start+4*i);
      pixels.writeUInt32BE((argb<<8 | argb>>>24)>>>0,4*i+1+Math.floor(i/side));
    }
    save(name,Buffer.concat([Buffer.from('89504e470d0a1a0a','hex'),chunk('IHDR',header),
      chunk('IDAT',deflateSync(pixels)),chunk('IEND',Buffer.alloc(0))]));
  }
  png('palette.png',4,16);
  png('icon.png',1028,32);
  png('normal.png',off-2048,16);
  png('specular.png',off-1024,16);
  const bones=Object.entries(groups).map(([name,quads])=>{
    const pivot=[0,0,{rim:0,plate:.5,axle:1}[name]], positions=[], uvs=[];
    // TaCZ mirrors Y, reverses winding and flips V while baking Bedrock poly_mesh.
    const polys=quads.map(face=>face.toReversed().map(([x,y,z,u,v])=>{
      const i=positions.length;
      positions.push([x,y,z]);
      uvs.push([u,1-v]);
      return [i,0,i];
    }));
    return {name,pivot,poly_mesh:{normalized_uvs:true,positions,uvs,polys}};
  });
  const description={identifier:'geometry.mare',texture_width:16,texture_height:16};
  save('model.json',JSON.stringify({format_version:'1.12.0','minecraft:geometry':[{description,bones}]}));
  save('skin.json',JSON.stringify({version:1,model:'model.json',palette:'palette.png',icon:'icon.png',
    normal:'normal.png',specular:'specular.png'},null,2));
}
assert(quads<=4096);
writeFileSync(process.argv[2]??'mare-io.fwskin',asset);
console.log(JSON.stringify({vertices:quads*4,quads,palette:palette.length,bytes:off,sha256:createHash('sha256').update(asset).digest('hex')}));
