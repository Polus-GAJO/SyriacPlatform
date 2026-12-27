import {SQL,RESTORE_SQL} from './commerce-sql.mjs';
// Durable per-installation non-consumable receipt/aggregate for the new service.
// Use a separately provisioned channel-specific D1 binding on its primary;
// no existing synthetic/fixture table is reused. No external HTTP/ack/grant.
// Only in-process observations branded by the scoped provider reader enter here.
import {canonicalScope,scopeId,channels} from './scope.mjs';
import {isVerifiedGoogleObservation} from './google-play-read.mjs';

export const schema=Object.freeze([SQL.sourcesSchema,SQL.sourcesIndex,SQL.decisionsSchema]);
const sourceRead=SQL.sourceRead;
const decisionRead=SQL.decisionRead;
// Terminal revocation wins, even if an older request arrives later. A stale
// unacknowledged read cannot downgrade a confirmed acknowledgement. Initial
// already-acknowledged tokens are refused unless the durable receipt exists.
const sourceWrite=SQL.sourceWrite;
// Aggregate only committed/acknowledged sources; an unfinished receipt is
// durable enough to reserve the acknowledgement, not to grant a download.
// One cancelled/refunded source cannot revoke another valid source.
const decisionWrite=SQL.decisionWrite;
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
export function createOccasionLedger({db,channel,enableRestoreOrigins=false}) {
  if(!channels.includes(channel)||typeof enableRestoreOrigins!=='boolean'||(enableRestoreOrigins&&channel!=='SANDBOX')||typeof db?.prepare!=='function'||typeof db?.batch!=='function')throw Error('Ledger configuration invalid');
  const q=(sql,...p)=>db.prepare(sql).bind(...p);
  const activeSchema=enableRestoreOrigins?[...schema,RESTORE_SQL.restoreOriginSchema]:schema;
  const scoped=value=>{const scope=canonicalScope(value,channel);
    if(enableRestoreOrigins&&(scope.store!=='GOOGLE_PLAY'||scope.storeAppId!=='org.syriacplatform.sandbox.commerce'))
      throw Error('Wrong restore sandbox scope');
    return {scope,id:scopeId(scope)};};
  function accepted(e) {
    if(!isVerifiedGoogleObservation(e)||e.scope.channel!==channel)throw Error('Unverified provider observation');
    return scoped(e.scope);
  }
  return Object.freeze({
    async initialize(){const r=await db.batch(activeSchema.map(sql=>q(sql)));if(r.length!==activeSchema.length)throw Error('Ledger schema invalid');r.forEach(checkedRows);},
    async record(evidence) {
      try {
        const {scope,id}=accepted(evidence), source=evidence.sourceId, state=stateOf(evidence.state);
        if(!state)return refusal('INDETERMINATE');
        const rows=await db.batch([q(sourceRead,source),q(sourceWrite,source,id,state,state,source,id),
          q(decisionWrite,id,id,source,id,state,id),q(sourceRead,source),q(decisionRead,id),
          ...(enableRestoreOrigins&&state==='UNACKNOWLEDGED'?[q(RESTORE_SQL.restoreOriginWrite,scope.installationKeyFingerprint,source,id)]:[])]);
        if(rows.length!==(enableRestoreOrigins&&state==='UNACKNOWLEDGED'?6:5))throw Error('Ledger batch invalid');
        const prior=one(rows[0]),after=one(rows[3]);checkedRows(rows[1]);checkedRows(rows[2]);
        if(rows.length===6)checkedRows(rows[5]);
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
        const rows=await db.batch([q(SQL.sourceReserve,evidence.sourceId,id)]);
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
