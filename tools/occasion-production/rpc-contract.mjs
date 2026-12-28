// Pure, production-only wire contract; no caller-controlled SQL or table names.
import {statements} from './rpc-vocabulary.mjs';
import {exact} from './held-wire.mjs';
import {production as p} from './deployment-identity.mjs';
export const rpcPhase='PRODUCTION_LEDGER_V1';
export const rpcUrl=p.workerUrl.replace(/\/probe$/,'/batch');
const hash=v=>typeof v==='string'&&/^[a-f0-9]{64}$/.test(v);
const fingerprint=v=>typeof v==='string'&&/^sha256:[a-f0-9]{64}$/.test(v);
const integer=v=>Number.isSafeInteger(v)&&v>=0;
const seconds=v=>integer(v)&&v<=253402300799;
const state=v=>['UNACKNOWLEDGED','ACKNOWLEDGED','REVOKED'].includes(v);
const mode=v=>v==='PRODUCTION_RESTORED';
const verdict=v=>['CONFIRMED_OWNED','CONFIRMED_DENIED'].includes(v);
const b=v=>v===0||v===1;
const params={},columns={};
const define=(id,types=[],row={})=>{if(!Object.hasOwn(statements,id)||Object.hasOwn(params,id))throw Error('Invalid operation');params[id]=types;columns[id]=row;};
for(const id of Object.keys(statements).filter(x=>/(Schema|Index|_schema|_index)$/.test(x)))define(id);
define('productionAckSchemaCheck',[],{ack_last_attempt:integer});
define('ledgerModeInsert',[mode,mode]);define('ledgerModeRead',[],{mode});
define('sourceRead',[hash],{source_id:hash,scope_id:hash,state,ack_attempts:integer});
define('sourceWrite',[hash,hash,state,state,hash,hash]);
define('decisionRead',[hash],{scope_id:hash,verdict,decision_sequence:v=>integer(v)&&v>0});
define('productionSourceReserve',[seconds,hash,hash,seconds]);
define('restoreOriginWrite',[fingerprint,hash,hash]);
define('restoreOriginRead',[hash],{source_id:hash,scope_id:hash,state,installation_fingerprint:fingerprint});
define('entitledBindingWrite',[hash,hash,hash,fingerprint]);
define('entitledBindingRead',[hash,hash],{source_id:hash,scope_id:hash,original_scope_id:hash,state,installation_fingerprint:fingerprint});
define('unifiedDecisionWrite',[hash,hash,state]);
define('authority_insert',[hash]);define('authority_read',[],{config_hash:hash});
define('installation_expireChallenges',[seconds]);define('installation_expireAdmissions',[seconds]);
define('installation_upsert',[fingerprint,hash,seconds,seconds,fingerprint]);
define('installation_read',[fingerprint,hash,seconds,seconds],{issued_at:seconds,expires_at:seconds});
define('checkout_clear',[hash,hash,hash],{clear:b});
for(const prefix of ['purchase','download','restore','checkout_','free_','installation_']){
  const title=w=>prefix+(prefix.endsWith('_')?w:w[0].toUpperCase()+w.slice(1));
  if(prefix!=='installation_')define(title('expire'),[seconds]);
  define(title('issue'),[hash,hash,seconds]);define(title('consume'),[hash,hash,seconds]);
}
if(Object.keys(statements).length!==Object.keys(params).length)throw Error('Unclassified SQL operation');

const patterns=new Set();
const group=(...ids)=>{if(ids.some(id=>!Object.hasOwn(params,id)))throw Error('Unknown pattern');patterns.add(ids.join(','));};
group('productionSourcesSchema','sourcesIndex','decisionsSchema','productionLedgerModeSchema','productionAckSchemaCheck','ledgerModeInsert','ledgerModeRead');
group('restoreOriginSchema','entitledBindingSchema','entitledBindingIndex');
group('ledgerModeRead');
const record=['sourceRead','sourceWrite','unifiedDecisionWrite','sourceRead','decisionRead'];
group(...record);group(...record,'restoreOriginWrite');
group('productionSourceReserve');group('sourceRead','decisionRead');group('sourceRead','entitledBindingRead');
group('entitledBindingRead','decisionRead');group('decisionRead');
group('authority_schema','authority_insert','authority_read');group('authority_read');
group('installation_challengeSchema','installation_challengeIndex','installation_admissionSchema','installation_admissionIndex');
group('installation_expireChallenges','installation_issue');group('installation_consume');
group('installation_expireAdmissions','installation_upsert','installation_read');group('installation_read');
group('checkout_schema','checkout_index');group('checkout_expire','checkout_issue');group('checkout_consume');group('checkout_clear');
group('purchaseChallengeSchema','purchaseChallengeIndex');group('purchaseExpire','purchaseIssue');group('purchaseConsume');
group('downloadChallengeSchema','downloadChallengeIndex');group('downloadExpire','downloadIssue');group('downloadConsume');
group('free_schema','free_index');group('free_expire','free_issue');group('free_consume');
group('restoreOriginRead','restoreBindingSchema','restoreChallengeSchema','restoreChallengeIndex');
group('restoreExpire','restoreIssue');group('restoreConsume');group('restoreOriginRead');group('entitledBindingRead');
group('entitledBindingWrite','unifiedDecisionWrite','entitledBindingRead');

const idsBySql=new Map(Object.entries(statements).map(([id,sql])=>[sql,id]));
if(idsBySql.size!==Object.keys(statements).length)throw Error('Duplicate SQL');
export function statementId(sql){const id=idsBySql.get(sql);if(!id)throw Error('Statement refused');return id;}
export function validateOperations(ops){
  if(!Array.isArray(ops)||ops.length<1||ops.length>7)throw Error('Batch refused');
  for(const op of ops){
    if(!exact(op,['id','args'])||!Object.hasOwn(params,op.id)||!Array.isArray(op.args)||
      op.args.length!==params[op.id].length||!params[op.id].every((check,i)=>check(op.args[i])))throw Error('Operation refused');
  }
  const ids=ops.map(o=>o.id);
  if(!patterns.has(ids.join(',')))throw Error('Batch shape refused');
  const a=ops.map(o=>o.args),same=(...v)=>v.every(x=>x===v[0]);
  let ok=true;
  if(ids[0]==='sourceRead'&&ids[1]==='sourceWrite'){
    const [before,write,unified,after,decision,origin]=a;
    ok=same(before[0],write[0],write[4],unified[0],after[0])&&same(write[1],write[5],unified[1],decision[0])&&
      same(write[2],write[3],unified[2])&&(origin?write[2]==='UNACKNOWLEDGED'&&origin[1]===write[0]&&origin[2]===write[1]:write[2]!=='UNACKNOWLEDGED');
  }else if(ids[0]==='productionSourceReserve')ok=a[0][0]>60&&a[0][3]===a[0][0]-60;
  else if(ids[0]==='installation_expireAdmissions')ok=a[1][2]===a[0][0]&&a[1][3]===a[1][2]+900&&a[1][0]===a[1][4]&&same(a[1][0],a[2][0])&&same(a[1][1],a[2][1])&&same(a[0][0],a[2][2],a[2][3]);
  else if(ids[0]==='installation_read')ok=a[0][2]===a[0][3];
  else if(ids[0]==='checkout_clear')ok=same(...a[0]);
  else if(ids[0]==='entitledBindingWrite')ok=a[0][1]===a[1][0]&&a[0][2]===a[1][1]&&a[1][2]==='ACKNOWLEDGED'&&a[0][1]===a[2][0]&&a[0][0]===a[2][1]&&a[0][0]!==a[0][2];
  else if(ids[0]==='restoreOriginRead'&&ids.length===4)ok=a[0][0]==='0'.repeat(64);
  else if(ids[0]==='sourceRead'&&ids[1]==='entitledBindingRead')ok=a[0][0]===a[1][0];
  else if(ids[0]==='entitledBindingRead'&&ids[1]==='decisionRead')ok=a[0][1]===a[1][0];
  else if((ids.length===2&&/expire$/i.test(ids[0]))||ids[0]==='installation_expireChallenges')ok=a[1][2]>a[0][0]&&a[1][2]-a[0][0]<=300;
  if(!ok)throw Error('Batch correlation refused');
  return ops;
}
export function canonicalBatch(v){
  if(!exact(v,['version','phase','databaseId','authoritySha256','nonce','at','ops'])||v.version!==1||v.phase!==rpcPhase||
    v.databaseId!==p.databaseId||v.authoritySha256!==p.authoritySha256||!hash(v.nonce)||!integer(v.at))throw Error('Batch identity refused');
  validateOperations(v.ops);
  return JSON.stringify({version:1,phase:rpcPhase,databaseId:p.databaseId,authoritySha256:p.authoritySha256,nonce:v.nonce,at:v.at,
    ops:v.ops.map(o=>({id:o.id,args:o.args}))});
}
export function projectResult(id,r){
  const fields=columns[id];
  if(!fields||r?.success!==true||!Array.isArray(r.results)||r.results.length>1||
    (!Object.keys(fields).length&&r.results.length)||!integer(r.meta?.changes))throw Error('Result refused');
  const results=r.results.map(row=>{
    if(!exact(row,Object.keys(fields))||!Object.entries(fields).every(([k,check])=>check(row[k])))throw Error('Row refused');
    return Object.fromEntries(Object.keys(fields).map(k=>[k,row[k]]));
  });
  return {success:true,results,meta:{changes:r.meta.changes}};
}
