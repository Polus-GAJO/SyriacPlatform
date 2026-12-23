import test from 'node:test';
import assert from 'node:assert/strict';
import { generateKeyPairSync, verify } from 'node:crypto';
import { createOccasionDecisionIssuer } from './entitlement-decision.mjs';

const { privateKey, publicKey } = generateKeyPairSync('ec', { namedCurve: 'prime256v1' });
const scope = Object.freeze({ channel:'SANDBOX', store:'GOOGLE_PLAY', storeAppId:'org.syriacplatform.commerce.fixture',
  productId:'fixture_occasion_370', kind:'NON_CONSUMABLE', packageId:'org.syriacplatform.sandbox.occasion.370',
  occasionId:370, entitlementId:'fixture-right-370', installationKeyFingerprint:'sha256:'+'a'.repeat(64) });
const nonce = 'b'.repeat(64);
const committed = (s, check='CONFIRMED_OWNED', decisionSequence=1) => ({scope:s,check,decisionSequence});
const issuer = (readCommittedDecision = s => committed(s), overrides={}) => createOccasionDecisionIssuer({
  channel:'SANDBOX',keyId:'authority-a',privateKey,readCommittedDecision,...overrides });
const issue = signer => signer({scope,requestNonce:nonce});
// Independent wire vector identical to AuthenticatedOccasionEntitlementTest.kt raw().
const raw = (sequence='1', check='CONFIRMED_OWNED', n=nonce) => '1\nSANDBOX\nGOOGLE_PLAY\norg.syriacplatform.commerce.fixture\nfixture_occasion_370\n'+
  'NON_CONSUMABLE\norg.syriacplatform.sandbox.occasion.370\n370\nfixture-right-370\nsha256:'+'a'.repeat(64)+'\n'+sequence+'\n'+check+'\n'+n;
const input = bytes => Buffer.concat([Buffer.from('SyriacPlatform/Occasions/EntitlementDecision/v1\nSANDBOX\nauthority-a\n'), bytes]);

test('exact shared Kotlin canonical payload, matching DER signature, no grant',async()=>{
  const r=await issue(issuer());
  assert.deepEqual(Object.keys(r).sort(),['keyId','payload','signature']);
  assert.equal(r.keyId,'authority-a');
  assert.equal(Buffer.from(r.payload,'hex').toString(),raw());
  assert(verify('sha256',input(Buffer.from(r.payload,'hex')),publicKey,Buffer.from(r.signature,'hex')));
  assert(!verify('sha256',input(Buffer.from(raw('2'))),publicKey,Buffer.from(r.signature,'hex')));
});
test('explicit durable denial signs same wire, uncertainty emits no decision',async()=>{
  const r=await issue(issuer(s=>committed(s,'CONFIRMED_DENIED',2)));
  assert.equal(Buffer.from(r.payload,'hex').toString(),raw('2','CONFIRMED_DENIED'));
  assert.equal(await issue(issuer(()=>null)),null);
  await assert.rejects(issue(issuer(s=>committed(s,'INDETERMINATE'))));
  await assert.rejects(issue(issuer(()=>{throw Error('ledger unavailable')})));
});
test('every returned scope field independently enforced; no signing on mismatch',async()=>{
  const changes={channel:'PRODUCTION',store:'APPLE_APP_STORE',storeAppId:'org.other',productId:'other',kind:'SUBSCRIPTION',
    packageId:'org.other',occasionId:379,entitlementId:'other',installationKeyFingerprint:'sha256:'+'c'.repeat(64)};
  for(const [name,value] of Object.entries(changes)) await assert.rejects(issue(issuer(s=>committed({...s,[name]:value}))));
});
test('canonical signed Long sequences only and exact nonce',async()=>{
  for(const bad of [0,-1,'01','+1','1\n','1.5',NaN,Number.MAX_SAFE_INTEGER+1,'9223372036854775808',null])
    await assert.rejects(issue(issuer(s=>committed(s,'CONFIRMED_OWNED',bad))));
  const r=await issue(issuer(s=>committed(s,'CONFIRMED_OWNED','9223372036854775807')));
  assert.equal(Buffer.from(r.payload,'hex').toString(),raw('9223372036854775807'));
  for(const bad of ['B'.repeat(64),'b'.repeat(63),nonce+'\n'])
    await assert.rejects(issuer()({scope,requestNonce:bad}));
});
test('request cannot choose verdict, scope must be canonical, configured channel and curve enforced',async()=>{
  let reads=0;
  const signer=issuer(s=>{reads++;return committed(s,'CONFIRMED_DENIED',7)});
  for(const bad of [{...scope,channel:'PRODUCTION'},{...scope,productId:'x\n'}, {...scope,kind:'SUBSCRIPTION'},
    {...scope,packageId:'a..b'},{...scope,occasionId:'0370'},{...scope,extra:true}])
    await assert.rejects(signer({scope:bad,requestNonce:nonce}));
  assert.equal(reads,0);
  await assert.rejects(signer({scope,requestNonce:nonce,check:'CONFIRMED_OWNED',decisionSequence:99}));
  assert.equal(reads,0);
  const r=await issue(signer);
  assert.equal(Buffer.from(r.payload,'hex').toString(),raw('7','CONFIRMED_DENIED'));
  assert.throws(()=>issuer(undefined,{privateKey:generateKeyPairSync('ec',{namedCurve:'secp384r1'}).privateKey}));
  assert.throws(()=>issuer(undefined,{keyId:'bad\nkey'}));
});
