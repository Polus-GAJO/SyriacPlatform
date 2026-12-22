// Dedicated diagnostic Worker; no rights or content access. All D1 writes
// require a Google-signed identity token for the exact canonical body.
import {canonicalProof,boundAudience,validEndpoint,validSubject,freshProof,textBounded,sha256,noRights} from './wire.mjs';
import {authenticateRuntime} from './google-identity.mjs';
const result=(status,state='NONE',count=0)=>({status,observedState:state,evidenceCount:count,...noRights});
const schema=[
  `CREATE TABLE IF NOT EXISTS runtime_d1_fixture_meta(
    id INTEGER PRIMARY KEY CHECK(id=1), subject TEXT NOT NULL, target_db TEXT NOT NULL) STRICT`,
  `CREATE TABLE IF NOT EXISTS runtime_d1_fixture_observation(
    id INTEGER PRIMARY KEY CHECK(id=1), source TEXT NOT NULL,
    state TEXT NOT NULL CHECK(state IN('ACKNOWLEDGED_TEST','CANCELLED_TEST')),
    observed_at INTEGER NOT NULL, digest TEXT NOT NULL,
    evidence_count INTEGER NOT NULL CHECK(evidence_count>=1)) STRICT`,
];
const uuid=s=>typeof s==='string'&&/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/.test(s);
export async function recordEvidence(db,{subject,targetDb,proof,digest}) {
  // Called only after authentication. Pin the new table to the dedicated
  // runtime identity and isolated DB. No access to existing operator tables.
  const q=(sql,...params)=>db.prepare(sql).bind(...params);
  const rows=await db.batch([
    ...schema.map(s=>q(s)),
    q('INSERT OR IGNORE INTO runtime_d1_fixture_meta VALUES(1,?,?)',subject,targetDb),
    q(`INSERT INTO runtime_d1_fixture_observation
      SELECT 1,?,?,?,?,1
      WHERE EXISTS(SELECT 1 FROM runtime_d1_fixture_meta WHERE id=1 AND subject=? AND target_db=?)
      ON CONFLICT(id) DO UPDATE SET state=excluded.state,
       observed_at=max(runtime_d1_fixture_observation.observed_at,excluded.observed_at),
       digest=excluded.digest,evidence_count=runtime_d1_fixture_observation.evidence_count+1
      WHERE runtime_d1_fixture_observation.source=excluded.source
      AND runtime_d1_fixture_observation.digest!=excluded.digest
      AND runtime_d1_fixture_observation.state!='CANCELLED_TEST'
      AND (excluded.state='CANCELLED_TEST' OR excluded.observed_at>runtime_d1_fixture_observation.observed_at)`,
    proof.source,proof.state,proof.observedAt,digest,subject,targetDb),
    q(`SELECT state,source,digest,evidence_count FROM runtime_d1_fixture_observation
      WHERE id=1 AND EXISTS(SELECT 1 FROM runtime_d1_fixture_meta WHERE id=1 AND subject=? AND target_db=?)`,subject,targetDb),
  ]);
  if(!Array.isArray(rows)||rows.length!==5||rows.some(r=>r?.success!==true||!Array.isArray(r.results)))
    throw new Error('D1 response');
  const row=rows[4].results[0];
  if(!row||row.source!==proof.source||row.digest!==digest)
    return result('REJECTED_BINDING_OR_STALE',row?.state,row?.evidence_count);
  return result('RUNTIME_TEST_EVIDENCE_RECORDED',row.state,row.evidence_count);
}
function json(body,status=200) {return Response.json(body,{status,headers:{'Cache-Control':'no-store'}});}
export function createRuntimeWorker({fetchImpl=globalThis.fetch,now=Date.now}={}) {
  return {async fetch(request,env) {
    try {
      if(request.method!=='POST'||!validEndpoint(request.url)||request.headers.has('origin')||
        request.headers.has('content-encoding')||request.headers.get('content-type')!=='application/json'||
        !validSubject(env.RUNTIME_SUBJECT)||!uuid(env.TARGET_DB)||!env.RUNTIME_PROOF_DB)
        return json(result('REJECTED_REQUEST'),400);
      const m=/^Bearer ([A-Za-z0-9_.-]{1,8192})$/.exec(request.headers.get('authorization')??'');
      if(!m)return json(result('UNAUTHENTICATED'),401);
      let raw,proof;
      try {
        raw=await textBounded(request.body,2048);proof=JSON.parse(raw);
        if(canonicalProof(proof)!==raw||!freshProof(proof,now()))return json(result('REJECTED_PROOF'),400);
      }catch{return json(result('REJECTED_PROOF'),400);}
      if(!await authenticateRuntime(m[1],{subject:env.RUNTIME_SUBJECT,audience:await boundAudience(request.url,raw),now:now(),fetchImpl}))
        return json(result('UNAUTHENTICATED'),401);
      // No unauthenticated request can reach D1. Recheck freshness after JWKS.
      if(!freshProof(proof,now()))return json(result('REJECTED_PROOF'),400);
      const value=await recordEvidence(env.RUNTIME_PROOF_DB,{subject:env.RUNTIME_SUBJECT,targetDb:env.TARGET_DB,proof,digest:await sha256(raw)});
      return json(value,value.status==='RUNTIME_TEST_EVIDENCE_RECORDED'?200:409);
    }catch{return json(result('INDETERMINATE'),503);}
  }};
}
export default createRuntimeWorker();
