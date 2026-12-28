// Adds only one body-bound authenticated, read-only inventory/gate probe.
// Existing held/closed and disabled typed RPC routes are preserved as-is.
import {production as p} from './deployment-identity.mjs';
import {rpcPhase} from './rpc-contract.mjs';
import {createClosedWorker,readClosedGate} from './closed-worker.mjs';
import {fresh,boundedText} from './held-wire.mjs';
import {authenticateProductionRuntime} from './held-google-identity.mjs';
import {stagedUrl,stagedHealth,stagedInventory,canonicalStaged,stagedAudience} from './staged-wire.mjs';
const answer=(status,body={status:'REFUSED'})=>Response.json(body,{status,headers:{'Cache-Control':'no-store','X-Content-Type-Options':'nosniff'}});
export function createStagedWorker({fetchImpl=globalThis.fetch,now=Date.now}={}){
  const closed=createClosedWorker({fetchImpl,now});
  return {async fetch(req,env){
    if(req.url!==stagedUrl)return closed.fetch(req,env);
    try{
      if(env?.PRODUCTION_PHASE!==rpcPhase||env.TARGET_DB!==p.databaseId||env.RUNTIME_SUBJECT!==p.runtimeSubject||env.AUTHORITY_SHA256!==p.authoritySha256)return answer(503);
      if(req.method!=='POST'||req.headers.get('content-type')!=='application/json'||req.headers.has('origin')||req.headers.has('content-encoding'))return answer(400);
      const token=/^Bearer ([A-Za-z0-9_.-]{1,8192})$/.exec(req.headers.get('authorization')??'');
      if(!token)return answer(401);
      let raw,v;
      try{raw=await boundedText(req.body,2048);v=JSON.parse(raw);if(canonicalStaged(v)!==raw||!fresh(v,now()))return answer(400);}catch{return answer(400);}
      if(!await authenticateProductionRuntime(token[1],{audience:await stagedAudience(raw),now:now(),fetchImpl,staged:true}))return answer(401);
      if(!fresh(v,now()))return answer(400);
      if(!await readClosedGate(env))return answer(503);
      const listed=await env.PRODUCTION_ARCHIVES.list({limit:4});
      if(listed?.truncated!==false||!stagedInventory(listed.objects))return answer(503);
      return answer(200,{...stagedHealth,nonce:v.nonce});
    }catch{return answer(503);}
  }};
}
export default createStagedWorker();
