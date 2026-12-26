import {SQL} from '../../../services/occasion-commerce/commerce-sql.mjs';
import {authenticateRuntime} from '../runtime-d1-fixture/google-identity.mjs';
import {textBounded} from '../runtime-d1-fixture/wire.mjs';
import {workerUrl,ORIGINAL_DB,RUNTIME_SUBJECT,uuid,canonicalBatch,fresh,audience,nonceExpire,nonceInsert,budgetIncrement,projectRows} from './d1-wire.mjs';

const answer=(status,body={status:'REFUSED'})=>Response.json(body,{status,headers:{'Cache-Control':'no-store','X-Content-Type-Options':'nosniff'}});
export function createNetworkD1Worker({fetchImpl=globalThis.fetch,now=Date.now}={}){
  return {async fetch(req,env){
    try{
      const generation=env.NETWORK_FIXTURE_GENERATION===undefined?1:env.NETWORK_FIXTURE_GENERATION==="2"?2:0;
      if(!generation||(generation===2&&env.TARGET_DB===ORIGINAL_DB)||req.url!==workerUrl(generation)||req.method!=='POST'||req.headers.get('content-type')!=='application/json'||
        req.headers.has('origin')||req.headers.has('content-encoding')||
        env.RUNTIME_SUBJECT!==RUNTIME_SUBJECT||!uuid(env.TARGET_DB)||!env.NETWORK_DB)return answer(400);
      const m=/^Bearer ([A-Za-z0-9_.-]{1,8192})$/.exec(req.headers.get('authorization')??'');
      if(!m)return answer(401);
      let raw,v;
      try{
        raw=await textBounded(req.body,8192);v=JSON.parse(raw);
        if(canonicalBatch(v)!==raw||v.targetDb!==env.TARGET_DB||!fresh(v,now()))return answer(400);
      }catch{return answer(400);}
      if(!await authenticateRuntime(m[1],{subject:RUNTIME_SUBJECT,audience:await audience(raw,generation),now:now(),fetchImpl}))return answer(401);
      const stamp=now();
      if(!fresh(v,stamp))return answer(400);
      // Each request is single use, including reads. No automatic retry.
      // The bridge marker and real statements commit or roll back together.
      const db=env.NETWORK_DB,q=(sql,...values)=>db.prepare(sql).bind(...values);
      const rows=await db.batch([q(nonceExpire,stamp),q(nonceInsert,v.nonce,stamp+180000,v.targetDb,RUNTIME_SUBJECT),
        q(budgetIncrement,v.targetDb,RUNTIME_SUBJECT),
        ...v.statements.map(s=>q(SQL[s.id],...s.values))]);
      if(!Array.isArray(rows)||rows.length!==v.statements.length+3||rows[0]?.success!==true||
        rows[1]?.success!==true||rows[1].meta?.changes!==1||rows[2]?.success!==true||rows[2].meta?.changes!==1)return answer(503);
      return answer(200,{status:'BATCH_COMMITTED',rows:projectRows(rows.slice(3),v.statements.length)});
    }catch{return answer(503);}
  }};
}
export default createNetworkD1Worker();
