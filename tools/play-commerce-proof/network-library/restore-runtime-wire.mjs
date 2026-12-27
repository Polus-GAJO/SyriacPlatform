// Runtime-only transport AFTER the one-shot migration. The seed Worker is
// replaced by this entrypoint with no legacy binding or migration SQL.
import {SQL,RESTORE_SQL} from '../../../services/occasion-commerce/commerce-sql.mjs';
import {validTarget,projectRows as projectSeedRows,fresh} from './restore-seed-wire.mjs';
import {sha256} from '../runtime-d1-fixture/wire.mjs';
export {validTarget,fresh};
export const ENDPOINT='https://syriac-commerce-network-restore-ledger.poles-gajuo.workers.dev/restore';
const hex=v=>typeof v==='string'&&/^[a-f0-9]{64}$/.test(v);
const fp=v=>typeof v==='string'&&/^sha256:[a-f0-9]{64}$/.test(v);
const seconds=v=>Number.isSafeInteger(v)&&v>=0&&v<=253402300799;
const revoked=v=>v==='REVOKED',decisionState=v=>v==='ACKNOWLEDGED'||revoked(v);
const exact=(v,ks)=>v!==null&&typeof v==='object'&&!Array.isArray(v)&&Object.keys(v).length===ks.length&&ks.every(k=>Object.hasOwn(v,k));
const params={
  ledgerModeRead:[],sourceRead:[hex],decisionRead:[hex],restoreOriginRead:[hex],
  entitledBindingRead:[hex,hex],entitledBindingWrite:[hex,hex,hex,fp],unifiedDecisionWrite:[hex,hex,decisionState],
  sourceWrite:[hex,hex,revoked,revoked,hex,hex],
  restoreExpire:[seconds],restoreIssue:[hex,hex,seconds],restoreConsume:[hex,hex,seconds],
  downloadChallengeSchema:[],downloadChallengeIndex:[],
  downloadExpire:[seconds],downloadIssue:[hex,hex,seconds],downloadConsume:[hex,hex,seconds]
};
const patterns=[
  ['ledgerModeRead'],['restoreOriginRead'],['entitledBindingRead'],
  ['sourceRead','decisionRead'],['sourceRead','entitledBindingRead'],['entitledBindingRead','decisionRead'],
  ['decisionRead'],['restoreExpire','restoreIssue'],['restoreConsume'],
  ['downloadChallengeSchema','downloadChallengeIndex'],['downloadExpire','downloadIssue'],['downloadConsume'],
  ['entitledBindingWrite','unifiedDecisionWrite','entitledBindingRead'],
  ['sourceRead','sourceWrite','unifiedDecisionWrite','sourceRead','decisionRead']
];
const all={...SQL,...RESTORE_SQL};
const lookup=new Map(Object.keys(params).map(id=>[all[id],id]));
// The shared sourceWrite deliberately allows inserting new revoked rows in
// ordinary commerce. In this fixture map ONLY that reviewed pattern to an
// UPDATE of the one migrated source. Neither a new row nor ACK is possible.
export const RUNTIME_SQL=Object.freeze({...Object.fromEntries(Object.keys(params).map(id=>[id,all[id]])),
  sourceWrite:`UPDATE occasion_commerce_v1_sources SET state='REVOKED'
    WHERE source_id=? AND scope_id=? AND ?='REVOKED' AND ?='REVOKED'
      AND source_id=? AND scope_id=? AND state IN ('ACKNOWLEDGED','REVOKED')
      AND ack_attempts=1 AND EXISTS(SELECT 1 FROM occasion_commerce_restore_v1_origins o
        WHERE o.source_id=occasion_commerce_v1_sources.source_id AND o.scope_id=occasion_commerce_v1_sources.scope_id)`});
export function encodeStatements(statements){
  return statements.map(({sql,params:values})=>{
    const id=lookup.get(sql);if(!id)throw Error('Unreviewed restore runtime SQL');
    return {id,values};
  });
}
export function canonicalBatch(v){
  if(!exact(v,['version','targetDb','nonce','at','statements'])||v.version!==3||!validTarget(v.targetDb)||
    !hex(v.nonce)||!Number.isSafeInteger(v.at)||v.at<0||!Array.isArray(v.statements)||
    !patterns.some(p=>p.length===v.statements.length&&p.every((id,i)=>id===v.statements[i]?.id)))
    throw Error('Unreviewed runtime batch');
  const statements=v.statements.map(s=>{
    if(!exact(s,['id','values'])||!Object.hasOwn(params,s.id)||!Array.isArray(s.values)||
      s.values.length!==params[s.id].length||!params[s.id].every((check,i)=>check(s.values[i])))throw Error('Unreviewed runtime parameters');
    return {id:s.id,values:s.values};
  });
  const [a,b,c,d,e]=statements.map(s=>s.values);
  if(statements[0].id==='entitledBindingWrite'&&
    (a[0]===a[2]||a[1]!==b[0]||a[2]!==b[1]||b[2]!=='ACKNOWLEDGED'||a[1]!==c[0]||a[0]!==c[1]))throw Error('Association binding');
  if(statements[1]?.id==='sourceWrite'&&
    (a[0]!==b[0]||a[0]!==b[4]||a[0]!==c[0]||a[0]!==d[0]||b[1]!==b[5]||b[1]!==c[1]||
      c[2]!=='REVOKED'||b[1]!==e[0]))throw Error('Revocation binding');
  if(statements[1]?.id==='entitledBindingRead'&&a[0]!==b[0])throw Error('Source binding');
  if(statements[0].id==='entitledBindingRead'&&b&&a[1]!==b[0])throw Error('Decision binding');
  if(['restoreExpire','downloadExpire'].includes(statements[0].id)&&b[2]!==a[0]+120)throw Error('Challenge lifetime');
  return JSON.stringify({version:3,targetDb:v.targetDb,nonce:v.nonce,at:v.at,statements});
}
export const audience=async raw=>ENDPOINT+'?sha256='+await sha256(raw);
// Worker inserts this nonce atomically with the runtime operation. Refuse
// absent migration, DIRECT mode, misbound DB, or a changed source shape;
// do not initialize any tables or auto-seed a fresh DB here.
export const runtimeNonceInsert=`INSERT INTO network_fixture_bridge_nonce(nonce,expires_at,verified)
  VALUES (?,?,COALESCE((SELECT 1 WHERE
    EXISTS(SELECT 1 FROM network_fixture_bridge_identity WHERE singleton=1 AND target_db=? AND runtime_subject=?)
    AND EXISTS(SELECT 1 FROM occasion_commerce_v1_mode WHERE singleton=1 AND mode='RESTORED')
    AND EXISTS(SELECT 1 FROM occasion_commerce_v3_test_migration WHERE singleton=1 AND admitted=1)
    AND (SELECT count(*) FROM occasion_commerce_v1_sources)=1
    AND (SELECT count(*) FROM occasion_commerce_restore_v1_origins)=1
    AND EXISTS(SELECT 1 FROM occasion_commerce_v1_sources s JOIN occasion_commerce_restore_v1_origins o
      ON s.source_id=o.source_id AND s.scope_id=o.scope_id
      WHERE s.ack_attempts=1 AND s.state IN ('ACKNOWLEDGED','REVOKED'))
  ),0))`;
export function projectRows(rows,statements){
  if(!Array.isArray(rows)||rows.length!==statements.length)throw Error('Runtime result refused');
  return rows.map((r,i)=>{
    if(statements[i].id!=='entitledBindingRead')return projectSeedRows([r],[statements[i]])[0];
    if(r?.success!==true||!Array.isArray(r.results)||r.results.length>1||
      !Number.isSafeInteger(r.meta?.changes)||r.meta.changes<0||r.meta.changes>4096)throw Error('Association result');
    for(const v of r.results)if(!exact(v,['source_id','scope_id','original_scope_id','state','installation_fingerprint'])||
      ![v.source_id,v.scope_id,v.original_scope_id].every(hex)||!decisionState(v.state)||!fp(v.installation_fingerprint))throw Error('Association projection');
    return {success:true,results:r.results,meta:{changes:r.meta.changes}};
  });
}
