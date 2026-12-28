// Explicitly held: exactly one authenticated, body-bound storage status
// probe. NO remote SQL, write, object read, signed URL or commerce route.
import {production as p,identityRead,identityMatches,heldHealth} from './deployment-identity.mjs';
import {canonicalProbe,fresh,audience,boundedText} from './held-wire.mjs';
import {authenticateProductionRuntime} from './held-google-identity.mjs';
const answer=(status,body={status:'REFUSED'})=>Response.json(body,{status,headers:{'Cache-Control':'no-store','X-Content-Type-Options':'nosniff'}});
export function createHeldWorker({fetchImpl=globalThis.fetch,now=Date.now}={}){
  return {async fetch(req,env){
    try{
      if(req.url!==p.workerUrl||req.method!=='POST'||req.headers.get('content-type')!=='application/json'||
        req.headers.has('origin')||req.headers.has('content-encoding'))return answer(400);
      if(env?.TARGET_DB!==p.databaseId||env?.RUNTIME_SUBJECT!==p.runtimeSubject||
        env?.AUTHORITY_SHA256!==p.authoritySha256||env?.PRODUCTION_PHASE!==p.phase||
        !env.PRODUCTION_DB||!env.PRODUCTION_ARCHIVES)return answer(503);
      const token=/^Bearer ([A-Za-z0-9_.-]{1,8192})$/.exec(req.headers.get('authorization')??'');
      if(!token)return answer(401);
      let raw,v;
      try{raw=await boundedText(req.body,1024);v=JSON.parse(raw);
        if(canonicalProbe(v)!==raw||!fresh(v,now()))return answer(400);
      }catch{return answer(400);}
      if(!await authenticateProductionRuntime(token[1],{audience:await audience(raw),now:now(),fetchImpl}))return answer(401);
      if(!fresh(v,now()))return answer(400);
      const result=await env.PRODUCTION_DB.prepare(identityRead).all();
      if(result?.success!==true||!identityMatches(result.results))return answer(503);
      const objects=await env.PRODUCTION_ARCHIVES.list({limit:1});
      if(!Array.isArray(objects?.objects)||objects.objects.length!==0||objects.truncated!==false)return answer(503);
      return answer(200,{...heldHealth,nonce:v.nonce});
    }catch{return answer(503);}
  }};
}
export default createHeldWorker();
