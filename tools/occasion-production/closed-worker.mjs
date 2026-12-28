// Production bridge: preserve the original held probe, add a read-only
// authenticated closed-gate probe and the reviewed typed RPC route.
import {production as p,identityRead,identityMatches} from './deployment-identity.mjs';
import {exact,fresh,boundedText} from './held-wire.mjs';
import {createHeldWorker} from './held-worker.mjs';
import {authenticateProductionRuntime} from './held-google-identity.mjs';
import {createProductionRpcWorker,gateTable,nonceTable} from './rpc-worker.mjs';
import {rpcPhase,rpcUrl} from './rpc-contract.mjs';
import {closedUrl,closedHealth,closedGateRow,canonicalClosed,closedAudience} from './closed-wire.mjs';
const answer=(status,body={status:'REFUSED'})=>Response.json(body,{status,headers:{'Cache-Control':'no-store','X-Content-Type-Options':'nosniff'}});
export async function readClosedGate(env){
  const db=env.PRODUCTION_DB.withSession('first-primary');
  const results=await db.batch([db.prepare(identityRead),db.prepare('SELECT * FROM '+gateTable),
    db.prepare('SELECT count(*) AS n FROM '+nonceTable)]);
  if(!Array.isArray(results)||results.length!==3||results.some(r=>r?.success!==true)||
    !identityMatches(results[0].results))return false;
  const rows=results[1].results,n=results[2].results;
  if(rows?.length!==1||!exact(rows[0],Object.keys(closedGateRow))||!Object.entries(closedGateRow).every(([k,v])=>rows[0][k]===v)||
    n?.length!==1||n[0].n!==0)return false;
  return true;
}
export function createClosedWorker({fetchImpl=globalThis.fetch,now=Date.now}={}){
  const held=createHeldWorker({fetchImpl,now}),rpc=createProductionRpcWorker({fetchImpl,now});
  return {async fetch(req,env){
    try{
      if(env?.PRODUCTION_PHASE!==rpcPhase||env.TARGET_DB!==p.databaseId||env.RUNTIME_SUBJECT!==p.runtimeSubject||
        env.AUTHORITY_SHA256!==p.authoritySha256)return answer(503);
      if(req.url===p.workerUrl)return held.fetch(req,{...env,PRODUCTION_PHASE:p.phase});
      if(req.url===rpcUrl)return rpc.fetch(req,env);
      if(req.url!==closedUrl||req.method!=='POST'||req.headers.get('content-type')!=='application/json'||
        req.headers.has('origin')||req.headers.has('content-encoding'))return answer(400);
      const token=/^Bearer ([A-Za-z0-9_.-]{1,8192})$/.exec(req.headers.get('authorization')??'');
      if(!token)return answer(401);
      let raw,v;
      try{raw=await boundedText(req.body,1024);v=JSON.parse(raw);
        if(canonicalClosed(v)!==raw||!fresh(v,now()))return answer(400);
      }catch{return answer(400);}
      if(!await authenticateProductionRuntime(token[1],{audience:await closedAudience(raw),now:now(),fetchImpl,closed:true}))return answer(401);
      if(!fresh(v,now()))return answer(400);
      if(!await readClosedGate(env))return answer(503);
      const objects=await env.PRODUCTION_ARCHIVES.list({limit:1});
      if(!Array.isArray(objects?.objects)||objects.objects.length!==0||objects.truncated!==false)return answer(503);
      return answer(200,{...closedHealth,nonce:v.nonce});
    }catch{return answer(503);}
  }};
}
export default createClosedWorker();
