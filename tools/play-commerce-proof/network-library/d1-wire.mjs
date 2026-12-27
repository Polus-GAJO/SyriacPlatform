// Narrow, versioned RPC. Only reviewed batch patterns and typed bind values,
// never a remotely supplied SQL string or a database/account selector.
import {SQL} from '../../../services/occasion-commerce/commerce-sql.mjs';
import {sha256,validSubject} from '../runtime-d1-fixture/wire.mjs';

export const WORKER_URL='https://syriac-commerce-network-ledger.poles-gajuo.workers.dev/batch';
export const CORRECTED_WORKER_URL='https://syriac-commerce-network-ledger-v2.poles-gajuo.workers.dev/batch';
export const CORRECTED_DB_NAME='syriacplatform-commerce-network-fixture-v2';
export const CORRECTED_CATALOG='6c2297ceeff5d97c5986eb6f96c196fa0bd23b5ce1a5f43d52398ac9f22834fc';
export const ORIGINAL_DB='7db63f0e-98dc-4bdb-8182-13f99dc377ac';
export function workerUrl(generation=1){
  if(generation===1)return WORKER_URL;
  if(generation===2)return CORRECTED_WORKER_URL;
  throw Error('Unknown fixture generation');
}
export const DB_NAME='syriacplatform-commerce-network-fixture';
export const RUNTIME_SUBJECT='105590479189381455548';
export const HOST='syriac-commerce-network-library-686953482788.europe-west1.run.app';
export const uuid=v=>typeof v==='string'&&/^[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}$/.test(v);
const hex=v=>typeof v==='string'&&/^[a-f0-9]{64}$/.test(v);
const state=v=>['UNACKNOWLEDGED','ACKNOWLEDGED','REVOKED'].includes(v);
const time=v=>Number.isSafeInteger(v)&&v>=0&&v<=253402300799;
const directMode=v=>v==='DIRECT';
const params={
  sourcesSchema:[],sourcesIndex:[],decisionsSchema:[],ledgerModeSchema:[],ledgerModeInsert:[directMode,directMode],ledgerModeRead:[],sourceRead:[hex],decisionRead:[hex],
  sourceWrite:[hex,hex,state,state,hex,hex],decisionWrite:[hex,hex,hex,hex,state,hex],
  sourceReserve:[hex,hex],purchaseChallengeSchema:[],purchaseChallengeIndex:[],
  purchaseExpire:[time],purchaseIssue:[hex,hex,time],purchaseConsume:[hex,hex,time],
  downloadChallengeSchema:[],downloadChallengeIndex:[],downloadExpire:[time],
  downloadIssue:[hex,hex,time],downloadConsume:[hex,hex,time],pinReserve:[hex],
  pinSchema:[],pinInsert:[hex],pinRead:[]
};
const patterns=[
  ['pinSchema','pinInsert','pinRead'],['sourcesSchema','sourcesIndex','decisionsSchema'],
  ['sourcesSchema','sourcesIndex','decisionsSchema','ledgerModeSchema','ledgerModeInsert','ledgerModeRead'],['ledgerModeRead'],
  ['purchaseChallengeSchema','purchaseChallengeIndex'],['downloadChallengeSchema','downloadChallengeIndex'],
  ['sourceRead','sourceWrite','decisionWrite','sourceRead','decisionRead'],['sourceReserve'],
  ['sourceRead','decisionRead'],['decisionRead'],['purchaseExpire','purchaseIssue'],['purchaseConsume'],
  ['downloadExpire','downloadIssue'],['downloadConsume'],['pinReserve'],['pinRead']
];
const exact=(v,ks)=>v!==null&&typeof v==='object'&&!Array.isArray(v)&&Object.keys(v).length===ks.length&&ks.every(k=>Object.hasOwn(v,k));
const lookup=new Map(Object.entries(SQL).map(([name,sql])=>[sql,name]));
export function encodeStatements(statements){
  return statements.map(({sql,params:values})=>{
    const id=lookup.get(sql);
    if(!id)throw Error('Unreviewed statement');
    return {id,values};
  });
}
export function canonicalBatch(v){
  if(!exact(v,['version','targetDb','nonce','at','statements'])||v.version!==1||!uuid(v.targetDb)||
    !hex(v.nonce)||!Number.isSafeInteger(v.at)||v.at<0||!Array.isArray(v.statements)||
    !patterns.some(p=>p.length===v.statements.length&&p.every((id,i)=>id===v.statements[i]?.id)))throw Error('Unreviewed batch');
  const statements=v.statements.map(s=>{
    if(!exact(s,['id','values'])||!Object.hasOwn(params,s.id)||!Array.isArray(s.values)||
      s.values.length!==params[s.id].length||!params[s.id].every((check,i)=>check(s.values[i])))throw Error('Unreviewed parameters');
    return {id:s.id,values:s.values};
  });
  return JSON.stringify({version:1,targetDb:v.targetDb,nonce:v.nonce,at:v.at,statements});
}
export const fresh=(v,now)=>Number.isSafeInteger(now)&&v.at>=now-60000&&v.at<=now+5000;
export const audience=async (raw,generation=1)=>workerUrl(generation)+'?sha256='+await sha256(raw);

// Initialized by the operator against the verified, newly created, dedicated
// DB. A misbound fresh/old DB lacks this exact identity; the NOT NULL/CHECK
// guard aborts the entire atomic batch. No auto-init/fallback from Worker.
export const IDENTITY_SQL=[
  'CREATE TABLE network_fixture_bridge_identity(singleton INTEGER PRIMARY KEY CHECK(singleton=1),target_db TEXT NOT NULL,runtime_subject TEXT NOT NULL,batch_count INTEGER NOT NULL DEFAULT 0 CHECK(batch_count BETWEEN 0 AND 2048)) STRICT',
  'CREATE TABLE network_fixture_bridge_nonce(nonce TEXT PRIMARY KEY,expires_at INTEGER NOT NULL,verified INTEGER NOT NULL CHECK(verified=1)) STRICT'
];
export function identityInsert(dbId,subject){
  if(!uuid(dbId)||!validSubject(subject)||subject!==RUNTIME_SUBJECT)throw Error('Identity refused');
  return "INSERT INTO network_fixture_bridge_identity(singleton,target_db,runtime_subject) VALUES (1,'"+dbId+"','"+subject+"')";
}
export const budgetIncrement='UPDATE network_fixture_bridge_identity SET batch_count=batch_count+1 WHERE singleton=1 AND target_db=? AND runtime_subject=?';
export const nonceExpire='DELETE FROM network_fixture_bridge_nonce WHERE expires_at<=?';
export const nonceInsert=`INSERT INTO network_fixture_bridge_nonce(nonce,expires_at,verified) VALUES (?,?,COALESCE(
  (SELECT 1 FROM network_fixture_bridge_identity WHERE singleton=1 AND target_db=? AND runtime_subject=?),0))`;
export function projectRows(rows,n){
  if(!Array.isArray(rows)||rows.length!==n)throw Error('D1 batch result refused');
  return rows.map(r=>{
    if(r?.success!==true||!Array.isArray(r.results)||r.results.length>1||
      !Number.isSafeInteger(r.meta?.changes)||r.meta.changes<0||r.meta.changes>4096)throw Error('D1 batch row refused');
    // Only values of the fixed SQL projections, no provider metadata.
    for(const row of r.results){
      if(!row||Array.isArray(row)||typeof row!=='object'||Object.entries(row).some(([k,v])=>
        !['config_hash','ack_attempted','source_id','scope_id','state','ack_attempts','verdict','decision_sequence','mode'].includes(k)||
        !(k==='mode'?directMode(v):hex(v)||state(v)||['CONFIRMED_OWNED','CONFIRMED_DENIED'].includes(v)||time(v))))throw Error('D1 projection refused');
    }
    return {success:true,results:r.results,meta:{changes:r.meta.changes}};
  });
}
