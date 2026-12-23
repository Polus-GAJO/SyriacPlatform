import test from 'node:test';
import assert from 'node:assert/strict';
import {generateKeyPairSync,sign,createHash} from 'node:crypto';
import {installation,signatureBytes,verifyRequest,validPairing,sha256,sourceOf,PACKAGE,PRODUCT,OPTION} from './protocol.mjs';
import {classifyBoundPurchase,createBoundProvider} from './provider.mjs';
const a=generateKeyPairSync('ec',{namedCurve:'prime256v1'}), b=generateKeyPairSync('ec',{namedCurve:'prime256v1'});
const spki=k=>k.publicKey.export({format:'der',type:'spki'}).toString('hex');
const id=installation(spki(a)), token='test-token-bound-only';
const nonce='a'.repeat(64);
const request={spki:spki(a),nonce,operation:'CLAIM',token,signature:sign('sha256',
  signatureBytes({operation:'CLAIM',nonce,token,fingerprint:id.fingerprint}),a.privateKey).toString('hex')};
const good=()=>({testPurchaseContext:{fopType:'TEST'},obfuscatedExternalAccountId:id.correlation,
  purchaseStateContext:{purchaseState:'PURCHASED'},purchaseCompletionTime:'2026-12-23T01:02:03Z',
  acknowledgementState:'ACKNOWLEDGEMENT_STATE_PENDING',
  productLineItem:[{productId:PRODUCT,productOfferDetails:{purchaseOptionId:OPTION,quantity:1,
    refundableQuantity:1,consumptionState:'CONSUMPTION_STATE_YET_TO_BE_CONSUMED'}}]});

test('canonical P-256 installation key, 64-character correlation distinct from fingerprint',()=>{
  assert.equal(id.spki.length,182);assert.equal(id.correlation.length,64);assert.notEqual(id.correlation,id.fingerprint);
  assert.equal(id.fingerprint,createHash('sha256').update(Buffer.from(id.spki,'hex')).digest('hex'));
  assert.notEqual(id.correlation,installation(spki(b)).correlation);
  assert.throws(()=>installation(spki(a)+'00'));assert.throws(()=>installation(spki(a).toUpperCase()));
  assert.throws(()=>installation(spki(generateKeyPairSync('ec',{namedCurve:'secp384r1'}))));
});
test('sign exact canonical bytes, copied key, token, nonce, operation or signature rejected',()=>{
  assert.ok(verifyRequest(request));
  for(const bad of [{spki:spki(b)},{nonce:'b'.repeat(64)},{token:'other'},{operation:'RECHECK'},
    {signature:'00'.repeat(70)},{signature:request.signature+'00'}])assert.equal(verifyRequest({...request,...bad}),null);
  assert.equal(signatureBytes({operation:'CLAIM',nonce,token,fingerprint:id.fingerprint}).toString().split('\n').length,9);
  assert.notEqual(sourceOf(token),sha256(token));
});
test('pairing requires exact secret hash and unexpired server time',()=>{
  const secret='f'.repeat(64),digest=sha256(secret);
  assert.equal(validPairing(secret,digest,2000,1000),true);
  for(const args of [['e'.repeat(64),digest,2000,1000],[secret,digest,1000,1000],[secret,'x',2000,1000]])
    assert.equal(validPairing(...args),false);
});
test('only second fixture exact TEST scope and provider-correlated purchase accepted',()=>{
  assert.equal(classifyBoundPurchase(good(),id.correlation),'PURCHASED_UNACKNOWLEDGED');
  const ack=good();ack.acknowledgementState='ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED';
  assert.equal(classifyBoundPurchase(ack,id.correlation),'PURCHASED_ACKNOWLEDGED');
  for(const fn of [p=>delete p.obfuscatedExternalAccountId,p=>p.obfuscatedExternalAccountId=installation(spki(b)).correlation,
    p=>delete p.testPurchaseContext,p=>p.testPurchaseContext.fopType='LIVE',
    p=>p.productLineItem[0].productId='fixture_occasion_370',
    p=>p.productLineItem[0].productOfferDetails.purchaseOptionId='fixture-buy',
    p=>p.productLineItem[0].productOfferDetails.quantity=2,
    p=>p.productLineItem[0].productOfferDetails.refundableQuantity=0,
    p=>p.productLineItem[0].productOfferDetails.consumptionState='CONSUMPTION_STATE_CONSUMED',
    p=>p.productLineItem[0].productOfferDetails.offerId='discount',
    p=>p.purchaseCompletionTime='2026-02-31T00:00:00Z',
    p=>delete p.acknowledgementState]) {
    const p=good();fn(p);assert.ok(!classifyBoundPurchase(p,id.correlation).startsWith('PURCHASED'));
  }
  for(const state of ['PENDING','CANCELLED']){
    const p=good();p.purchaseStateContext.purchaseState=state;
    assert.equal(classifyBoundPurchase(p,id.correlation),state);
    assert.equal(classifyBoundPurchase(p,installation(spki(b)).correlation),'REJECTED_CORRELATION');
  }
});
test('private runtime scoped credential then exact read-only second SKU evidence; failures redacted',async()=>{
  const calls=[];
  const p=createBoundProvider({getRuntimeAccessToken:async()=>'runtime-credential',
    fetchImpl:async(url,opts)=>{
      calls.push({url,method:opts.method,redirect:opts.redirect});
      if(url.endsWith(':generateAccessToken'))return Response.json({accessToken:'test-scoped-credential'});
      assert.equal(url,'https://androidpublisher.googleapis.com/androidpublisher/v3/applications/'+PACKAGE+'/purchases/productsv2/tokens/'+encodeURIComponent(token));
      return Response.json(good());
    }});
  assert.deepEqual(await p.read(token,id.correlation),{state:'PURCHASED_UNACKNOWLEDGED',http:200});
  assert.deepEqual(calls.map(c=>c.method),['POST','GET']);assert.ok(calls.every(c=>c.redirect==='error'));
  assert.equal((await p.read('GPA.123',id.correlation)).state,'REJECTED_INPUT');
  assert.equal(calls.length,2);
  for(const status of [401,403,404,429,500]){
    const failing=createBoundProvider({getRuntimeAccessToken:async()=>'runtime',
      fetchImpl:async(url)=>url.endsWith(':generateAccessToken')?Response.json({accessToken:'scoped'}):new Response('sensitive provider raw body',{status})});
    assert.deepEqual(await failing.read(token,id.correlation),{state:'INDETERMINATE',http:status});
  }
});
