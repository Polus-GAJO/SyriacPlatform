import test from 'node:test';
import assert from 'node:assert/strict';
import {DatabaseSync} from 'node:sqlite';
import {production as p,identityCreate,identityTable} from './occasion-production/deployment-identity.mjs';
import {exactReceipt,stateValue,wranglerConfig} from './occasion-production/deploy-held-bridge.mjs';
import {prepareClosedLedger,makeLedgerQuery,mutations,inventory} from './occasion-production/prepare-closed-ledger.mjs';
import {gateTable,nonceTable} from './occasion-production/rpc-worker.mjs';

function fixture(t){
  const db=new DatabaseSync(':memory:');t.after(()=>db.close());db.exec(identityCreate);
  let state=null,publicR2=false,wrongWorker=false,wrongDb=false,anonymous=401,answer='PREPARE CLOSED PRODUCTION LEDGER',failAt=-1,writes=0,prompts=0;
  const args={receipt:exactReceipt,heldReceipt:stateValue('READY'),load:()=>state,save:v=>state=v,ask:async()=>{prompts++;return answer;},log:()=>{},anonymous:async()=>anonymous,
    api:async path=>{
      if(path.endsWith('/domains/managed'))return {enabled:publicR2};
      if(path.endsWith('/domains/custom'))return {domains:[]};
      if(path==='/workers/scripts')return ['syriac-commerce-network-ledger-v2','syriac-commerce-network-restore-ledger',p.worker].map(id=>({id}));
      if(path.endsWith('/settings'))return {bindings:[
        {name:'PRODUCTION_DB',type:'d1',database_id:wrongWorker?'wrong':p.databaseId},
        {name:'PRODUCTION_ARCHIVES',type:'r2_bucket',bucket_name:p.bucket},
        ...Object.entries(wranglerConfig().vars).map(([name,text])=>({name,type:'plain_text',text}))]};
      const id=path.split('/').at(-1),name=({
        '445d1ac4-8d31-4160-96bc-540cf79015b6':'syriacplatform-commerce-network-fixture-v2',
        '155c7abb-b471-4a74-b1e9-5d9b80135c07':'syriacplatform-commerce-network-restore-fixture',[p.databaseId]:p.databaseName})[id];
      assert.ok(name);return {uuid:wrongDb?'wrong':id,name};
    },
    query:async sql=>{
      if(mutations.includes(sql)){if(writes===failAt)throw Error('Simulated interruption');db.exec(sql);writes++;return [];}
      assert.match(sql,/^SELECT /);return db.prepare(sql).all();
    }};
  return {db,args,stats:()=>({state,writes,prompts}),fail:n=>{failAt=n;},public:()=>{publicR2=true;},wrongWorker:()=>{wrongWorker=true;},
    wrongDb:()=>{wrongDb=true;},anonymous:()=>{anonymous=200;},cancel:()=>{answer='NO';}};
}
test('closed ledger creates only exact gate and replay schema, then verifies without writes',async t=>{
  const f=fixture(t);await prepareClosedLedger(f.args);
  assert.equal(f.stats().writes,4);assert.equal(f.stats().state.phase,'READY');
  assert.equal(f.db.prepare('SELECT enabled FROM '+gateTable).get().enabled,0);
  assert.equal(f.db.prepare('SELECT count(*) AS n FROM '+nonceTable).get().n,0);
  assert.equal(f.db.prepare(inventory).all().length,4);
  await prepareClosedLedger(f.args);assert.equal(f.stats().prompts,1);assert.equal(f.stats().writes,4);
  f.db.exec('UPDATE '+gateTable+' SET enabled=1');
  await assert.rejects(()=>prepareClosedLedger(f.args),/not exactly closed/);
});
test('recorded interrupted migration resumes only the exact missing statements',async t=>{
  for(const n of [0,1,2,3]){
    const f=fixture(t);f.fail(n);
    await assert.rejects(()=>prepareClosedLedger(f.args),/interruption/);
    assert.equal(f.stats().state.phase,'MIGRATING');assert.equal(f.stats().writes,n);
    f.fail(-1);await prepareClosedLedger(f.args);assert.equal(f.stats().writes,4);
  }
});
test('refuses unexpected schema, wrong resources, missing receipt or cancellation before writes',async t=>{
  for(const change of [
    f=>f.db.exec('CREATE TABLE foreign_table(x)'),
    f=>f.db.exec(mutations[0]),
    f=>f.db.exec("UPDATE "+identityTable+" SET target_db='other'"),
    f=>f.public(),f=>f.wrongWorker(),f=>f.wrongDb(),f=>f.anonymous(),f=>f.cancel(),
    f=>{f.args.heldReceipt=null;}
  ]){
    const f=fixture(t);change(f);await assert.rejects(()=>prepareClosedLedger(f.args));assert.equal(f.stats().writes,0);
  }
});
test('operator D1 API accepts only fixed migration and verification queries, not general writes',async()=>{
  let calls=0;
  const query=makeLedgerQuery('a'.repeat(32),async(url,options)=>{
    calls++;assert.equal(url,'https://api.cloudflare.com/client/v4/accounts/'+p.accountId+'/d1/database/'+p.databaseId+'/query');
    assert.equal(options.redirect,'error');assert.equal(options.method,'POST');assert.deepEqual(JSON.parse(options.body),{sql:inventory});
    return Response.json({success:true,result:[{success:true,results:[]}]});
  });
  assert.deepEqual(await query(inventory),[]);
  await assert.rejects(()=>query('UPDATE '+gateTable+' SET enabled=1'));assert.equal(calls,1);
});
