// Candidate only. Existing held Worker and Cloud Run remain deployed unchanged.
// Activation requires a separate operator-reviewed D1 gate, never created here.
import {production as p,identityTable,identityRow} from './deployment-identity.mjs';
import {boundedText,fresh} from './held-wire.mjs';
import {authenticateProductionRuntime} from './held-google-identity.mjs';
import {canonicalBatch,rpcPhase,rpcUrl,projectResult} from './rpc-contract.mjs';
import {statements} from './rpc-vocabulary.mjs';

export const gateTable='occasion_production_rpc_gate_v1';
export const nonceTable='occasion_production_rpc_nonces_v1';
// Empty gate by design. These definitions are for local tests / later reviewed migration.
export const gateSchema=`CREATE TABLE ${gateTable}(singleton INTEGER PRIMARY KEY CHECK(singleton=1),target_db TEXT NOT NULL,runtime_subject TEXT NOT NULL,authority_sha256 TEXT NOT NULL,phase TEXT NOT NULL CHECK(phase='PRODUCTION_LEDGER_V1'),enabled INTEGER NOT NULL CHECK(enabled IN(0,1))) STRICT`;
export const nonceSchema=`CREATE TABLE ${nonceTable}(nonce TEXT PRIMARY KEY,expires_at INTEGER NOT NULL,verified INTEGER NOT NULL CHECK(verified=1)) STRICT`;
export const nonceIndex=`CREATE INDEX occasion_production_rpc_nonce_expiry_v1 ON ${nonceTable}(expires_at)`;
const cleanup=`DELETE FROM ${nonceTable} WHERE expires_at<=?`;
// A failed check (including wrong resource, gate disabled, duplicate nonce, or cap)
// aborts the entire D1 batch. Never use INSERT OR IGNORE here.
const consume=`INSERT INTO ${nonceTable}(nonce,expires_at,verified)
VALUES (?,?,CASE WHEN
  (SELECT count(*) FROM ${identityTable})=1 AND EXISTS(
    SELECT 1 FROM ${identityTable} WHERE target_db=? AND runtime_subject=? AND authority_sha256=? AND phase=?)
  AND (SELECT count(*) FROM ${gateTable})=1 AND EXISTS(
    SELECT 1 FROM ${gateTable} WHERE singleton=1 AND target_db=? AND runtime_subject=? AND authority_sha256=? AND phase=? AND enabled=1)
  AND (SELECT count(*) FROM ${nonceTable})<8192 THEN 1 ELSE 0 END)`;
export async function rpcAudience(raw){
  const digest=await crypto.subtle.digest('SHA-256',new TextEncoder().encode(raw));
  return rpcUrl+'?sha256='+Array.from(new Uint8Array(digest),b=>b.toString(16).padStart(2,'0')).join('');
}
const answer=(status,body={status:'REFUSED'})=>Response.json(body,{status,headers:{'Cache-Control':'no-store','X-Content-Type-Options':'nosniff'}});
// An immutable, composition-owned restriction; no environment or request flag
// can widen these six exact batch patterns after the first-free worker starts.
export function firstFreeConfig(env,now){
  const expires=Number(env?.FREE_EXPIRES_AT_MS);
  return typeof env?.FREE_TESTER_FINGERPRINT==='string'&&/^sha256:[a-f0-9]{64}$/.test(env.FREE_TESTER_FINGERPRINT)&&
    typeof env.FREE_EXPIRES_AT_MS==='string'&&/^[0-9]{13}$/.test(env.FREE_EXPIRES_AT_MS)&&
    Number.isSafeInteger(expires)&&expires>now&&expires<=now+24*60*60*1000;
}
const firstFreePatterns=new Set([
  'installation_expireChallenges,installation_issue','installation_consume',
  'installation_expireAdmissions,installation_upsert,installation_read','installation_read',
  'free_expire,free_issue','free_consume'
]);
export function createFirstFreeLibraryRpcWorker(options={}){
  return createProductionRpcWorker({...options,firstFreeOnly:true});
}
export function createProductionRpcWorker({fetchImpl=globalThis.fetch,now=Date.now,firstFreeOnly=false}={}){
  return {async fetch(req,env){
    try{
      if(req.url!==rpcUrl||req.method!=='POST'||req.headers.get('content-type')!=='application/json'||req.headers.has('origin')||req.headers.has('content-encoding'))return answer(400);
      if(env?.TARGET_DB!==p.databaseId||env.RUNTIME_SUBJECT!==p.runtimeSubject||env.AUTHORITY_SHA256!==p.authoritySha256||
        env.PRODUCTION_PHASE!==rpcPhase||typeof env.PRODUCTION_DB?.withSession!=='function')return answer(503);
      const token=/^Bearer ([A-Za-z0-9_.-]{1,8192})$/.exec(req.headers.get('authorization')??'');
      if(!token)return answer(401);
      let raw,v;
      try{raw=await boundedText(req.body,8192);v=JSON.parse(raw);if(canonicalBatch(v)!==raw||!fresh(v,now()))return answer(400);}
      catch{return answer(400);}
      if(firstFreeOnly){
        if(!firstFreeConfig(env,now()))return answer(503);
        if(!firstFreePatterns.has(v.ops.map(o=>o.id).join(','))||
          v.ops.some(o=>['installation_upsert','installation_read'].includes(o.id)&&o.args[0]!==env.FREE_TESTER_FINGERPRINT))
          return answer(403);
      }
      if(!await authenticateProductionRuntime(token[1],{audience:await rpcAudience(raw),now:now(),fetchImpl,batch:true,firstFree:firstFreeOnly}))return answer(401);
      const t=now();if(!fresh(v,t))return answer(400);
      if(firstFreeOnly&&!firstFreeConfig(env,t))return answer(503);
      const db=env.PRODUCTION_DB.withSession('first-primary');
      const identity=[identityRow.target_db,identityRow.runtime_subject,identityRow.authority_sha256];
      const ops=[db.prepare(cleanup).bind(t),db.prepare(consume).bind(v.nonce,v.at+120000,...identity,p.phase,...identity,rpcPhase),
        ...v.ops.map(o=>db.prepare(statements[o.id]).bind(...o.args))];
      const result=await db.batch(ops);
      if(!Array.isArray(result)||result.length!==ops.length||result[0]?.success!==true||result[1]?.success!==true||result[1]?.meta?.changes!==1)return answer(503);
      return answer(200,{nonce:v.nonce,results:v.ops.map((o,i)=>projectResult(o.id,result[i+2]))});
    }catch{return answer(503);}
  }};
}
export default createProductionRpcWorker();
