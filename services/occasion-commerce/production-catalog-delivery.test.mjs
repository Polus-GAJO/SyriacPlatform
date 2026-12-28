import test from 'node:test';
import assert from 'node:assert/strict';
import {generateKeyPairSync,sign} from 'node:crypto';
import {CATALOG_HISTORY_PATH,CATALOG_HISTORY_TYPE,encodeCatalogHistory,createProductionCatalogDelivery} from './production-catalog-delivery.mjs';
import {catalogSigningInput,readProductionPublisherPinCandidate} from './production-catalog-review.mjs';

const frame={keyId:'test',payload:Buffer.from('{}'),signature:Buffer.from([0,1,2,3,4,5,6,7])};
test('binary exact Android SOC1 framing and independent copy',()=>{
  const copy={...frame,payload:Buffer.from(frame.payload)};
  const wire=encodeCatalogHistory([copy]);
  assert.equal(wire.toString('hex'),'534f4331000000010000000474657374000000027b7d000000080001020304050607');
  copy.payload.fill(0);
  assert.equal(wire.subarray(20,22).toString(),'{}');
  assert.equal(CATALOG_HISTORY_PATH,'/v1/catalog/history');
  assert.equal(CATALOG_HISTORY_TYPE,'application/vnd.syriacplatform.occasion-catalog-history.v1');
});
test('wire limits and exact shape',()=>{
  for(const entries of [[],Array(65).fill(frame),[{...frame,keyId:'../test'}],
    [{...frame,signature:Buffer.alloc(7)}],[{...frame,payload:Buffer.alloc(0)}],
    [{...frame,payload:Buffer.alloc(2*1024*1024+1)}],[{...frame,extra:true}],
    Array(16).fill({...frame,payload:Buffer.alloc(2*1024*1024)})])
    assert.throws(()=>encodeCatalogHistory(entries));
});
test('delivery cannot start unapproved or with substituted credentials or invalid history',()=>{
  const keyId=readProductionPublisherPinCandidate().keyId;
  const pair=generateKeyPairSync('ec',{namedCurve:'prime256v1'});
  const payload=Buffer.from(JSON.stringify({schemaVersion:1,channel:'PRODUCTION',catalogSequence:1,entries:[]}));
  const signature=sign('sha256',catalogSigningInput('PRODUCTION',keyId,payload),pair.privateKey);
  const envelopes=[{keyId,payload,signature}];
  assert.throws(()=>createProductionCatalogDelivery({publicationApproved:false,minimumCurrentSequence:1,envelopes}),/not approved/);
  assert.throws(()=>createProductionCatalogDelivery({publicationApproved:'true',minimumCurrentSequence:1,envelopes}),/not approved/);
  assert.throws(()=>createProductionCatalogDelivery({publicationApproved:true,minimumCurrentSequence:1,envelopes}),/signature/);
  assert.throws(()=>createProductionCatalogDelivery({publicationApproved:true,minimumCurrentSequence:1,envelopes:[]}));
  assert.throws(()=>createProductionCatalogDelivery({publicationApproved:true,minimumCurrentSequence:0,envelopes}));
});
