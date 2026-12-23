// Separate test-only tables in the existing isolated proof D1.
// A verified runtime identity is required before ANY D1 operation.
import {completeCommand} from './fulfillment-ledger.mjs';
import {authenticateRuntime} from '../runtime-d1-fixture/google-identity.mjs';
import {textBounded} from '../runtime-d1-fixture/wire.mjs';
import {DB_ID,SUBJECT,ENDPOINT,canonicalCommand,fresh,audience,flags} from './ledger-wire.mjs';
const schema=[
 `CREATE TABLE IF NOT EXISTS bound_fixture_installation (
   id INTEGER PRIMARY KEY CHECK(id=1), fingerprint TEXT NOT NULL) STRICT`,
 `CREATE TABLE IF NOT EXISTS bound_fixture_challenge (
   id INTEGER PRIMARY KEY CHECK(id=1), fingerprint TEXT NOT NULL, nonce TEXT NOT NULL,
   issued_at INTEGER NOT NULL, expires INTEGER NOT NULL, used INTEGER NOT NULL CHECK(used IN(0,1,2))) STRICT`,
 `CREATE TABLE IF NOT EXISTS bound_fixture_observation (
   id INTEGER PRIMARY KEY CHECK(id=1), fingerprint TEXT NOT NULL, source TEXT NOT NULL,
   state TEXT NOT NULL CHECK(state IN('PURCHASED_UNACKNOWLEDGED','PURCHASED_ACKNOWLEDGED','CANCELLED')),
   evidence_count INTEGER NOT NULL CHECK(evidence_count>=1), last_nonce TEXT NOT NULL) STRICT`,
];
const result=(status,state='NONE',count=0)=>({status,observedState:state,evidenceCount:count,...flags});
const qrow=r=>{if(!r||r.success!==true||!Array.isArray(r.results))throw Error('D1');return r.results[0];};
const changed=r=>{if(qrow(r)!==undefined||!Number.isInteger(r.meta?.changes))throw Error('D1 changes');return r.meta.changes===1;};
export async function applyBoundCommand(db,c,now){
  const q=(sql,...args)=>db.prepare(sql).bind(...args);
  const init=()=>schema.map(s=>q(s));
  const eligible=`id=1 AND fingerprint=? AND nonce=? AND expires>? AND used=1`;
  if(c.op==='ISSUE'){
    const rows=await db.batch([...init(),
      q('INSERT OR IGNORE INTO bound_fixture_installation VALUES(1,?)',c.fingerprint),
      q(`INSERT INTO bound_fixture_challenge SELECT 1,?,?,?,?,0
        WHERE EXISTS(SELECT 1 FROM bound_fixture_installation WHERE id=1 AND fingerprint=?)
        ON CONFLICT(id) DO UPDATE SET fingerprint=excluded.fingerprint,nonce=excluded.nonce,issued_at=excluded.issued_at,expires=excluded.expires,used=0
        WHERE bound_fixture_challenge.fingerprint=excluded.fingerprint AND
        (bound_fixture_challenge.used=0 OR bound_fixture_challenge.used=2 OR bound_fixture_challenge.expires<=?)
        AND bound_fixture_challenge.nonce<>excluded.nonce AND excluded.issued_at>bound_fixture_challenge.issued_at`,c.fingerprint,c.nonce,c.at,now+300000,c.fingerprint,now),
      q('SELECT fingerprint,nonce,expires,used FROM bound_fixture_challenge WHERE id=1')
    ]);
    rows.forEach(qrow);const row=qrow(rows[5]);
    return row?.fingerprint===c.fingerprint&&row.nonce===c.nonce&&row.used===0&&row.expires>now
      ?result('CHALLENGE_ISSUED'):result('CHALLENGE_REFUSED');
  }
  if(c.op==='CONSUME'){
    const rows=await db.batch([...init(),q(`UPDATE bound_fixture_challenge SET used=1
      WHERE id=1 AND fingerprint=? AND nonce=? AND expires>? AND used=0`,c.fingerprint,c.nonce,now)]);
    rows.forEach(qrow);return result(changed(rows[3])?'CHALLENGE_CONSUMED':'CHALLENGE_REFUSED');
  }
  if(c.op==='FINISH'){
    const rows=await db.batch([...init(),q(`UPDATE bound_fixture_challenge SET used=2 WHERE ${eligible}`,c.fingerprint,c.nonce,now)]);
    rows.forEach(qrow);return result(changed(rows[3])?'CHALLENGE_FINISHED':'CHALLENGE_REFUSED');
  }
  if(c.op!=='OBSERVE')return result('REJECTED');
  if(c.state==='PENDING'||c.state==='INDETERMINATE') {
    // Consume/finish the attempt but do not produce or overwrite a positive observation.
    const rows=await db.batch([...init(),q(`UPDATE bound_fixture_challenge SET used=2 WHERE ${eligible}`,c.fingerprint,c.nonce,now)]);
    rows.forEach(qrow);return result(changed(rows[3])?c.state:'CHALLENGE_REFUSED');
  }
  const rows=await db.batch([...init(),
    q(`INSERT INTO bound_fixture_observation SELECT 1,?,?,?,1,?
      WHERE EXISTS(SELECT 1 FROM bound_fixture_challenge WHERE ${eligible})
        AND (?<>'PURCHASED_ACKNOWLEDGED' OR EXISTS(SELECT 1 FROM bound_fixture_observation WHERE id=1 AND fingerprint=? AND source=? AND state IN('PURCHASED_UNACKNOWLEDGED','PURCHASED_ACKNOWLEDGED')))
      ON CONFLICT(id) DO UPDATE SET state=excluded.state,
        evidence_count=bound_fixture_observation.evidence_count+1,last_nonce=excluded.last_nonce
      WHERE bound_fixture_observation.fingerprint=excluded.fingerprint
        AND bound_fixture_observation.source=excluded.source
        AND bound_fixture_observation.state<>'CANCELLED'
        AND NOT (bound_fixture_observation.state='PURCHASED_ACKNOWLEDGED' AND excluded.state='PURCHASED_UNACKNOWLEDGED')
        AND bound_fixture_observation.last_nonce<>excluded.last_nonce`,
      c.fingerprint,c.source,c.state,c.nonce,c.fingerprint,c.nonce,now,c.state,c.fingerprint,c.source),
    q(`UPDATE bound_fixture_challenge SET used=2 WHERE ${eligible}`,c.fingerprint,c.nonce,now),
    q('SELECT fingerprint,source,state,evidence_count,last_nonce FROM bound_fixture_observation WHERE id=1')]);
  rows.forEach(qrow);
  const row=qrow(rows[5]);
  if(row?.fingerprint!==c.fingerprint||row.source!==c.source||row.state!==c.state||row.last_nonce!==c.nonce)
    return result('OBSERVATION_REFUSED');
  return result('BOUND_TEST_OBSERVATION_RECORDED',row.state,row.evidence_count);
}
const reply=(body,status)=>Response.json(body,{status,headers:{'Cache-Control':'no-store'}});
export function createBoundLedgerWorker({fetchImpl=globalThis.fetch,now=Date.now}={}){
  return {async fetch(request,env){
    try{
      if(request.url!==ENDPOINT||request.method!=='POST'||request.headers.has('origin')||request.headers.has('content-encoding')||
        request.headers.get('content-type')!=='application/json'||env.RUNTIME_SUBJECT!==SUBJECT||env.TARGET_DB!==DB_ID||!env.BOUND_DB)
        return reply(result('REJECTED_REQUEST'),400);
      const m=/^Bearer ([A-Za-z0-9_.-]{1,8192})$/.exec(request.headers.get('authorization')??'');
      if(!m)return reply(result('UNAUTHENTICATED'),401);
      let raw,c;
      try{raw=await textBounded(request.body,2048);c=JSON.parse(raw);if(canonicalCommand(c)!==raw||!fresh(c,now()))throw Error();}
      catch{return reply(result('REJECTED_COMMAND'),400);}
      if(!await authenticateRuntime(m[1],{subject:SUBJECT,audience:await audience(raw),now:now(),fetchImpl}))
        return reply(result('UNAUTHENTICATED'),401);
      if(!fresh(c,now()))return reply(result('REJECTED_COMMAND'),400);
      const operation=['FULFILL','ACK_ATTEMPT','GRANT','DOWNLOAD','PROBE'].includes(c.op);
      return reply(operation?await completeCommand(env.BOUND_DB,c,now(),env.BOUND_R2):await applyBoundCommand(env.BOUND_DB,c,now()),200);
    }catch{return reply(result('INDETERMINATE'),503);}
  }};
}
export default createBoundLedgerWorker();
