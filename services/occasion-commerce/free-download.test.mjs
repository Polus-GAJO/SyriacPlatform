import test from 'node:test';
import assert from 'node:assert/strict';
import {DatabaseSync} from 'node:sqlite';
import {generateKeyPairSync,sign,createHash} from 'node:crypto';
import {verifySignedCatalogHistory,catalogSigningInput,isVerifiedProductionCatalogReview,verifyProductionCatalogReview,readProductionPublisherPinCandidate} from './production-catalog-review.mjs';
import {createFreeDownloadGate,createProductionFreeDownloadGate,freeDownloadRequestInput,PRODUCTION_FREE_APP,PRODUCTION_ARCHIVE_BUCKET} from './free-download.mjs';
import {createCommerceHttpBoundary} from './http-boundary.mjs';

const app='org.syriacplatform.sandbox.commerce',keyId='free-fixture',sha=c=>'sha256:'+c.repeat(64);
const publisher=generateKeyPairSync('ec',{namedCurve:'prime256v1'});
const r2={accountId:'a'.repeat(32),bucket:'syriacplatform-sandbox',accessKeyId:'b'.repeat(32),secretAccessKey:'c'.repeat(64)};
const device=generateKeyPairSync('ec',{namedCurve:'prime256v1'});
const hexKey=k=>k.publicKey.export({format:'der',type:'spki'}).toString('hex');
const fingerprint=k=>'sha256:'+createHash('sha256').update(Buffer.from(hexKey(k),'hex')).digest('hex');
const entry=(id,accessType='FREE',availability='AVAILABLE')=>({
  revision:{packageId:'org.syriacplatform.sandbox.occasion'+id,occasionId:id,contentVersion:sha('a')},
  entitlementId:'synthetic-'+id,title:'Synthetic rite',displayOrder:id,releaseNumber:1,
  artifact:{format:'ZIP',archiveSha256:sha('b'),downloadSizeBytes:1234,installedSizeBytes:4321},
  compatibility:{targetSchemaVersion:'1.0',minimumCoreVersion:'1.0'},accessType,availability,
  ...(accessType==='PAID'?{androidProductId:'synthetic_'+id}:{})
});
const free=entry(990101),paid=entry(990102,'PAID'),withdrawn=entry(990103,'FREE','WITHDRAWN');
function catalog(seq,entries,channel='SANDBOX'){
  const payload=Buffer.from(JSON.stringify({schemaVersion:1,channel,catalogSequence:seq,entries}));
  return {keyId,payload,signature:sign('sha256',catalogSigningInput(channel,keyId,payload),publisher.privateKey)};
}
const first=catalog(1,[free,paid,withdrawn]);
const reviewed=(envelopes=[first],channel='SANDBOX')=>verifySignedCatalogHistory({channel,keyId,
  spki:publisher.publicKey.export({format:'der',type:'spki'}),initialSequence:1,
  minimumCurrentSequence:envelopes.length,envelopes});
const target=(e=free,seq=1)=>({channel:'SANDBOX',catalogSequence:String(seq),
  revision:{...e.revision,occasionId:String(e.revision.occasionId)},entitlementId:e.entitlementId,
  releaseNumber:String(e.releaseNumber),archiveSha256:e.artifact.archiveSha256});
const request=(t=target(),k=device,nonce='d'.repeat(64))=>({target:t,publicKeySpki:hexKey(k),requestNonce:nonce});
const signed=(r,c,k=device,appId=app)=>({...r,challenge:c.challenge,signature:sign('sha256',
  freeDownloadRequestInput(appId,r.target,fingerprint(k),c.challenge,r.requestNonce),k.privateKey).toString('hex')});
function sqlite(){
  const sql=new DatabaseSync(':memory:');
  const db={prepare:s=>({bind:(...args)=>()=>({success:true,meta:{changes:Number(sql.prepare(s).run(...args).changes)}})}),
    async batch(ops){sql.exec('BEGIN IMMEDIATE');try{const result=ops.map(fn=>fn());sql.exec('COMMIT');return result;}
      catch(e){sql.exec('ROLLBACK');throw e;}}};
  return {sql,db};
}
async function setup(t,overrides={}){
  const {sql,db}=sqlite();t.after(()=>sql.close());
  let review=reviewed(),clock=1700000000,approval=true,admission=true;
  const config={channel:'SANDBOX',storeAppId:app,db,r2,currentReview:()=>review,now:()=>clock,
    publicationApproved:async p=>approval&&p.target.revision.occasionId==='990101',
    installationAdmitted:async a=>admission&&a.installationKeyFingerprint===fingerprint(device),...overrides};
  const gate=createFreeDownloadGate(config);await gate.initialize();
  return {gate,config,sql,setReview:r=>{review=r;},advance:n=>{clock+=n;},approve:v=>{approval=v;},admit:v=>{admission=v;}};
}
test('free signed proof gives exact short-lived synthetic object URL; no billing or entitlement; replay denied',async t=>{
  const {gate}=await setup(t),r=request(),c=await gate.issue(r);
  assert.equal(c.expiresAt,1700000120);
  const frame=freeDownloadRequestInput(app,r.target,fingerprint(device),c.challenge,r.requestNonce).toString('ascii');
  assert.equal(frame,['SyriacPlatform/Occasions/FreeDownloadRequest/v1',app,fingerprint(device),'SANDBOX','1',
    free.revision.packageId,'990101',free.revision.contentVersion,free.entitlementId,'1',free.artifact.archiveSha256,
    c.challenge,r.requestNonce].join('\n'));
  const proof=signed(r,c),result=await gate.submit(proof);
  assert.equal(result.status,'FREE_DOWNLOAD_GRANTED');
  assert.deepEqual(result.grant.target,r.target);
  assert.equal(result.grant.installationKeyFingerprint,fingerprint(device));
  assert.equal(result.grant.requestNonce,r.requestNonce);
  assert.equal(result.grant.expiresInSeconds,120);
  const url=new URL(result.grant.url);
  assert.equal(url.host,'a'.repeat(32)+'.r2.cloudflarestorage.com');
  assert.equal(url.pathname,'/syriacplatform-sandbox/occasion-990101-'+'b'.repeat(64)+'.zip');
  assert.equal(url.searchParams.get('X-Amz-Expires'),'120');
  assert.match(url.searchParams.get('X-Amz-Signature'),/^[a-f0-9]{64}$/);
  assert.equal((await gate.submit(proof)).grant,null);
});
test('paid, withdrawn, stale, altered and noncanonical targets never issue; unsigned lookalike refused',async t=>{
  const {gate,setReview}=await setup(t,{publicationApproved:()=>true});
  for(const bad of [target(paid),target(withdrawn),target(free,2),{...target(),archiveSha256:sha('c')},
    {...target(),entitlementId:'other'},{...target(),catalogSequence:1},
    {...target(),revision:{...target().revision,occasionId:'0990101'}}])
    assert.equal(await gate.issue(request(bad)),null);
  setReview({...reviewed()});
  assert.equal(await gate.issue(request()),null);
});
test('production, wrong namespace, missing trusted approval/admission and production-shaped review are refused',async t=>{
  const {config,gate,setReview}=await setup(t);
  for(const override of [{channel:'PRODUCTION'},{storeAppId:'org.syriacplatform'},
    {r2:{...r2,bucket:'production-bucket'}},{publicationApproved:undefined},{installationAdmitted:undefined}])
    assert.throws(()=>createFreeDownloadGate({...config,...override}),/disabled/);
  const prod=reviewed([catalog(1,[{...free,revision:{...free.revision,packageId:'org.syriacplatform.occasion990101'}}],'PRODUCTION')],'PRODUCTION');
  setReview(prod);
  assert.equal(await gate.issue(request()),null);
});
test('both independent policies required at issue and submit; revoked policy consumes challenge without grant',async t=>{
  const {gate,approve,admit}=await setup(t);
  const r=request();
  approve(false);assert.equal(await gate.issue(r),null);
  approve(true);admit(false);assert.equal(await gate.issue(r),null);
  admit(true);const c=await gate.issue(r);assert(c);
  approve(false);assert.equal((await gate.submit(signed(r,c))).grant,null);
  approve(true);assert.equal((await gate.submit(signed(r,c))).grant,null);
  const d=await gate.issue(r);admit(false);
  assert.equal((await gate.submit(signed(r,d))).grant,null);
});
test('wrong key, nonce, application domain, token fields and expired proof do not grant',async t=>{
  const {gate,advance}=await setup(t,{installationAdmitted:()=>true});
  const r=request(),c=await gate.issue(r),proof=signed(r,c),other=generateKeyPairSync('ec',{namedCurve:'prime256v1'});
  for(const bad of [signed(request(target(),other),c,other),signed(request(target(),device,'e'.repeat(64)),c),
    signed(r,c,device,'org.syriacplatform.sandbox.other'),{...proof,signature:'00'.repeat(32)},
    {...proof,token:'extra'},{...proof,requestNonce:'x'}])assert.equal((await gate.submit(bad)).grant,null);
  advance(120);assert.equal((await gate.submit(proof)).grant,null);
});
test('atomic single-use across concurrent submits, bounded challenge storage and expiration cleanup',async t=>{
  const {gate,sql,advance}=await setup(t);
  const r=request(),c=await gate.issue(r),proof=signed(r,c);
  const results=await Promise.all([gate.submit(proof),gate.submit(proof)]);
  assert.equal(results.filter(v=>v.grant!==null).length,1);
  sql.exec(`WITH RECURSIVE vals(n) AS (SELECT 1 UNION ALL SELECT n+1 FROM vals WHERE n<4096)
    INSERT INTO occasion_commerce_v1_free_download_challenges SELECT 'challenge'||n,'binding'||n,1700000120 FROM vals`);
  assert.equal(await gate.issue(r),null);
  advance(120);assert(await gate.issue(r));
  assert.equal(sql.prepare('SELECT count(*) AS n FROM occasion_commerce_v1_free_download_challenges').get().n,1);
});
test('catalog changes while async publication policy is pending: no grant or stale challenge',async t=>{
  let switchReview=null;
  const {gate,setReview}=await setup(t,{publicationApproved:async()=>{switchReview?.();return true;}});
  const r=request(),c=await gate.issue(r);
  const newer=reviewed([first,catalog(2,[{...free,availability:'WITHDRAWN'},paid,withdrawn])]);
  switchReview=()=>setReview(newer);
  assert.equal((await gate.submit(signed(r,c))).grant,null);
  assert.equal(await gate.issue(r),null);
});
test('HTTP free routes disabled by default; isolated path and no-store granted only through gated proof',async t=>{
  const {gate}=await setup(t),none={issue:async()=>{throw Error('wrong route')},submit:async()=>{throw Error('wrong route')}};
  const host='commerce.example.test',options={authorityHost:host,purchaseGate:none,downloadGate:none,admit:async()=>()=>{}};
  const send=(h,path,body)=>h(new Request('https://'+host+path,{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(body)}));
  const r=request(),path='/v1/free-download/';
  assert.equal((await send(createCommerceHttpBoundary(options),path+'challenge',r)).status,404);
  const h=createCommerceHttpBoundary({...options,freeDownloadGate:gate});
  const challenge=await send(h,path+'challenge',r);assert.equal(challenge.status,200);
  const proof=signed(r,await challenge.json()),response=await send(h,path+'grant',proof);
  assert.equal(response.status,200);assert.match(response.headers.get('cache-control'),/no-store/);
  assert.equal((await response.json()).status,'FREE_DOWNLOAD_GRANTED');
  assert.equal((await send(h,path+'grant',proof)).status,403);
  assert.equal((await send(h,'/v1/download/grant',proof)).status,503);
});

test('fixed Android host-test proof vector is identical to the Node wire and safe integer bounds',()=>{
  const t=target();
  const bytes=freeDownloadRequestInput(app,t,sha('c'),'e'.repeat(64),'d'.repeat(64));
  assert.equal('sha256:'+createHash('sha256').update(bytes).digest('hex'),'sha256:e5c4c6a325beac107fec96a1477c6805ce67275d5d410e58a03e2a545d6e8bee');
  assert.throws(()=>freeDownloadRequestInput(app,{...t,catalogSequence:'9007199254740992'},sha('c'),'e'.repeat(64),'d'.repeat(64)));
});

test('production proof exact frame, distinct app and bucket; synthetic production verifier cannot activate delivery',async t=>{
  const productionEntry={...free,revision:{packageId:'org.syriacplatform.occasion370',occasionId:370,contentVersion:sha('a')},
    entitlementId:'occasion-370'};
  const productionTarget={...target(productionEntry),channel:'PRODUCTION'};
  const fp='sha256:'+'c'.repeat(64),challenge='e'.repeat(64),nonce='d'.repeat(64);
  const input=freeDownloadRequestInput(PRODUCTION_FREE_APP,productionTarget,fp,challenge,nonce);
  assert.equal(input.toString('ascii'),['SyriacPlatform/Occasions/FreeDownloadRequest/v1','org.syriacplatform',fp,
    'PRODUCTION','1','org.syriacplatform.occasion370','370',sha('a'),'occasion-370','1',sha('b'),challenge,nonce].join('\n'));
  assert.equal(createHash('sha256').update(input).digest('hex'),'3176ebef6200f1f1834fd8b6f98ff90fee0aec1823bb6916347590a66084baa7');
  assert.throws(()=>freeDownloadRequestInput(app,productionTarget,fp,challenge,nonce));
  assert.throws(()=>freeDownloadRequestInput(PRODUCTION_FREE_APP,target(),fp,challenge,nonce));
  const prod=reviewed([catalog(1,[productionEntry],'PRODUCTION')],'PRODUCTION');
  assert.equal(isVerifiedProductionCatalogReview(prod),false);
  assert.equal(isVerifiedProductionCatalogReview({...prod,productionTrustEnabled:true}),false);
  const {config,gate}=await setup(t);
  let called=0;
  const options={...config,channel:'PRODUCTION',storeAppId:PRODUCTION_FREE_APP,
    r2:{...r2,bucket:PRODUCTION_ARCHIVE_BUCKET},productionDeliveryApproved:true,
    currentReview:()=>prod,publicationApproved:()=>{called++;return true;},installationAdmitted:()=>{called++;return true;}};
  for(const override of [{},{productionDeliveryApproved:false},{r2},{storeAppId:app},{channel:'SANDBOX'},
    {currentReview:()=>({...prod,productionTrustEnabled:true})},{currentReview:()=>reviewed()}])
    assert.throws(()=>createProductionFreeDownloadGate({...options,...override}),/disabled/);
  assert.throws(()=>createFreeDownloadGate(options),/disabled/);
  assert.equal(await gate.issue(request(productionTarget)),null);
  const pinned=readProductionPublisherPinCandidate();
  const payload=Buffer.from(JSON.stringify({schemaVersion:1,channel:'PRODUCTION',catalogSequence:1,entries:[productionEntry]}));
  const forged={keyId:pinned.keyId,payload,signature:sign('sha256',catalogSigningInput('PRODUCTION',pinned.keyId,payload),publisher.privateKey)};
  assert.throws(()=>verifyProductionCatalogReview({initialSequence:1,minimumCurrentSequence:1,envelopes:[forged]}),/signature/);
  assert.throws(()=>verifyProductionCatalogReview({initialSequence:2,minimumCurrentSequence:2,envelopes:[forged]}),/sequence one/);
  assert.equal(called,0);
});
