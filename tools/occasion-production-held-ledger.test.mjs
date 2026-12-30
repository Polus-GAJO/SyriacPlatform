import test from 'node:test';
import assert from 'node:assert/strict';
import {production as p,identityTable} from './occasion-production/deployment-identity.mjs';
import {rpcFixture} from './occasion-production/test-support/rpc-fixture.mjs';
import {gateTable,nonceTable} from './occasion-production/rpc-worker.mjs';
import {rpcPhase} from './occasion-production/rpc-contract.mjs';

import {publication,stagedArchives,stagedCatalogKey,stagedUrl} from './occasion-production/staged-wire.mjs';
import {stagedBridgeReceipt} from './occasion-production/deploy-staged-bridge.mjs';
import {exactReceipt,stateValue,wranglerConfig} from './occasion-production/deploy-held-bridge.mjs';
import {receiptValue,inventory} from './occasion-production/prepare-closed-ledger.mjs';
import {heldCommerceDdl,inspectHeldCommercePrefix,heldCommercePrefixQueries} from './occasion-production/held-commerce-schema.mjs';
import {prepareHeldCommerceLedger,diagnoseHeldCommerceLedger,makeHeldCommerceQuery,commerceSchemaReceipt,acceptedPreflight,safeHeldSchemaFailure} from './occasion-production/prepare-held-commerce-ledger.mjs';
import {statements} from './occasion-production/rpc-vocabulary.mjs';
const ddl=heldCommerceDdl(),allowedReads=new Set(heldCommercePrefixQueries()),total=ddl.length;
const staging={kind:'OCCASION_PRODUCTION_FIRST_STAGE_V1',accountId:p.accountId,bucket:p.bucket,databaseId:p.databaseId,...publication,
  objects:[...stagedArchives,{key:stagedCatalogKey,size:1200,sha:publication.envelopeSha}],phase:'STAGED'};
const confirm='PREPARE HELD PRODUCTION COMMERCE SCHEMA';
const count=(f,table)=>f.sql.prepare('SELECT count(*) AS n FROM '+table).get().n;
function operator(t){
  const f=rpcFixture(t,{enabled:false});
  let receipt=null,prompt=confirm,fault=null,wrong=false,badRoute=false,writes=[],prompts=0,logs=[];
  const api=async path=>{
    if(path.endsWith('/domains/managed'))return {enabled:false};
    if(path.endsWith('/domains/custom'))return {domains:[]};
    if(path==='/workers/scripts')return ['syriac-commerce-network-ledger-v2','syriac-commerce-network-restore-ledger',p.worker].map(id=>({id}));
    if(path.endsWith('/settings'))return {bindings:[
      {name:'PRODUCTION_DB',type:'d1',database_id:wrong?'other':p.databaseId},{name:'PRODUCTION_ARCHIVES',type:'r2_bucket',bucket_name:p.bucket},
      ...Object.entries({...wranglerConfig().vars,PRODUCTION_PHASE:rpcPhase}).map(([name,text])=>({name,type:'plain_text',text}))]};
    const id=path.split('/').at(-1),name=({
      '445d1ac4-8d31-4160-96bc-540cf79015b6':'syriacplatform-commerce-network-fixture-v2',
      '155c7abb-b471-4a74-b1e9-5d9b80135c07':'syriacplatform-commerce-network-restore-fixture',
      [p.databaseId]:p.databaseName})[id];
    return {uuid:id,name};
  };
  const args={cloud:exactReceipt,held:stateValue('READY'),ledger:receiptValue('READY'),
    closed:{kind:'OCCASION_PRODUCTION_CLOSED_BRIDGE_V1',databaseId:p.databaseId,worker:p.worker,authoritySha256:p.authoritySha256,phase:'READY'},
    staging,staged:stagedBridgeReceipt('READY'),api,query:async sql=>{assert(allowedReads.has(sql));return f.sql.prepare(sql).all();},
    execute:async sql=>{
      const index=ddl.findIndex(x=>x.sql===sql);assert(index>=0);
      assert.equal(receipt.phase,'MIGRATING');assert.equal(receipt.completed,index);assert.equal(receipt.pending,index);
      assert.equal(f.sql.prepare('SELECT enabled FROM '+gateTable).get().enabled,0);
      writes.push(index);
      if(fault?.index===index&&fault.order==='before')throw Error('response lost before execution');
      f.sql.exec(sql);
      if(fault?.index===index&&fault.order==='after')throw Error('response lost after execution');
    },anonymous:async url=>badRoute&&url===stagedUrl?200:401,
    load:()=>receipt,save:value=>{receipt=structuredClone(value);},ask:async()=>{prompts++;return prompt;},log:value=>logs.push(value)};
  return {...f,args,logs,stats:()=>({receipt,writes:[...writes],prompts}),setReceipt:v=>receipt=v,
    fault:v=>fault=v,cancel:()=>{prompt='NO';},wrong:()=>{wrong=true;},badRoute:()=>{badRoute=true;}};
}
test('exact staged production schema uses only the 23 reviewed DDL in order; ready rerun is read-only',async t=>{
  const f=operator(t);
  const result=await prepareHeldCommerceLedger(f.args);
  assert.deepEqual(result,commerceSchemaReceipt('READY',23,null));
  assert.deepEqual(f.stats().writes,ddl.map((_,i)=>i));
  assert.equal(f.stats().prompts,1);
  assert(f.logs.includes('PRODUCTION HELD COMMERCE SCHEMA READY / 14 EMPTY TABLES / 9 INDEXES / GATE CLOSED / ZERO NONCES'));
  const summary=await inspectHeldCommercePrefix(f.args.query);
  assert.deepEqual(summary,{prefix:23,total:23,schemaSha256:acceptedPreflight.schemaSha256,tableCount:14,indexCount:9,gateEnabled:false,nonceCount:0,commerceRows:0});
  await prepareHeldCommerceLedger(f.args);
  assert.equal(f.stats().writes.length,total);assert.equal(f.stats().prompts,1);
  assert.equal(count(f,'occasion_commerce_v1_mode'),0);
  assert.equal(count(f,'occasion_commerce_v1_production_authority_pin'),0);assert.equal(count(f,nonceTable),0);
  // Existing authenticated typed runtime still cannot initialize mode, pin,
  // or write a nonce after the actual migration path creates the schema.
  await assert.rejects(()=>f.client.batch([f.client.prepare(statements.ledgerModeRead).bind()]));
  assert.equal(count(f,nonceTable),0);
});
test('lost DDL response resumes only one recorded pending prefix, whether it was applied or not',async t=>{
  for(const order of ['before','after']){
    const f=operator(t);
    f.fault({index:6,order});
    await assert.rejects(()=>prepareHeldCommerceLedger(f.args));
    assert.deepEqual(f.stats().receipt,commerceSchemaReceipt('MIGRATING',6,6));
    assert.equal((await inspectHeldCommercePrefix(f.args.query)).prefix,order==='after'?7:6);
    f.fault(null);
    await prepareHeldCommerceLedger(f.args);
    assert.deepEqual(f.stats().receipt,commerceSchemaReceipt('READY',total,null));
    assert.equal(f.stats().prompts,2);
    assert.deepEqual(f.stats().writes,order==='after'?ddl.map((_,i)=>i):[0,1,2,3,4,5,6,...ddl.slice(6).map((_,i)=>i+6)]);
  }
});
test('unexpected state, partials, receipts, gate, nonce, row, resource or confirmation refuse before DDL',async t=>{
  for(const mutate of [
    f=>{f.sql.exec(ddl[0].sql);},
    f=>{f.sql.exec(ddl[0].sql);f.sql.exec(ddl[1].sql);f.setReceipt(commerceSchemaReceipt('MIGRATING',0,0));},
    f=>{f.sql.exec(ddl[2].sql);f.setReceipt(commerceSchemaReceipt('MIGRATING',0,0));},
    f=>f.setReceipt({...commerceSchemaReceipt('MIGRATING',0,null),schemaSha256:'a'.repeat(64)}),
    f=>f.setReceipt(commerceSchemaReceipt('READY',23,null)),
    f=>f.sql.exec('UPDATE '+gateTable+' SET enabled=1'),
    f=>f.sql.exec("INSERT INTO "+nonceTable+" VALUES('nonce',1,1)"),
    f=>f.sql.exec("UPDATE "+identityTable+" SET target_db='wrong'"),
    f=>{f.sql.exec(ddl[0].sql);f.setReceipt(commerceSchemaReceipt('MIGRATING',0,0));
      f.sql.exec("INSERT INTO occasion_commerce_v1_sources(source_id,scope_id,state) VALUES('x','y','UNACKNOWLEDGED')");},
    f=>f.wrong(),f=>f.badRoute(),f=>f.cancel(),f=>{f.args.staging=null;},
    f=>{f.args.staged=stagedBridgeReceipt('DEPLOYING');},
    f=>{f.args.ask=async()=>{f.sql.exec(ddl[0].sql);return confirm;};}
  ]){
    const f=operator(t);mutate(f);
    await assert.rejects(()=>prepareHeldCommerceLedger(f.args));assert.equal(f.stats().writes.length,0);
  }
});
test('resume refuses schema drift beyond current pending step and never emits ready before receipt is confirmed',async t=>{
  const f=operator(t);f.fault({index:2,order:'after'});
  await assert.rejects(()=>prepareHeldCommerceLedger(f.args));f.fault(null);
  f.sql.exec(ddl[3].sql);
  await assert.rejects(()=>prepareHeldCommerceLedger(f.args),/prefix/);
  assert.equal(f.stats().writes.length,3);
  const g=operator(t),save=g.args.save;
  g.args.save=v=>{if(v.phase==='READY')throw Error('local disk refused');save(v);};
  await assert.rejects(()=>prepareHeldCommerceLedger(g.args));assert.equal(g.stats().receipt.completed,23);
  assert(!g.logs.some(x=>x.includes('SCHEMA READY')));
  g.args.save=save;await prepareHeldCommerceLedger(g.args);
  assert.equal(g.stats().writes.length,23);
  assert.equal(g.stats().receipt.phase,'READY');
});
test('fixed D1 adapter allows only known reads and exact DDL, fixed account and database, no gate or pin writes',async()=>{
  const calls=[],token='synthetic-wrangler-bearer-not-real';
  const f=makeHeldCommerceQuery(token,async(url,o)=>{
    assert.equal(url,'https://api.cloudflare.com/client/v4/accounts/'+p.accountId+'/d1/database/'+p.databaseId+'/query');
    assert.equal(o.method,'POST');assert.equal(o.redirect,'error');assert.equal(o.headers.Authorization,'Bearer '+token);
    const {sql}=JSON.parse(o.body);calls.push(sql);
    return Response.json({success:true,result:[{success:true,results:[]}]});
  });
  await f.query(inventory);await f.execute(ddl[0].sql);
  for(const sql of ['SELECT * FROM arbitrary','UPDATE '+gateTable+' SET enabled=1',statements.authority_insert,statements.ledgerModeInsert,
    ddl[0].sql+'; DELETE FROM '+nonceTable]){
    await assert.rejects(()=>f.query(sql));await assert.rejects(()=>f.execute(sql));
  }
  await assert.rejects(()=>f.query(ddl[0].sql));await assert.rejects(()=>f.execute(inventory));
  assert.deepEqual(calls,[inventory,ddl[0].sql]);
});

test('read-only diagnosis distinguishes exact lost response before/after pending eighth DDL without receipt or schema change',async t=>{
  for(const order of ['before','after']){
    const f=operator(t);f.fault({index:7,order});
    await assert.rejects(()=>prepareHeldCommerceLedger(f.args));
    const before=f.stats(),snapshot=f.sql.prepare(inventory).all();
    const args={...f.args,execute:()=>assert.fail('diagnostic may not write DDL'),save:()=>assert.fail('diagnostic may not save'),ask:()=>assert.fail('diagnostic may not ask')};
    const result=await diagnoseHeldCommerceLedger(args);
    assert.deepEqual(result,{prefix:order==='before'?7:8,status:order==='before'?'PENDING_NOT_APPLIED':'PENDING_APPLIED_AND_VERIFIED'});
    assert(f.logs.includes('LOCAL SCHEMA RECEIPT: MIGRATING / COMPLETED 7/23 / PENDING 8'));
    assert(f.logs.includes('TEMPORARY SCHEMA RECEIPT: ABSENT'));
    assert(f.logs.includes('PENDING OBJECT occasion_commerce_v1_production_authority_pin: '+(order==='before'?'ABSENT':'PRESENT / EXACT DEFINITION')));
    assert.deepEqual(f.stats(),before);assert.deepEqual(f.sql.prepare(inventory).all(),snapshot);
    const orphan=await diagnoseHeldCommerceLedger({...args,loadTemporary:()=>commerceSchemaReceipt('MIGRATING',8,null)});
    assert.equal(orphan.status,'REVIEW_REQUIRED');assert.deepEqual(f.stats(),before);
  }
});
test('diagnosis of unknown schema reports only known pending object, not provider SQL, and refuses unsafe continuation',async t=>{
  const f=operator(t);for(const s of ddl.slice(0,7))f.sql.exec(s.sql);
  f.setReceipt(commerceSchemaReceipt('MIGRATING',7,7));
  f.sql.exec('CREATE TABLE occasion_commerce_v1_production_authority_pin(wrong TEXT)');
  const before=f.sql.prepare(inventory).all();
  await assert.rejects(()=>diagnoseHeldCommerceLedger(f.args),/prefix/);
  assert(f.logs.includes('REMOTE SCHEMA PREFIX: UNRECOGNIZED'));
  assert(f.logs.includes('PENDING OBJECT occasion_commerce_v1_production_authority_pin: PRESENT / DEFINITION DIFFERS'));
  assert(!f.logs.join(' ').includes('wrong TEXT'));assert.equal(f.stats().writes.length,0);
  assert.deepEqual(f.sql.prepare(inventory).all(),before);
});
test('diagnostic API cannot send DDL and reports bounded HTTP, API and transport reasons without arbitrary provider data',async()=>{
  const token='synthetic-wrangler-bearer-not-real',secret='NEVER_LOG_PROVIDER_BODY';let requests=0;
  const a=makeHeldCommerceQuery(token,async()=>{requests++;return new Response(secret,{status:429});},{readOnly:true});
  await assert.rejects(()=>a.execute(ddl[7].sql));assert.equal(requests,0);
  await assert.rejects(()=>a.query(inventory),e=>safeHeldSchemaFailure(e)==='D1 SELECT refused (HTTP 429).');assert.equal(requests,1);
  const b=makeHeldCommerceQuery(token,async()=>Response.json({success:false,errors:[{code:7500,message:secret},{code:secret}]}));
  await assert.rejects(()=>b.execute(ddl[7].sql),e=>safeHeldSchemaFailure(e)==='D1 schema result refused (API codes 7500).');
  const c=makeHeldCommerceQuery(token,async()=>{throw Object.assign(Error(secret),{code:'ECONNRESET'});});
  await assert.rejects(()=>c.query(inventory),e=>safeHeldSchemaFailure(e)==='D1 SELECT transport refused (ECONNRESET).');
  assert(!safeHeldSchemaFailure(Error(secret)).includes(secret));
});

test('eighth-prefix diagnosis uses individual reviewed table counts even when a transport refuses compound SELECTs',async t=>{
  const f=operator(t),baseline=f.sql.prepare(inventory).all();
  for(const s of ddl.slice(0,8))f.sql.exec(s.sql);
  f.setReceipt(commerceSchemaReceipt('MIGRATING',7,7));
  const queries=[],before=f.stats(),snapshot=f.sql.prepare(inventory).all();
  const token='synthetic-wrangler-bearer-not-real';
  const adapter=makeHeldCommerceQuery(token,async(url,o)=>{
    const {sql}=JSON.parse(o.body);
    queries.push(sql);
    if(sql.includes('UNION ALL'))return new Response('synthetic compound refusal',{status:400});
    assert(allowedReads.has(sql));
    return Response.json({success:true,result:[{success:true,results:f.sql.prepare(sql).all()}]});
  },{readOnly:true});
  const result=await diagnoseHeldCommerceLedger({...f.args,query:adapter.query});
  assert.deepEqual(result,{prefix:8,status:'PENDING_APPLIED_AND_VERIFIED'});
  const tables=snapshot.filter(r=>r.type==='table'&&!baseline.some(b=>b.name===r.name)).map(r=>r.name);
  assert.equal(tables.length,6);
  const counts=queries.filter(sql=>tables.some(n=>sql==='SELECT count(*) AS n FROM '+n));
  assert.deepEqual([...counts].sort(),tables.map(n=>'SELECT count(*) AS n FROM '+n).sort());
  await assert.rejects(()=>adapter.query("SELECT count(*) AS n FROM "+tables[0]+" UNION ALL SELECT count(*) AS n FROM "+tables[1]),/SQL refused/);
  assert(!queries.some(sql=>sql.includes('UNION ALL')));
  assert.deepEqual(f.stats(),before);assert.deepEqual(f.sql.prepare(inventory).all(),snapshot);
});

test('individual table SELECT refusal identifies only its reviewed table and cannot advance the receipt',async t=>{
  const f=operator(t);
  for(const s of ddl.slice(0,8))f.sql.exec(s.sql);
  f.setReceipt(commerceSchemaReceipt('MIGRATING',7,7));
  const before=f.stats(),sql='SELECT count(*) AS n FROM occasion_commerce_v1_production_authority_pin';
  const query=async s=>{
    if(s===sql)throw Error('D1 SELECT refused (HTTP 400).');
    return f.args.query(s);
  };
  await assert.rejects(()=>diagnoseHeldCommerceLedger({...f.args,query}),/HTTP 400/);
  assert(f.logs.includes('HELD SCHEMA SELECT FAILED: COUNT occasion_commerce_v1_production_authority_pin'));
  assert(!f.logs.some(x=>x.startsWith('RECOVERY STATUS:')));
  assert.deepEqual(f.stats(),before);
});

test('first free bridge deployment writes only the worker once and preserves closed schema',async t=>{
  const f=operator(t);await prepareHeldCommerceLedger(f.args);
  const {deployFreeBridge}=await import('./occasion-production/deploy-first-free-bridge.mjs');
  const {freeReadyUrl}=await import('./occasion-production/first-free-library-worker.mjs');
  const {api,query,...rest}=f.args;
  const receipts={...rest,schema:commerceSchemaReceipt('READY',23,null)};
  let receipt=null,cfg=null,writes=0,asks=0;
  const snapshot=f.sql.prepare(inventory).all();
  const args={tester:'sha256:'+'a'.repeat(64),receipts,
    api:async path=>{const r=await api(path);if(cfg&&path.endsWith('/settings'))return {bindings:[
      ...r.bindings,...Object.entries(cfg.vars).filter(([name])=>name.startsWith('FREE_')).map(([name,text])=>({name,type:'plain_text',text}))]};return r;},
    query,anonymous:async url=>url===freeReadyUrl&&!cfg?400:401,
    load:()=>receipt,save:v=>{receipt=structuredClone(v);},
    ask:async()=>{asks++;return 'DEPLOY HELD MADDONO FREE BRIDGE';},
    deploy:async c=>{assert.equal(receipt.phase,'DEPLOYING');writes++;cfg=c;},
    now:()=>f.time,log:()=>{}};
  await deployFreeBridge(args);
  assert.equal(cfg.main,'first-free-library-worker.mjs');
  assert.equal(receipt.phase,'READY');assert.equal(writes,1);assert.equal(asks,1);
  await deployFreeBridge(args);assert.equal(writes,1);assert.equal(asks,1);
  await assert.rejects(()=>deployFreeBridge({...args,tester:'sha256:'+'b'.repeat(64)}));
  assert.deepEqual(f.sql.prepare(inventory).all(),snapshot);
  assert.equal(f.sql.prepare('SELECT enabled FROM '+gateTable).get().enabled,0);
  assert.equal(count(f,nonceTable),0);
});

test('first free gate requires exact closed host and schema, changes one row and closes even after expiry',async t=>{
  const f=operator(t);await prepareHeldCommerceLedger(f.args);
  const {receipt}=await import('./occasion-production/deploy-first-free-bridge.mjs');
  const {changeFreeGate,gateChange}=await import('./occasion-production/first-free-gate.mjs');
  const tester='sha256:'+'a'.repeat(64),expires=f.time+3600000,bridge=receipt(tester,expires,'READY');
  const {api,query}=f.args,enabled=()=>f.sql.prepare('SELECT enabled FROM '+gateTable).get().enabled;
  const snapshot=f.sql.prepare(inventory).all();let saved=null,clock=f.time,mutations=[];
  const args={bridge,api:async path=>{const r=await api(path);if(path.endsWith('/settings'))return {bindings:[...r.bindings,
    ...Object.entries({FREE_TESTER_FINGERPRINT:tester,FREE_EXPIRES_AT_MS:String(expires)}).map(([name,text])=>({name,type:'plain_text',text}))]};return r;},
    query,change:async open=>{mutations.push(open);assert.equal(Number(f.sql.prepare(gateChange(open)).run().changes),1);},
    ready:async ({gate,expiresAtMs})=>{assert.equal(expiresAtMs,expires);assert.equal(gate,enabled()?'FREE_BRIDGE_OPEN':'FREE_BRIDGE_CLOSED');},
    ask:async q=>q.includes('OPEN')?'OPEN MADDONO FIRST FREE TEST':'CLOSE MADDONO FREE GATE',
    load:()=>saved,save:v=>{saved=structuredClone(v);},now:()=>clock,log:()=>{}};
  await assert.rejects(()=>changeFreeGate({...args,open:true,ready:async()=>{throw Error('unavailable');}}));
  assert.equal(enabled(),0);assert.deepEqual(mutations,[]);
  await changeFreeGate({...args,open:true});assert.equal(enabled(),1);assert.equal(saved.phase,'OPEN');
  clock=expires+1000;
  await changeFreeGate({...args,open:false,ready:()=>assert.fail('closing must not need live host')});
  assert.equal(enabled(),0);assert.equal(saved.phase,'CLOSED');assert.deepEqual(mutations,[true,false]);
  assert.deepEqual(f.sql.prepare(inventory).all(),snapshot);assert.equal(count(f,nonceTable),0);
});
