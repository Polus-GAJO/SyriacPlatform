import test from 'node:test';
import assert from 'node:assert/strict';
import { generateKeyPairSync, randomBytes, sign, createHash } from 'node:crypto';
import { DatabaseSync } from 'node:sqlite';
import { mkdtempSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { fixtureRequestBytes, openSimulatedFixtureProofBinding } from './simulated-fixture-proof-binding.mjs';

const token = 'synthetic-play-proof-'+'a'.repeat(64), token2 = 'synthetic-play-proof-'+'b'.repeat(64);
const pair = () => {
  const {privateKey,publicKey}=generateKeyPairSync('ec',{namedCurve:'prime256v1'});
  return {privateKey,spki:publicKey.export({format:'der',type:'spki'})};
};
const key=randomBytes(32);
const body=(intent,state='PURCHASED',ack='ACKNOWLEDGEMENT_STATE_PENDING')=>({
  obfuscatedExternalAccountId:intent,
  testPurchaseContext:{fopType:'TEST'},purchaseStateContext:{purchaseState:state},
  productLineItem:[{productId:'fixture_occasion_370',productOfferDetails:{
    purchaseOptionId:'fixture-buy',quantity:1,refundableQuantity:1,
    consumptionState:'CONSUMPTION_STATE_YET_TO_BE_CONSUMED',
  }}],
  purchaseCompletionTime:'2026-12-22T12:00:00Z',acknowledgementState:ack,
});
const check=(out,status)=>assert.deepEqual(out,{status,simulated:true,grantsEntitlement:false,
  permitsAcknowledgement:false,permitsDownload:false});
function signed(challenge,device,t=token) {
  return {nonce:challenge.nonce,token:t,signature:sign('sha256',fixtureRequestBytes({
    intentId:challenge.intentId,nonce:challenge.nonce,fingerprint:challenge.fingerprint,token:t,
  }),device.privateKey)};
}
function fixture(path=':memory:') {
  let response,clock=2000,calls=0;
  const l=openSimulatedFixtureProofBinding(path,{key,now:()=>clock,lookup:async scope=>{
    calls++;assert.equal(scope.packageName,'org.syriacplatform.commerce.fixture');
    if (response instanceof Error) throw response;
    return {status:200,body:JSON.stringify(response)};
  }});
  const device=pair(), intent=l.issueIntent(device.spki);
  response=body(intent.intentId);
  return {l,device,intent,respond:v=>{response=v;},clock:v=>{clock=v;},calls:()=>calls,
    challenge:()=>l.issueChallenge(intent.intentId,device.spki)};
}
async function use(fn) {
  const f=fixture();
  try {await fn(f);}finally{f.l.close();}
}

test('canonical cross-platform request binds domain, scope, nonce, key and token digest',async()=>use(async f=>{
  const c=f.challenge();
  const expected=['SyriacPlatform/Commerce/FixtureProofRequest/v1','SANDBOX','CLAIM_OR_RECHECK',
    'org.syriacplatform.commerce.fixture','fixture_occasion_370','fixture-buy',
    c.intentId,c.nonce,'sha256:'+createHash('sha256').update(f.device.spki).digest('hex'),
    createHash('sha256').update(token).digest('hex')].join('\n');
  assert.equal(fixtureRequestBytes({...c,token}).toString('ascii'),expected);
  check(await f.l.submit(signed(c,f.device)),'SIMULATED_BINDING_RECORDED');
  assert.equal(f.calls(),1);
}));
test('wrong installation key or copied public key cannot sign',async()=>use(async f=>{
  const other=pair(), c=f.challenge();
  assert.equal(f.l.issueChallenge(c.intentId,other.spki),null);
  check(await f.l.submit(signed(c,other)),'REJECTED_SIGNATURE');
  assert.equal(f.calls(),0);
}));
test('tampering with token, nonce or request signature is rejected before lookup',async()=>use(async f=>{
  const c=f.challenge(), r=signed(c,f.device), other=f.challenge();
  check(await f.l.submit({...r,token:token2}),'REJECTED_SIGNATURE');
  check(await f.l.submit({...r,nonce:other.nonce}),'REJECTED_SIGNATURE');
  const mutated=Buffer.from(r.signature);mutated[mutated.length-1]^=1;
  check(await f.l.submit({...r,signature:mutated}),'REJECTED_SIGNATURE');
  assert.equal(f.calls(),0);
}));
test('a valid signed nonce is single-use, even across overlapping requests',async()=>use(async f=>{
  const r=signed(f.challenge(),f.device);
  const outcomes=await Promise.all([f.l.submit(r),f.l.submit(r)]);
  check(outcomes[0],'SIMULATED_BINDING_RECORDED');
  check(outcomes[1],'REJECTED_NONCE');
  assert.equal(f.calls(),1);
}));
test('expiry boundary and fresh challenge',async()=>use(async f=>{
  const c=f.challenge();f.clock(c.expiresAt);
  check(await f.l.submit(signed(c,f.device)),'REJECTED_NONCE');
  check(await f.l.submit(signed(f.challenge(),f.device)),'SIMULATED_BINDING_RECORDED');
}));
test('provider intent must match actual provider evidence, not caller claim',async()=>use(async f=>{
  f.respond(body('f'.repeat(64)));
  check(await f.l.submit(signed(f.challenge(),f.device)),'REJECTED_PROVIDER_INTENT');
  f.respond(body(undefined));
  check(await f.l.submit(signed(f.challenge(),f.device)),'REJECTED_PROVIDER_INTENT');
}));
test('wrong SKU/non-test purchase cannot establish binding',async()=>use(async f=>{
  const wrong=body(f.intent.intentId);wrong.productLineItem[0].productId='wrong';
  f.respond(wrong);
  check(await f.l.submit(signed(f.challenge(),f.device)),'PROVIDER_REJECTED_OR_INDETERMINATE');
  f.respond({...body(f.intent.intentId),testPurchaseContext:null});
  check(await f.l.submit(signed(f.challenge(),f.device)),'PROVIDER_REJECTED_OR_INDETERMINATE');
}));
test('pending and cancellation never record a binding; nonce consumed on failure',async()=>use(async f=>{
  f.respond(body(f.intent.intentId,'PENDING'));const r=signed(f.challenge(),f.device);
  check(await f.l.submit(r),'PENDING');
  check(await f.l.submit(r),'REJECTED_NONCE');
  f.respond(body(f.intent.intentId,'CANCELLED'));
  check(await f.l.submit(signed(f.challenge(),f.device)),'CANCELLED');
  f.respond(body(f.intent.intentId));
  check(await f.l.submit(signed(f.challenge(),f.device)),'SIMULATED_BINDING_RECORDED');
}));
test('provider error redacted and new signed challenge required',async()=>use(async f=>{
  f.respond(new Error('secret '+token));const r=signed(f.challenge(),f.device);
  check(await f.l.submit(r),'PROVIDER_REJECTED_OR_INDETERMINATE');
  check(await f.l.submit(r),'REJECTED_NONCE');
}));
test('idempotent association and one token per intent / one intent per token',async()=>use(async f=>{
  check(await f.l.submit(signed(f.challenge(),f.device)),'SIMULATED_BINDING_RECORDED');
  check(await f.l.submit(signed(f.challenge(),f.device)),'SIMULATED_BINDING_ALREADY_RECORDED');
  check(await f.l.submit(signed(f.challenge(),f.device,token2)),'REJECTED_INTENT_REUSE');
  const second=pair(), i=f.l.issueIntent(second.spki), c=f.l.issueChallenge(i.intentId,second.spki);
  f.respond(body(i.intentId)); // even a conflicting fake provider cannot change persistent binding
  check(await f.l.submit(signed(c,second)),'REJECTED_SOURCE_BINDING');
}));
test('already acknowledged evidence can reconcile only a prior bound source',async()=>use(async f=>{
  f.respond(body(f.intent.intentId,'PURCHASED','ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED'));
  check(await f.l.submit(signed(f.challenge(),f.device)),'REJECTED_UNBOUND_ACKNOWLEDGED');
  f.respond(body(f.intent.intentId));
  check(await f.l.submit(signed(f.challenge(),f.device)),'SIMULATED_BINDING_RECORDED');
  f.respond(body(f.intent.intentId,'PURCHASED','ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED'));
  check(await f.l.submit(signed(f.challenge(),f.device)),'SIMULATED_RECONCILIATION_ONLY');
}));
test('wrong curve, alternate encoding and live-looking tokens rejected',async()=>use(async f=>{
  const other=generateKeyPairSync('ec',{namedCurve:'secp384r1'}).publicKey.export({format:'der',type:'spki'});
  assert.throws(()=>f.l.issueIntent(other));
  assert.throws(()=>f.l.issueIntent(Buffer.concat([f.device.spki,Buffer.from([0])])));
  const c=f.challenge();
  check(await f.l.submit({...signed(c,f.device),token:'real-looking-token'}),'REJECTED_INPUT');
  assert.equal(f.calls(),0);
}));
test('restart preserves spent nonce and source binding; only protected token ID stored',async()=>{
  const dir=mkdtempSync(join(tmpdir(),'fixture-proof-binding-')), path=join(dir,'fixture.sqlite');
  try {
    const f=fixture(path);const r=signed(f.challenge(),f.device);
    try{check(await f.l.submit(r),'SIMULATED_BINDING_RECORDED');}
    finally{f.l.close();}
    const l=openSimulatedFixtureProofBinding(path,{key,now:()=>2000,lookup:async()=>({
      status:200,body:JSON.stringify(body(f.intent.intentId)),
    })});
    try{
      check(await l.submit(r),'REJECTED_NONCE');
      check(await l.submit(signed(l.issueChallenge(f.intent.intentId,f.device.spki),f.device)),
        'SIMULATED_BINDING_ALREADY_RECORDED');
      check(await l.submit(signed(l.issueChallenge(f.intent.intentId,f.device.spki),f.device,token2)),
        'REJECTED_INTENT_REUSE');
      const read=new DatabaseSync(path);
      try{
        const rows=read.prepare('SELECT * FROM simulated_proof_bindings').all();
        assert.equal(rows.length,1);
        assert.match(rows[0].source_hmac,/^[a-f0-9]{64}$/);
        assert.ok(!JSON.stringify(rows).includes(token));
      }finally{read.close();}
    }finally{l.close();}
    assert.throws(()=>openSimulatedFixtureProofBinding(path,{key:randomBytes(32),lookup:()=>{}}));
  }finally{rmSync(dir,{recursive:true,force:true});}
});
