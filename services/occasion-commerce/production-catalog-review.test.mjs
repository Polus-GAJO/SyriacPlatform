import test from 'node:test';
import assert from 'node:assert/strict';
import {generateKeyPairSync,sign,createHash} from 'node:crypto';
import {readProductionPublisherPinCandidate,catalogSigningInput,verifySignedCatalogHistory,
  verifyProductionCatalogReview} from './production-catalog-review.mjs';

const hash=c=>'sha256:'+c.repeat(64);
const keyId='synthetic-publisher';
const publisher=generateKeyPairSync('ec',{namedCurve:'prime256v1'});
const spki=publisher.publicKey.export({format:'der',type:'spki'});
const other=generateKeyPairSync('ec',{namedCurve:'prime256v1'});
function entry(id=990101,accessType='FREE',digit='a'){
  const result={revision:{packageId:'org.syriacplatform.test.occasion'+id,occasionId:id,contentVersion:hash(digit)},
    entitlementId:'synthetic-'+id,title:'Synthetic rite ܫܠܡܐ '+id,displayOrder:id,releaseNumber:1,
    artifact:{format:'ZIP',archiveSha256:hash('b'),downloadSizeBytes:1234,installedSizeBytes:4321},
    compatibility:{targetSchemaVersion:'1.0',minimumCoreVersion:'1.0.0'},accessType,availability:'AVAILABLE'};
  if(accessType==='PAID')result.androidProductId='synthetic_product_'+id;
  return result;
}
const catalog=(sequence,entries,channel='SANDBOX')=>({schemaVersion:1,channel,catalogSequence:sequence,entries});
function envelope(c,{id=keyId,channel=c.channel??'SANDBOX',signer=publisher}={}){
  const payload=Buffer.isBuffer(c)?c:Buffer.from(JSON.stringify(c),'utf8');
  // Independently frame the existing Kotlin wire format instead of using the verifier helper.
  const frame=Buffer.concat([Buffer.from('SyriacPlatform/Occasions/RemoteCatalog/v1\n'+channel+'\n'+id+'\n','ascii'),payload]);
  return {keyId:id,payload,signature:sign('sha256',frame,signer.privateKey)};
}
const verify=(envelopes,overrides={})=>verifySignedCatalogHistory({channel:'SANDBOX',keyId,spki,initialSequence:1,minimumCurrentSequence:1,envelopes,...overrides});
const request=(e,sequence=1,channel='SANDBOX')=>({channel,catalogSequence:sequence,revision:e.revision,
  entitlementId:e.entitlementId,releaseNumber:e.releaseNumber,archiveSha256:e.artifact.archiveSha256});

test('operator public pin canonical P-256 and exact reported fingerprint; synthetic signer cannot impersonate it',()=>{
  const p=readProductionPublisherPinCandidate();
  assert.equal(p.spkiSha256,'sha256:'+createHash('sha256').update(Buffer.from(p.publicKeySpkiHex,'hex')).digest('hex'));
  assert.equal(p.productionTrustEnabled,false);
  const forged=envelope(catalog(1,[entry()],'PRODUCTION'),{id:p.keyId});
  assert.throws(()=>verifyProductionCatalogReview({initialSequence:1,minimumCurrentSequence:1,envelopes:[forged]}),/signature/);
});
test('exact UTF8 wire framing and signed metadata only; free current target matches, paid never qualifies',()=>{
  const free=entry(),paid=entry(990102,'PAID','c'),withdrawn={...entry(990103),availability:'WITHDRAWN'};
  const c=catalog(1,[free,paid,withdrawn]),env=envelope(c);
  assert.ok(catalogSigningInput('SANDBOX',keyId,env.payload).equals(
    Buffer.concat([Buffer.from('SyriacPlatform/Occasions/RemoteCatalog/v1\nSANDBOX\n'+keyId+'\n'),env.payload])));
  const verified=verify([env]);
  const target=verified.freeTarget(request(free));
  assert.deepEqual(target.artifact,free.artifact);
  assert.equal(target.grantsDownload,false);
  assert.equal(verified.grantsDownload,false);
  assert.equal(verified.freeTarget(request(paid)),null);
  assert.equal(verified.freeTarget(request(withdrawn)),null);
  assert.equal(verified.freeTarget(request(free,2)),null);
  assert.equal(verified.freeTarget({...request(free),archiveSha256:hash('f')}),null);
  assert.equal(verified.freeTarget({...request(free),entitlementId:'different'}),null);
  assert.equal(verified.freeTarget({...request(free),channel:'PRODUCTION'}),null);
  assert.equal(verified.freeTarget({...request(free),revision:{...free.revision,packageId:'some-other'}}),null);
  assert.equal(verified.freeTarget({...request(free),releaseNumber:2}),null);
  assert.throws(()=>{verified.catalog.entries[0].title='tampered'},TypeError);
  env.payload.fill(0);
  assert.equal(verified.catalog.entries[0].title,free.title);
});
test('reject tampering, substituted key, wrong domains, extra envelope fields',()=>{
  const c=catalog(1,[entry()]),env=envelope(c),modified=Buffer.from(JSON.stringify({...c,catalogSequence:2}));
  assert.throws(()=>verify([{...env,payload:modified}]),/signature/);
  assert.throws(()=>verify([envelope(c,{signer:other})]),/signature/);
  assert.throws(()=>verify([envelope(c,{channel:'PRODUCTION'})]),/signature/);
  assert.throws(()=>verify([envelope(c,{id:'wrong-key'})]),/envelope/);
  assert.throws(()=>verify([{...env,publicKey:spki}]),/envelope/);
});
test('refuse signed duplicate names, escapes aliases, invalid encoding, unknown fields, wrong channel',()=>{
  const c=catalog(1,[entry()]),raw=JSON.stringify(c);
  for(const bytes of [Buffer.from(raw.replace('"schemaVersion":1','"schemaVersion":1,"schemaVersion":1')),
    Buffer.from(raw.replace('"schemaVersion":1','"schemaVersion":1,"schema\\u0056ersion":1')),
    Buffer.from(' '+raw),Buffer.concat([Buffer.from([0xff]),Buffer.from(raw)])]){
    assert.throws(()=>verify([envelope(bytes)]));
  }
  assert.throws(()=>verify([envelope({...c,price:1})]),/payload/);
  assert.throws(()=>verify([envelope({...c,entries:[{...entry(),title:'\ud800'}]})]),/entry/);
  assert.throws(()=>verify([envelope({...c,channel:'PRODUCTION'},{channel:'SANDBOX'})]),/payload/);
});
test('strict numeric fields and uniqueness; production-shaped contract rejects sandbox package namespace',()=>{
  for(const e of [{...entry(),displayOrder:-1},{...entry(),releaseNumber:'1'},
    {...entry(),artifact:{...entry().artifact,installedSizeBytes:Number.MAX_SAFE_INTEGER+1}},
    {...entry(),revision:{...entry().revision,occasionId:0}},
    {...entry(),accessType:'PAID'}])assert.throws(()=>verify([envelope(catalog(1,[e]))]));
  assert.throws(()=>verify([envelope(catalog(1,[entry(),entry()]))]),/Duplicate/);
  const preview={...entry(),revision:{...entry().revision,packageId:'org.syriacplatform.sandbox.occasion990101'}};
  assert.throws(()=>verify([envelope(catalog(1,[preview],'PRODUCTION'))],{channel:'PRODUCTION'}),/entry/);
});
test('contiguous history and trusted floor; no unsigned or stale initial catalog accepted',()=>{
  const a=entry(),b={...a,title:'Updated display title'};
  const one=envelope(catalog(1,[a])),two=envelope(catalog(2,[b]));
  assert.equal(verify([one,two],{minimumCurrentSequence:2}).catalog.catalogSequence,2);
  assert.throws(()=>verify([one],{minimumCurrentSequence:2}),/trusted current/);
  assert.throws(()=>verify([two]),/gap or rollback/);
  assert.throws(()=>verify([one,envelope(catalog(3,[b]))]),/gap or rollback/);
  assert.throws(()=>verify([one,one]),/gap or rollback/);
  assert.equal(verify([one,two]).freeTarget(request(a)),null);
  assert.equal(verify([one,two]).freeTarget(request(b,2)).catalogSequence,2);
});
test('retained identities, bytes, access and release history enforced after omission',()=>{
  const a=entry(),one=envelope(catalog(1,[a])),omit=envelope(catalog(2,[]));
  const failures=[
    {...a,entitlementId:'replacement'},
    {...a,revision:{...a.revision,packageId:'other-package'}},
    {...a,accessType:'PAID',androidProductId:'synthetic_product_other'},
    {...a,artifact:{...a.artifact,downloadSizeBytes:9876}},
    {...a,releaseNumber:2,revision:{...a.revision,contentVersion:hash('c')}},
    {...a,releaseNumber:2,artifact:{...a.artifact,archiveSha256:hash('d')}},
    {...entry(990102),entitlementId:a.entitlementId}
  ];
  for(const e of failures)assert.throws(()=>verify([one,omit,envelope(catalog(3,[e]))]),/Retained|Previously verified/);
  const newRevision={...a,releaseNumber:2,revision:{...a.revision,contentVersion:hash('c')},
    artifact:{...a.artifact,archiveSha256:hash('d')}};
  const three=envelope(catalog(3,[newRevision])),four=verify([one,omit,three]);
  assert.equal(four.catalog.entries[0].releaseNumber,2);
  assert.throws(()=>verify([one,omit,three,envelope(catalog(4,[a]))]),/release/);
  // Old content fingerprint must retain exact original artifact even with higher release number.
  const alteredOld={...a,releaseNumber:3,artifact:{...a.artifact,archiveSha256:hash('e')}};
  assert.throws(()=>verify([one,omit,three,envelope(catalog(4,[alteredOld]))]),/Previously verified/);
});
test('paid product mapping cannot be changed or reused across withdrawn/omitted entries',()=>{
  const a=entry(990102,'PAID','c'),one=envelope(catalog(1,[a])),omit=envelope(catalog(2,[]));
  assert.throws(()=>verify([one,omit,envelope(catalog(3,[{...a,androidProductId:'synthetic_other'}]))]),/product/);
  assert.throws(()=>verify([one,omit,envelope(catalog(3,[{...entry(990103,'PAID'),androidProductId:a.androidProductId}]))]),/identity/);
});
test('bounds and keys must be explicit, no empty history, no unknown curve or giant payload',()=>{
  assert.throws(()=>verify([]),/configuration/);
  const p384=generateKeyPairSync('ec',{namedCurve:'secp384r1'}).publicKey.export({format:'der',type:'spki'});
  assert.throws(()=>verify([envelope(catalog(1,[]))],{spki:p384}),/P-256/);
  assert.throws(()=>catalogSigningInput('SANDBOX',keyId,Buffer.alloc(2*1024*1024+1)),/input/);
  assert.throws(()=>verify([envelope(catalog(1,[]))],{minimumCurrentSequence:undefined}),/configuration/);
});
