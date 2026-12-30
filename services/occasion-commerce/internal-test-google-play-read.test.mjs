import test from 'node:test';
import assert from 'node:assert/strict';
import {createHash} from 'node:crypto';
import {checkoutCorrelation} from './scope.mjs';
import {createGooglePlayPurchaseReader,createInternalTestGooglePlayPurchaseReader,
  internalTestCheckoutCorrelation,isInternalTestGoogleObservation,
  isVerifiedGoogleObservation,isProductionGoogleObservation} from './google-play-read.mjs';

const fp='sha256:'+'a'.repeat(64),other='sha256:'+'b'.repeat(64);
const key=Buffer.alloc(32,17); // synthetic key only
const scope={channel:'PRODUCTION',store:'GOOGLE_PLAY',storeAppId:'org.syriacplatform',
  productId:'occasion_379',kind:'NON_CONSUMABLE',packageId:'org.syriacplatform.occasion379',
  occasionId:'379',entitlementId:'occasion-379',installationKeyFingerprint:fp};
const claim={occasionId:'379',installationKeyFingerprint:fp,operation:'CLAIM',token:'test/token+opaque'};
const payload=()=>({
  testPurchaseContext:{fopType:'TEST'},regionCode:'CH',
  obfuscatedExternalAccountId:internalTestCheckoutCorrelation(fp),
  purchaseStateContext:{purchaseState:'PURCHASED'},
  productLineItem:[{productId:'occasion_379',productOfferDetails:{purchaseOptionId:'occasion-379-buy',
    quantity:1,refundableQuantity:1,consumptionState:'CONSUMPTION_STATE_YET_TO_BE_CONSUMED'}}],
  purchaseCompletionTime:'2026-12-30T10:00:00Z',
  acknowledgementState:'ACKNOWLEDGEMENT_STATE_PENDING'
});
function fixture(change={},config={}){
  let time=1000,fetches=0,mints=0;
  const body=payload();Object.assign(body,change);
  const options={approved:true,installationKeyFingerprint:fp,expiresAtMs:2000,
    sourceKey:key,now:()=>time,getAccessToken:async()=>{mints++;return 'mock-access';},
    fetchImpl:async(url,opts)=>{
      fetches++;
      assert.equal(url,'https://androidpublisher.googleapis.com/androidpublisher/v3/applications/org.syriacplatform/purchases/productsv2/tokens/test%2Ftoken%2Bopaque');
      assert.equal(opts.method,'GET');
      assert.equal(opts.redirect,'error');
      assert.equal(opts.headers.Authorization,'Bearer mock-access');
      return new Response(JSON.stringify(body),{status:200});
    },...config};
  const reader=createInternalTestGooglePlayPurchaseReader(options);
  return {reader,body,options,advance:t=>{time=t;},calls:()=>[mints,fetches]};
}

test('independent test correlation matches documented wire and differs from production and other installations',()=>{
  const expected=createHash('sha256').update([
    'SyriacPlatform/Occasions/InternalTestCheckout/v1','org.syriacplatform','occasion_379',
    'occasion-379-buy','org.syriacplatform.occasion379','379','occasion-379','CH',fp
  ].join('\n'),'ascii').digest('hex');
  assert.equal(internalTestCheckoutCorrelation(fp),expected);
  assert.notEqual(expected,checkoutCorrelation(scope));
  assert.notEqual(expected,internalTestCheckoutCorrelation(other));
  assert.throws(()=>internalTestCheckoutCorrelation('not-a-fingerprint'));
});

test('single fixed app/product/installation; test observation never has a production/sandbox brand',async()=>{
  const f=fixture();
  const r=await f.reader.read(claim);
  assert.equal(r.state,'PURCHASED_UNACKNOWLEDGED');
  assert.equal(r.evidence.kind,'INTERNAL_TEST_ONLY');
  assert.equal(r.evidence.binding.productId,'occasion_379');
  assert.equal(r.evidence.binding.regionCode,'CH');
  assert.equal(Object.hasOwn(r.evidence,'scope'),false);
  assert.equal(isInternalTestGoogleObservation(r.evidence,f.reader),true);
  assert.equal(isInternalTestGoogleObservation({...r.evidence},f.reader),false);
  assert.equal(isInternalTestGoogleObservation(r.evidence,fixture().reader),false);
  assert.equal(isVerifiedGoogleObservation(r.evidence),false);
  assert.equal(isProductionGoogleObservation(r.evidence,{}),false);
  assert.equal(JSON.stringify(r).includes(claim.token),false);
  const again=await f.reader.read({...claim,operation:'RECHECK'});
  assert.equal(again.evidence.sourceId,r.evidence.sourceId);
  assert.deepEqual(f.calls(),[2,2]);
  assert(Object.isFrozen(r.evidence)&&Object.isFrozen(r.evidence.binding));
});

test('existing non-test classification refuses test marker even with matching correlation',async()=>{
  const f=fixture(),route={scope,correlation:checkoutCorrelation(scope),purchaseOptionId:'occasion-379-buy'};
  const body={...f.body,obfuscatedExternalAccountId:route.correlation};
  const reader=createGooglePlayPurchaseReader({resolver:{resolve:()=>route},sourceKey:key,
    getAccessToken:async()=> 'mock-access',fetchImpl:async()=>new Response(JSON.stringify(body))});
  assert.deepEqual(await reader.read(claim),{state:'ENVIRONMENT_MISMATCH',evidence:null});
});

test('real purchases, other cards, mismatched correlation, region and invalid buy details are rejected',async()=>{
  for(const [modify,state] of [
    [b=>delete b.testPurchaseContext,'ENVIRONMENT_MISMATCH'],
    [b=>b.testPurchaseContext=null,'ENVIRONMENT_MISMATCH'],
    [b=>b.testPurchaseContext.fopType='FOP_TYPE_UNSPECIFIED','ENVIRONMENT_MISMATCH'],
    [b=>b.obfuscatedExternalAccountId=checkoutCorrelation(scope),'CORRELATION_MISMATCH'],
    [b=>b.obfuscatedExternalAccountId=internalTestCheckoutCorrelation(other),'CORRELATION_MISMATCH'],
    [b=>b.regionCode='LB','REGION_MISMATCH'],
    [b=>delete b.regionCode,'REGION_MISMATCH'],
    [b=>b.productLineItem[0].productId='occasion_370','SCOPE_MISMATCH'],
    [b=>b.productLineItem[0].productOfferDetails.purchaseOptionId='rent','SCOPE_MISMATCH'],
    [b=>b.productLineItem[0].productOfferDetails.quantity=2,'SCOPE_MISMATCH'],
    [b=>b.productLineItem[0].productOfferDetails.offerId='discount','SCOPE_MISMATCH'],
    [b=>b.productLineItem[0].productOfferDetails.rentOfferDetails={},'SCOPE_MISMATCH'],
    [b=>b.productLineItem[0].productOfferDetails.preorderOfferDetails={},'SCOPE_MISMATCH'],
    [b=>b.productLineItem.push(b.productLineItem[0]),'SCOPE_MISMATCH'],
    [b=>b.productLineItem[0].productOfferDetails.consumptionState='CONSUMPTION_STATE_CONSUMED','INDETERMINATE'],
    [b=>b.acknowledgementState='UNKNOWN','INDETERMINATE'],
    [b=>delete b.purchaseCompletionTime,'INDETERMINATE']
  ]){
    const f=fixture();modify(f.body);
    assert.deepEqual(await f.reader.read(claim),{state,evidence:null},String(modify));
  }
});

test('pending, cancellation, acknowledged purchase and refund remain distinct test states',async()=>{
  for(const [modify,state,evidence] of [
    [b=>{b.purchaseStateContext.purchaseState='PENDING';delete b.purchaseCompletionTime;delete b.regionCode;},'PENDING',false],
    [b=>{b.purchaseStateContext.purchaseState='CANCELLED';delete b.regionCode;},'CANCELLED',true],
    [b=>b.acknowledgementState='ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED','PURCHASED_ACKNOWLEDGED',true],
    [b=>b.productLineItem[0].productOfferDetails.refundableQuantity=0,'REFUNDED',true]
  ]){
    const f=fixture();modify(f.body);
    const r=await f.reader.read(claim);
    assert.equal(r.state,state);
    assert.equal(isInternalTestGoogleObservation(r.evidence,f.reader),evidence);
    assert.equal(isVerifiedGoogleObservation(r.evidence),false);
  }
});

test('refuses unapproved setup, wrong installation/occasion, extra fields and long or expired leases before provider access',async()=>{
  const f=fixture();
  for(const changes of [{approved:false},{sourceKey:Buffer.alloc(31)},{installationKeyFingerprint:''},
    {expiresAtMs:1000},{expiresAtMs:1000+24*3600*1000+1},{fetchImpl:undefined}]){
    assert.throws(()=>createInternalTestGooglePlayPurchaseReader({...f.options,...changes}));
  }
  for(const changes of [{occasionId:'370'},{occasionId:379},{installationKeyFingerprint:other},
    {operation:'OTHER'},{token:'GPA.1234'},{productId:'occasion_379'},{token:'..'}]){
    assert.deepEqual(await f.reader.read({...claim,...changes}),{state:'REJECTED_INPUT',evidence:null});
  }
  assert.deepEqual(f.calls(),[0,0]);
  const r=await f.reader.read(claim);
  f.advance(2000);
  assert.equal(isInternalTestGoogleObservation(r.evidence,f.reader),false);
  assert.deepEqual(await f.reader.read(claim),{state:'TEST_LEASE_CLOSED',evidence:null});
  assert.deepEqual(f.calls(),[1,1]);
});

test('lease rechecked after credential mint and response; provider errors and oversized responses redacted',async()=>{
  let f;
  f=fixture({}, {getAccessToken:async()=>{f.advance(2000);return 'mock-access';}});
  assert.deepEqual(await f.reader.read(claim),{state:'TEST_LEASE_CLOSED',evidence:null});
  assert.deepEqual(f.calls(),[0,0]);
  f=fixture({}, {fetchImpl:async()=>{f.advance(2000);return new Response(JSON.stringify(payload()));}});
  assert.deepEqual(await f.reader.read(claim),{state:'TEST_LEASE_CLOSED',evidence:null});
  for(const fetchImpl of [
    async()=>new Response('private details',{status:403}),
    async()=>new Response('x'.repeat(65537)),
    async()=>{throw Error('private details');}
  ]){
    const f=fixture({},{fetchImpl});
    assert.deepEqual(await f.reader.read(claim),{state:'INDETERMINATE',evidence:null});
  }
});
