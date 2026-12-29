import test from 'node:test';
import assert from 'node:assert/strict';
import { createHash, randomBytes } from 'node:crypto';
import { existsSync,mkdtempSync,mkdirSync,readFileSync,rmSync,writeFileSync,symlinkSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { spawnSync } from 'node:child_process';
import { uploadIdentity,uploadKeyFolder,findKeytool,prepareProductionUploadKey,reviewedUploadCertificate,inspectLocalPublicExport } from './occasion-production/initialize-production-upload-key.mjs';

function local(t){
  const root=mkdtempSync(join(tmpdir(),'occasion-upload-key-test-'));
  t.after(()=>rmSync(root,{recursive:true,force:true}));
  const appData=join(root,'app-data'),repo=join(root,'repo');
  mkdirSync(appData);mkdirSync(repo);
  const folder=uploadKeyFolder(appData,repo);
  return {root,appData,repo,folder,key:join(folder,uploadIdentity.key),cert:join(folder,uploadIdentity.certificate)};
}
const yes=async()=> 'CREATE MADDONO PRODUCTION UPLOAD KEY';
const fail=()=>assert.fail('keytool must not be called');
const muted=()=>{};

test('explicit local approval, no overwrite, no partial adoption and no stale-lock recovery',async t=>{
  const f=local(t);
  const args={folder:f.folder,run:fail,confirm:async()=> 'NO',log:muted};
  await assert.rejects(()=>prepareProductionUploadKey(args),/Cancelled/);
  assert(!existsSync(f.key));assert(!existsSync(f.cert));
  assert(!existsSync(join(f.folder,'.upload-key.lock')));
  writeFileSync(f.key,'unreviewed-existing-key');
  await assert.rejects(()=>prepareProductionUploadKey({...args,confirm:yes}),/already exists/);
  assert.equal(readFileSync(f.key,'utf8'),'unreviewed-existing-key');
  await assert.rejects(()=>prepareProductionUploadKey({...args,mode:'verify'}),/state refused/);
  mkdirSync(join(f.folder,'.upload-key.lock'));
  await assert.rejects(()=>prepareProductionUploadKey({...args,mode:'resume-certificate'}),/lock exists/);
  assert(existsSync(join(f.folder,'.upload-key.lock')));
  assert.throws(()=>uploadKeyFolder(f.repo,f.repo),/outside repository/);
  const absent=join(f.root,'absent-app-data');mkdirSync(absent);
  assert.throws(()=>uploadKeyFolder(absent,f.repo,{create:false}));
  assert(!existsSync(join(absent,'SyriacPlatform')));
});

test('real disposable local RSA upload certificate: create, exact verification, refused replacement, interrupted export recovery',async t=>{
  const tool=findKeytool();
  // Disposable fixture only. Do not use a real password; production prompts
  // directly in the native keytool terminal and never passes password args/env.
  const ephemeral=randomBytes(24).toString('hex');
  const calls=[];
  const run=args=>{
    calls.push([...args]);
    assert(args.every(x=>!x.includes(ephemeral)&&!x.includes('storepass')));
    const r=spawnSync(tool,[...args,'-storepass:env','MADDONO_SYNTHETIC_TEST_PASSWORD'],{
      env:{...process.env,MADDONO_SYNTHETIC_TEST_PASSWORD:ephemeral},encoding:'utf8'});
    assert.equal(r.status,0,r.stderr);
  };
  const f=local(t),logs=[],args={folder:f.folder,run,confirm:yes,log:x=>logs.push(x)};
  const result=await prepareProductionUploadKey(args);
  assert.equal(result.key,f.key);assert.equal(result.cert,f.cert);
  assert.equal(result.fingerprint,createHash('sha256').update(readFileSync(f.cert)).digest('hex'));
  assert.equal(reviewedUploadCertificate(readFileSync(f.cert)),result.fingerprint);
  // The native recovery companion reads only the exact bounded temporary
  // public export, never the key file or arbitrary paths.
  const tempName='public-00000000-1234-5678-90ab-000000000000.tmp';
  const tempPath=join(f.folder,tempName);
  writeFileSync(tempPath,readFileSync(f.cert));
  assert.equal(inspectLocalPublicExport(f.folder,tempName),result.fingerprint);
  assert.throws(()=>inspectLocalPublicExport(f.folder,uploadIdentity.key),/name/);
  assert.throws(()=>inspectLocalPublicExport(f.folder,'../'+tempName),/name/);
  writeFileSync(tempPath,Buffer.alloc(65537));
  assert.throws(()=>inspectLocalPublicExport(f.folder,tempName),/file/);
  rmSync(tempPath);
  assert.equal(calls.length,2);assert.equal(calls[0][0],'-genkeypair');assert.equal(calls[1][0],'-exportcert');
  assert.equal((await prepareProductionUploadKey({...args,mode:'verify',confirm:fail})).fingerprint,result.fingerprint);
  assert.equal(calls.length,3);
  await assert.rejects(()=>prepareProductionUploadKey(args),/already exists/);assert.equal(calls.length,3);
  assert(logs.includes('MADDONO PRODUCTION UPLOAD KEY READY / AAB NOT SIGNED / NOT UPLOADED / NO PLAY OR CLOUD CHANGE'));
  assert(!logs.join(' ').includes(ephemeral));
  // An interrupted certificate export keeps the existing key and does not
  // replace or regenerate it on explicit certificate-only recovery.
  const g=local(t),initial=readFileSync(f.key);
  writeFileSync(g.key,initial);
  await assert.rejects(()=>prepareProductionUploadKey({...args,folder:g.folder,mode:'resume-certificate',run:()=>{throw Error('interrupted');}}));
  assert.deepEqual(readFileSync(g.key),initial);assert(!existsSync(g.cert));
  const resumed=await prepareProductionUploadKey({...args,folder:g.folder,mode:'resume-certificate',confirm:fail});
  assert.equal(resumed.fingerprint,result.fingerprint);assert.equal(calls.at(-1)[0],'-exportcert');
  writeFileSync(g.cert,'changed');
  await assert.rejects(()=>prepareProductionUploadKey({...args,folder:g.folder,mode:'verify'}),/certificate differs/);
  assert.equal(readFileSync(g.cert,'utf8'),'changed');
  assert.deepEqual(readFileSync(g.key),initial);
});

test('invalid certificate and non-file local key are refused',async t=>{
  assert.throws(()=>reviewedUploadCertificate(Buffer.from('not a certificate')));
  const f=local(t);
  mkdirSync(f.key);
  await assert.rejects(()=>prepareProductionUploadKey({folder:f.folder,run:fail,confirm:yes,log:muted}),/Unexpected local/);
  if(process.platform!=='win32'){
    const g=local(t),outside=join(g.root,'redirected');mkdirSync(outside);
    rmSync(g.folder,{recursive:true});symlinkSync(outside,g.folder,'dir');
    assert.throws(()=>uploadKeyFolder(g.appData,g.repo),/Unexpected upload identity directory/);
  }
});
