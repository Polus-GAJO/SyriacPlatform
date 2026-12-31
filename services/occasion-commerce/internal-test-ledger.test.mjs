import test from 'node:test';
import assert from 'node:assert/strict';
import {createHash,createHmac,generateKeyPairSync,sign} from 'node:crypto';
import {INTERNAL_TEST_SQL as S,createInternalTestPurchaseAuthority,INTERNAL_TEST_RECEIPT_KEY_ID,
  internalTestPurchaseIssueInput,internalTestPurchaseRequestInput} from './internal-test-purchase-authority.mjs';
import {internalTestCheckoutCorrelation} from './google-play-read.mjs';
import {createInternalTestLedgerSeed,createInternalTestSnapshotDb,createInternalTestGcsBackend,
  TEST_LEDGER_BUCKET,TEST_LEDGER_OBJECT} from './internal-test-ledger.mjs';
const id='aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee',pin='a'.repeat(64);
const sha=v=>createHash('sha256').update(v).digest('hex');
async function fixture(){
  let bytes=await createInternalTestLedgerSeed(id,pin),generation=1,writes=0,conflict=false,lost=false;
  const backend={async read(){return {bytes:Buffer.from(bytes),generation:String(generation)};},
    async replace(previous,b){assert.equal(previous,String(generation));if(conflict)throw Error('HTTP 412');
      bytes=Buffer.from(b);generation++;writes++;if(lost)throw Error('ambiguous transport');return String(generation);}};
  return {db:()=>createInternalTestSnapshotDb({databaseId:id,runPin:pin,...backend}),backend,
    writes:()=>writes,conflict:v=>conflict=v,lost:v=>lost=v};
}
const q=(d,s,...args)=>d.prepare(s).bind(...args);
const readPin=async d=>(await d.batch([q(d,S.pinRead)]))[0].results[0]?.config_hash;
test('isolated snapshot survives restart, refuses foreign SQL/marker, reads without rewriting',async()=>{
  const f=await fixture(),d=f.db();
  await d.batch([q(d,S.pinInsert,pin),q(d,S.pinRead)]);
  assert.equal(f.writes(),1);
  assert.equal(await readPin(f.db()),pin);
  assert.equal(f.writes(),1);
  assert.throws(()=>d.prepare('DELETE FROM maddono_internal_test_v1_pin'));
  await assert.rejects(d.batch([q(f.db(),S.pinRead)]));
  const wrong=createInternalTestSnapshotDb({databaseId:id,runPin:'b'.repeat(64),...f.backend});
  await assert.rejects(readPin(wrong));
  await assert.rejects(createInternalTestLedgerSeed('18dd4f4c-20a6-414a-ac5e-e46c6085c18d',pin));
});
test('CAS conflict and failed batch never return a committed result; ambiguous result preserved, not retried',async()=>{
  const f=await fixture(),d=f.db();
  f.conflict(true);
  await assert.rejects(d.batch([q(d,S.pinInsert,pin)]));
  assert.equal(await readPin(d),undefined);
  f.conflict(false);
  await assert.rejects(d.batch([q(d,S.pinInsert,pin),q(d,S.sourceWrite,'not-a-source','INVALID','INVALID','not-a-source',pin)]));
  assert.equal(await readPin(d),undefined);
  f.lost(true);
  await assert.rejects(d.batch([q(d,S.pinInsert,pin)]));
  assert.equal(f.writes(),1);
  assert.equal(await readPin(f.db()),pin);
  assert.equal(f.writes(),1);
});
test('real authority uses persisted source and reservation before simulated Google ACK; restart preserves decision',async()=>{
  const f=await fixture(),proof=generateKeyPairSync('ec',{namedCurve:'prime256v1'}),receipt=generateKeyPairSync('ec',{namedCurve:'prime256v1'});
  const spki=proof.publicKey.export({format:'der',type:'spki'}).toString('hex'),fp='sha256:'+sha(Buffer.from(spki,'hex'));
  const now=1798690000000,token='synthetic/test-token',sourceKey=Buffer.alloc(32,7);
  let state='ACKNOWLEDGEMENT_STATE_PENDING',acks=0,reads=0;
  const sourceId=createHmac("sha256",sourceKey).update(["SyriacPlatform/Occasions/InternalTestGooglePlaySource/v1","org.syriacplatform",token].join("\n")).digest("hex");
  const create=()=>createInternalTestPurchaseAuthority({approved:true,databaseId:id,db:f.db(),installationKeyFingerprint:fp,
    expiresAtMs:now+3600000,sourceKey,receiptAuthority:{keyId:INTERNAL_TEST_RECEIPT_KEY_ID,privateKey:receipt.privateKey},
    installationAdmitted:async()=>true,windowOpen:async()=>true,now:()=>now,
    getPublisherAccessToken:async()=> 'mock-read',fetchPublisher:async()=>{
      reads++;return new Response(JSON.stringify({testPurchaseContext:{fopType:'TEST'},regionCode:'CH',
        obfuscatedExternalAccountId:internalTestCheckoutCorrelation(fp),purchaseStateContext:{purchaseState:'PURCHASED'},
        productLineItem:[{productId:'occasion_379',productOfferDetails:{purchaseOptionId:'occasion-379-buy',
          quantity:1,refundableQuantity:1,consumptionState:'CONSUMPTION_STATE_YET_TO_BE_CONSUMED'}}],
        purchaseCompletionTime:'2026-12-30T10:00:00Z',acknowledgementState:state}));},
    acknowledgementApproved:true,getAcknowledgementAccessToken:async()=> 'mock-ack',
    fetchAcknowledgement:async()=>{const d=f.db();
      // Fresh object read, not the request's local SQLite transaction.
      const row=(await d.batch([q(d,S.sourceRead,sourceId)]))[0].results[0];
      assert.equal(row.state,'UNACKNOWLEDGED');
      assert.equal(row.ack_attempts,1);
      assert.equal(row.ack_last_ms,now);
      // Both the source write and ACK reservation have already been committed.
      assert.ok(f.writes()>=5);
      acks++;state='ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED';return new Response(null,{status:200});}
  });
  let n=0;
  async function buy(a){
    const nonce=sha(String(++n)),tokenHash=sha(token),op='RECHECK';
    const signature=v=>sign('sha256',v,proof.privateKey).toString('hex');
    const issue=await a.issue({publicKeySpki:spki,operation:op,requestNonce:nonce,tokenHash,
      signature:signature(internalTestPurchaseIssueInput(fp,op,nonce,tokenHash))});
    assert.ok(issue);
    return a.submit({publicKeySpki:spki,operation:op,requestNonce:nonce,token,challenge:issue.challenge,
      signature:signature(internalTestPurchaseRequestInput(fp,op,nonce,tokenHash,issue.challenge))});
  }
  const first=await buy(await create());
  assert.equal(first.status,'TEST_OWNED');assert.equal(acks,1);assert.ok(reads>=3);
  const second=await buy(await create());
  assert.equal(second.status,'TEST_OWNED');assert.equal(acks,1);
  assert.equal((await f.backend.read()).bytes.includes(Buffer.from(token)),false);
});
test('GCS uses exact fixed object, generation-conditioned reads and replacement; 412/missing fail closed',async()=>{
  const bytes=await createInternalTestLedgerSeed(id,pin),calls=[];
  let status=200;
  const backend=createInternalTestGcsBackend({getAccessToken:async()=> 'mock-access-token-long-enough',
    fetchImpl:async(url,o)=>{
      calls.push({url,method:o.method});
      assert.equal(o.redirect,'error');
      if(status!==200)return new Response(null,{status});
      if(url.includes('alt=media'))return new Response(bytes);
      if(o.method==='POST')assert.deepEqual(o.body,bytes);
      return new Response(JSON.stringify({bucket:TEST_LEDGER_BUCKET,name:TEST_LEDGER_OBJECT,
        generation:o.method==='POST'?'542':'541',size:String(bytes.length)}));}});
  assert.deepEqual(await backend.read(),{generation:'541',bytes});
  assert.match(calls[1].url,/alt=media&ifGenerationMatch=541$/);
  assert.equal(await backend.replace('541',bytes),'542');
  assert.match(calls[2].url,/uploadType=media&name=ledger-v1.sqlite&ifGenerationMatch=541$/);
  status=412;await assert.rejects(backend.replace('541',bytes));
  status=404;await assert.rejects(backend.read());
});
