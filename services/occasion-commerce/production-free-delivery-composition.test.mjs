import test from 'node:test';
import assert from 'node:assert/strict';
import {createHash,generateKeyPairSync,sign} from 'node:crypto';
import {mkdtempSync,readdirSync,copyFileSync,readFileSync,writeFileSync,rmSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {join} from 'node:path';
import {fileURLToPath,pathToFileURL} from 'node:url';
import {DatabaseSync} from 'node:sqlite';
import {Readable} from 'node:stream';

// Exercise the positive production-shaped composition under an ephemeral
// test publisher in a disposable module directory. The real pin and actual
// modules are never modified, no real publisher key or service is accessed.
// The production API has no substitute-key argument or test switch.
test('synthetic isolated publisher: full readback then free grant; paid, stale, wrong bucket and replay refused',async t=>{
  const scratch=mkdtempSync(join(tmpdir(),'syriac-prod-free-'));
  t.after(()=>rmSync(scratch,{recursive:true,force:true}));
  const source=fileURLToPath(new URL('./',import.meta.url));
  for(const name of readdirSync(source)){
    if((name.endsWith('.mjs')&&!name.endsWith('.test.mjs'))||name==='production-publisher-pin.json')
      copyFileSync(join(source,name),join(scratch,name));
  }
  const publisher=generateKeyPairSync('ec',{namedCurve:'prime256v1'}),spki=publisher.publicKey.export({format:'der',type:'spki'});
  const hash=b=>'sha256:'+createHash('sha256').update(b).digest('hex');
  const pinFile=join(scratch,'production-publisher-pin.json'),pin=JSON.parse(readFileSync(pinFile,'utf8'));
  const verifierFile=join(scratch,'production-catalog-review.mjs');
  const original=readFileSync(verifierFile,'utf8');
  assert.equal(original.split(pin.spkiSha256).length,2);
  writeFileSync(verifierFile,original.replace(pin.spkiSha256,hash(spki)));
  writeFileSync(pinFile,JSON.stringify({...pin,publicKeySpkiHex:spki.toString('hex'),spkiSha256:hash(spki)}));
  const load=name=>import(pathToFileURL(join(scratch,name)).href);
  const {verifyProductionCatalogReview,catalogSigningInput}=await load('production-catalog-review.mjs');
  const {prepareProductionArchivePublication,PRODUCTION_ARCHIVE_BUCKET}=await load('production-archive-publication.mjs');
  const {createProductionFreeDownloadGate,freeDownloadRequestInput}=await load('free-download.mjs');

  const app='org.syriacplatform',channel='PRODUCTION',accountId='a'.repeat(32);
  const data=Buffer.from('Synthetic TEST ONLY object archive bytes.');
  const e=(id,paid)=>({revision:{packageId:'org.syriacplatform.occasion'+id,occasionId:id,contentVersion:hash(Buffer.from('content'+id))},
    entitlementId:'occasion-'+id,title:'Synthetic test fixture '+id,displayOrder:id,releaseNumber:1,
    artifact:{format:'ZIP',archiveSha256:hash(data),downloadSizeBytes:data.length,installedSizeBytes:100},
    compatibility:{targetSchemaVersion:'1.0',minimumCoreVersion:'1.0.0'},accessType:paid?'PAID':'FREE',availability:'AVAILABLE',
    ...(paid?{androidProductId:'occasion_'+id}:{})});
  const free=e(370,false),paid=e(379,true);
  const envelope=(sequence,entries)=>{
    const payload=Buffer.from(JSON.stringify({schemaVersion:1,channel,catalogSequence:sequence,entries}));
    return {keyId:pin.keyId,payload,signature:sign('sha256',catalogSigningInput(channel,pin.keyId,payload),publisher.privateKey)};
  };
  const first=envelope(1,[free,paid]);
  let review=verifyProductionCatalogReview({initialSequence:1,minimumCurrentSequence:1,envelopes:[first]});
  let reads=0;
  const openPrivateObject=async req=>{
    reads++;assert.equal(req.accountId,accountId);assert.equal(req.bucket,PRODUCTION_ARCHIVE_BUCKET);
    assert.match(req.objectKey,/^occasion-(370|379)-[a-f0-9]{64}\.zip$/);
    return {objectKey:req.objectKey,declaredBytes:data.length,body:Readable.from([data])};
  };
  const policy=await prepareProductionArchivePublication({review,authorPublicationApproved:true,
    accountId,bucket:PRODUCTION_ARCHIVE_BUCKET,openPrivateObject});
  assert.equal(reads,2);
  const sql=new DatabaseSync(':memory:');t.after(()=>sql.close());
  const db={prepare:s=>({bind:(...args)=>()=>({success:true,meta:{changes:Number(sql.prepare(s).run(...args).changes)}})}),
    async batch(ops){sql.exec('BEGIN IMMEDIATE');try{const r=ops.map(fn=>fn());sql.exec('COMMIT');return r;}
      catch(e){sql.exec('ROLLBACK');throw e;}}};
  const device=generateKeyPairSync('ec',{namedCurve:'prime256v1'}),publicKeySpki=device.publicKey.export({format:'der',type:'spki'}).toString('hex');
  const fingerprint=hash(Buffer.from(publicKeySpki,'hex'));
  const config={channel,storeAppId:app,productionDeliveryApproved:true,db,
    r2:{accountId,bucket:PRODUCTION_ARCHIVE_BUCKET,accessKeyId:'b'.repeat(32),secretAccessKey:'c'.repeat(64)},
    currentReview:()=>review,publicationApproved:policy,installationAdmitted:async a=>a.installationKeyFingerprint===fingerprint,
    now:()=>1700000000};
  assert.throws(()=>createProductionFreeDownloadGate({...config,publicationApproved:()=>true}),/disabled/);
  assert.throws(()=>createProductionFreeDownloadGate({...config,r2:{...config.r2,accountId:'f'.repeat(32)}}),/disabled/);
  const gate=createProductionFreeDownloadGate(config);await gate.initialize();
  const req=e=>({target:{channel,catalogSequence:'1',revision:{...e.revision,occasionId:String(e.revision.occasionId)},
    entitlementId:e.entitlementId,releaseNumber:'1',archiveSha256:e.artifact.archiveSha256},publicKeySpki,requestNonce:'d'.repeat(64)});
  const request=req(free),challenge=await gate.issue(request);
  assert(challenge);assert.equal(await gate.issue(req(paid)),null);
  const proof={...request,challenge:challenge.challenge,signature:sign('sha256',
    freeDownloadRequestInput(app,request.target,fingerprint,challenge.challenge,request.requestNonce),device.privateKey).toString('hex')};
  const result=await gate.submit(proof);
  assert.equal(result.status,'FREE_DOWNLOAD_GRANTED');assert.equal(result.grant.expiresInSeconds,120);
  assert.equal(new URL(result.grant.url).pathname,'/'+PRODUCTION_ARCHIVE_BUCKET+'/occasion-370-'+free.artifact.archiveSha256.slice(7)+'.zip');
  assert.equal((await gate.submit(proof)).grant,null);
  review=verifyProductionCatalogReview({initialSequence:1,minimumCurrentSequence:2,envelopes:[first,envelope(2,[free,paid])]});
  assert.equal(await gate.issue({...request,target:{...request.target,catalogSequence:'2'}}),null);
  assert.throws(()=>createProductionFreeDownloadGate(config),/disabled/);
});
