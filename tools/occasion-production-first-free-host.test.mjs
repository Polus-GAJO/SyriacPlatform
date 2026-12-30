import test from 'node:test';
import assert from 'node:assert/strict';
import {mkdtempSync,rmSync,existsSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {join} from 'node:path';
import {spawnSync} from 'node:child_process';
import {buildFirstFreeCapabilities,readFirstFreeCapabilities,FREE_R2_ACCOUNT,FREE_R2_BUCKET,FREE_ARCHIVE_SHA,FREE_ARCHIVE_BYTES,FREE_ARCHIVE_KEY} from '../services/occasion-commerce/first-free-capabilities.mjs';
import {createExactR2Signer} from '../services/occasion-commerce/paid-download.mjs';
import {stageSource,validateCapabilityPolicy,validateFreeService,verifyReady} from './occasion-production/deploy-first-free-library.mjs';
import {createFirstFreeServer,freePlayToken,capabilitySecret,revision,readyPath} from './occasion-production/first-free-library-host.mjs';
import {production as p,firstFreeRuntime as f} from './occasion-production/deployment-identity.mjs';

const target={channel:'PRODUCTION',catalogSequence:'1',revision:{packageId:'org.syriacplatform.occasion370',occasionId:'370',contentVersion:'sha256:'+'a'.repeat(64)},
  entitlementId:'occasion-370',releaseNumber:'1',archiveSha256:'sha256:'+FREE_ARCHIVE_SHA};
const r2={accountId:FREE_R2_ACCOUNT,bucket:FREE_R2_BUCKET,accessKeyId:'b'.repeat(32),secretAccessKey:'c'.repeat(64)};
const t=1700000000000,expiresAtMs=t+86340000;

test('entire lease fits one secret; exact provider signature with actual expiry; no parent secret or paid object',async()=>{
  const raw=buildFirstFreeCapabilities({r2,target,expiresAtMs,nowMs:t});
  assert(Buffer.byteLength(raw)<65536);assert(!raw.includes(r2.secretAccessKey));assert(!raw.includes('occasion-379'));
  const pool=readFirstFreeCapabilities(raw,target);
  const sec=Math.floor(t/1000)+59;
  const signed=pool.sign(target,sec);
  assert(signed.issuedAt<=sec&&signed.issuedAt+120-sec>=60);
  assert.equal(signed.url,createExactR2Signer(r2)(target,signed.issuedAt));
  assert.throws(()=>pool.sign({...target,revision:{...target.revision,occasionId:'379'}},sec));
  assert.throws(()=>pool.sign({...target,archiveSha256:'sha256:'+'f'.repeat(64)},sec));
  assert.throws(()=>pool.sign(target,Math.ceil(expiresAtMs/1000)));
  assert.throws(()=>readFirstFreeCapabilities(JSON.stringify({...JSON.parse(raw),signatures:'a'}),target));
  let calls=0;
  const request={accountId:FREE_R2_ACCOUNT,bucket:FREE_R2_BUCKET,objectKey:FREE_ARCHIVE_KEY,expectedBytes:FREE_ARCHIVE_BYTES,signal:AbortSignal.timeout(1000)};
  const open=await pool.openPrivateObject(request,{now:()=>sec,fetchImpl:async(url,opts)=>{
    calls++;assert.equal(url,signed.url);assert.equal(opts.method,'GET');assert.equal(opts.redirect,'error');
    return new Response('test',{headers:{'content-length':String(FREE_ARCHIVE_BYTES)}});
  }});
  assert.equal(open.declaredBytes,FREE_ARCHIVE_BYTES);await open.body.cancel();
  await assert.rejects(()=>pool.openPrivateObject({...request,objectKey:'occasion-379.zip'},{now:()=>sec,fetchImpl:()=>{calls++;}}));
  assert.equal(calls,1);
});
test('private runtime and build dependencies never receive pool bytes or parent provisioning files',t=>{
  const stage=mkdtempSync(join(tmpdir(),'first-free-stage-test-'));t.after(()=>rmSync(stage,{recursive:true,force:true}));
  const files=stageSource(process.cwd(),stage);
  for(const banned of ['tools/occasion-production/runtime-config.mjs','tools/occasion-production/publication-r2.mjs','tools/occasion-production/prepare-free-library-authority.mjs'])
    assert(!files.includes(banned));
  assert(!existsSync(join(stage,'catalog-envelope.json')));
  const result=spawnSync(process.execPath,['--input-type=module','-e',"await import('./tools/occasion-production/first-free-library-host.mjs')"],{cwd:stage,encoding:'utf8'});
  assert.equal(result.status,0,result.stderr);
});
test('exact scope metadata token, wrong attached account refused',async()=>{
  let calls=0;
  const transport=async(url,opts)=>{
    calls++;assert.equal(opts.headers['Metadata-Flavor'],'Google');
    if(url.endsWith('/email'))return new Response(f.email,{headers:{'Metadata-Flavor':'Google'}});
    assert(url.endsWith('/token?scopes='+encodeURIComponent('https://www.googleapis.com/auth/playintegrity')));
    return Response.json({access_token:'synthetic-test-token-not-auth',token_type:'Bearer',expires_in:300},{headers:{'Metadata-Flavor':'Google'}});
  };
  assert.equal(await freePlayToken(transport),'synthetic-test-token-not-auth');assert.equal(calls,2);
  await assert.rejects(()=>freePlayToken(async()=>new Response(p.runtimeEmail,{headers:{'Metadata-Flavor':'Google'}})));
});
test('host accepts only four app routes, no paid path, body limit and closed readiness',async t=>{
  let calls=0,gate='FREE_BRIDGE_CLOSED';
  const server=createFirstFreeServer({readiness:async()=>({status:gate,expiresAtMs,archiveSha256:FREE_ARCHIVE_SHA,versionCode:4}),
    authority:async req=>{calls++;assert.equal(new URL(req.url).host,new URL(f.origin).host);assert.deepEqual(await req.json(),{});return Response.json({status:'REQUEST_REFUSED'},{status:429});}});
  await new Promise(r=>server.listen(0,'127.0.0.1',r));t.after(()=>server.close());
  const transport=(u,opts={})=>fetch('http://127.0.0.1:'+server.address().port+new URL(u).pathname+new URL(u).search,opts);
  await verifyReady({expiresAtMs,fetchImpl:transport});assert.equal(calls,1);
  gate='FREE_BRIDGE_OPEN';await verifyReady({expiresAtMs,gate,fetchImpl:transport});assert.equal(calls,1);
  assert.equal((await transport(f.origin+'/v1/installation/challenge?x=1',{method:'POST',headers:{'Content-Type':'application/json'},body:'{}'})).status,404);
  assert.equal((await transport(f.origin+'/v1/free-download/challenge',{method:'POST',headers:{'Content-Type':'application/json'},body:'x'.repeat(9000)})).status,400);
  assert.equal(calls,1);
});
test('capability-only IAM and Cloud Run mount, public setting strictly verified',()=>{
  const tester='sha256:'+'a'.repeat(64),binding={role:'roles/secretmanager.secretAccessor',members:['serviceAccount:'+f.email]};
  validateCapabilityPolicy({bindings:[binding]});assert.throws(()=>validateCapabilityPolicy({bindings:[{...binding,members:[...binding.members,'allUsers']}]}));
  const v={metadata:{name:f.service,annotations:{}},spec:{template:{metadata:{annotations:{'autoscaling.knative.dev/maxScale':'1'}},spec:{
    serviceAccountName:f.email,timeoutSeconds:120,containerConcurrency:4,
    containers:[{env:[{name:'FREE_TESTER_FINGERPRINT',value:tester},{name:'FREE_EXPIRES_AT_MS',value:String(expiresAtMs)}],
      volumeMounts:[{name:'x',mountPath:'/run/secrets/first-free'}]}],
    volumes:[{name:'x',secret:{secretName:capabilitySecret,items:[{key:'1',path:'capabilities'}]}}]
  }}},status:{latestReadyRevisionName:revision,latestCreatedRevisionName:revision,traffic:[{revisionName:revision,percent:100}],url:f.origin}};
  validateFreeService(v,{tester,expiresAtMs});
  assert.throws(()=>validateFreeService(v,{tester,expiresAtMs,publicAccess:true}));
  v.metadata.annotations['run.googleapis.com/invoker-iam-disabled']='true';validateFreeService(v,{tester,expiresAtMs,publicAccess:true});
  v.spec.template.spec.volumes[0].secret.secretName=p.secret;assert.throws(()=>validateFreeService(v,{tester,expiresAtMs,publicAccess:true}));
});
