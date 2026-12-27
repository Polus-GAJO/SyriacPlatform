// Offline-tested, test-only transition of the one v3 acknowledged source.
// Not a route or a live D1 adapter. The old primary must be independently
// pinned and quiesced by the future operator before invoking this code.
import {keyInfo} from '../../../services/occasion-commerce/installation-request.mjs';
import {sameScope,scopeId,nonceValid} from '../../../services/occasion-commerce/scope.mjs';
import {isVerifiedGoogleObservation} from '../../../services/occasion-commerce/google-play-read.mjs';

export const LEGACY_DB='445d1ac4-8d31-4160-96bc-540cf79015b6';
const SUBJECT='105590479189381455548';
const APP='org.syriacplatform.sandbox.commerce';
const UUID=/^[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}$/;
const excluded=new Set([LEGACY_DB,'7db63f0e-98dc-4bdb-8182-13f99dc377ac',
  'c6a0aa82-8246-44ea-9c38-30f9dee53a3c','2083ca21-04db-4217-829c-f32769724817']);
const ok=()=>Object.freeze({status:'V3_TEST_SOURCE_MIGRATED',signedDecision:null,grantsEntitlement:false,
  permitsAcknowledgement:false,permitsOccasionDownload:false});
const refused=()=>Object.freeze({...ok(),status:'V3_MIGRATION_REFUSED'});
const check=v=>{if(!v)throw Error('V3 migration refused');};

// Separate, fixed allowlist. Never add these statements to the old Worker
// or ordinary commerce RPC. The SELECTs must run against the old primary in
// a single read-only batch. No token, order number or account is persisted.
export const V3_MIGRATION_SQL=Object.freeze({
  legacyIdentity:'SELECT target_db,runtime_subject FROM network_fixture_bridge_identity WHERE singleton=1',
  legacyPin:'SELECT config_hash,ack_attempted FROM occasion_commerce_v1_sandbox_authority_pin WHERE singleton=1',
  legacySources:'SELECT source_id,scope_id,state,ack_attempts FROM occasion_commerce_v1_sources LIMIT 2',
  legacyDecisions:'SELECT scope_id,verdict,decision_sequence FROM occasion_commerce_v1_decisions LIMIT 2',
  markerSchema:`CREATE TABLE IF NOT EXISTS occasion_commerce_v3_test_migration(
    singleton INTEGER PRIMARY KEY CHECK(singleton=1), admitted INTEGER NOT NULL CHECK(admitted=1)
  ) STRICT`,
  // CHECK failure, duplicate marker, or any subsequent INSERT failure aborts
  // the entire primary transaction. This is a one-shot seed, not upsert.
  markerInsert:`INSERT INTO occasion_commerce_v3_test_migration(singleton,admitted)
    VALUES(1,COALESCE((SELECT 1 WHERE
      EXISTS(SELECT 1 FROM network_fixture_bridge_identity WHERE singleton=1 AND target_db=? AND runtime_subject=?)
      AND EXISTS(SELECT 1 FROM occasion_commerce_v1_mode WHERE singleton=1 AND mode='RESTORED')
      AND NOT EXISTS(SELECT 1 FROM occasion_commerce_v1_sources)
      AND NOT EXISTS(SELECT 1 FROM occasion_commerce_v1_decisions)
      AND NOT EXISTS(SELECT 1 FROM occasion_commerce_restore_v1_origins)
      AND NOT EXISTS(SELECT 1 FROM occasion_commerce_restore_v1_entitled_bindings)
      AND NOT EXISTS(SELECT 1 FROM occasion_commerce_restore_v1_bindings)
      AND NOT EXISTS(SELECT 1 FROM occasion_commerce_restore_v1_challenges)
    ),0))`,
  sourceInsert:`INSERT INTO occasion_commerce_v1_sources(source_id,scope_id,state,ack_attempts)
    VALUES(?,?,'ACKNOWLEDGED',1)`,
  originInsert:`INSERT INTO occasion_commerce_restore_v1_origins(source_id,scope_id,installation_fingerprint)
    VALUES(?,?,?)`,
  decisionInsert:`INSERT INTO occasion_commerce_v1_decisions(scope_id,verdict,decision_sequence)
    VALUES(?,'CONFIRMED_OWNED',1)`
});
const SQL=V3_MIGRATION_SQL;
const q=(db,sql,...p)=>db.prepare(sql).bind(...p);
function one(r) {
  check(r?.success===true&&Array.isArray(r.results)&&r.results.length===1);
  return r.results[0];
}
function scopeFor(fingerprint){
  return Object.freeze({channel:'SANDBOX',store:'GOOGLE_PLAY',storeAppId:APP,
    productId:'fixture_library_990012',kind:'NON_CONSUMABLE',
    packageId:'org.syriacplatform.sandbox.library.990012',occasionId:'990012',
    entitlementId:'sandbox-library-990012',installationKeyFingerprint:fingerprint});
}
export function createV3RestoreMigration({legacyDb,targetDb,targetDbId,originalInstallationSpki,
    expectedLegacyPin,reader,legacyQuiesced=false,now=Date.now}){
  check(legacyDb!==targetDb&&typeof legacyDb?.prepare==='function'&&typeof legacyDb?.batch==='function'&&
    typeof targetDb?.prepare==='function'&&typeof targetDb?.batch==='function'&&
    typeof targetDbId==='string'&&UUID.test(targetDbId)&&!excluded.has(targetDbId)&&
    nonceValid(expectedLegacyPin)&&typeof reader?.read==='function'&&legacyQuiesced===true&&typeof now==='function');
  const original=scopeFor(keyInfo(originalInstallationSpki).fingerprint),id=scopeId(original);
  // expectedLegacyPin must be recomputed from the retained verified v3
  // authority config (including source-key digest) by the trusted host.
  async function snapshot(){
    const rows=await legacyDb.batch([SQL.legacyIdentity,SQL.legacyPin,SQL.legacySources,SQL.legacyDecisions].map(s=>q(legacyDb,s)));
    check(Array.isArray(rows)&&rows.length===4);
    const [identity,pin,source,decision]=rows.map(one);
    check(identity.target_db===LEGACY_DB&&identity.runtime_subject===SUBJECT&&
      pin.config_hash===expectedLegacyPin&&pin.ack_attempted===1&&nonceValid(source.source_id)&&
      source.scope_id===id&&source.state==='ACKNOWLEDGED'&&source.ack_attempts===1&&
      decision.scope_id===id&&decision.verdict==='CONFIRMED_OWNED'&&decision.decision_sequence===1);
    return source.source_id;
  }
  return Object.freeze({
    // The future caller MUST have authenticated the original installation
    // and its one-use request before passing the inventory token here. Never
    // expose this as a public migration endpoint or relax this to arbitrary IDs.
    async migrate(token){
      try{
        const start=now();check(Number.isSafeInteger(start)&&start>=0);
        const source=await snapshot();
        // A genuine, fresh, branded Google observation, evaluated against the
        // ORIGINAL install correlation and persistent source-key HMAC.
        const read=await reader.read({occasionId:original.occasionId,
          installationKeyFingerprint:original.installationKeyFingerprint,operation:'RECHECK',token});
        const e=read?.evidence;
        check(read?.state==='PURCHASED_ACKNOWLEDGED'&&isVerifiedGoogleObservation(e)&&
          e.state===read.state&&sameScope(e.scope,original)&&e.sourceId===source);
        check(await snapshot()===source);
        const end=now();check(Number.isSafeInteger(end)&&end>=start&&end-start<=60000);
        const rows=await targetDb.batch([
          q(targetDb,SQL.markerSchema),q(targetDb,SQL.markerInsert,targetDbId,SUBJECT),
          q(targetDb,SQL.sourceInsert,source,id),q(targetDb,SQL.originInsert,source,id,original.installationKeyFingerprint),
          q(targetDb,SQL.decisionInsert,id)]);
        check(Array.isArray(rows)&&rows.length===5&&rows.every(r=>r?.success===true&&Array.isArray(r.results))&&
          rows.slice(1).every(r=>r.meta?.changes===1));
        return ok();
      }catch{return refused();}
    }
  });
}
