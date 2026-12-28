import test from 'node:test';
import assert from 'node:assert/strict';
import {createHash,generateKeyPairSync,sign} from 'node:crypto';
import {Readable} from 'node:stream';
import {verifyExactArchiveReadback,prepareProductionArchivePublication,isProductionArchivePublicationPolicy,PRODUCTION_ARCHIVE_BUCKET} from './production-archive-publication.mjs';
import {verifySignedCatalogHistory,catalogSigningInput} from './production-catalog-review.mjs';

const data=Buffer.from('Synthetic archive readback test bytes.');
const artifact={format:'ZIP',archiveSha256:'sha256:'+createHash('sha256').update(data).digest('hex'),
  downloadSizeBytes:data.length,installedSizeBytes:100};
test('bounded exact readback requires all bytes, size, SHA256; no ETag/metadata-only approval',async()=>{
  const verify=(body,overrides={})=>verifyExactArchiveReadback({artifact,declaredBytes:data.length,body,...overrides});
  await verify(Readable.from([data.subarray(0,10),data.subarray(10)]));
  await assert.rejects(verify(Readable.from([data.subarray(1)])),/digest or size/);
  await assert.rejects(verify(Readable.from([data,Buffer.from('x')])),/size/);
  await assert.rejects(verify(Readable.from([Buffer.alloc(data.length)])),/digest or size/);
  await assert.rejects(verify(Readable.from([data]),{declaredBytes:data.length+1}),/metadata/);
  await assert.rejects(verify(Readable.from(['not bytes'])),/size/);
  await assert.rejects(verify(null),/metadata/);
  const stopped=AbortSignal.abort();
  await assert.rejects(verify(Readable.from([data]),{signal:stopped}));
});
test('unapproved or synthetic production review refuses before any object read',async()=>{
  const keyId='synthetic',publisher=generateKeyPairSync('ec',{namedCurve:'prime256v1'});
  const payload=Buffer.from(JSON.stringify({schemaVersion:1,channel:'PRODUCTION',catalogSequence:1,entries:[{
    revision:{packageId:'org.syriacplatform.occasion370',occasionId:370,contentVersion:'sha256:'+'a'.repeat(64)},
    entitlementId:'occasion-370',title:'Synthetic fixture',displayOrder:1,releaseNumber:1,artifact,
    compatibility:{targetSchemaVersion:'1.0',minimumCoreVersion:'1.0.0'},accessType:'FREE',availability:'AVAILABLE'}]}));
  const signature=sign('sha256',catalogSigningInput('PRODUCTION',keyId,payload),publisher.privateKey);
  const review=verifySignedCatalogHistory({channel:'PRODUCTION',keyId,
    spki:publisher.publicKey.export({format:'der',type:'spki'}),initialSequence:1,minimumCurrentSequence:1,
    envelopes:[{keyId,payload,signature}]});
  let reads=0;
  const config={review,authorPublicationApproved:true,accountId:'a'.repeat(32),bucket:PRODUCTION_ARCHIVE_BUCKET,
    openPrivateObject:async()=>{reads++;return {objectKey:'fake',declaredBytes:data.length,body:Readable.from([data])};}};
  for(const overrides of [{},{authorPublicationApproved:false},{review:{...review,productionTrustEnabled:true}},
    {bucket:'syriacplatform-sandbox'},{review:undefined}])
    await assert.rejects(prepareProductionArchivePublication({...config,...overrides}),/not approved/);
  assert.equal(reads,0);
  assert.equal(isProductionArchivePublicationPolicy(()=>true,review,config.accountId,config.bucket),false);
});
