import {test} from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync,mkdtempSync,writeFileSync,rmSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {join} from 'node:path';
import {spawnSync} from 'node:child_process';
import {createPublicKey,publicEncrypt,constants,randomBytes,createCipheriv} from 'node:crypto';
import {APP,VERSION,PROJECT,ACCOUNT,PROJECT_ID,SCOPE,INVENTORY,makeChallenge,parseChallenge,unwrap,hash,observe,mint,decode,testMintPermission,FRESH,WINDOW} from './occasion-production/integrity-diagnostic-core.mjs';

const now=Date.now(), c=makeChallenge(now), h=hash(c.bytes), token='synthetic.test-token';
const envelope=(receiver=c.value.receiverKey,reqHash=h,key=randomBytes(32),iv=randomBytes(12))=>{
  const cipher=createCipheriv('aes-256-gcm',key,iv);cipher.setAAD(Buffer.from(reqHash));
  const encrypted=Buffer.concat([cipher.update(token,'ascii'),cipher.final(),cipher.getAuthTag()]);
  return Buffer.from(JSON.stringify({kind:'MADDONO_INTEGRITY_ENVELOPE_V2',requestHash:reqHash,
    wrappedKey:publicEncrypt({key:createPublicKey({key:Buffer.from(receiver,'base64url'),format:'der',type:'spki'}),
      padding:constants.RSA_PKCS1_OAEP_PADDING,oaepHash:'sha256'},key).toString('base64url'),
    iv:iv.toString('base64url'),ciphertext:encrypted.toString('base64url')}));
};
function valid(){
  return {tokenPayloadExternal:{requestDetails:{requestPackageName:APP,requestHash:h,timestampMillis:String(now)},
    appIntegrity:{appRecognitionVerdict:'PLAY_RECOGNIZED',packageName:APP,versionCode:VERSION,
      certificateSha256Digest:[Buffer.from(INVENTORY[1],'hex').toString('base64url')]},
    accountDetails:{appLicensingVerdict:'LICENSED'},deviceIntegrity:{deviceRecognitionVerdict:['MEETS_DEVICE_INTEGRITY']}}};
}
const inspect=r=>observe(r,c.bytes,now);
test('challenge includes strong random session and exact package / project / lifetime',()=>{
  assert.deepEqual(parseChallenge(c.bytes,now),c.value);
  assert.equal(c.value.projectNumber,PROJECT);assert.equal(c.value.expiresAt-now,WINDOW);
  assert.notEqual(makeChallenge(now).value.id,c.value.id);
});
test('expired, altered and noncanonical challenges refused',()=>{
  for(const v of [{...c.value,projectNumber:'686953482788'},{...c.value,versionCode:'1'},{...c.value,expiresAt:now+1}]){
    assert.throws(()=>parseChallenge(Buffer.from(JSON.stringify(v)),now));
  }
  assert.throws(()=>parseChallenge(c.bytes,now+WINDOW+1));
  assert.throws(()=>parseChallenge(Buffer.concat([c.bytes,Buffer.from('\n')]),now));
});
test('Node encrypted envelope unwraps, with no other fields',()=>{
  assert.equal(unwrap({bytes:c.bytes,privateKey:c.privateKey,envelope:envelope(),now}),token);
});
test('tampered envelope, wrong receiver and wrong challenge refused',()=>{
  const v=JSON.parse(envelope());
  const b=Buffer.from(v.ciphertext,'base64url');b[0]^=1;v.ciphertext=b.toString('base64url');
  for(const bad of [Buffer.from(JSON.stringify(v)),envelope(c.value.receiverKey,'0'.repeat(64)),
    Buffer.from(JSON.stringify({...JSON.parse(envelope()),extra:1})),Buffer.alloc(100001)]){
    assert.throws(()=>unwrap({bytes:c.bytes,privateKey:c.privateKey,envelope:bad,now}));
  }
  assert.throws(()=>unwrap({bytes:c.bytes,privateKey:makeChallenge(now).privateKey,envelope:envelope(),now}));
});
test('actual Java helper interoperates with Node (synthetic token only)',()=>{
  const source=readFileSync(new URL('../platform/occasionProductionIntegrityInternal/src/main/java/org/syriacplatform/integritydiagnostic/ProofEnvelope.java',import.meta.url),'utf8').replace(/^package [^;]+;\s*/,'');
  const idx=source.indexOf('// Standard JCA');
  const runner='class Rehearsal { public static void main(String[] args) throws Exception { System.out.write(ProofEnvelope.seal("synthetic.test-token",args[0],ProofEnvelope.publicKey(args[1]))); } }\n';
  const dir=mkdtempSync(join(tmpdir(),'maddono-v2-java-'));
  try{
    const path=join(dir,'Rehearsal.java');writeFileSync(path,source.slice(0,idx)+runner+source.slice(idx));
    const r=spawnSync(process.env.JAVA_HOME?join(process.env.JAVA_HOME,'bin',process.platform==='win32'?'java.exe':'java'):'java',
      [path,h,c.value.receiverKey],{timeout:45000,maxBuffer:200000});
    assert.equal(r.status,0,r.stderr?.toString());assert.equal(unwrap({bytes:c.bytes,privateKey:c.privateKey,envelope:r.stdout,now}),token);
  } finally{rmSync(dir,{recursive:true,force:true});}
});
test('positive observation reports exact provider set and never authorizes',()=>{
  const v=inspect(valid());assert.equal(v.status,'POSITIVE_DIAGNOSTIC_OBSERVATION');
  assert.deepEqual(v.observedCertificateSha256,[INVENTORY[1]]);
  assert.equal(v.productionAdmission,false);assert.equal(v.commerceEnabled,false);
});
test('inventory is not an assumed exact provider set',()=>{
  const r=valid();r.tokenPayloadExternal.appIntegrity.certificateSha256Digest=INVENTORY.map(x=>Buffer.from(x,'hex').toString('base64url'));
  const v=inspect(r);assert.deepEqual(v.observedCertificateSha256,[...INVENTORY].sort());
  assert.equal(v.productionAdmission,false);
});
test('unknown certificate, unlicensed or no device integrity require review',()=>{
  for(const mutate of [
    p=>p.appIntegrity.certificateSha256Digest=[Buffer.alloc(32,77).toString('base64url')],
    p=>p.accountDetails.appLicensingVerdict='UNLICENSED',
    p=>p.deviceIntegrity={},
    p=>p.appIntegrity={appRecognitionVerdict:'UNEVALUATED'},
    p=>p.deviceIntegrity.deviceRecognitionVerdict=['UNKNOWN','MEETS_DEVICE_INTEGRITY'],
  ]){
    const r=valid();mutate(r.tokenPayloadExternal);assert.equal(inspect(r).status,'DIAGNOSTIC_REVIEW_REQUIRED');
  }
});
test('wrong hash, mismatched version/package, test override, replay-stripped response, malformed cert refused',()=>{
  for(const mutate of [
    p=>p.requestDetails.requestHash='0'.repeat(64),p=>p.requestDetails.requestPackageName='other',
    p=>p.appIntegrity.versionCode='1',p=>p.appIntegrity.packageName='other',
    p=>p.testingDetails={isTestingResponse:true},p=>p.testingDetails={},
    p=>delete p.requestDetails,p=>p.appIntegrity.certificateSha256Digest=['bad'],
    p=>p.appIntegrity.certificateSha256Digest.push(p.appIntegrity.certificateSha256Digest[0]),
    p=>p.requestDetails.timestampMillis=String(now+31000),
  ]){
    const r=valid();mutate(r.tokenPayloadExternal);assert.throws(()=>inspect(r));
  }
  assert.throws(()=>observe(valid(),c.bytes,now+FRESH+1));
});
test('only exact scoped IAM token mint and fixed Google decode endpoint',async()=>{
  const calls=[], auth='synthetic-operator-access-token', scoped='synthetic-scoped-access-token';
  const mock=async(url,opts)=>{calls.push([url,opts]);return new Response(JSON.stringify(calls.length===1?
    {accessToken:scoped,expireTime:new Date(Date.now()+600000).toISOString()}:valid()),{status:200});};
  assert.equal(await mint(auth,mock),scoped);
  assert.deepEqual(await decode(token,scoped,mock),valid());
  assert.equal(calls[0][0],'https://iamcredentials.googleapis.com/v1/projects/-/serviceAccounts/'+ACCOUNT+':generateAccessToken');
  assert.deepEqual(JSON.parse(calls[0][1].body),{scope:[SCOPE],lifetime:'600s'});
  assert.equal(calls[1][0],'https://playintegrity.googleapis.com/v1/'+APP+':decodeIntegrityToken');
  assert.deepEqual(JSON.parse(calls[1][1].body),{integrity_token:token});
  assert(calls.every(([,o])=>o.redirect==='error'&&o.method==='POST'));
  await assert.rejects(mint(auth,async()=>new Response('secret provider body',{status:403})),/Provider HTTP 403/);
});
test('v2 source isolated from v1, commerce and content',()=>{
  const base=new URL('../platform/occasionProductionIntegrityInternal/',import.meta.url);
  const build=readFileSync(new URL('build.gradle.kts',base),'utf8');
  const settings=readFileSync(new URL('settings.gradle.kts',base),'utf8');
  const manifest=readFileSync(new URL('src/main/AndroidManifest.xml',base),'utf8');
  assert.match(build,/versionCode = 2/); assert.match(build,/applicationId = "org.syriacplatform"/);
  assert.match(build,/signingConfig = null/);
  assert.match(build,/dependencies \{ implementation\(libs\.play\.integrity\) \}/);
  assert.match(settings,/held-v2/);
  assert.match(manifest,/android:allowBackup="false"/);assert.match(manifest,/android:usesCleartextTraffic="false"/);
  assert.equal([...manifest.matchAll(/<uses-permission /g)].length,1);
  assert.match(manifest,/android.permission.INTERNET/);
});

test('read-only exact account token mint permission check, absent or denied result',async()=>{
  const permission='iam.serviceAccounts.getAccessToken',auth='synthetic-operator-access-token';
  const mock=value=>async(url,opts)=>{
    assert.equal(url,'https://iam.googleapis.com/v1/projects/'+PROJECT_ID+'/serviceAccounts/'+ACCOUNT+':testIamPermissions');
    assert.deepEqual(JSON.parse(opts.body),{permissions:[permission]});
    assert.equal(opts.headers.authorization,'Bearer '+auth);
    assert.equal(opts.method,'POST');assert.equal(opts.redirect,'error');
    return new Response(JSON.stringify(value),{status:200});
  };
  assert.equal(await testMintPermission(auth,mock({permissions:[permission]})),true);
  assert.equal(await testMintPermission(auth,mock({permissions:[]})),false);
  assert.equal(await testMintPermission(auth,mock({})),false);
  for(const malformed of [{permissions:['other.permission']},{permissions:[permission,permission]},
    {permissions:null},{permissions:permission},{unexpected:'field'},null]){
    await assert.rejects(testMintPermission(auth,mock(malformed)),/Diagnostic contract refused/);
  }
  await assert.rejects(testMintPermission(auth,async()=>new Response('private error body',{status:403})),/^Error: Provider HTTP 403$/);
});
