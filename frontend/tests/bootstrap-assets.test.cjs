'use strict';
const {test}=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs'),path=require('node:path'),crypto=require('node:crypto'),vm=require('node:vm');
const {execFileSync}=require('node:child_process');
const repo=path.resolve(__dirname,'../..'),frontend=path.join(repo,'frontend');
const manifest=JSON.parse(fs.readFileSync(path.join(frontend,'vendor/BOOTSTRAP-ASSETS.json'),'utf8'));
// Independently pinned content from approved Git blobs / SRI-verified archive.
const expected={
 'frontend/vendor/fonts/inter/Inter-normal-variable.ttf':['29160a80ff49ddcab2c97711247e08b1fab27a484a329ce8b813d820dc559031','047c92f6e2212473dc436020afed689527076d44'],
 'frontend/vendor/fonts/inter/OFL.txt':['5b9321a4298cfeb6b34354164a1c3afc3db114569984c502b9b35d988fd58c57','21f6aff961064c2e429f570995e446bcdd555422'],
 'frontend/vendor/fonts/plus-jakarta-sans/PlusJakartaSans-normal-variable.ttf':['89b3fb38aa0d275d7a731d0d817a4f1622b316b4d7fbdedcf02ee9099ff68bc8','0cb13a998ed525ba226d911b10d6c4c4f923a961'],
 'frontend/vendor/fonts/plus-jakarta-sans/OFL.txt':['995c7199cab65954f545996326755daee7b63cc6b42b06c13da1f9502ab08a99','ea69b0ca12a02556c436680ea0a159efb7a748fa'],
 'frontend/vendor/lucide/lucide-0.468.0.min.js':['3411692820cb8d47543f69496aa25fd603a358f4498046f41c508a5a3342210e'],
 'frontend/vendor/lucide/LICENSE':['1e7290b35280a048667bbf0ebabac1c7fd52a75300e8b2946ac165715997f2bc']
};
const sri='sha512-UFbgwji/ZnAV7iTTE4jujyTV7J95AILKyATDUrqOJrMcUGfXvGjw3c1mcuHZUX2oJfkrAGU9KoxkrLQk2jjtiA==';
function verify(entry,bytes) {
 assert.ok(expected[entry.path],'UNEXPECTED_ARTIFACT');
 assert.equal(bytes.length,entry.size,'SIZE_MISMATCH');
 const digest=crypto.createHash('sha256').update(bytes).digest('hex');
 assert.equal(digest,expected[entry.path][0],'PINNED_CONTENT_MISMATCH');
 assert.equal(entry.sha256,digest,'MANIFEST_HASH_MISMATCH');
 if(expected[entry.path][1]) {
  assert.equal(entry.gitBlob,expected[entry.path][1]);
  assert.equal(crypto.createHash('sha1').update(Buffer.from(`blob ${bytes.length}\0`)).update(bytes).digest('hex'),entry.gitBlob);
  const commit=entry.path.includes('/inter/')?'0b58fb370093f9a9f4ff785d94405710b79de67c':'25a276f3bd3151971e8af3d56f43c9f9a168ee07';
  assert.equal(entry.commit,commit);assert.ok(entry.sourceUrl.startsWith(`https://raw.githubusercontent.com/google/fonts/${commit}/ofl/`));
 } else {
  assert.equal(entry.version,'0.468.0');assert.equal(entry.archiveIntegrity,sri);
  assert.equal(entry.sourceUrl,'https://registry.npmjs.org/lucide/-/lucide-0.468.0.tgz');
 }
}
test('FA08 manifest contains exactly original pinned artifacts',()=>{
 assert.equal(manifest.schemaVersion,1);assert.equal(manifest.conversion,'NONE');
 assert.equal(manifest.files.length,6);assert.deepEqual([...manifest.files.map(f=>f.path)].sort(),Object.keys(expected).sort());
 assert.ok(Number.isFinite(Date.parse(manifest.retrievedAt)));
});
for(const entry of manifest.files)test(`FA08 original integrity ${entry.path}`,()=>verify(entry,fs.readFileSync(path.join(repo,entry.path))));
test('FA07 corrupt, missing and mutable provenance rejected without network',()=>{
 const entry=manifest.files[0],bytes=fs.readFileSync(path.join(repo,entry.path));
 const corrupt=Buffer.from(bytes);corrupt[0]^=1;
 assert.throws(()=>verify(entry,corrupt),/PINNED_CONTENT_MISMATCH/);
 assert.throws(()=>verify({...entry,size:0},bytes),/SIZE_MISMATCH/);
 assert.throws(()=>verify({...entry,sha256:'0'.repeat(64)},bytes),/MANIFEST_HASH_MISMATCH/);
 assert.throws(()=>verify({...entry,sourceUrl:entry.sourceUrl.replace(entry.commit,'main')},bytes));
 assert.throws(()=>fs.readFileSync(path.join(frontend,'vendor/fonts/does-not-exist.ttf')),{code:'ENOENT'});
});
test('FA08 original licenses and bundle copyright are preserved',()=>{
 for(const family of ['inter','plus-jakarta-sans']) {
  const text=fs.readFileSync(path.join(frontend,`vendor/fonts/${family}/OFL.txt`),'utf8');
  assert.match(text,/Copyright/);assert.match(text,/SIL OPEN FONT LICENSE Version 1\.1/);assert.match(text,/TERMINATION/);
 }
 const license=fs.readFileSync(path.join(frontend,'vendor/lucide/LICENSE'),'utf8');
 assert.match(license,/ISC License/);assert.match(license,/Feather \(MIT\)/);assert.match(license,/Permission to use/);
 assert.match(fs.readFileSync(path.join(frontend,'vendor/lucide/lucide-0.468.0.min.js'),'utf8'),/@license lucide v0\.468\.0 - ISC/);
});
function localReference(base,url) {
 if(url.startsWith('#'))return base; // Leaflet's legacy #default#VML is a document fragment, not a download.
 assert.ok(!/^(?:[a-z][a-z\d+.-]*:|\/\/)/i.test(url),'EXTERNAL_RESOURCE');
 const resolved=path.resolve(path.dirname(base),url.split(/[?#]/)[0]);
 assert.ok(resolved.startsWith(frontend+path.sep),'RESOURCE_OUTSIDE_FRONTEND');assert.ok(fs.statSync(resolved).isFile());return resolved;
}
test('FA01 bootstrap reference closure is local and script order/defer retained',()=>{
 const index=path.join(frontend,'index.html'),html=fs.readFileSync(index,'utf8');
 assert.doesNotMatch(html,/fonts\.googleapis|fonts\.gstatic|unpkg|rel=["']preconnect/);
 for(const match of html.matchAll(/<(?:script|link)\b[^>]*(?:src|href)=["']([^"']+)["'][^>]*>/gi))localReference(index,match[1]);
 assert.match(html,/<script src="vendor\/lucide\/lucide-0\.468\.0\.min\.js" defer><\/script>/);
 assert.ok(html.indexOf('css/fonts.css')<html.indexOf('css/style.css'));
 assert.ok(html.indexOf('lucide-0.468.0.min.js')<html.indexOf('js/router.js'));
 const seen=new Set();
 function css(file) {
  if(seen.has(file))return;seen.add(file);
  for(const m of fs.readFileSync(file,'utf8').matchAll(/url\(\s*["']?([^\s"')]+)["']?\s*\)/g)) {
   const target=localReference(file,m[1]);if(target.endsWith('.css'))css(target);
  }
 }
 css(path.join(frontend,'css/fonts.css'));css(path.join(frontend,'css/style.css'));css(path.join(frontend,'vendor/leaflet/leaflet.css'));
 assert.ok(seen.size>10);
 assert.throws(()=>localReference(index,'https://example.invalid/asset.js'),/EXTERNAL_RESOURCE/);
});
test('FA02 font-face names, normal ranges and swap; no system-font escape hatch',()=>{
 const css=fs.readFileSync(path.join(frontend,'css/fonts.css'),'utf8');
 assert.equal((css.match(/@font-face/g)||[]).length,2);
 assert.equal((css.match(/font-style:\s*normal/g)||[]).length,2);
 assert.equal((css.match(/font-display:\s*swap/g)||[]).length,2);
 assert.match(css,/font-family:\s*"Inter"/);assert.match(css,/font-family:\s*"Plus Jakarta Sans"/);
 assert.match(css,/font-weight:\s*400 700/);assert.match(css,/font-weight:\s*400 800/);assert.doesNotMatch(css,/local\(|https?:|unicode-range/);
});
test('FA05 original UMD exposes createIcons and actual configured icon names',()=>{
 const context=vm.createContext({});
 vm.runInContext(fs.readFileSync(path.join(frontend,'vendor/lucide/lucide-0.468.0.min.js'),'utf8'),context,{timeout:5000});
 assert.equal(typeof context.lucide.createIcons,'function');assert.equal(typeof context.lucide.createElement,'function');
 function scan(dir){for(const d of fs.readdirSync(dir,{withFileTypes:true})){
  const file=path.join(dir,d.name);if(d.isDirectory())scan(file);else if(file.endsWith('.js')){
   for(const m of fs.readFileSync(file,'utf8').matchAll(/\bicon\(["']([a-z0-9-]+)["']/g)){
    const name=m[1].split('-').map(s=>s[0].toUpperCase()+s.slice(1)).join('');assert.ok(context.lucide.icons[name],`MISSING_ICON_${name}`);
   }
  }
 }}scan(path.join(frontend,'js'));
});
test('FA02 original font tables cover Vietnamese, combining marks, weights and metrics',()=>{
 const python=process.env.FOODAI_WORKFLOW_PYTHON||[path.resolve(repo,'ai-service/.venv/Scripts/python.exe'),path.resolve(repo,'../machine-learning/training/.venv/Scripts/python.exe')].find(p=>fs.existsSync(p))||'python';
 const script=String.raw`
import json,sys
from fontTools.ttLib import TTFont
required=set(range(0x20,0x7f))|set(range(0x1ea0,0x1efa))|set(map(ord,'ÀÁÃÈÉÌÍÒÓÕÙÚÝàáãèéìíòóõùúýĂăĐđĨĩŨũƠơƯưÂâÊêÔô'))|{0x300,0x301,0x303,0x309,0x323,0x302,0x306,0x31b}
assert len(required)==237,'REPERTOIRE_CHANGED'
def coverage(cmap):
 assert not (required-set(cmap)),'VIETNAMESE_COVERAGE_MISSING'
def weight_range(low,high,weights):
 assert all(low<=w<=high for w in weights),'WEIGHT_RANGE_MISSING'
# Faults are in-memory data only; never alter the original font files.
for action,code in [(lambda:coverage(required-{0x1ebf}),'VIETNAMESE_COVERAGE_MISSING'),(lambda:weight_range(400,600,[400,500,600,700]),'WEIGHT_RANGE_MISSING')]:
 try: action()
 except AssertionError as e: assert str(e)==code
 else: raise AssertionError('METADATA_NEGATIVE_NOT_REJECTED')
result=[]
for filename,family,weights in [(sys.argv[1],'Inter',[400,500,600,700]),(sys.argv[2],'Plus Jakarta Sans',[400,500,600,700,800])]:
 with TTFont(filename) as f:
  assert f['name'].getDebugName(1)==family,'WRONG_FAMILY'
  assert f['name'].getDebugName(2)=='Regular' and f['post'].italicAngle==0,'WRONG_STYLE'
  coverage(f.getBestCmap())
  axes={a.axisTag:a for a in f['fvar'].axes}
  weight_range(axes['wght'].minValue,axes['wght'].maxValue,weights)
  if family=='Inter': assert 'opsz' in axes and (axes['opsz'].minValue,axes['opsz'].defaultValue,axes['opsz'].maxValue)==(14,14,32),'OPSZ_CHANGED'
  result.append({'family':family,'unitsPerEm':f['head'].unitsPerEm,'ascent':f['hhea'].ascent,'descent':f['hhea'].descent,'lineGap':f['hhea'].lineGap})
print(json.dumps(result))
`;
 const result=JSON.parse(execFileSync(python,['-X','utf8','-B','-c',script,path.join(frontend,'vendor/fonts/inter/Inter-normal-variable.ttf'),path.join(frontend,'vendor/fonts/plus-jakarta-sans/PlusJakartaSans-normal-variable.ttf')],{encoding:'utf8',timeout:15000,windowsHide:true}));
 assert.deepEqual(result,[{family:'Inter',unitsPerEm:2048,ascent:1984,descent:-494,lineGap:0},{family:'Plus Jakarta Sans',unitsPerEm:1000,ascent:1038,descent:-222,lineGap:0}]);
});
