import test from 'node:test';
import assert from 'node:assert/strict';
import {randomBytes} from 'node:crypto';
import {mkdtempSync,rmSync} from 'node:fs';
import {join} from 'node:path';
import {tmpdir} from 'node:os';
import {DatabaseSync} from 'node:sqlite';
import {openOperatorFixture} from './live-fixture-fulfillment.mjs';
import {createFixtureTransport} from './live-fixture-operator.mjs';
import {FIXTURE_PACKAGE,FIXTURE_PRODUCT,FIXTURE_OPTION} from './verify-fixture-purchase.mjs';
const key=randomBytes(32), token='test-token-not-real', orderId='GPA.0000-0000-0000-00000', order2='GPA.0000-0000-0000-00001';
const response=(state='PURCHASED',ack=false,order=orderId,extra={})=>({status:200,body:JSON.stringify({
  orderId:order,testPurchaseContext:{fopType:'TEST'},purchaseStateContext:{purchaseState:state},
  productLineItem:[{productId:FIXTURE_PRODUCT,productOfferDetails:{purchaseOptionId:FIXTURE_OPTION,
    quantity:1,refundableQuantity:1,consumptionState:'CONSUMPTION_STATE_YET_TO_BE_CONSUMED'}}],
  purchaseCompletionTime:'2026-12-22T12:00:00Z',
  acknowledgementState:ack?'ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED':'ACKNOWLEDGEMENT_STATE_PENDING',...extra,
})});
const pair={token,orderId,allowAcknowledgement:true};
function setup(path=':memory:'){
  let queue=[],calls=0,write=()=>({status:200}),reads=0;
  const ledger=openOperatorFixture(path,{key,lookup:async scope=>{
    assert.equal(scope.packageName,FIXTURE_PACKAGE);reads++;
    if(!queue.length)throw new Error('unexpected lookup');
    return queue.shift();
  },acknowledge:async scope=>{
    calls++;assert.equal(scope.packageName,FIXTURE_PACKAGE);assert.equal(scope.productId,FIXTURE_PRODUCT);
    assert.equal(scope.purchaseOptionId,FIXTURE_OPTION);return write(scope);
  }});
  return {ledger,sequence:(...v)=>queue=v,write:v=>write=v,calls:()=>calls,reads:()=>reads,
    run:async p=>{const r=await ledger.run(p??pair);
      assert.equal(r.grantsRealEntitlement,false);assert.equal(r.permitsOccasionDownload,false);
      assert.ok(!JSON.stringify(r).includes(token));assert.ok(!JSON.stringify(r).includes(orderId));return r;}};
}
const use=async fn=>{const f=setup();try{await fn(f);}finally{f.ledger.close();}};
test('read only can commit the actual diagnostic item but never writes to Play',()=>use(async f=>{
  f.sequence(response());const r=await f.run({...pair,allowAcknowledgement:false});
  assert.equal(r.status,'FIXTURE_RECEIPT_COMMITTED');assert.equal(r.fixtureReceiptState,'FULFILLED');
  assert.match(r.fixtureReceiptId,/^[a-f0-9]{32}$/);assert.equal(f.calls(),0);
}));
test('independent committed receipt and attempt exist before exact test acknowledgement; read confirms',async()=>{
  const dir=mkdtempSync(join(tmpdir(),'live-fixture-')),path=join(dir,'receipt.sqlite'),f=setup(path);
  try{
    f.sequence(response(),response(),response('PURCHASED',true));
    f.write(()=>{
      const db=new DatabaseSync(path);try{
        const row=db.prepare('SELECT * FROM actual_fixture_receipts').get();
        assert.equal(row.verdict,'FULFILLED');assert.equal(row.outbox,'ATTEMPTED');
        assert.match(row.receipt_id,/^[a-f0-9]{32}$/);assert.equal(row.attempts,1);
        assert.ok(!JSON.stringify(row).includes(token));assert.ok(!JSON.stringify(row).includes(orderId));
        return {status:200};
      }finally{db.close();}
    });
    const r=await f.run();assert.equal(r.status,'ACKNOWLEDGEMENT_CONFIRMED');assert.equal(r.acknowledgementHttpStatus,200);
    assert.equal(f.calls(),1);assert.equal(f.reads(),3);
  }finally{f.ledger.close();rmSync(dir,{recursive:true,force:true});}
});
test('invalid order pair, non-test, wrong product, pending and cancelled never dispatch',()=>use(async f=>{
  for(const body of [response('PURCHASED',false,order2),response('PURCHASED',false,orderId,{testPurchaseContext:null}),
    response('PURCHASED',false,orderId,{productLineItem:[]}),response('PENDING'),response('CANCELLED')]){
    f.sequence(body);const r=await f.run();assert.equal(r.fixtureReceiptId,null);assert.equal(f.calls(),0);
  }
  f.sequence(response());assert.equal((await f.run()).status,'CANCELLED');assert.equal(f.calls(),0);
}));
test('fresh read cancellation prevents write after durable fulfillment',()=>use(async f=>{
  f.sequence(response(),response('CANCELLED'));
  const r=await f.run();assert.equal(r.status,'CANCELLED');assert.equal(r.fixtureReceiptState,'CANCELLED');assert.equal(f.calls(),0);
}));
test('unbound acknowledged evidence never fulfills or acknowledges',()=>use(async f=>{
  f.sequence(response('PURCHASED',true));assert.equal((await f.run()).status,'UNBOUND_ACKNOWLEDGED');assert.equal(f.calls(),0);
}));
test('transport success alone is not proof; retry same receipt only after fresh evidence',()=>use(async f=>{
  f.sequence(response(),response(),{status:503});
  const first=await f.run();assert.equal(first.status,'UNVERIFIED');assert.equal(first.acknowledgementOutbox,'BLOCKED');
  assert.equal(first.acknowledgementHttpStatus,200);assert.equal(first.acknowledgementAttempts,1);
  f.sequence(response(),response(),response('PURCHASED',true));const second=await f.run();
  assert.equal(second.fixtureReceiptId,first.fixtureReceiptId);assert.equal(second.status,'ACKNOWLEDGEMENT_CONFIRMED');
  assert.equal(second.acknowledgementAttempts,2);assert.equal(f.calls(),2);
}));
test('lost reply reconciles only with authoritative acknowledged evidence',()=>use(async f=>{
  f.write(()=>{throw new Error(token);});f.sequence(response(),response(),response('PURCHASED',true));
  const r=await f.run();assert.equal(r.status,'ACKNOWLEDGEMENT_CONFIRMED');assert.equal(r.acknowledgementHttpStatus,null);
}));
test('one test order pin, order/token reuse and confirmed replay never send another write',()=>use(async f=>{
  f.sequence(response(),response(),response('PURCHASED',true));const first=await f.run();
  f.sequence(response('PURCHASED',true));const second=await f.run();
  assert.equal(second.fixtureReceiptId,first.fixtureReceiptId);assert.equal(f.calls(),1);
  assert.equal((await f.run({...pair,orderId:order2})).status,'REJECTED_BINDING');
  assert.equal((await f.run({...pair,token:'different-token',orderId:order2})).status,'ONE_TEST_ORDER_LIMIT');
  assert.equal(f.calls(),1);
}));
test('storage failure rolls back before provider write and restart preserves fixture receipt',async()=>{
  const dir=mkdtempSync(join(tmpdir(),'live-fixture-')),path=join(dir,'receipt.sqlite');
  try{
    const f=setup(path),db=new DatabaseSync(path);
    try{
      db.exec(`CREATE TRIGGER fail_attempt BEFORE UPDATE OF outbox ON actual_fixture_receipts
        WHEN NEW.outbox='ATTEMPTED' BEGIN SELECT RAISE(ABORT,'simulated disk failure'); END`);
      f.sequence(response(),response());assert.equal((await f.run()).status,'OPERATOR_STORAGE_OR_TRANSPORT_ERROR');
      assert.equal(f.calls(),0);assert.equal(db.prepare('SELECT outbox FROM actual_fixture_receipts').get().outbox,'READY');
      db.exec('DROP TRIGGER fail_attempt');
    }finally{db.close();f.ledger.close();}
    const after=setup(path);try{
      after.sequence(response(),response(),response('PURCHASED',true));assert.equal((await after.run()).status,'ACKNOWLEDGEMENT_CONFIRMED');
    }finally{after.ledger.close();}
    assert.throws(()=>openOperatorFixture(path,{key:randomBytes(32),lookup:()=>{}}));
  }finally{rmSync(dir,{recursive:true,force:true});}
});
test('transport fixed IAM scope, exact Play GET and POST, refuses wrong scope before network',async()=>{
  const calls=[];const fake=async (url,opts)=>{
    calls.push({url,opts});
    if(calls.length===1)return new Response(JSON.stringify({accessToken:'scoped-test'}));
    if(opts.method==='GET')return new Response(response().body);
    return new Response(null,{status:200});
  };
  const t=await createFixtureTransport({fetchImpl:fake,getOperatorAccessToken:()=> 'operator-test'});
  assert.equal(calls[0].opts.method,'POST');assert.match(calls[0].url,/syriac-commerce-verifier@syriacplatform-commerce-test/);
  assert.deepEqual(JSON.parse(calls[0].opts.body),{scope:['https://www.googleapis.com/auth/androidpublisher'],lifetime:'600s'});
  assert.equal((await t.acknowledge({packageName:'wrong',productId:FIXTURE_PRODUCT,purchaseOptionId:FIXTURE_OPTION,token})).status,400);
  assert.equal(calls.length,1);
  await t.lookup({packageName:FIXTURE_PACKAGE,token:'a/b'});
  await t.acknowledge({packageName:FIXTURE_PACKAGE,productId:FIXTURE_PRODUCT,purchaseOptionId:FIXTURE_OPTION,token:'a/b'});
  assert.equal(calls[1].url,'https://androidpublisher.googleapis.com/androidpublisher/v3/applications/'+FIXTURE_PACKAGE+'/purchases/productsv2/tokens/a%2Fb');
  assert.equal(calls[2].url,'https://androidpublisher.googleapis.com/androidpublisher/v3/applications/'+FIXTURE_PACKAGE+'/purchases/products/'+FIXTURE_PRODUCT+'/tokens/a%2Fb:acknowledge');
  assert.equal(calls[2].opts.body,'{}');assert.equal(calls[2].opts.redirect,'error');
});
