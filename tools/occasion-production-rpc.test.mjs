import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {production as p,identityTable} from './occasion-production/deployment-identity.mjs';
import {generatedSource} from './occasion-production/generate-rpc-vocabulary.mjs';
import {statements as s} from './occasion-production/rpc-vocabulary.mjs';
import {canonicalBatch,rpcPhase,rpcUrl,projectResult} from './occasion-production/rpc-contract.mjs';
import {gateTable,nonceTable,rpcAudience} from './occasion-production/rpc-worker.mjs';
import {rpcFixture} from './occasion-production/test-support/rpc-fixture.mjs';
import {SQL} from '../services/occasion-commerce/commerce-sql.mjs';
const hex='a'.repeat(64),hex2='b'.repeat(64);
const op=(id,...args)=>({id,args});
const init=[op('productionSourcesSchema'),op('sourcesIndex'),op('decisionsSchema'),op('productionLedgerModeSchema'),
  op('productionAckSchemaCheck'),op('ledgerModeInsert','PRODUCTION_RESTORED','PRODUCTION_RESTORED'),op('ledgerModeRead')];
const batch=(time,ops=init,nonce=hex)=>({version:1,phase:rpcPhase,databaseId:p.databaseId,authoritySha256:p.authoritySha256,at:time,nonce,ops});
const count=(f,table)=>f.sql.prepare('SELECT count(*) n FROM '+table).get().n;
test('generated vocabulary matches reviewed server SQL; no sandbox-only claims or arbitrary SQL',()=>{
  assert.equal(readFileSync(new URL('./occasion-production/rpc-vocabulary.mjs',import.meta.url),'utf8'),generatedSource());
  assert(!Object.values(s).includes(SQL.sourcesSchema));
  assert(!Object.values(s).includes(SQL.pinReserve));
  assert(!Object.values(s).includes(SQL.sourceReserve));
  assert.throws(()=>canonicalBatch(batch(1,[op('sourceWrite',hex,hex2,'ACKNOWLEDGED','ACKNOWLEDGED',hex,hex2)])));
  assert.throws(()=>canonicalBatch(batch(1,[op('ledgerModeRead','DROP TABLE x')])));
  assert.throws(()=>canonicalBatch(batch(1,[op('ledgerModeInsert','DIRECT','DIRECT')])));
  assert.throws(()=>canonicalBatch(batch(1,[op('checkout_clear',hex,hex2,hex)])));
  assert.throws(()=>canonicalBatch(batch(1,[op('productionSourceReserve',1000,hex,hex2,999)])));
  assert.throws(()=>projectResult('authority_read',{success:true,results:[{config_hash:hex,secret:'leak'}],meta:{changes:0}}));
});
test('atomic gate defaults closed, wrong identity and wrong phase never create commerce tables',async t=>{
  const f=rpcFixture(t,{enabled:false}),raw=canonicalBatch(batch(f.time));
  assert.equal((await f.request(raw)).status,503);
  assert.equal(count(f,nonceTable),0);
  assert.equal(f.sql.prepare("SELECT count(*) n FROM sqlite_master WHERE name='occasion_commerce_v1_sources'").get().n,0);
  f.sql.exec('UPDATE '+gateTable+' SET enabled=1');
  f.sql.exec("UPDATE "+identityTable+" SET target_db='wrong'");
  assert.equal((await f.request(raw)).status,503);assert.equal(count(f,nonceTable),0);
  f.env.PRODUCTION_PHASE=p.phase;
  const before=f.batches();assert.equal((await f.request(raw)).status,503);assert.equal(f.batches(),before);
});
test('body binding, exact primary identity, replay rejection and constrained response',async t=>{
  const f=rpcFixture(t),raw=canonicalBatch(batch(f.time));
  assert.equal((await f.request(raw,{headers:{Authorization:''}})).status,401);
  assert.equal((await f.request(raw,{claims:{sub:'wrong'}})).status,401);
  assert.equal((await f.request(raw,{token:f.jwt(await rpcAudience(raw+' '))})).status,401);
  assert.equal((await f.request(raw+' ')).status,400);
  assert.equal((await f.request(raw,{url:rpcUrl+'?other=1'})).status,400);
  assert.equal(f.batches(),0);
  const r=await f.request(raw);assert.equal(r.status,200);
  assert.deepEqual((await r.json()).results.at(-1).results,[{mode:'PRODUCTION_RESTORED'}]);
  assert.equal(count(f,nonceTable),1);
  assert.equal((await f.request(raw)).status,503);
  assert.equal(count(f,nonceTable),1);
  // Last statement fails -> first writes and nonce are also rolled back.
  f.sql.exec('DROP TABLE occasion_commerce_v1_decisions');
  const invalid=canonicalBatch(batch(f.time,[op('sourceRead',hex),op('sourceWrite',hex,hex2,'REVOKED','REVOKED',hex,hex2),
    op('unifiedDecisionWrite',hex,hex2,'REVOKED'),op('sourceRead',hex),op('decisionRead',hex2)],hex2));
  assert.equal((await f.request(invalid)).status,503);
  assert.equal(count(f,'occasion_commerce_v1_sources'),0);assert.equal(count(f,nonceTable),1);
});
test('typed client rejects raw SQL, foreign handles and gate closure',async t=>{
  const f=rpcFixture(t),q=(id,...args)=>f.client.prepare(s[id]).bind(...args);
  assert.equal(f.client.databaseId,p.databaseId);
  assert.throws(()=>f.client.prepare('SELECT * FROM sqlite_master'));
  await assert.rejects(()=>f.client.batch([{}]));
  await f.client.batch(init.map(o=>q(o.id,...o.args)));
  const [r]=await f.client.batch([q('ledgerModeRead')]);assert.deepEqual(r.results,[{mode:'PRODUCTION_RESTORED'}]);
  f.sql.exec('UPDATE '+gateTable+' SET enabled=0');
  await assert.rejects(()=>f.client.batch([q('ledgerModeRead')]));
});

test('first free worker permits only six exact existing typed shapes, including after gate opens',async t=>{
  const f=rpcFixture(t,{firstFreeOnly:true}),v=Math.floor(f.time/1000),fingerprint='sha256:'+hex;
  for(const id of ['installation_challengeSchema','installation_challengeIndex','installation_admissionSchema',
    'installation_admissionIndex','free_schema','free_index']) f.sql.exec(s[id]);
  const permitted=[
    [op('installation_expireChallenges',v),op('installation_issue',hex,hex2,v+120)],
    [op('installation_consume',hex,hex2,v)],
    [op('installation_expireAdmissions',v),op('installation_upsert',fingerprint,hex2,v,v+900,fingerprint),op('installation_read',fingerprint,hex2,v,v)],
    [op('installation_read',fingerprint,hex2,v,v)],
    [op('free_expire',v),op('free_issue',hex,hex2,v+120)],
    [op('free_consume',hex,hex2,v)]
  ];
  const refused=[init,[op('ledgerModeRead')],[op('authority_read')],
    [op('purchaseExpire',v),op('purchaseIssue',hex,hex2,v+120)],
    [op('downloadExpire',v),op('downloadIssue',hex,hex2,v+120)],
    [op('restoreExpire',v),op('restoreIssue',hex,hex2,v+120)],
    [op('checkout_expire',v),op('checkout_issue',hex,hex2,v+120)],
    [op('free_schema'),op('free_index')]];
  for(const ops of refused){
    const r=await f.request(canonicalBatch(batch(f.time,ops)));
    assert.equal(r.status,403);
  }
  assert.equal(f.batches(),0);assert.equal(count(f,nonceTable),0);
  for(let i=0;i<permitted.length;i++){
    const r=await f.request(canonicalBatch(batch(f.time,permitted[i],(i+1).toString(16).repeat(64))));
    assert.equal(r.status,200,permitted[i][0].id);
  }
  assert.equal(count(f,nonceTable),6);
  f.sql.exec('UPDATE '+gateTable+' SET enabled=0');
  assert.equal((await f.request(canonicalBatch(batch(f.time,permitted[3],hex)))).status,503);
  assert.equal(count(f,nonceTable),6);
  assert.equal(f.sql.prepare("SELECT count(*) n FROM sqlite_master WHERE name='occasion_commerce_v1_sources'").get().n,0);
});

test('free identity, tester, expiration and read-only gate status fenced independently',async t=>{
  const f=rpcFixture(t,{firstFreeOnly:true,enabled:false}),v=Math.floor(f.time/1000);
  const tester='sha256:'+hex;
  const {freeReadyUrl,freeReadyAudience}=await import('./occasion-production/first-free-library-worker.mjs');
  const raw=canonicalBatch(batch(f.time,[op('installation_read',tester,hex2,v,v)]));
  const read=async claims=>f.request(raw,{url:freeReadyUrl,token:f.jwt(await freeReadyAudience(raw),claims)});
  const r=await read();assert.equal(r.status,200);assert.equal((await r.json()).status,'FREE_BRIDGE_CLOSED');
  assert.equal(count(f,nonceTable),0);
  assert.equal((await read({sub:p.runtimeSubject,azp:p.runtimeSubject})).status,401);
  assert.equal((await f.request(raw,{claims:{sub:p.runtimeSubject,azp:p.runtimeSubject}})).status,401);
  const wrong=canonicalBatch(batch(f.time,[op('installation_read','sha256:'+hex2,hex2,v,v)]));
  assert.equal((await f.request(wrong)).status,403);
  const paid=canonicalBatch(batch(f.time,[op('ledgerModeRead')]));
  assert.equal((await f.request(paid)).status,403);
  f.sql.exec('UPDATE '+gateTable+' SET enabled=1');
  const open=await read();assert.equal((await open.json()).status,'FREE_BRIDGE_OPEN');
  assert.equal(count(f,nonceTable),0);
  f.env.FREE_EXPIRES_AT_MS=String(f.time-1);
  assert.equal((await read()).status,503);
  assert.equal((await f.request(raw)).status,503);
  assert.equal(count(f,nonceTable),0);
});

test('dedicated client reads gate without nonce or ledger writes',async t=>{
  const f=rpcFixture(t,{firstFreeOnly:true,enabled:false});
  const {firstFreeBridgeStatus}=await import('./occasion-production/first-free-bridge-client.mjs');
  const tester='sha256:'+hex,options={fetchImpl:f.transport,now:()=>f.time};
  assert.equal(await firstFreeBridgeStatus(tester,options),'FREE_BRIDGE_CLOSED');
  f.sql.exec('UPDATE '+gateTable+' SET enabled=1');
  assert.equal(await firstFreeBridgeStatus(tester,options),'FREE_BRIDGE_OPEN');
  assert.equal(count(f,nonceTable),0);
  await assert.rejects(()=>firstFreeBridgeStatus('sha256:'+hex2,options));
});
