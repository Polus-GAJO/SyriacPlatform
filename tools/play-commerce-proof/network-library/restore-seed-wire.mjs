// Separate test-only migration RPC. No purchase, acknowledgement, restore
// association or download operations. Never extend the legacy Worker.
import {SQL,RESTORE_SQL} from '../../../services/occasion-commerce/commerce-sql.mjs';
import {LEGACY_DB,V3_MIGRATION_SQL as M,MIGRATION_CHALLENGE_SQL as C} from './v3-restore-migration-sql.mjs';
import {uuid,RUNTIME_SUBJECT} from './d1-wire.mjs';
import {sha256} from '../runtime-d1-fixture/wire.mjs';
export const ENDPOINT='https://syriac-commerce-network-restore-ledger.poles-gajuo.workers.dev/batch';
const excluded=new Set([LEGACY_DB,'7db63f0e-98dc-4bdb-8182-13f99dc377ac',
  'c6a0aa82-8246-44ea-9c38-30f9dee53a3c','2083ca21-04db-4217-829c-f32769724817']);
export const validTarget=v=>uuid(v)&&!excluded.has(v);
const hex=v=>typeof v==='string'&&/^[a-f0-9]{64}$/.test(v);
const fingerprint=v=>typeof v==='string'&&/^sha256:[a-f0-9]{64}$/.test(v);
const mode=v=>v==='RESTORED';
const subject=v=>v===RUNTIME_SUBJECT;
const exact=(v,ks)=>v!==null&&typeof v==='object'&&!Array.isArray(v)&&Object.keys(v).length===ks.length&&ks.every(k=>Object.hasOwn(v,k));
export const LEGACY_PATTERN=Object.freeze(['legacyIdentity','legacyPin','legacySources','legacyDecisions']);
export const INIT_PATTERN=Object.freeze(['sourcesSchema','sourcesIndex','decisionsSchema','ledgerModeSchema','ledgerModeInsert','restoredModeGuard','ledgerModeRead',
  'restoreOriginSchema','entitledBindingSchema','entitledBindingIndex','restoreBindingSchema','restoreChallengeSchema','restoreChallengeIndex']);
const MIGRATE=['markerSchema','markerInsert','sourceInsert','originInsert','decisionInsert'];
const TARGET_PATTERNS=[INIT_PATTERN,MIGRATE,['ledgerModeRead'],['sourceRead','restoreOriginRead','decisionRead'],
  ['migrationChallengeSchema'],['migrationExpire','migrationIssue'],['migrationConsume']];
const seconds=v=>Number.isSafeInteger(v)&&v>=0&&v<=253402300799;
const params={
  legacyIdentity:[],legacyPin:[],legacySources:[],legacyDecisions:[],
  sourcesSchema:[],sourcesIndex:[],decisionsSchema:[],ledgerModeSchema:[],ledgerModeInsert:[mode,mode],restoredModeGuard:[],ledgerModeRead:[],
  restoreOriginSchema:[],entitledBindingSchema:[],entitledBindingIndex:[],restoreBindingSchema:[],restoreChallengeSchema:[],restoreChallengeIndex:[],
  markerSchema:[],markerInsert:[validTarget,subject],sourceInsert:[hex,hex],originInsert:[hex,hex,fingerprint],decisionInsert:[hex],
  sourceRead:[hex],restoreOriginRead:[hex],decisionRead:[hex],
  migrationChallengeSchema:[],migrationExpire:[seconds],migrationIssue:[hex,hex,seconds],migrationConsume:[hex,hex,seconds]
};
// A missing or DIRECT mode hits the CHECK constraint before conflict
// handling, rolling back initialization instead of partially modifying it.
const all={...SQL,...RESTORE_SQL,...M,...C,restoredModeGuard:`INSERT INTO occasion_commerce_v1_mode(singleton,mode)
  VALUES(1,COALESCE((SELECT mode FROM occasion_commerce_v1_mode WHERE singleton=1 AND mode='RESTORED'),'REFUSED'))
  ON CONFLICT(singleton) DO NOTHING`};
export const SEED_SQL=Object.freeze(Object.fromEntries(Object.keys(params).map(k=>[k,all[k]])));
const lookup=new Map(Object.entries(SEED_SQL).map(([k,v])=>[v,k]));
export function encodeStatements(statements){
  return statements.map(({sql,params:values})=>{
    const id=lookup.get(sql);
    if(!id)throw Error('Unreviewed migration SQL');
    return {id,values};
  });
}
export function canonicalBatch(v){
  if(!exact(v,['version','targetDb','kind','nonce','at','statements'])||v.version!==2||!validTarget(v.targetDb)||
    !hex(v.nonce)||!Number.isSafeInteger(v.at)||v.at<0||!Array.isArray(v.statements)||
    !['LEGACY_READ','TARGET'].includes(v.kind)||
    !(v.kind==='LEGACY_READ'?[LEGACY_PATTERN]:TARGET_PATTERNS).some(p=>p.length===v.statements.length&&p.every((id,i)=>id===v.statements[i]?.id)))throw Error('Unreviewed migration batch');
  const statements=v.statements.map(s=>{
    if(!exact(s,['id','values'])||!Object.hasOwn(params,s.id)||!Array.isArray(s.values)||
      s.values.length!==params[s.id].length||!params[s.id].every((check,i)=>check(s.values[i])))throw Error('Unreviewed migration parameters');
    return {id:s.id,values:s.values};
  });
  if(statements[0].id==='markerSchema'){
    const [,marker,source,origin,decision]=statements.map(s=>s.values);
    if(marker[0]!==v.targetDb||source[0]!==origin[0]||source[1]!==origin[1]||source[1]!==decision[0])
      throw Error('Migration binding refused');
  }
  if(statements[0].id==='migrationExpire'&&statements[1].values[2]!==statements[0].values[0]+120)throw Error('Migration challenge lifetime');
  if(statements[0].id==='sourceRead'&&statements[0].values[0]!==statements[1].values[0])throw Error('Read binding refused');
  return JSON.stringify({version:2,targetDb:v.targetDb,kind:v.kind,nonce:v.nonce,at:v.at,statements});
}
export const fresh=(v,now)=>Number.isSafeInteger(now)&&v.at>=now-60000&&v.at<=now+5000;
export const audience=async raw=>ENDPOINT+'?sha256='+await sha256(raw);
const ack=v=>v===0||v===1;
const state=v=>['ACKNOWLEDGED','UNACKNOWLEDGED','REVOKED'].includes(v);
const verdict=v=>['CONFIRMED_OWNED','CONFIRMED_DENIED'].includes(v);
const seq=v=>Number.isSafeInteger(v)&&v>0;
const source={source_id:hex,scope_id:hex,state,ack_attempts:ack};
const decision={scope_id:hex,verdict,decision_sequence:seq};
const projections={legacyIdentity:{target_db:v=>v===LEGACY_DB,runtime_subject:subject},
  legacyPin:{config_hash:hex,ack_attempted:ack},legacySources:source,sourceRead:source,
  legacyDecisions:decision,decisionRead:decision,ledgerModeRead:{mode},
  restoreOriginRead:{source_id:hex,scope_id:hex,state,installation_fingerprint:fingerprint}};
export function projectRows(rows,statements){
  if(!Array.isArray(rows)||rows.length!==statements.length)throw Error('Migration reply refused');
  return rows.map((r,i)=>{
    const p=projections[statements[i].id];
    if(r?.success!==true||!Array.isArray(r.results)||r.results.length>(p?1:0)||
      !Number.isSafeInteger(r.meta?.changes)||r.meta.changes<0||r.meta.changes>4096)
      throw Error('Migration result refused');
    for(const row of r.results)if(!exact(row,Object.keys(p))||!Object.entries(p).every(([k,check])=>check(row[k])))
      throw Error('Migration projection refused');
    return {success:true,results:r.results,meta:{changes:r.meta.changes}};
  });
}
