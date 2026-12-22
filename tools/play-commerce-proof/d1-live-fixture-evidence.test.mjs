import test from 'node:test';
import assert from 'node:assert/strict';
import {DatabaseSync} from 'node:sqlite';
import {createHash,generateKeyPairSync,randomBytes,sign} from 'node:crypto';
import {mkdtempSync,rmSync} from 'node:fs';
import {join} from 'node:path';
import {tmpdir} from 'node:os';
import {openOperatorFixture} from './live-fixture-fulfillment.mjs';
import {exportEvidence} from './d1-live-fixture-export.mjs';
import {audience,pkg,sku,option,evidenceBytes,parseChallenge} from './d1-live-fixture-evidence.mjs';
import {createD1FixtureEvidence} from './d1-live-fixture-worker.mjs';

const databaseId='00000000-0000-0000-0000-000000000001';
const {privateKey,publicKey}=generateKeyPairSync('ec',{namedCurve:'prime256v1'});
const pub=publicKey.export({format:'der',type:'spki'}),issuerSpki=pub.toString('hex');
const issuer=createHash('sha256').update(pub).digest('hex');
const stamp=1_798_000_000_000;
const source='a'.repeat(64),order='b'.repeat(64);
function d1(path=':memory:'){
  const sql=new DatabaseSync(path);let fail=-1,lose=false;
  return {sql,failAt:n=>fail=n,lose:()=>lose=true,db:{prepare:s=>({bind:(...p)=>({s,p})}),
    batch:async statements=>{
      sql.exec('BEGIN IMMEDIATE');let rows;
      try{
        rows=statements.map(({s,p},i)=>{if(i===fail&&s.startsWith('UPDATE operator_d1_challenges'))throw new Error('injected');
          return {success:true,results:sql.prepare(s).all(...p)};});
        sql.exec('COMMIT');
      }catch(e){sql.exec('ROLLBACK');throw e;}
      if(lose&&statements[0].s.startsWith('INSERT INTO operator_d1_evidence')){lose=false;throw new Error('reply lost');}
      return rows;
    }},close:()=>sql.close()};
}
function signed(challenge,overrides={},key=privateKey){
  const e={version:1,audience,...parseChallenge(challenge),issuer,packageName:pkg,productId:sku,optionId:option,
    source,order,observedAt:stamp,state:'ACKNOWLEDGED_TEST',testOnly:true,...overrides};
  return {evidence:e,signature:sign('sha256',evidenceBytes(e),{key,dsaEncoding:'ieee-p1363'}).toString('hex')};
}
async function setup(path=':memory:'){
  let now=stamp;
  const d=d1(path),l=await createD1FixtureEvidence(d.db,{issuerSpki,databaseId,now:()=>now});
  return {d,l,clock:v=>now=v,challenge:async()=>(await l.challenge()).challenge};
}
function check(r,state,count){assert.equal(r.observedState,state);assert.equal(r.evidenceCount,count);
  assert.equal(r.grantsRealEntitlement,false);assert.equal(r.permitsAcknowledgement,false);assert.equal(r.permitsOccasionDownload,false);}
async function use(fn){const f=await setup();try{await fn(f);}finally{f.d.close();}}
test('real cross-runtime ECDSA format and atomic evidence/replay count',()=>use(async f=>{
  const e=signed(await f.challenge());const r=await f.l.accept(e);assert.equal(r.status,'TEST_EVIDENCE_RECORDED');check(r,'ACKNOWLEDGED_TEST',1);
  check(await f.l.accept(e),'ACKNOWLEDGED_TEST',1);
  const altered=signed(e.evidence.databaseId+':'+e.evidence.nonce,{source:'c'.repeat(64)});
  assert.equal((await f.l.accept(altered)).status,'REJECTED_REPLAY_STALE_OR_BINDING');
  check(await f.l.status(),'ACKNOWLEDGED_TEST',1);
}));
test('wrong issuer key, tampering, raw token field and wrong target refused',()=>use(async f=>{
  const c=await f.challenge(), e=signed(c);
  const other=generateKeyPairSync('ec',{namedCurve:'prime256v1'}).privateKey;
  assert.equal((await f.l.accept(signed(c,{},other))).status,'REJECTED_SIGNATURE');
  assert.equal((await f.l.accept({...e,evidence:{...e.evidence,source:'f'.repeat(64)}})).status,'REJECTED_SIGNATURE');
  assert.equal((await f.l.accept({...e,evidence:{...e.evidence,token:'raw-token'}})).status,'REJECTED_INPUT');
  assert.equal((await f.l.accept(signed(c,{databaseId:'00000000-0000-0000-0000-000000000002'}))).status,'REJECTED_SCOPE');
  check(await f.l.status(),'NONE',0);
}));
test('missing challenge, expired challenge and stale evidence cannot write',()=>use(async f=>{
  assert.equal((await f.l.accept(signed(databaseId+':'+randomBytes(32).toString('hex')))).status,'REJECTED_REPLAY_STALE_OR_BINDING');
  const c=await f.challenge();f.clock(stamp+900001);
  assert.equal((await f.l.accept(signed(c))).status,'REJECTED_FRESHNESS');
  assert.equal((await f.l.accept(signed(c,{observedAt:stamp+900001}))).status,'REJECTED_REPLAY_STALE_OR_BINDING');
  check(await f.l.status(),'NONE',0);
}));
test('competing challenges cannot rebind source/order',()=>use(async f=>{
  const [a,b]=await Promise.all([f.challenge(),f.challenge()]);
  const [first,second]=await Promise.all([f.l.accept(signed(a)),f.l.accept(signed(b,{source:'c'.repeat(64),order:'d'.repeat(64)}))]);
  assert.equal([first,second].filter(r=>r.status==='TEST_EVIDENCE_RECORDED').length,1);
  check(await f.l.status(),'ACKNOWLEDGED_TEST',1);
}));
test('late cancellation terminal even after positive record; no resurrection',()=>use(async f=>{
  const a=await f.challenge(),b=await f.challenge();
  await f.l.accept(signed(a,{observedAt:stamp+1}));
  check(await f.l.accept(signed(b,{state:'CANCELLED_TEST'})),'CANCELLED_TEST',2);
  f.clock(stamp+2);assert.equal((await f.l.accept(signed(await f.challenge(),{observedAt:stamp+2}))).status,'REJECTED_REPLAY_STALE_OR_BINDING');
  check(await f.l.status(),'CANCELLED_TEST',2);
}));
test('atomic rollback and committed response loss replay',()=>use(async f=>{
  const e=signed(await f.challenge());f.d.failAt(1);
  assert.equal((await f.l.accept(e)).status,'STORAGE_ERROR');check(await f.l.status(),'NONE',0);
  assert.equal(f.d.sql.prepare('SELECT consumed FROM operator_d1_challenges').get().consumed,0);
  f.d.failAt(-1);f.d.lose();assert.equal((await f.l.accept(e)).status,'STORAGE_ERROR');
  check(await f.l.accept(e),'ACKNOWLEDGED_TEST',1);assert.equal(f.d.sql.prepare('SELECT consumed FROM operator_d1_challenges').get().consumed,1);
}));
test('persistence and issuer pin refusal',async()=>{
  const dir=mkdtempSync(join(tmpdir(),'d1-live-')),path=join(dir,'ledger.sqlite');
  try{
    const f=await setup(path);await f.l.accept(signed(await f.challenge()));f.d.close();
    const reopened=await setup(path);try{
      check(await reopened.l.status(),'ACKNOWLEDGED_TEST',1);
      const other=generateKeyPairSync('ec',{namedCurve:'prime256v1'}).publicKey.export({format:'der',type:'spki'}).toString('hex');
      const bad=await createD1FixtureEvidence(reopened.d.db,{issuerSpki:other,databaseId,now:()=>stamp});
      assert.equal((await bad.status()).status,'STORAGE_ERROR');
      await assert.rejects(bad.challenge());
    }finally{reopened.d.close();}
  }finally{rmSync(dir,{recursive:true,force:true});}
});

const token='fake-only-purchase-token',orderId='GPA.0000-0000-0000-00000';
const play=(state='PURCHASED',ack=true,ord=orderId,extra={})=>({status:200,body:JSON.stringify({
  orderId:ord,testPurchaseContext:{fopType:'TEST'},purchaseStateContext:{purchaseState:state},
  productLineItem:[{productId:sku,productOfferDetails:{purchaseOptionId:option,quantity:1,refundableQuantity:1,consumptionState:'CONSUMPTION_STATE_YET_TO_BE_CONSUMED'}}],
  purchaseCompletionTime:'2026-12-22T12:00:00Z',acknowledgementState:ack?'ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED':'ACKNOWLEDGEMENT_STATE_PENDING',...extra})});
test('export requires prior one-order confirmed record AND fresh scoped authoritative test read',async()=>{
  const dir=mkdtempSync(join(tmpdir(),'d1-export-')),path=join(dir,'ledger.sqlite'),hmacKey=randomBytes(32);
  try{
    let n=0;
    const l=openOperatorFixture(path,{key:hmacKey,lookup:()=>play('PURCHASED',++n>=3),acknowledge:()=>({status:204})});
    const r=await l.run({token,orderId,allowAcknowledgement:true});l.close();assert.equal(r.status,'ACKNOWLEDGEMENT_CONFIRMED');
    const db=new DatabaseSync(path,{readOnly:true});
    const f=await setup();
    try{
      const challenge=await f.challenge();
      const input={challenge,orderId,token,privateKey,hmacKey,receiptDb:db,now:()=>stamp,lookup:()=>play()};
      const envelope=await exportEvidence(input);
      const serialized=JSON.stringify(envelope);
      for(const raw of [token,orderId,r.fixtureReceiptId])assert.ok(!serialized.includes(raw));
      check(await f.l.accept(envelope),'ACKNOWLEDGED_TEST',1);
      for(const invalid of [play('PENDING'),play('PURCHASED',false),play('PURCHASED',true,'GPA.0000-0000-0000-00001'),
          play('PURCHASED',true,orderId,{testPurchaseContext:null}),{status:503}]){
        await assert.rejects(exportEvidence({...input,lookup:()=>invalid}));
      }
      await assert.rejects(exportEvidence({...input,token:'different-token'}));
      const c=await f.challenge();const cancelled=await exportEvidence({...input,challenge:c,lookup:()=>play('CANCELLED')});
      check(await f.l.accept(cancelled),'CANCELLED_TEST',2);
    }finally{db.close();f.d.close();}
  }finally{rmSync(dir,{recursive:true,force:true});}
});
