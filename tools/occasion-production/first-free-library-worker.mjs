// Replace the staged Worker's exact /batch route. Never deploy alongside an
// accessible broad /batch route. The original held/staged probes remain closed.
import {createStagedWorker} from './staged-worker.mjs';
import {createFirstFreeLibraryRpcWorker,firstFreeConfig,gateTable} from './rpc-worker.mjs';
import {rpcUrl,rpcPhase,canonicalBatch} from './rpc-contract.mjs';
import {production as p,identityRead,identityMatches} from './deployment-identity.mjs';
import {authenticateProductionRuntime} from './held-google-identity.mjs';
import {boundedText,fresh} from './held-wire.mjs';
import {closedGateRow} from './closed-wire.mjs';
export const freeReadyUrl=p.workerUrl.replace(/\/probe$/,'/free-ready');
export async function freeReadyAudience(raw){
  const hash=await crypto.subtle.digest('SHA-256',new TextEncoder().encode(raw));
  return freeReadyUrl+'?sha256='+Array.from(new Uint8Array(hash),x=>x.toString(16).padStart(2,'0')).join('');
}
const answer=(status,body={status:'REFUSED'})=>Response.json(body,{status,headers:{'Cache-Control':'no-store','X-Content-Type-Options':'nosniff'}});
export function createFirstFreeLibraryWorker({fetchImpl=globalThis.fetch,now=Date.now}={}){
  const options={fetchImpl,now};
  const held=createStagedWorker(options),restricted=createFirstFreeLibraryRpcWorker(options);
  return {async fetch(req,env){
    if(req.url===rpcUrl)return restricted.fetch(req,env);
    if(req.url!==freeReadyUrl)return held.fetch(req,env);
    try{
      if(req.method!=='POST'||req.headers.get('content-type')!=='application/json'||req.headers.has('origin')||req.headers.has('content-encoding'))return answer(400);
      if(env?.TARGET_DB!==p.databaseId||env.RUNTIME_SUBJECT!==p.runtimeSubject||env.AUTHORITY_SHA256!==p.authoritySha256||
        env.PRODUCTION_PHASE!==rpcPhase||!firstFreeConfig(env,now())||typeof env.PRODUCTION_DB?.withSession!=='function')return answer(503);
      const token=/^Bearer ([A-Za-z0-9_.-]{1,8192})$/.exec(req.headers.get('authorization')??'');if(!token)return answer(401);
      let raw,v;
      try{raw=await boundedText(req.body,8192);v=JSON.parse(raw);if(canonicalBatch(v)!==raw||!fresh(v,now()))return answer(400);}
      catch{return answer(400);}
      if(v.ops.length!==1||v.ops[0].id!=='installation_read'||v.ops[0].args[0]!==env.FREE_TESTER_FINGERPRINT)return answer(403);
      if(!await authenticateProductionRuntime(token[1],{audience:await freeReadyAudience(raw),now:now(),fetchImpl,freeReady:true,firstFree:true}))return answer(401);
      if(!fresh(v,now())||!firstFreeConfig(env,now()))return answer(503);
      const db=env.PRODUCTION_DB.withSession('first-primary');
      // A read-only atomic snapshot: no nonce or admission row is created.
      const result=await db.batch([db.prepare(identityRead).bind(),db.prepare('SELECT singleton,target_db,runtime_subject,authority_sha256,phase,enabled FROM '+gateTable).bind()]);
      if(result?.length!==2||result.some(x=>x?.success!==true)||!identityMatches(result[0].results))return answer(503);
      const rows=result[1].results,g=rows?.[0];
      if(rows?.length!==1||Object.keys(g??{}).length!==Object.keys(closedGateRow).length||
        !Object.entries(closedGateRow).every(([k,v])=>k==='enabled'?[0,1].includes(g[k]):g[k]===v))return answer(503);
      return answer(200,{nonce:v.nonce,status:g.enabled===1?'FREE_BRIDGE_OPEN':'FREE_BRIDGE_CLOSED'});
    }catch{return answer(503);}
  }};
}
export default createFirstFreeLibraryWorker();
