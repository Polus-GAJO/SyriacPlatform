import {authenticateRuntime} from '../runtime-d1-fixture/google-identity.mjs';
import {textBounded} from '../runtime-d1-fixture/wire.mjs';
import {RUNTIME_SUBJECT,nonceExpire,budgetIncrement} from './d1-wire.mjs';
import {ENDPOINT,validTarget,canonicalBatch,fresh,audience,RUNTIME_SQL,projectRows,runtimeNonceInsert} from './restore-runtime-wire.mjs';
const reply=(status,body={status:'REFUSED'})=>Response.json(body,{status,headers:{'Cache-Control':'no-store','X-Content-Type-Options':'nosniff'}});
export function createRestoreRuntimeWorker({fetchImpl=globalThis.fetch,now=Date.now}={}){
  return {async fetch(req,env){
    try{
      if(req.url!==ENDPOINT||req.method!=='POST'||req.headers.get('content-type')!=='application/json'||
        req.headers.has('origin')||req.headers.has('content-encoding')||env.RUNTIME_SUBJECT!==RUNTIME_SUBJECT||
        !validTarget(env.TARGET_DB)||!env.RESTORE_DB||env.LEGACY_READ_DB!==undefined)return reply(400);
      const m=/^Bearer ([A-Za-z0-9_.-]{1,8192})$/.exec(req.headers.get('authorization')??'');
      if(!m)return reply(401);
      let raw,v;
      try{raw=await textBounded(req.body,8192);v=JSON.parse(raw);
        if(canonicalBatch(v)!==raw||v.targetDb!==env.TARGET_DB||!fresh(v,now()))return reply(400);
      }catch{return reply(400);}
      if(!await authenticateRuntime(m[1],{subject:RUNTIME_SUBJECT,audience:await audience(raw),now:now(),fetchImpl}))return reply(401);
      const stamp=now();if(!fresh(v,stamp))return reply(400);
      const db=env.RESTORE_DB,q=(sql,...p)=>db.prepare(sql).bind(...p);
      const rows=await db.batch([q(nonceExpire,stamp),q(runtimeNonceInsert,v.nonce,stamp+180000,v.targetDb,RUNTIME_SUBJECT),
        q(budgetIncrement,v.targetDb,RUNTIME_SUBJECT),...v.statements.map(s=>q(RUNTIME_SQL[s.id],...s.values))]);
      if(!Array.isArray(rows)||rows.length!==3+v.statements.length||rows.slice(0,3).some(r=>r?.success!==true)||
        rows[1].meta?.changes!==1||rows[2].meta?.changes!==1)return reply(503);
      return reply(200,{status:'BATCH_COMMITTED',rows:projectRows(rows.slice(3),v.statements)});
    }catch{return reply(503);}
  }};
}
export default createRestoreRuntimeWorker();
