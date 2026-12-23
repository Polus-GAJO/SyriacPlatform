// Durable per-installation non-consumable receipt/aggregate for the new service.
// Use a separately provisioned channel-specific D1 binding on its primary;
// no existing synthetic/fixture table is reused. No external HTTP/ack/grant.
// Only in-process observations branded by the scoped provider reader enter here.
import {canonicalScope,scopeId,channels} from './scope.mjs';
import {isVerifiedGoogleObservation} from './google-play-read.mjs';

export const schema=Object.freeze([
  `CREATE TABLE IF NOT EXISTS occasion_commerce_v1_sources (
    source_id TEXT PRIMARY KEY, scope_id TEXT NOT NULL,
    state TEXT NOT NULL CHECK(state IN ('UNACKNOWLEDGED','ACKNOWLEDGED','REVOKED')),
    ack_attempts INTEGER NOT NULL DEFAULT 0 CHECK(ack_attempts IN (0,1))
  ) STRICT`,
  `CREATE INDEX IF NOT EXISTS occasion_commerce_v1_scope ON occasion_commerce_v1_sources(scope_id,state)`,
  `CREATE TABLE IF NOT EXISTS occasion_commerce_v1_decisions (
    scope_id TEXT PRIMARY KEY,
    verdict TEXT NOT NULL CHECK(verdict IN ('CONFIRMED_OWNED','CONFIRMED_DENIED')),
    decision_sequence INTEGER NOT NULL CHECK(decision_sequence BETWEEN 1 AND 9007199254740991)
  ) STRICT`
]);
const sourceRead='SELECT source_id,scope_id,state,ack_attempts FROM occasion_commerce_v1_sources WHERE source_id=?';
const decisionRead='SELECT scope_id,verdict,decision_sequence FROM occasion_commerce_v1_decisions WHERE scope_id=?';
// Terminal revocation wins, even if an older request arrives later. A stale
// unacknowledged read cannot downgrade a confirmed acknowledgement. Initial
// already-acknowledged tokens are refused unless the durable receipt exists.
const sourceWrite=`INSERT INTO occasion_commerce_v1_sources(source_id,scope_id,state)
  SELECT ?,?,? WHERE ?<>'ACKNOWLEDGED' OR EXISTS(
    SELECT 1 FROM occasion_commerce_v1_sources WHERE source_id=? AND scope_id=? AND state='UNACKNOWLEDGED')
  ON CONFLICT(source_id) DO UPDATE SET state=excluded.state
  WHERE occasion_commerce_v1_sources.scope_id=excluded.scope_id
    AND (excluded.state='REVOKED' OR
      (occasion_commerce_v1_sources.state='UNACKNOWLEDGED' AND excluded.state='ACKNOWLEDGED'))`;
// Aggregate only committed/acknowledged sources; an unfinished receipt is
// durable enough to reserve the acknowledgement, not to grant a download.
// One cancelled/refunded source cannot revoke another valid source.
const decisionWrite=`INSERT INTO occasion_commerce_v1_decisions(scope_id,verdict,decision_sequence)
  SELECT ?, CASE WHEN EXISTS(SELECT 1 FROM occasion_commerce_v1_sources WHERE scope_id=? AND state='ACKNOWLEDGED')
    THEN 'CONFIRMED_OWNED' ELSE 'CONFIRMED_DENIED' END,1
  WHERE EXISTS(SELECT 1 FROM occasion_commerce_v1_sources WHERE source_id=? AND scope_id=? AND state=?)
    AND EXISTS(SELECT 1 FROM occasion_commerce_v1_sources WHERE scope_id=? AND state IN ('ACKNOWLEDGED','REVOKED'))
  ON CONFLICT(scope_id) DO UPDATE SET verdict=excluded.verdict,decision_sequence=occasion_commerce_v1_decisions.decision_sequence+1
  WHERE occasion_commerce_v1_decisions.verdict<>excluded.verdict`;
const stateOf=v=>({PURCHASED_UNACKNOWLEDGED:'UNACKNOWLEDGED',PURCHASED_ACKNOWLEDGED:'ACKNOWLEDGED',
  CANCELLED:'REVOKED',REFUNDED:'REVOKED'})[v];
const checkedRows=r=>{if(r?.success!==true||!Array.isArray(r.results))throw Error('Ledger response invalid');return r.results;};
function one(r){const rows=checkedRows(r);if(rows.length>1)throw Error('Ledger row invalid');return rows[0];}
function toDecision(row,scope,id) {
  if(!row)return null;
  if(row.scope_id!==id||!['CONFIRMED_OWNED','CONFIRMED_DENIED'].includes(row.verdict)||
    !Number.isSafeInteger(row.decision_sequence)||row.decision_sequence<=0)throw Error('Invalid committed aggregate');
  return Object.freeze({scope,decisionSequence:row.decision_sequence,check:row.verdict});
}
const refusal=status=>Object.freeze({status,decision:null});
export function createOccasionLedger({db,channel}) {
  if(!channels.includes(channel)||typeof db?.prepare!=='function'||typeof db?.batch!=='function')throw Error('Ledger configuration invalid');
  const q=(sql,...p)=>db.prepare(sql).bind(...p);
  const scoped=value=>{const scope=canonicalScope(value,channel);return {scope,id:scopeId(scope)};};
  function accepted(e) {
    if(!isVerifiedGoogleObservation(e)||e.scope.channel!==channel)throw Error('Unverified provider observation');
    return scoped(e.scope);
  }
  return Object.freeze({
    async initialize(){const r=await db.batch(schema.map(sql=>q(sql)));if(r.length!==schema.length)throw Error('Ledger schema invalid');r.forEach(checkedRows);},
    async record(evidence) {
      try {
        const {scope,id}=accepted(evidence), source=evidence.sourceId, state=stateOf(evidence.state);
        if(!state)return refusal('INDETERMINATE');
        const rows=await db.batch([q(sourceRead,source),q(sourceWrite,source,id,state,state,source,id),
          q(decisionWrite,id,id,source,id,state,id),q(sourceRead,source),q(decisionRead,id)]);
        if(rows.length!==5)throw Error('Ledger batch invalid');
        const prior=one(rows[0]),after=one(rows[3]);checkedRows(rows[1]);checkedRows(rows[2]);
        if(prior&&prior.scope_id!==id)return refusal('SOURCE_BINDING_REFUSED');
        if(!after)return refusal('UNBOUND_ACKNOWLEDGED');
        if(after.scope_id!==id||after.source_id!==source)throw Error('Ledger postcondition invalid');
        if(after.state!==state)return refusal(after.state==='REVOKED'?'SOURCE_REVOKED':'STALE_OBSERVATION');
        return Object.freeze({status:'RECEIPT_COMMITTED',decision:toDecision(one(rows[4]),scope,id)});
      } catch {return refusal('LEDGER_REFUSED_OR_UNAVAILABLE');}
    },
    // Only after a fresh authoritative unacknowledged read AND the durable
    // receipt. One reservation, not proof that the external call ran. If its
    // outcome is ambiguous, reconcile provider state; never blindly repeat.
    async reserveAcknowledgement(evidence) {
      try {
        const {id}=accepted(evidence);
        if(evidence.state!=='PURCHASED_UNACKNOWLEDGED')return false;
        const rows=await db.batch([q(`UPDATE occasion_commerce_v1_sources SET ack_attempts=1
          WHERE source_id=? AND scope_id=? AND state='UNACKNOWLEDGED' AND ack_attempts=0`,evidence.sourceId,id)]);
        if(rows.length!==1)throw Error('Ledger batch invalid');checkedRows(rows[0]);
        return rows[0].meta?.changes===1;
      }catch{return false;}
    },
    // Read the particular source AND aggregate on the primary in one batch.
    // An owned aggregate for a different source is insufficient for a grant.
    async readDownloadDecision(evidence) {
      const {scope,id}=accepted(evidence);
      if(evidence.state!=='PURCHASED_ACKNOWLEDGED')return null;
      const rows=await db.batch([q(sourceRead,evidence.sourceId),q(decisionRead,id)]);
      if(rows.length!==2)throw Error('Ledger batch invalid');
      const source=one(rows[0]),decision=toDecision(one(rows[1]),scope,id);
      return source?.source_id===evidence.sourceId&&source.scope_id===id&&source.state==='ACKNOWLEDGED'&&
        decision?.check==='CONFIRMED_OWNED'?decision:null;
    },
    // Server signing adapter, not a public grant endpoint. On uncertain
    // provider refresh the orchestrator must retain the previous local
    // decision without sending a new positive signed response/download.
    async readCommittedDecision(value) {
      const {scope,id}=scoped(value),rows=await db.batch([q(decisionRead,id)]);
      if(rows.length!==1)throw Error('Ledger batch invalid');
      return toDecision(one(rows[0]),scope,id);
    }
  });
}
