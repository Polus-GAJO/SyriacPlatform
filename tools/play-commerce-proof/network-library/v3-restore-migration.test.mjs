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
  const originalKey=generateKeyPairSync('ec',{namedCurve:'prime256v1'});
  const originalInstallationSpki=originalKey.publicKey.export({type:'spki',format:'der'}).toString('hex');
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
  return {old,target,ledger,route,originalKey,source:pending.sourceId,config,make:extra=>createV3RestoreMigration({...config,...extra}),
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

// Post-migration RPC, native Integrity decode adapter, signed HTTP result and
// private archive grant exercised together without real Play or Cloudflare.
import {createHash,verify} from 'node:crypto';
import {createRestoreRuntimeClient} from './restore-runtime-client.mjs';
import {createRestoreRuntimeWorker} from './restore-runtime-worker.mjs';
import {ENDPOINT as RUNTIME_ENDPOINT,canonicalBatch as runtimeBatch,audience as runtimeAudience} from './restore-runtime-wire.mjs';
import {composeRestoredSandbox,createRestoreRuntimeHttpServer,validateReviewedCertificateSet} from './restore-runtime-host.mjs';
import {createSandboxRestoreIntegrityAdmission} from './restore-integrity-google.mjs';
import {createFixtureAdmission,restrictPlayFetch} from './server.mjs';
import {restoreRequestInput} from '../../../services/occasion-commerce/purchase-restore.mjs';
import {restoreIntegrityRequestHash} from '../../../services/occasion-commerce/play-integrity-admission.mjs';
import {downloadRequestInput} from '../../../services/occasion-commerce/paid-download.mjs';
import {scopeId} from '../../../services/occasion-commerce/scope.mjs';
import {HOST} from './d1-wire.mjs';
import {once} from 'node:events';
import {request as httpRequest} from 'node:http';
const sha=v=>createHash('sha256').update(v).digest('hex');
const cert='8c69246d1cfe1bc8e1cc8178acacd5488e748db29be8bf7d4fad3d04b33a070f';
function runtimeTransport(f){
  const env={RESTORE_DB:f.target,TARGET_DB:NEW,RUNTIME_SUBJECT:SUBJECT};
  const worker=createRestoreRuntimeWorker({now:()=>stamp,fetchImpl:async url=>{
    assert.equal(url,'https://www.googleapis.com/oauth2/v3/certs');return Response.json({keys:[jwk]});
  }});
  const post=(raw,token)=>worker.fetch(new Request(RUNTIME_ENDPOINT,{method:'POST',headers:{'Content-Type':'application/json',
    ...(token?{Authorization:'Bearer '+token}:{})},body:raw}),env);
  const client=createRestoreRuntimeClient({targetDb:NEW,now:()=>stamp,fetchImpl:async(url,opts)=>{
    if(url.includes('/default/email'))return new Response(RUNTIME_EMAIL,{headers:{'Metadata-Flavor':'Google'}});
    if(url.includes('/default/identity?'))return new Response(jwt(new URL(url).searchParams.get('audience')),{headers:{'Metadata-Flavor':'Google'}});
    assert.equal(url,RUNTIME_ENDPOINT);return worker.fetch(new Request(url,opts),env);
  }});
  return {client,post,env};
}
function signedCatalog(){
  const key=generateKeyPairSync('ec',{namedCurve:'prime256v1'});
  const cat={schemaVersion:1,channel:'SANDBOX',catalogSequence:1,entries:[990011,990012].map((id,i)=>({
    revision:{packageId:'org.syriacplatform.sandbox.library.'+id,occasionId:id,contentVersion:'sha256:'+String(i+1).repeat(64)},
    entitlementId:'sandbox-library-'+id,title:(i?'Paid':'Free')+' network test rite',displayOrder:id,releaseNumber:1,
    artifact:{format:'ZIP',archiveSha256:'sha256:'+String(i+3).repeat(64),downloadSizeBytes:100,installedSizeBytes:200},
    compatibility:{targetSchemaVersion:'1.0',minimumCoreVersion:'1.0.0'},accessType:i?'PAID':'FREE',availability:'AVAILABLE',
    ...(i?{androidProductId:binding.productId}:{})}))};
  const payload=Buffer.from(JSON.stringify(cat)),publisherKeyId='mock-publisher';
  const signature=sign('sha256',Buffer.concat([Buffer.from('SyriacPlatform/Occasions/RemoteCatalog/v1\nSANDBOX\n'+publisherKeyId+'\n'),payload]),key.privateKey);
  return {cat,catalog:{payload,payloadSha256:sha(payload),publisherKeyId,signature,
    publisherSpki:key.publicKey.export({type:'spki',format:'der'}).toString('hex')}};
}
test('runtime ignores every pre-seed or wrong-mode request; cannot migrate, acknowledge or create a source',async()=>{
  const f=await setup();try{
    const seed=transport(f),rt=runtimeTransport(f),q=(sql,...p)=>rt.client.prepare(sql).bind(...p);
    await assert.rejects(rt.client.batch([q(SQL.ledgerModeRead)]));assert.equal(seed.count(),0);
    assert.equal((await f.make(seed.clients).migrate('original-token')).status,'V3_TEST_SOURCE_MIGRATED');
    await assert.rejects(rt.client.batch([q(V3_MIGRATION_SQL.markerSchema)]));
    await assert.rejects(rt.client.batch([q(SQL.sourceReserve,f.source,f.route.scope.installationKeyFingerprint.slice(7))]));
    const id=scopeId(f.route.scope),fake='9'.repeat(64);
    await assert.rejects(rt.client.batch([q(SQL.sourceRead,f.source),q(SQL.sourceWrite,f.source,id,'ACKNOWLEDGED','ACKNOWLEDGED',f.source,id),
      q(RESTORE_SQL.unifiedDecisionWrite,f.source,id,'ACKNOWLEDGED'),q(SQL.sourceRead,f.source),q(SQL.decisionRead,id)]));
    const rows=await rt.client.batch([q(SQL.sourceRead,fake),q(SQL.sourceWrite,fake,id,'REVOKED','REVOKED',fake,id),
      q(RESTORE_SQL.unifiedDecisionWrite,fake,id,'REVOKED'),q(SQL.sourceRead,fake),q(SQL.decisionRead,id)]);
    assert.equal(rows[1].meta.changes,0);assert.equal(rows[3].results.length,0);assert.equal(f.count(),1);
    const raw=runtimeBatch({version:3,targetDb:NEW,nonce:'6'.repeat(64),at:stamp,statements:[{id:'ledgerModeRead',values:[]}]});
    assert.equal((await rt.post(raw)).status,401);
    const token=jwt(await runtimeAudience(raw));assert.equal((await rt.post(raw,token)).status,200);
    assert.equal((await rt.post(raw,token)).status,503);
    rt.env.LEGACY_READ_DB=f.old;assert.equal((await rt.post(raw,token)).status,400);delete rt.env.LEGACY_READ_DB;
    f.target.raw.exec("UPDATE occasion_commerce_v1_mode SET mode='DIRECT'");
    await assert.rejects(rt.client.batch([q(SQL.ledgerModeRead)]));
  }finally{f.close();}
});
test('migrated source restores a new installation through authenticated RPC and native decode, then permits exact download; refund revokes',async()=>{
  const f=await setup();try{
    const seed=transport(f);
    assert.equal((await f.make(seed.clients).migrate('original-token')).status,'V3_TEST_SOURCE_MIGRATED');
    const rt=runtimeTransport(f),{cat,catalog}=signedCatalog(),authority=generateKeyPairSync('ec',{namedCurve:'prime256v1'}),
      device=generateKeyPairSync('ec',{namedCurve:'prime256v1'}),publicKeySpki=device.publicKey.export({type:'spki',format:'der'}).toString('hex'),
      fingerprint=keyInfo(publicKeySpki).fingerprint,nonce=()=>sha('nonce-'+ ++serial);
    let serial=0,playCalls=0,integrityCalls=0,refund=false,verdict;
    const resolver=createGooglePlayOccasionResolver({channel:'SANDBOX',storeAppId:APP,acceptedCatalog:cat,retainedBindings:[binding]});
    const scope=resolver.resolve({occasionId:'990012',installationKeyFingerprint:fingerprint,operation:'RECHECK'}).scope;
    const integrity=createSandboxRestoreIntegrityAdmission({certificateSha256Hex:validateReviewedCertificateSet([cert]),
      getRuntimeToken:async()=>'mock-runtime',now:()=>stamp,fetchImpl:async(url,opts)=>{
        assert.equal(opts.method,'POST');
        if(url.endsWith(':generateAccessToken')){
          assert.deepEqual(JSON.parse(opts.body).scope,['https://www.googleapis.com/auth/playintegrity']);
          return Response.json({accessToken:'mock-integrity-access'});
        }
        assert(url.endsWith(':decodeIntegrityToken'));assert.equal(opts.headers.Authorization,'Bearer mock-integrity-access');
        integrityCalls++;return Response.json(verdict);
      }});
    const playFetch=restrictPlayFetch({ackUntil:0,now:()=>stamp,fetchImpl:async(url,opts)=>{
      playCalls++;assert.equal(opts.method,'GET');assert(url.endsWith('/tokens/original-token'));
      return Response.json({testPurchaseContext:{fopType:'TEST'},obfuscatedExternalAccountId:f.route.correlation,
        purchaseStateContext:{purchaseState:'PURCHASED'},purchaseCompletionTime:'2026-12-26T10:00:00Z',
        acknowledgementState:'ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED',productLineItem:[{productId:binding.productId,
          productOfferDetails:{purchaseOptionId:binding.purchaseOptionId,quantity:1,refundableQuantity:refund?0:1,
            consumptionState:'CONSUMPTION_STATE_YET_TO_BE_CONSUMED'}}]});
    }});
    const handler=await composeRestoredSandbox({db:rt.client,catalog,keyId:'test-decision',privateKey:authority.privateKey,
      sourceKey:Buffer.alloc(32,8),r2:{accountId:'a'.repeat(32),bucket:'syriacplatform-sandbox',accessKeyId:'b'.repeat(32),secretAccessKey:'c'.repeat(64)},
      getAccessToken:async()=>'mock-play',playFetch,integrity,admit:createFixtureAdmission({now:()=>stamp}),now:()=>stamp});
    const send=async(path,body)=>{const r=await handler(new Request('https://'+HOST+path,{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(body)}));
      return {status:r.status,body:await r.json()};};
    assert.equal((await send('/v1/purchase/challenge',{})).status,404);
    const token='original-token',tokenHash=sha(token);
    const entry=cat.entries[1],target={channel:'SANDBOX',catalogSequence:'1',revision:{...entry.revision,occasionId:'990012'},
      entitlementId:entry.entitlementId,releaseNumber:'1',archiveSha256:entry.artifact.archiveSha256};
    async function download(){
      const requestNonce=nonce(),c=await send('/v1/download/challenge',{target,publicKeySpki,requestNonce,tokenHash});
      assert.equal(c.status,200);
      return send('/v1/download/grant',{target,publicKeySpki,requestNonce,token,challenge:c.body.challenge,
        signature:sign('sha256',downloadRequestInput(scope,target,c.body.challenge,requestNonce,tokenHash),device.privateKey).toString('hex')});
    }
    assert.equal((await download()).status,403);assert.equal(playCalls,0);
    async function restore(licensed=true){
      const requestNonce=nonce(),c=await send('/v1/restore/challenge',{occasionId:'990012',publicKeySpki,requestNonce,tokenHash});
      assert.equal(c.status,200);
      const b={scope,operation:'RESTORE',challenge:c.body.challenge,requestNonce,tokenHash};
      verdict={tokenPayloadExternal:{requestDetails:{requestPackageName:APP,requestHash:restoreIntegrityRequestHash(b),timestampMillis:String(stamp)},
        appIntegrity:{packageName:APP,appRecognitionVerdict:'PLAY_RECOGNIZED',versionCode:'4',certificateSha256Digest:[Buffer.from(cert,'hex').toString('base64url')]},
        accountDetails:{appLicensingVerdict:licensed?'LICENSED':'UNLICENSED'},deviceIntegrity:{deviceRecognitionVerdict:['MEETS_DEVICE_INTEGRITY']}}};
      const req={occasionId:'990012',publicKeySpki,requestNonce,challenge:c.body.challenge,token,integrityToken:'mock-integrity-token',
        signature:sign('sha256',restoreRequestInput(b),device.privateKey).toString('hex')};
      const reply=await send('/v1/restore/submit',req);
      assert.equal((await send('/v1/restore/submit',req)).body.status,'NO_DECISION');
      return {reply,requestNonce};
    }
    assert.equal((await restore(false)).reply.body.status,'NO_DECISION');assert.equal(playCalls,0);
    const {reply,requestNonce}=await restore();
    assert.equal(reply.body.status,'SIGNED_DECISION');assert.equal(playCalls,1);assert.equal(integrityCalls,2);
    const d=reply.body.signedDecision,payload=Buffer.from(d.payload,'hex');
    assert(verify('sha256',Buffer.concat([Buffer.from('SyriacPlatform/Occasions/EntitlementDecision/v1\nSANDBOX\ntest-decision\n'),payload]),
      authority.publicKey,Buffer.from(d.signature,'hex')));
    assert(payload.toString().endsWith('1\nCONFIRMED_OWNED\n'+requestNonce));assert(payload.toString().includes(fingerprint));
    const grant=await download();assert.equal(grant.body.status,'DOWNLOAD_GRANTED');
    assert.equal(new URL(grant.body.grant.url).pathname,'/syriacplatform-sandbox/occasion-990012-'+target.archiveSha256.slice(7)+'.zip');
    refund=true;const denied=await restore();
    assert(Buffer.from(denied.reply.body.signedDecision.payload,'hex').toString().endsWith('2\nCONFIRMED_DENIED\n'+denied.requestNonce));
    assert.equal((await download()).status,403);assert.equal(f.count(),1);
    assert.equal(f.target.raw.prepare(SQL.sourceRead).get(f.source).ack_attempts,1);
    assert.equal(f.target.raw.prepare(SQL.sourceRead).get(f.source).state,'REVOKED');
    assert.equal(f.old.raw.prepare(SQL.sourceRead).get(f.source).state,'ACKNOWLEDGED');
  }finally{f.close();}
});
test('runtime ingress accepts bounded large Integrity submission only on restore route',async()=>{
  const seen=[],server=createRestoreRuntimeHttpServer(async request=>{
    seen.push(await request.text());return Response.json({status:'NO_DECISION',signedDecision:null});
  });
  server.listen(0,'127.0.0.1');await once(server,'listening');
  const call=(path,body)=>new Promise((resolve,reject)=>{
    const r=httpRequest({host:'127.0.0.1',port:server.address().port,path,method:'POST',
      headers:{Host:HOST,'Content-Type':'application/json','Content-Length':Buffer.byteLength(body)}},res=>{
      res.resume();res.on('end',()=>resolve(res.statusCode));
    });r.on('error',reject);r.end(body);
  });
  try{
    const body=JSON.stringify({integrityToken:'a'.repeat(16000)});
    assert.equal(await call('/v1/restore/submit',body),200);
    assert.equal(await call('/v1/download/grant',body),400);
    assert.equal(await call('/v1/purchase/reconcile','{}'),400);
    assert.equal(seen.length,1);
    assert.throws(()=>validateReviewedCertificateSet(['0'.repeat(64)]));assert.throws(()=>validateReviewedCertificateSet([cert,cert]));
  }finally{await new Promise(r=>server.close(r));}
});

import {createRestoreMigrationGate,migrationRequestInput} from './restore-migration-gate.mjs';
import {createMigrationHttpBoundary} from './restore-migration-host.mjs';
test('original installation proves possession through migration HTTPS boundary; only one fresh seed and no token leakage',async()=>{
  const f=await setup();try{
    const seed=transport(f),publicKeySpki=f.config.originalInstallationSpki,token='original-token',tokenHash=sha(token);
    const gate=createRestoreMigrationGate({targetDb:seed.clients.targetDb,originalInstallationSpki:publicKeySpki,
      migration:f.make(seed.clients),now:()=>Math.floor(stamp/1000)});
    await gate.initialize();
    const handler=createMigrationHttpBoundary({gate,admit:createFixtureAdmission({now:()=>stamp})});
    const send=async(path,body)=>{const r=await handler(new Request('https://'+HOST+path,{method:'POST',
      headers:{'Content-Type':'application/json'},body:JSON.stringify(body)}));return {status:r.status,body:await r.json()};};
    const requestNonce=sha('migration-test-nonce'),other=generateKeyPairSync('ec',{namedCurve:'prime256v1'});
    const issue={publicKeySpki,requestNonce,tokenHash};
    assert.equal((await send('/v1/migration/challenge',{...issue,publicKeySpki:other.publicKey.export({type:'spki',format:'der'}).toString('hex')})).status,403);
    assert.equal((await send('/v1/restore/challenge',issue)).status,404);
    const r=await send('/v1/migration/challenge',issue);assert.equal(r.status,200);
    const challenge=r.body.challenge,proof=migrationRequestInput(publicKeySpki,challenge,requestNonce,tokenHash);
    const request={publicKeySpki,requestNonce,challenge,token,signature:sign('sha256',proof,f.originalKey.privateKey).toString('hex')};
    const before=f.calls();
    assert.equal((await send('/v1/migration/submit',{...request,signature:sign('sha256',proof,other.privateKey).toString('hex')})).body.status,'V3_MIGRATION_REFUSED');
    assert.equal((await send('/v1/migration/submit',{...request,token:'different-token'})).body.status,'V3_MIGRATION_REFUSED');
    assert.equal(f.calls(),before);
    const ok=await send('/v1/migration/submit',request);
    assert.deepEqual(ok.body,{status:'V3_TEST_SOURCE_MIGRATED',grantsEntitlement:false,permitsAcknowledgement:false,permitsOccasionDownload:false});
    assert.equal(f.calls(),before+1);assert.equal(f.count(),1);
    assert.equal((await send('/v1/migration/submit',request)).body.status,'V3_MIGRATION_REFUSED');
    assert.equal((await send('/v1/migration/challenge',issue)).status,403);
    assert.equal(f.calls(),before+1);assert.equal(f.old.raw.prepare(SQL.sourceRead).get(f.source).state,'ACKNOWLEDGED');
  }finally{f.close();}
});

import {readRestorePhaseConfig} from './restore-phase-server.mjs';
test('separate phase entrypoint has no default or acknowledgement window and cannot mix migration and runtime trust configuration',()=>{
  const f={RESTORE_TARGET_DB:NEW,RESTORE_TEST_PHASE:'MIGRATION',RESTORE_LEGACY_QUIESCED:'OPERATOR_VERIFIED_OLD_PRIMARY_QUIESCED',
    RESTORE_ORIGINAL_SPKI:generateKeyPairSync('ec',{namedCurve:'prime256v1'}).publicKey.export({type:'spki',format:'der'}).toString('hex')};
  assert.equal(readRestorePhaseConfig(f).options.legacyQuiesced,true);
  assert.throws(()=>readRestorePhaseConfig({...f,NETWORK_ACK_UNTIL:'1'}));
  assert.throws(()=>readRestorePhaseConfig({...f,RESTORE_TARGET_DB:LEGACY_DB}));
  assert.throws(()=>readRestorePhaseConfig({...f,RESTORE_LEGACY_QUIESCED:undefined}));
  assert.throws(()=>readRestorePhaseConfig({...f,RESTORE_REVIEWED_CERTIFICATE_SET:'[]'}));
  assert.throws(()=>readRestorePhaseConfig({RESTORE_TARGET_DB:NEW}));
  const runtime={RESTORE_TEST_PHASE:'RUNTIME',RESTORE_TARGET_DB:NEW,RESTORE_REVIEWED_CERTIFICATE_SET:JSON.stringify([cert])};
  assert.deepEqual(readRestorePhaseConfig(runtime).options.reviewedCertificateSet,[cert]);
  assert.throws(()=>readRestorePhaseConfig({...runtime,RESTORE_ORIGINAL_SPKI:f.RESTORE_ORIGINAL_SPKI}));
});
