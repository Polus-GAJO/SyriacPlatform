import test from 'node:test';
import assert from 'node:assert/strict';
import {generateKeyPairSync,randomBytes,sign} from 'node:crypto';
import {DatabaseSync} from 'node:sqlite';
import {mkdtempSync,rmSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {join} from 'node:path';
import {openSimulatedFixtureLifecycle,openSimulatedFixtureProofBinding,fixtureRequestBytes} from './simulated-fixture-proof-binding.mjs';

const token='synthetic-play-proof-'+'a'.repeat(64), otherToken='synthetic-play-proof-'+'b'.repeat(64);
const key=randomBytes(32);
const pair=()=>{
  const {privateKey, publicKey}=generateKeyPairSync('ec',{namedCurve:'prime256v1'});
  return {privateKey,spki:publicKey.export({format:'der',type:'spki'})};
};
const response=(intent,state='PURCHASED',ack='ACKNOWLEDGEMENT_STATE_PENDING')=>({status:200,body:JSON.stringify({
  obfuscatedExternalAccountId:intent,testPurchaseContext:{fopType:'TEST'},
  purchaseStateContext:{purchaseState:state},productLineItem:[{productId:'fixture_occasion_370',
    productOfferDetails:{purchaseOptionId:'fixture-buy',quantity:1,refundableQuantity:1,
      consumptionState:'CONSUMPTION_STATE_YET_TO_BE_CONSUMED'}}],
  purchaseCompletionTime:'2026-12-22T12:00:00Z',acknowledgementState:ack,
})});
function signed(l,intent,device,t=token){
  const c=l.issueChallenge(intent,device.spki);
  return {nonce:c.nonce,token:t,signature:sign('sha256',fixtureRequestBytes({...c,token:t}),device.privateKey)};
}
function safe(result){
  assert.equal(result.grantsEntitlement,false);assert.equal(result.permitsAcknowledgement,false);
  assert.equal(result.permitsDownload,false);
  return result;
}
function setup(path=':memory:'){
  let reply,clock=100000;
  const l=openSimulatedFixtureLifecycle(path,{key,now:()=>clock,lookup:()=>typeof reply==='function'?reply():reply});
  const device=pair(), intent=l.issueIntent(device.spki).intentId;
  reply=response(intent);
  return {l,device,intent,clock:v=>clock=v,respond:v=>reply=v,
    submit:async(t=token)=>safe(await l.submit(signed(l,intent,device,t))).status,
    inspect:()=>safe(l.inspectLifecycle(intent)),
    attempt:()=>l.recordSimulatedDispatchAttempt(intent)};
}
async function use(fn){const f=setup();try{await fn(f);}finally{f.l.close();}}
function state(f,verdict,outbox,count=0,sequence=null){
  const r=f.inspect();
  assert.deepEqual([r.simulatedDecision,r.outbox,r.simulatedDispatchCount,r.decisionSequence],
    [verdict,outbox,count,sequence]);
}

test('binding, first decision and ready outbox persist before any simulated dispatch',async()=>use(async f=>{
  assert.equal(f.attempt(),false);
  assert.equal(await f.submit(),'SIMULATED_BINDING_RECORDED');
  state(f,'SIMULATED_OWNED','READY',0,1);
  assert.equal(f.attempt(),true);assert.equal(f.attempt(),false);
  state(f,'SIMULATED_OWNED','AWAITING_CONFIRMATION',1,1);
}));
test('pending or uncertainty do not grant or dispatch; a fresh positive can recover',async()=>use(async f=>{
  f.respond(response(f.intent,'PENDING'));assert.equal(await f.submit(),'PENDING');
  state(f,'NO_DECISION','NONE');assert.equal(f.attempt(),false);
  f.respond({status:503});await f.submit();assert.equal(f.attempt(),false);
  f.respond(response(f.intent));await f.submit();state(f,'SIMULATED_OWNED','READY',0,1);
  f.respond({status:503});await f.submit();state(f,'SIMULATED_OWNED','BLOCKED',0,1);
  assert.equal(f.attempt(),false);
  f.respond(response(f.intent));await f.submit();assert.equal(f.attempt(),true);
}));
test('acknowledged unbound evidence cannot create a decision or outbox',async()=>use(async f=>{
  f.respond(response(f.intent,'PURCHASED','ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED'));
  assert.equal(await f.submit(),'REJECTED_UNBOUND_ACKNOWLEDGED');
  state(f,'NO_DECISION','NONE');assert.equal(f.attempt(),false);
}));
test('lost dispatch reply cannot confirm; authoritative acknowledgement does, without a new decision',async()=>use(async f=>{
  await f.submit();assert.equal(f.attempt(),true);
  f.respond({status:503});await f.submit();state(f,'SIMULATED_OWNED','BLOCKED',1,1);
  f.respond(response(f.intent,'PURCHASED','ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED'));
  assert.equal(await f.submit(),'SIMULATED_RECONCILIATION_ONLY');
  state(f,'SIMULATED_OWNED','CONFIRMED',1,1);assert.equal(f.attempt(),false);
  f.respond(response(f.intent));assert.equal(await f.submit(),'SIMULATED_ACK_CONTRADICTION');
  state(f,'SIMULATED_OWNED','CONFIRMED',1,1);
}));
test('fresh unacknowledged evidence after uncertain attempt permits another simulated attempt',async()=>use(async f=>{
  await f.submit();assert.equal(f.attempt(),true);
  await f.submit();assert.equal(f.attempt(),true);
  state(f,'SIMULATED_OWNED','AWAITING_CONFIRMATION',2,1);
}));
test('cancellation blocks outbox and cannot be resurrected by positive evidence',async()=>use(async f=>{
  await f.submit();f.respond(response(f.intent,'CANCELLED'));
  assert.equal(await f.submit(),'CANCELLED');state(f,'SIMULATED_DENIED','CANCELLED',0,2);
  f.respond(response(f.intent));assert.equal(await f.submit(),'SIMULATED_TERMINAL_DENIAL');
  state(f,'SIMULATED_DENIED','CANCELLED',0,2);assert.equal(f.attempt(),false);
}));
test('unbound cancellation tombstone refuses later same-source positive',async()=>use(async f=>{
  f.respond(response(f.intent,'CANCELLED'));await f.submit();
  f.respond(response(f.intent));assert.equal(await f.submit(),'SIMULATED_TERMINAL_DENIAL');
  state(f,'NO_DECISION','NONE');assert.equal(f.attempt(),false);
}));
test('a newer in-flight lookup immediately fences old ready evidence and late positive',async()=>use(async f=>{
  await f.submit();let release;
  f.respond(()=>new Promise(resolve=>release=resolve));
  const old=f.submit();assert.equal(f.attempt(),false);
  f.respond({status:503});await f.submit();
  release(response(f.intent));assert.equal(await old,'SIMULATED_STALE_LOOKUP');
  state(f,'SIMULATED_OWNED','BLOCKED',0,1);assert.equal(f.attempt(),false);
}));
test('late cancellation cannot be hidden by newer uncertainty',async()=>use(async f=>{
  await f.submit();let release;
  f.respond(()=>new Promise(resolve=>release=resolve));const old=f.submit();
  f.respond({status:503});await f.submit();
  release(response(f.intent,'CANCELLED'));assert.equal(await old,'CANCELLED');
  state(f,'SIMULATED_DENIED','CANCELLED',0,2);assert.equal(f.attempt(),false);
}));
test('wrong token, installation, or provider intent cannot produce an outbox',async()=>use(async f=>{
  await f.submit();assert.equal(await f.submit(otherToken),'REJECTED_INTENT_REUSE');
  const device=pair(), intent=f.l.issueIntent(device.spki).intentId;
  f.respond(response(intent));
  assert.equal((await f.l.submit(signed(f.l,intent,device))).status,'REJECTED_SOURCE_BINDING');
  assert.equal(f.l.recordSimulatedDispatchAttempt(intent),false);
  assert.equal(await f.submit(),'REJECTED_PROVIDER_INTENT');state(f,'SIMULATED_OWNED','BLOCKED',0,1);
  assert.equal(f.attempt(),false);
}));
test('dispatch requires recent provider evidence and refuses backward test clock',async()=>use(async f=>{
  await f.submit();f.clock(130000);assert.equal(f.attempt(),false);
  f.clock(99999);assert.equal(f.attempt(),false);
  f.clock(130001);await f.submit();assert.equal(f.attempt(),true);
}));
test('atomic rollback of first binding and decision on injected DB failure, then recovery',async()=>{
  const dir=mkdtempSync(join(tmpdir(),'fixture-lifecycle-')),path=join(dir,'ledger.sqlite');
  const f=setup(path), db=new DatabaseSync(path);
  try{
    db.exec(`CREATE TRIGGER reject_lifecycle BEFORE UPDATE OF verdict ON simulated_proof_lifecycle
      WHEN NEW.verdict='OWNED' BEGIN SELECT RAISE(ABORT,'test fault'); END`);
    assert.equal(await f.submit(),'INDETERMINATE');
    assert.equal(db.prepare('SELECT count(*) AS n FROM simulated_proof_bindings').get().n,0);
    state(f,'NO_DECISION','NONE');assert.equal(f.attempt(),false);
    db.exec('DROP TRIGGER reject_lifecycle');await f.submit();state(f,'SIMULATED_OWNED','READY',0,1);
  }finally{db.close();f.l.close();rmSync(dir,{recursive:true,force:true});}
});
test('restart keeps durable decision/outbox; wrong mode and wrong key refused',async()=>{
  const dir=mkdtempSync(join(tmpdir(),'fixture-lifecycle-')),path=join(dir,'ledger.sqlite');
  try{
    const f=setup(path);
    await f.submit();assert.equal(f.attempt(),true);f.l.close();
    const l=openSimulatedFixtureLifecycle(path,{key,now:()=>100000,
      lookup:()=>response(f.intent,'PURCHASED','ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED')});
    try{
      const before=safe(l.inspectLifecycle(f.intent));assert.equal(before.outbox,'AWAITING_CONFIRMATION');
      assert.equal(l.recordSimulatedDispatchAttempt(f.intent),false);
      assert.equal((await l.submit(signed(l,f.intent,f.device))).status,'SIMULATED_RECONCILIATION_ONLY');
      const after=safe(l.inspectLifecycle(f.intent));assert.equal(after.decisionSequence,1);
      assert.equal(after.outbox,'CONFIRMED');assert.equal(after.simulatedDispatchCount,1);
      const db=new DatabaseSync(path);
      try{
        const rows=db.prepare('SELECT * FROM simulated_proof_lifecycle').all();
        assert.equal(rows.length,1);assert.ok(!JSON.stringify(rows).includes(token));
      }finally{db.close();}
    }finally{l.close();}
    assert.throws(()=>openSimulatedFixtureProofBinding(path,{key,lookup:()=>{}}));
    assert.throws(()=>openSimulatedFixtureLifecycle(path,{key:randomBytes(32),lookup:()=>{}}));
  }finally{rmSync(dir,{recursive:true,force:true});}
});
