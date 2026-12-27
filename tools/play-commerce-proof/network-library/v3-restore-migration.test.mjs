import test from 'node:test';
import assert from 'node:assert/strict';
import {DatabaseSync} from 'node:sqlite';
import {generateKeyPairSync} from 'node:crypto';
import {createV3RestoreMigration,V3_MIGRATION_SQL,LEGACY_DB} from './v3-restore-migration.mjs';
import {SQL,RESTORE_SQL} from '../../../services/occasion-commerce/commerce-sql.mjs';
import {createOccasionLedger} from '../../../services/occasion-commerce/occasion-ledger.mjs';
import {createGooglePlayOccasionResolver} from '../../../services/occasion-commerce/catalog-binding.mjs';
import {createGooglePlayPurchaseReader} from '../../../services/occasion-commerce/google-play-read.mjs';
import {keyInfo} from '../../../services/occasion-commerce/installation-request.mjs';

const APP='org.syriacplatform.sandbox.commerce',SUBJECT='105590479189381455548';
const NEW='11111111-2222-4333-8444-555555555555',PIN='a'.repeat(64);
const binding={occasionId:990012,packageId:'org.syriacplatform.sandbox.library.990012',entitlementId:'sandbox-library-990012',
  productId:'fixture_library_990012',purchaseOptionId:'fixture-library-buy'};
function db(id){
  const raw=new DatabaseSync(':memory:');
  raw.exec('CREATE TABLE network_fixture_bridge_identity(singleton INTEGER PRIMARY KEY,target_db TEXT,runtime_subject TEXT)');
  raw.prepare('INSERT INTO network_fixture_bridge_identity VALUES(1,?,?)').run(id,SUBJECT);
  const adapter={raw,prepare:sql=>({bind:(...p)=>({sql,p})}),async batch(statements){
    raw.exec('BEGIN IMMEDIATE');try{
      const out=statements.map(({sql,p})=>{const s=raw.prepare(sql);
        return s.columns().length?{success:true,results:s.all(...p),meta:{changes:0}}:
          {success:true,results:[],meta:{changes:Number(s.run(...p).changes)}};});
      raw.exec('COMMIT');return out;
    }catch(e){raw.exec('ROLLBACK');throw e;}
  }};
  return adapter;
}
async function setup(){
  const old=db(LEGACY_DB),target=db(NEW);
  const originalInstallationSpki=generateKeyPairSync('ec',{namedCurve:'prime256v1'}).publicKey.export({type:'spki',format:'der'}).toString('hex');
  const fingerprint=keyInfo(originalInstallationSpki).fingerprint;
  const catalog={schemaVersion:1,channel:'SANDBOX',catalogSequence:1,entries:[{revision:{packageId:binding.packageId,occasionId:990012,contentVersion:'sha256:'+'1'.repeat(64)},
    entitlementId:binding.entitlementId,androidProductId:binding.productId,accessType:'PAID',availability:'AVAILABLE'}]};
  const resolver=createGooglePlayOccasionResolver({channel:'SANDBOX',storeAppId:APP,acceptedCatalog:catalog,retainedBindings:[binding]});
  const selected={occasionId:'990012',installationKeyFingerprint:fingerprint,operation:'RECHECK'};
  const route=resolver.resolve(selected);
  let state='PENDING',calls=0,correlation=route.correlation,time=100000;
  const reader=createGooglePlayPurchaseReader({resolver,sourceKey:Buffer.alloc(32,8),getAccessToken:async()=>'mock',
    fetchImpl:async(url,opts)=>{
      calls++;assert.equal(opts.method,'GET');
      return new Response(JSON.stringify({testPurchaseContext:{fopType:'TEST'},obfuscatedExternalAccountId:correlation,
        purchaseStateContext:{purchaseState:'PURCHASED'},purchaseCompletionTime:'2026-12-26T10:00:00Z',
        acknowledgementState:state==='PENDING'?'ACKNOWLEDGEMENT_STATE_PENDING':'ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED',
        productLineItem:[{productId:binding.productId,productOfferDetails:{purchaseOptionId:binding.purchaseOptionId,quantity:1,
          refundableQuantity:state==='REFUND'?0:1,consumptionState:'CONSUMPTION_STATE_YET_TO_BE_CONSUMED'}}]}));
    }});
  const legacy=createOccasionLedger({db:old,channel:'SANDBOX'});await legacy.initialize();
  // Historical v3 has no mode row/table; migration must not initialize it.
  old.raw.exec('DROP TABLE occasion_commerce_v1_mode');
  // Seed the exact historical rows from branded observations (the v3 schema).
  const pending=(await reader.read({...selected,token:'original-token'})).evidence;
  const id=(await import('../../../services/occasion-commerce/scope.mjs')).scopeId(route.scope);
  old.raw.prepare('INSERT INTO occasion_commerce_v1_sources VALUES(?,?,?,1)').run(pending.sourceId,id,'ACKNOWLEDGED');
  old.raw.prepare('INSERT INTO occasion_commerce_v1_decisions VALUES(?,?,1)').run(id,'CONFIRMED_OWNED');
  old.raw.exec(SQL.pinSchema);old.raw.prepare('INSERT INTO occasion_commerce_v1_sandbox_authority_pin VALUES(1,?,1)').run(PIN);
  state='ACK';
  const ledger=createOccasionLedger({db:target,channel:'SANDBOX',enableRestoreOrigins:true,enableRestoreEntitlements:true});await ledger.initialize();
  target.raw.exec(RESTORE_SQL.restoreBindingSchema);target.raw.exec(RESTORE_SQL.restoreChallengeSchema);
  const config={legacyDb:old,targetDb:target,targetDbId:NEW,originalInstallationSpki,expectedLegacyPin:PIN,reader,legacyQuiesced:true,now:()=>time};
  // SQL trace verifies the old DB is only ever used for read-only snapshots.
  const oldBatch=old.batch;old.batch=async statements=>{assert(statements.every(x=>x.sql.startsWith('SELECT ')));return oldBatch(statements);};
  return {old,target,ledger,route,source:pending.sourceId,config,make:extra=>createV3RestoreMigration({...config,...extra}),
    calls:()=>calls,setState:s=>{state=s;},setCorrelation:s=>{correlation=s;},setTime:t=>{time=t;},
    count:()=>target.raw.prepare('SELECT count(*) AS n FROM occasion_commerce_v1_sources').get().n,
    close:()=>{old.raw.close();target.raw.close();}};
}
test('migrate the one acknowledged v3 test source without Play write, new ID or receipt; duplicate refuses',async()=>{
  const f=await setup();try{
    const m=f.make(),before=f.calls(),legacyBefore=f.old.raw.prepare(SQL.sourceRead).get(f.source);
    const r=await m.migrate('original-token');
    assert.equal(r.status,'V3_TEST_SOURCE_MIGRATED');assert.equal(r.grantsEntitlement,false);
    assert.equal(r.signedDecision,null);assert.equal(r.permitsAcknowledgement,false);assert.equal(r.permitsOccasionDownload,false);
    assert.equal(f.calls()-before,1);assert.equal(f.count(),1);
    assert.deepEqual(f.target.raw.prepare(SQL.sourceRead).get(f.source),legacyBefore);
    assert.deepEqual(f.old.raw.prepare(SQL.sourceRead).get(f.source),legacyBefore);
    assert.equal(f.target.raw.prepare(RESTORE_SQL.restoreOriginRead).get(f.source).installation_fingerprint,f.route.scope.installationKeyFingerprint);
    assert.equal((await f.ledger.readCommittedDecision(f.route.scope)).decisionSequence,1);
    assert.equal((await m.migrate('original-token')).status,'V3_MIGRATION_REFUSED');
    assert.equal(f.count(),1);
    assert.equal(f.old.raw.prepare("SELECT count(*) n FROM sqlite_master WHERE name='occasion_commerce_v1_mode'").get().n,0);
  }finally{f.close();}
});
test('reject wrong legacy identity, extra source, pin or lost acknowledgement without Google read or writes',async()=>{
  for(const tamper of [
    f=>f.old.raw.exec("UPDATE network_fixture_bridge_identity SET target_db='wrong'"),
    f=>f.old.raw.exec("UPDATE occasion_commerce_v1_sandbox_authority_pin SET ack_attempted=0"),
    f=>f.old.raw.exec("UPDATE occasion_commerce_v1_sources SET state='REVOKED'"),
    f=>f.old.raw.exec("UPDATE occasion_commerce_v1_decisions SET decision_sequence=2"),
    f=>f.old.raw.exec("INSERT INTO occasion_commerce_v1_sources VALUES('other','other','ACKNOWLEDGED',1)")
  ]){const f=await setup();try{tamper(f);const before=f.calls();assert.equal((await f.make().migrate('original-token')).status,'V3_MIGRATION_REFUSED');assert.equal(f.calls(),before);assert.equal(f.count(),0);}finally{f.close();}}
});
test('reject unknown token, wrong correlation, refund, forged observation and stale read',async()=>{
  for(const alter of [
    f=>({token:'different-token'}),
    f=>{f.setCorrelation('wrong');return {};},
    f=>{f.setState('REFUND');return {};},
    f=>({extra:{reader:{read:async()=>({state:'PURCHASED_ACKNOWLEDGED',evidence:{scope:f.route.scope,sourceId:f.source,state:'PURCHASED_ACKNOWLEDGED'}})}}}),
    f=>({extra:{reader:{read:async r=>{const read=await f.config.reader.read(r);f.setTime(161000);return read;}}}})
  ]){const f=await setup();try{const {token='original-token',extra}=alter(f);assert.equal((await f.make(extra).migrate(token)).status,'V3_MIGRATION_REFUSED');assert.equal(f.count(),0);}finally{f.close();}}
});
test('atomic guard refuses nonempty, wrong target identity or direct mode; no partial migration',async()=>{
  for(const alter of [
    f=>f.target.raw.exec("UPDATE network_fixture_bridge_identity SET target_db='wrong'"),
    f=>f.target.raw.exec("UPDATE occasion_commerce_v1_mode SET mode='DIRECT'"),
    f=>f.target.raw.exec("INSERT INTO occasion_commerce_v1_decisions VALUES('other','CONFIRMED_DENIED',1)"),
    f=>f.target.raw.exec("CREATE TRIGGER refuse_origin BEFORE INSERT ON occasion_commerce_restore_v1_origins BEGIN SELECT RAISE(ABORT,'refused'); END")
  ]){const f=await setup();try{alter(f);assert.equal((await f.make().migrate('original-token')).status,'V3_MIGRATION_REFUSED');assert.equal(f.count(),0);assert.equal(f.target.raw.prepare("SELECT count(*) n FROM sqlite_master WHERE name='occasion_commerce_v3_test_migration'").get().n,0);}finally{f.close();}}
});
test('requires separate reviewed quiesced legacy source and dedicated destination',async()=>{
  const f=await setup();try{
    assert.throws(()=>f.make({legacyQuiesced:false}));assert.throws(()=>f.make({targetDb:f.old}));
    assert.throws(()=>f.make({targetDbId:LEGACY_DB}));assert.throws(()=>f.make({expectedLegacyPin:'wrong'}));
  }finally{f.close();}
});
test('legacy state changing during fresh provider read refuses migration',async()=>{
  const f=await setup();try{
    const m=f.make({reader:{read:async request=>{
      const read=await f.config.reader.read(request);
      f.old.raw.exec("UPDATE occasion_commerce_v1_sources SET state='REVOKED'");
      return read;
    }}});
    assert.equal((await m.migrate('original-token')).status,'V3_MIGRATION_REFUSED');assert.equal(f.count(),0);
  }finally{f.close();}
});


// Exercise the exact new wire/worker/client boundary using RSA signed mock
// metadata tokens, the real verifier, and real SQLite atomic batches.
import {sign} from 'node:crypto';
import {createRestoreSeedClients,initializeRestoreSeedTarget} from './restore-seed-client.mjs';
import {createRestoreSeedWorker} from './restore-seed-worker.mjs';
import {ENDPOINT,canonicalBatch,audience,LEGACY_PATTERN,SEED_SQL} from './restore-seed-wire.mjs';
import {IDENTITY_SQL,identityInsert} from './d1-wire.mjs';
import {RUNTIME_EMAIL} from '../runtime-d1-fixture/wire.mjs';
const rsa=generateKeyPairSync('rsa',{modulusLength:2048});
const jwk={...rsa.publicKey.export({format:'jwk'}),kid:'mock',alg:'RS256',use:'sig'};
const stamp=Date.parse('2026-12-27T12:00:00Z');
function jwt(aud,sub=SUBJECT){
  const enc=x=>Buffer.from(JSON.stringify(x)).toString('base64url');
  const h=enc({alg:'RS256',kid:'mock',typ:'JWT'}),s=Math.floor(stamp/1000);
  const c=enc({iss:'https://accounts.google.com',aud,sub,azp:sub,iat:s,exp:s+1800});
  return h+'.'+c+'.'+sign('RSA-SHA256',Buffer.from(h+'.'+c),rsa.privateKey).toString('base64url');
}
function transport(f){
  f.target.raw.exec('DROP TABLE network_fixture_bridge_identity');
  for(const s of [...IDENTITY_SQL,identityInsert(NEW,SUBJECT)])f.target.raw.exec(s);
  const env={RESTORE_DB:f.target,LEGACY_READ_DB:f.old,TARGET_DB:NEW,RUNTIME_SUBJECT:SUBJECT};
  const worker=createRestoreSeedWorker({now:()=>stamp,fetchImpl:async url=>{
    assert.equal(url,'https://www.googleapis.com/oauth2/v3/certs');
    return Response.json({keys:[jwk]});
  }});
  const req=(raw,token)=>worker.fetch(new Request(ENDPOINT,{method:'POST',headers:{
    'Content-Type':'application/json',...(token?{Authorization:'Bearer '+token}:{})},body:raw}),env);
  const clients=createRestoreSeedClients({targetDb:NEW,now:()=>stamp,fetchImpl:async(url,opts)=>{
    if(url.includes('/default/email'))return new Response(RUNTIME_EMAIL,{headers:{'Metadata-Flavor':'Google'}});
    if(url.includes('/default/identity?'))return new Response(jwt(new URL(url).searchParams.get('audience')),{headers:{'Metadata-Flavor':'Google'}});
    assert.equal(url,ENDPOINT);return worker.fetch(new Request(url,opts),env);
  }});
  const raw=(kind,statements,extra={})=>canonicalBatch({version:2,targetDb:NEW,kind,nonce:'7'.repeat(64),at:stamp,statements,...extra});
  const count=()=>f.target.raw.prepare('SELECT batch_count FROM network_fixture_bridge_identity').get().batch_count;
  return {env,worker,clients,req,raw,count};
}
test('authenticated seed bridge migrates exact v3 source via genuine verifier and atomic D1-shaped batches',async()=>{
  const f=await setup();try{
    const t=transport(f);
    // Recreate the new target from an identity-only database.
    for(const name of ['occasion_commerce_restore_v1_challenges','occasion_commerce_restore_v1_bindings',
      'occasion_commerce_restore_v1_entitled_bindings','occasion_commerce_restore_v1_origins',
      'occasion_commerce_v1_decisions','occasion_commerce_v1_sources','occasion_commerce_v1_mode'])f.target.raw.exec('DROP TABLE '+name);
    await initializeRestoreSeedTarget(t.clients.targetDb);
    const m=f.make(t.clients);
    const result=await m.migrate('original-token');
    assert.equal(result.status,'V3_TEST_SOURCE_MIGRATED');
    assert.equal(result.grantsEntitlement,false);assert.equal(f.count(),1);
    const db=t.clients.targetDb;
    const rows=await db.batch([db.prepare(SQL.sourceRead).bind(f.source),db.prepare(RESTORE_SQL.restoreOriginRead).bind(f.source),
      db.prepare(SQL.decisionRead).bind(f.old.raw.prepare(SQL.sourceRead).get(f.source).scope_id)]);
    assert.equal(rows[0].results[0].ack_attempts,1);
    assert.equal(rows[1].results[0].installation_fingerprint,f.route.scope.installationKeyFingerprint);
    assert.equal(rows[2].results[0].decision_sequence,1);
    assert.equal((await m.migrate('original-token')).status,'V3_MIGRATION_REFUSED');
    assert.equal(f.count(),1);
    assert.equal(f.old.raw.prepare(SQL.sourceRead).get(f.source).state,'ACKNOWLEDGED');
    assert.equal(f.old.raw.prepare("SELECT count(*) n FROM sqlite_master WHERE name='occasion_commerce_v3_test_migration'").get().n,0);
  }finally{f.close();}
});
test('seed wire refuses cross-primary statements, direct mode, arbitrary SQL and mismatched source binds',async()=>{
  const f=await setup();try{
    const t=transport(f),{legacyDb,targetDb}=t.clients;
    assert.throws(()=>t.raw('TARGET',LEGACY_PATTERN.map(id=>({id,values:[]}))));
    await assert.rejects(legacyDb.batch([legacyDb.prepare(SQL.sourceReserve).bind(f.source,'1'.repeat(64))]));
    await assert.rejects(targetDb.batch([targetDb.prepare(RESTORE_SQL.entitledBindingWrite).bind()]));
    await assert.rejects(targetDb.batch([targetDb.prepare('DROP TABLE occasion_commerce_v1_sources').bind()]));
    await assert.rejects(targetDb.batch([legacyDb.prepare(SQL.ledgerModeRead).bind()]));
    assert.throws(()=>t.raw('TARGET',[{id:'sourceRead',values:[f.source]},{id:'restoreOriginRead',values:['1'.repeat(64)]},{id:'decisionRead',values:['2'.repeat(64)]}]));
    assert.throws(()=>t.raw('TARGET',[{id:'ledgerModeRead',values:[]}],{targetDb:LEGACY_DB}));
    assert.equal(t.count(),0);
  }finally{f.close();}
});
test('seed worker pins the request audience, refuses anonymous/wrong subject/stale requests and replay',async()=>{
  const f=await setup();try{
    const t=transport(f),raw=t.raw('LEGACY_READ',LEGACY_PATTERN.map(id=>({id,values:[]})));
    assert.equal((await t.req(raw)).status,401);
    assert.equal((await t.req(raw,jwt('wrong'))).status,401);
    const aud=await audience(raw);
    assert.equal((await t.req(raw,jwt(aud,'123456789012345678901'))).status,401);
    const stale=t.raw('LEGACY_READ',LEGACY_PATTERN.map(id=>({id,values:[]})),{at:stamp-61000});
    assert.equal((await t.req(stale,jwt(await audience(stale)))).status,400);
    assert.equal(t.count(),0);
    const token=jwt(aud),response=await t.req(raw,token);
    assert.equal(response.status,200);assert.equal((await response.json()).rows[2].results.length,1);
    assert.equal(t.count(),1);
    assert.equal((await t.req(raw,token)).status,503);
    assert.equal(t.count(),1);
  }finally{f.close();}
});
test('seed worker fails closed on a wrong target identity, wrong legacy identity, multiple rows and atomic import failure',async()=>{
  for(const change of [
    f=>f.target.raw.exec("UPDATE network_fixture_bridge_identity SET target_db='wrong'"),
    f=>f.old.raw.exec("UPDATE network_fixture_bridge_identity SET target_db='wrong'"),
    f=>f.old.raw.exec("INSERT INTO occasion_commerce_v1_sources VALUES('"+'1'.repeat(64)+"','"+'2'.repeat(64)+"','ACKNOWLEDGED',1)"),
    f=>f.target.raw.exec("CREATE TRIGGER refuse_origin BEFORE INSERT ON occasion_commerce_restore_v1_origins BEGIN SELECT RAISE(ABORT,'refused'); END")
  ]){const f=await setup();try{
    const t=transport(f);change(f);
    assert.equal((await f.make(t.clients).migrate('original-token')).status,'V3_MIGRATION_REFUSED');
    assert.equal(f.count(),0);
    assert.equal(f.target.raw.prepare("SELECT count(*) n FROM sqlite_master WHERE name='occasion_commerce_v3_test_migration'").get().n,0);
  }finally{f.close();}}
});

test('seed schema initialization rolls back for a DIRECT or unpinned nonempty target',async()=>{
  for(const direct of [true,false]){const f=await setup();try{
    const t=transport(f);
    f.target.raw.exec('DROP TABLE occasion_commerce_restore_v1_challenges');
    if(direct)f.target.raw.exec("UPDATE occasion_commerce_v1_mode SET mode='DIRECT'");
    else f.target.raw.exec("DELETE FROM occasion_commerce_v1_mode; INSERT INTO occasion_commerce_v1_decisions VALUES('other','CONFIRMED_DENIED',1)");
    await assert.rejects(initializeRestoreSeedTarget(t.clients.targetDb));
    assert.equal(t.count(),0);
    assert.equal(f.target.raw.prepare("SELECT count(*) n FROM sqlite_master WHERE name='occasion_commerce_restore_v1_challenges'").get().n,0);
  }finally{f.close();}}
});
