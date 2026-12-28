import {SQL,RESTORE_SQL,PRODUCTION_LEDGER_SQL} from './commerce-sql.mjs';
// Durable per-installation non-consumable receipt/aggregate for the new service.
// Use a separately provisioned channel-specific D1 binding on its primary;
// no existing synthetic/fixture table is reused. No external HTTP/ack/grant.
// Only in-process observations branded by the scoped provider reader enter here.
import {canonicalScope,scopeId,channels,fields,nonceValid} from './scope.mjs';
import {isVerifiedGoogleObservation,isProductionGoogleObservation} from './google-play-read.mjs';
import {isProductionPaidPolicy} from './production-paid-policy.mjs';
const productionLedgers=new WeakMap();
export const isProductionOccasionLedger=(ledger,policy,db)=>isProductionPaidPolicy(policy)&&
  productionLedgers.get(ledger)?.policy===policy&&productionLedgers.get(ledger)?.db===db;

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
export function createOccasionLedger(config){return createLedger(config,null);}
export function createProductionOccasionLedger({db,policy,now=()=>Math.floor(Date.now()/1000)}={}){
  if(!isProductionPaidPolicy(policy)||typeof now!=='function')throw Error('Production ledger disabled');
  const ledger=createLedger({db,channel:'PRODUCTION',enableRestoreOrigins:true,enableRestoreEntitlements:true,now},policy);
  productionLedgers.set(ledger,{policy,db});return ledger;
}
function createLedger({db,channel,enableRestoreOrigins=false,enableRestoreEntitlements=false,now=null},policy) {
  if(!channels.includes(channel)||typeof enableRestoreOrigins!=='boolean'||typeof enableRestoreEntitlements!=='boolean'||(enableRestoreOrigins&&channel!=='SANDBOX'&&!policy)||(enableRestoreEntitlements&&!enableRestoreOrigins)||typeof db?.prepare!=='function'||typeof db?.batch!=='function')throw Error('Ledger configuration invalid');
  const q=(sql,...p)=>db.prepare(sql).bind(...p);
  const mode=policy?'PRODUCTION_RESTORED':enableRestoreEntitlements?'RESTORED':'DIRECT';
  const baseSchema=policy?[PRODUCTION_LEDGER_SQL.productionSourcesSchema,SQL.sourcesIndex,SQL.decisionsSchema,SQL.productionLedgerModeSchema,PRODUCTION_LEDGER_SQL.productionAckSchemaCheck]:
    [...schema,SQL.ledgerModeSchema];
  const activeSchema=[...(enableRestoreOrigins?[RESTORE_SQL.restoreOriginSchema]:[]),
    ...(enableRestoreEntitlements?[RESTORE_SQL.entitledBindingSchema,RESTORE_SQL.entitledBindingIndex]:[])];
  async function checkMode(){
    const rows=await db.batch([q(SQL.ledgerModeRead)]);
    if(rows.length!==1||one(rows[0])?.mode!==mode)throw Error('Ledger mode mismatch');
  }
  const scoped=value=>{const scope=canonicalScope(value,channel);
    if(policy?!policy.acceptsScope(scope):enableRestoreOrigins&&(scope.store!=='GOOGLE_PLAY'||scope.storeAppId!=='org.syriacplatform.sandbox.commerce'))
      throw Error('Wrong restore scope');
    return {scope,id:scopeId(scope)};};
  function accepted(e) {
    if(!isVerifiedGoogleObservation(e)||e.scope.channel!==channel||(policy&&!isProductionGoogleObservation(e,policy)))throw Error('Unverified provider observation');
    return scoped(e.scope);
  }
  const sameProduct=(a,b)=>fields.filter(k=>k!=='installationKeyFingerprint').every(k=>a[k]===b[k]);
  return Object.freeze({
    restoreEntitlementsEnabled:enableRestoreEntitlements,
    checkMode,
    async initialize(){
      const r=await db.batch([...baseSchema.map(sql=>q(sql)),q(SQL.ledgerModeInsert,mode,mode),q(SQL.ledgerModeRead)]);
      if(r.length!==baseSchema.length+2)throw Error('Ledger schema invalid');
      r.forEach(checkedRows);if(one(r.at(-1))?.mode!==mode)throw Error('Ledger mode mismatch');
      if(activeSchema.length){const extra=await db.batch(activeSchema.map(sql=>q(sql)));
        if(extra.length!==activeSchema.length)throw Error('Ledger schema invalid');extra.forEach(checkedRows);}
    },
    async record(evidence) {
      try {
        const {scope,id}=accepted(evidence), source=evidence.sourceId, state=stateOf(evidence.state);
        if(!state)return refusal('INDETERMINATE');
        await checkMode();
        const rows=await db.batch([q(sourceRead,source),q(sourceWrite,source,id,state,state,source,id),
          (enableRestoreEntitlements?q(RESTORE_SQL.unifiedDecisionWrite,source,id,state):q(decisionWrite,id,id,source,id,state,id)),q(sourceRead,source),q(decisionRead,id),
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
    // receipt. Sandbox permits one reservation. Production permits another
    // only after 60 seconds and another independently verified observation.
    // No reservation is proof that the external call ran.
    async reserveAcknowledgement(evidence) {
      try {
        const {id}=accepted(evidence);
        if(evidence.state!=='PURCHASED_UNACKNOWLEDGED')return false;
        await checkMode();
        const time=policy?now():null;
        if(policy&&(!Number.isSafeInteger(time)||time<=0))return false;
        const rows=await db.batch([policy?q(PRODUCTION_LEDGER_SQL.productionSourceReserve,time,evidence.sourceId,id,time-60):
          q(SQL.sourceReserve,evidence.sourceId,id)]);
        if(rows.length!==1)throw Error('Ledger batch invalid');checkedRows(rows[0]);
        return rows[0].meta?.changes===1?(policy?Object.freeze({at:time}):true):false;
      }catch{return false;}
    },
    // Read the particular source AND aggregate on the primary in one batch.
    // An owned aggregate for a different source is insufficient for a grant.
    async readDownloadDecision(evidence) {
      const {scope,id}=accepted(evidence);
      if(evidence.state!=='PURCHASED_ACKNOWLEDGED')return null;
      await checkMode();
      const rows=await db.batch([q(sourceRead,evidence.sourceId),q(decisionRead,id)]);
      if(rows.length!==2)throw Error('Ledger batch invalid');
      const source=one(rows[0]),decision=toDecision(one(rows[1]),scope,id);
      return source?.source_id===evidence.sourceId&&source.scope_id===id&&source.state==='ACKNOWLEDGED'&&
        decision?.check==='CONFIRMED_OWNED'?decision:null;
    },
    // Only an already associated target may use the original token. Called
    // internally after the new key's signed, consumed download challenge.
    async resolveDownloadSource(value,sourceId) {
      if(!enableRestoreEntitlements||!nonceValid(sourceId))return null;
      const {scope,id}=scoped(value);
      await checkMode();
      const rows=await db.batch([q(sourceRead,sourceId),q(RESTORE_SQL.entitledBindingRead,sourceId,id)]);
      if(rows.length!==2)throw Error('Ledger batch invalid');
      const source=one(rows[0]),link=one(rows[1]);
      if(source?.source_id!==sourceId||source.state!=='ACKNOWLEDGED')return null;
      if(source.scope_id===id)return scope;
      if(link?.source_id!==sourceId||link.scope_id!==id||link.original_scope_id!==source.scope_id||link.state!=='ACKNOWLEDGED')return null;
      const original=scoped({...scope,installationKeyFingerprint:link.installation_fingerprint});
      return original.id===source.scope_id?original.scope:null;
    },
    // A branded fresh original observation and the exact entitled association
    // must agree with the unified current aggregate. A revoked source may
    // sign only a denial, never ownership from an unrelated active source.
    async readRestoredDecision(evidence,value) {
      if(!enableRestoreEntitlements)return null;
      const original=accepted(evidence),target=scoped(value),state=stateOf(evidence.state);
      if(!['ACKNOWLEDGED','REVOKED'].includes(state)||!sameProduct(original.scope,target.scope)||original.id===target.id)return null;
      await checkMode();
      const rows=await db.batch([q(RESTORE_SQL.entitledBindingRead,evidence.sourceId,target.id),q(decisionRead,target.id)]);
      if(rows.length!==2)throw Error('Ledger batch invalid');
      const link=one(rows[0]),decision=toDecision(one(rows[1]),target.scope,target.id);
      const expected=state==='ACKNOWLEDGED'?'CONFIRMED_OWNED':'CONFIRMED_DENIED';
      return link?.source_id===evidence.sourceId&&link.scope_id===target.id&&link.original_scope_id===original.id&&
        link.installation_fingerprint===original.scope.installationKeyFingerprint&&link.state===state&&decision?.check===expected?decision:null;
    },
    // Server signing adapter, not a public grant endpoint. On uncertain
    // provider refresh the orchestrator must retain the previous local
    // decision without sending a new positive signed response/download.
    async readCommittedDecision(value) {
      const {scope,id}=scoped(value);await checkMode();
      const rows=await db.batch([q(decisionRead,id)]);
      if(rows.length!==1)throw Error('Ledger batch invalid');
      return toDecision(one(rows[0]),scope,id);
    }
  });
}
