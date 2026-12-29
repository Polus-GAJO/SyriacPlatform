import test from 'node:test';
import assert from 'node:assert/strict';
import {mkdtempSync, readFileSync, writeFileSync, rmSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {join, dirname} from 'node:path';
import {fileURLToPath} from 'node:url';
import {spawnSync} from 'node:child_process';
import {createHash} from 'node:crypto';

const root=join(dirname(fileURLToPath(import.meta.url)),'..');
const dir=join(root,'platform','occasionProductionInternal');
const source=join(root,'tools','occasion-production','HeldProductionInternalBundleAudit.java');
const u='http://schemas.android.com/apk/res/android';
function vi(n){const a=[];while(n>127){a.push((n&127)|128);n=Math.floor(n/128)}a.push(n);return Buffer.from(a)}
const f=(n,b)=>{b=Buffer.from(b);return Buffer.concat([vi(n*8+2),vi(b.length),b])};
const int=(n,v)=>Buffer.concat([vi(n*8),vi(v)]);
const msg=(...parts)=>Buffer.concat(parts);
function attr(ns,name,value,typed,omitRaw=false){
  const primitive=typed==='bool'?f(7,int(8,value==='true'?1:0)):typed==='int'?f(7,int(6,Number(value))):typed==='str'?f(2,f(1,value)):null;
  return f(4,msg(f(1,ns),f(2,name),omitRaw?Buffer.alloc(0):f(3,value),primitive?f(6,primitive):Buffer.alloc(0)));
}
const a=(k,v,t,omit=false)=>attr(u,k,v,t,omit);
const el=(name,attrs=[],children=[])=>f(1,msg(f(3,name),...attrs,...children.map(c=>f(5,c))));
// AAPT2 emits a direct UTF-8 text field and a separate source position.
const textNode=(v)=>msg(f(2,v),f(3,msg(int(1,5),int(2,49))));
function manifest({pkg='org.syriacplatform',version='1',permission=false,debug=false,extraComponent=false,conflict=false,formatting=false,additionalNodes=[],rootText=false}={}){
  const spaced=children=>formatting?[textNode('\n\n    '),...children.flatMap(c=>[c,textNode('\r\n\t ' )])]:children;
  let versionField=conflict?f(4,msg(f(1,u),f(2,'versionCode'),f(3,'1'),f(6,f(7,int(6,2))))):a('versionCode',version,'int',true);
  const sdk=el('uses-sdk',[a('minSdkVersion','26','int',true),a('targetSdkVersion','36','int')]);
  const intent=el('intent-filter',[],spaced([el('action',[a('name','android.intent.action.MAIN','str')]),el('category',[a('name','android.intent.category.LAUNCHER')])]));
  const activity=el('activity',[a('name','org.syriacplatform.internaldiagnostic.IdentityActivity'),a('exported','true','bool',true)],spaced([intent]));
  const application=el('application',[a('allowBackup','false','bool',true),a('usesCleartextTraffic','false','bool'),...(debug?[a('debuggable','true','bool')]:[])],spaced([activity,...(extraComponent?[el('service',[a('name','UnexpectedService')])]:[])]));
  return rootText?textNode(' '):el('manifest',[attr('','package',pkg),versionField,a('versionName','1.0-internal-identity','str',true)],spaced([sdk,...(permission?[el('uses-permission',[a('name','android.permission.INTERNET')])]:[]),application,...additionalNodes]));
}
function crc32(b){let crc=0xffffffff;for(const x of b){crc^=x;for(let i=0;i<8;i++)crc=(crc>>>1)^((crc&1)?0xedb88320:0)}return (crc^0xffffffff)>>>0}
function zip(entries){
  const locals=[],centrals=[];let offset=0;
  for(const [name,value] of Object.entries(entries)){
    const n=Buffer.from(name), data=Buffer.from(value), crc=crc32(data);
    const l=Buffer.alloc(30);l.writeUInt32LE(0x04034b50);l.writeUInt16LE(20,4);l.writeUInt32LE(crc,14);l.writeUInt32LE(data.length,18);l.writeUInt32LE(data.length,22);l.writeUInt16LE(n.length,26);
    locals.push(l,n,data);
    const c=Buffer.alloc(46);c.writeUInt32LE(0x02014b50);c.writeUInt16LE(20,4);c.writeUInt16LE(20,6);c.writeUInt32LE(crc,16);c.writeUInt32LE(data.length,20);c.writeUInt32LE(data.length,24);c.writeUInt16LE(n.length,28);c.writeUInt32LE(offset,42);centrals.push(c,n);
    offset+=l.length+n.length+data.length;
  }
  const central=Buffer.concat(centrals),end=Buffer.alloc(22);
  end.writeUInt32LE(0x06054b50);end.writeUInt16LE(Object.keys(entries).length,8);end.writeUInt16LE(Object.keys(entries).length,10);end.writeUInt32LE(central.length,12);end.writeUInt32LE(offset,16);
  return Buffer.concat([...locals,central,end]);
}
function fixture(options={},extra={}){
  return zip({'BundleConfig.pb':'synthetic','base/manifest/AndroidManifest.xml':manifest(options),'base/resources.pb':'synthetic','base/dex/classes.dex':msg(Buffer.from('dex\n'),Buffer.alloc(112),Buffer.from('Lorg/syriacplatform/internaldiagnostic/IdentityActivity;')),...extra});
}
function audit(t,bytes,flags=[]){
  const folder=mkdtempSync(join(tmpdir(),'held-candidate-audit-'));t.after(()=>rmSync(folder,{recursive:true,force:true}));
  const bundle=join(folder,'fixture.aab');writeFileSync(bundle,bytes);
  const result=spawnSync('java',[source,...flags,bundle],{encoding:'utf8',timeout:30000});
  assert.ifError(result.error);return result;
}
test('standalone candidate never joins ordinary app or shared/author/test dependencies',()=>{
  const settings=readFileSync(join(dir,'settings.gradle.kts'),'utf8'),build=readFileSync(join(dir,'build.gradle.kts'),'utf8');
  assert(settings.includes('listOf(":bundleRelease")'));assert(settings.includes('mapOf("occasionProductionInternalCandidate" to "held-v1")'));
  assert(!/\binclude\s*\(/.test(settings));assert(!/implementation\s*\(/.test(build));assert(build.includes('signingConfig = null'));assert(build.includes('enableKotlin = false'));
  assert(build.includes('applicationId = "org.syriacplatform"'));assert(build.includes('versionCode = 1'));
  assert.match(settings,/android\.injected\.signing/);
  const manifest=readFileSync(join(dir,'src/main/AndroidManifest.xml'),'utf8');
  assert(!manifest.includes('uses-permission'));assert(manifest.includes('android:allowBackup="false"'));assert(manifest.includes('android:usesCleartextTraffic="false"'));
});
test('synthetic proto/ZIP: exact unsigned base and digest accepted',t=>{
  const bytes=fixture(),r=audit(t,bytes);
  assert.equal(r.status,0,r.stderr);assert(r.stdout.includes('UNSIGNED_AAB_SHA256='+createHash('sha256').update(bytes).digest('hex')));
  assert(r.stdout.includes('UNSIGNED / NOT UPLOADED'));
});
for(const [label,options,extra] of [
  ['wrong package',{pkg:'org.syriacplatform.sandbox'},{}],
  ['wrong version',{version:'2'},{}],
  ['unexpected INTERNET permission',{permission:true},{}],
  ['debuggable application',{debug:true},{}],
  ['unexpected component',{extraComponent:true},{}],
  ['mismatched raw and compiled version',{conflict:true},{}],
  ['author assets',{}, {'base/assets/occasion-370.zip':'bad'}],
  ['signature entry',{}, {'META-INF/UPLOAD.RSA':'bad'}]
]){
  test('synthetic proto/ZIP refuses '+label,t=>{
    const r=audit(t,fixture(options,extra));assert.equal(r.status,1,r.stdout+r.stderr);assert.match(r.stderr,/STOP: Held unsigned bundle audit refused/);
  });
}

const D8='BUNDLE-METADATA/com.android.tools/d8.json';
const AGP='BUNDLE-METADATA/com.android.tools.build.gradle/app-metadata.properties';
const ROOT='base/root/META-INF/com/android/build/gradle/app-metadata.properties';
const VCS='base/root/META-INF/version-control-info.textproto';
const d8='{"options":{"minApiLevel":"26","isDebugModeEnabled":false},"version":"9.0.32"}';
const agp='appMetadataVersion=1.1\nandroidGradlePluginVersion=9.0.1\n';
const meta={[D8]:d8,[AGP]:agp,[ROOT]:agp,[VCS]:'x'.repeat(46)};
test('three exact observed compiler metadata paths and values accepted with the ordinary manifest checks',t=>{
  const r=audit(t,fixture({},meta));assert.equal(r.status,0,r.stderr);assert.match(r.stdout,/UNSIGNED \/ NOT UPLOADED/);
});
test('D8 debug true refused',t=>{
  const r=audit(t,fixture({},{...meta,[D8]:d8.replace('false','true')}));
  assert.equal(r.status,1);assert.match(r.stderr,/Unreviewed D8/);
});
test('D8 different min API refused',t=>{
  const r=audit(t,fixture({},{...meta,[D8]:d8.replace('"26"','"25"')}));
  assert.equal(r.status,1);assert.match(r.stderr,/Unreviewed D8/);
});
test('inconsistent root and bundle app metadata refused',t=>{
  const r=audit(t,fixture({},{...meta,[ROOT]:agp.replace('1.1','1.2')}));
  assert.equal(r.status,1);assert.match(r.stderr,/metadata differ/);
});
test('unexpected metadata sibling refused',t=>{
  const r=audit(t,fixture({},{...meta,'base/root/META-INF/unreviewed.bin':'bad'}));
  assert.equal(r.status,1);assert.match(r.stderr,/Unexpected bundle entry/);
});
test('retained mode refuses synthetic bundle even if ordinary metadata is accepted',t=>{
  const r=audit(t,fixture({},meta),['--review-retained']);assert.equal(r.status,1);
  assert.match(r.stderr,/Retained AAB length\/SHA-256 differs/);
  assert(!r.stdout.includes('VERIFIED'));
});

test('AAPT2-style XML whitespace children with source positions accepted',t=>{
  const r=audit(t,fixture({formatting:true}));
  assert.equal(r.status,0,r.stderr);assert.match(r.stdout,/MANIFEST: SINGLE LAUNCHER \/ NO PERMISSIONS/);
});
for(const [label,options,reason] of [
  ['non-whitespace text',{additionalNodes:[textNode('content')]},/Unexpected manifest text/],
  ['non-XML whitespace',{additionalNodes:[textNode('\u00a0')]},/Unexpected manifest text/],
  ['invalid UTF-8',{additionalNodes:[textNode(Buffer.from([0xff]))]},/Unexpected manifest text/],
  ['text/element mixture',{additionalNodes:[msg(textNode(' '),el('uses-permission',[a('name','android.permission.INTERNET')]))]},/Unexpected manifest text node structure/],
  ['unknown text-node field',{additionalNodes:[msg(textNode(' '),f(4,'unexpected'))]},/Unexpected manifest text node structure/],
  ['duplicate text fields',{additionalNodes:[msg(textNode(' '),f(2,' '))]},/Duplicate or malformed protobuf field/],
  ['text root',{rootText:true},/Unexpected manifest text node structure/],
  ['permission amid formatting',{formatting:true,permission:true},/Unexpected manifest elements\/permission/],
  ['component amid formatting',{formatting:true,extraComponent:true},/Unexpected application component/],
]){
  test('AAPT2 style text handling refuses '+label,t=>{
    const r=audit(t,fixture(options));assert.equal(r.status,1,r.stdout+r.stderr);assert.match(r.stderr,reason);
    assert(!r.stdout.includes('VERIFIED'));
  });
}
