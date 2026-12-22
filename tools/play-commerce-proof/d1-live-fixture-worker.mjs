// Local loopback diagnostic ONLY; a new, dedicated remote D1 binding.
// Never deploy or use this as a production trust/entitlement endpoint.
import {audience,uuid,validSpki,unhex,hex,evidenceBytes} from './d1-live-fixture-evidence.mjs';
const ttl=15*60_000, maxAge=5*60_000, futureSkew=60_000;
const result=(status,row)=>({status,observedState:row?.state??'NONE',evidenceCount:row?.evidence_count??0,
  grantsRealEntitlement:false,permitsAcknowledgement:false,permitsOccasionDownload:false});
const schema=[
  `CREATE TABLE IF NOT EXISTS operator_d1_meta(
     id INTEGER PRIMARY KEY CHECK(id=1), issuer TEXT NOT NULL, database_id TEXT NOT NULL
   ) STRICT`,
  `CREATE TABLE IF NOT EXISTS operator_d1_challenges(
     nonce TEXT PRIMARY KEY, issued_at INTEGER NOT NULL, expires_at INTEGER NOT NULL, consumed INTEGER NOT NULL CHECK(consumed IN(0,1))
   ) STRICT`,
  `CREATE TABLE IF NOT EXISTS operator_d1_evidence(
     id INTEGER PRIMARY KEY CHECK(id=1), source_hmac TEXT NOT NULL, order_hmac TEXT NOT NULL,
     state TEXT NOT NULL CHECK(state IN('ACKNOWLEDGED_TEST','CANCELLED_TEST')),
     observed_at INTEGER NOT NULL, accepted_nonce TEXT NOT NULL UNIQUE, evidence_digest TEXT NOT NULL,
     evidence_count INTEGER NOT NULL CHECK(evidence_count>0)
   ) STRICT`,
];
export async function createD1FixtureEvidence(db,{issuerSpki,databaseId,now=Date.now}={}){
  if(!validSpki(issuerSpki)||!uuid(databaseId))throw new Error('fixed issuer and database required');
  const spki=unhex(issuerSpki);
  const key=await crypto.subtle.importKey('spki',spki,{name:'ECDSA',namedCurve:'P-256'},false,['verify']);
  const issuer=hex(await crypto.subtle.digest('SHA-256',spki));
  const q=(s,...p)=>db.prepare(s).bind(...p);
  async function batch(stmts){
    const rows=await db.batch(stmts);
    if(!Array.isArray(rows)||rows.length!==stmts.length||rows.some(r=>r?.success!==true||!Array.isArray(r.results)))
      throw new Error('D1 uncertainty');
    return rows;
  }
  const read=q('SELECT state,evidence_count FROM operator_d1_evidence WHERE id=1');
  const meta=q('SELECT issuer,database_id FROM operator_d1_meta WHERE id=1');
  async function initialize(){
    const rows=await batch([...schema.map(s=>q(s)),q('INSERT OR IGNORE INTO operator_d1_meta VALUES(1,?,?)',issuer,databaseId),meta]);
    const m=rows.at(-1).results[0];
    if(m?.issuer!==issuer||m.database_id!==databaseId)throw new Error('issuer/database pin mismatch');
  }
  async function challenge(){
    await initialize();
    const nonce=hex(crypto.getRandomValues(new Uint8Array(32))),issued=now(),expires=issued+ttl;
    await batch([q(`INSERT INTO operator_d1_challenges
      SELECT ?,?,?,0 WHERE EXISTS(SELECT 1 FROM operator_d1_meta WHERE id=1 AND issuer=? AND database_id=?)`,
      nonce,issued,expires,issuer,databaseId)]);
    return {...result('READY_FOR_SIGNED_TEST_EVIDENCE'),challenge:databaseId+':'+nonce};
  }
  async function accept(envelope){
    let e, stamp, digest;
    try{
      if(!envelope||typeof envelope!=='object'||Object.keys(envelope).length!==2||
        !Object.hasOwn(envelope,'evidence')||!Object.hasOwn(envelope,'signature')||
        typeof envelope.signature!=='string'||!/^[a-f0-9]{128}$/.test(envelope.signature))return result('REJECTED_INPUT');
      e=envelope.evidence; const bytes=evidenceBytes(e);
      if(e.databaseId!==databaseId||e.issuer!==issuer)return result('REJECTED_SCOPE');
      stamp=now();
      if(!Number.isSafeInteger(stamp)||e.observedAt<stamp-maxAge||e.observedAt>stamp+futureSkew)return result('REJECTED_FRESHNESS');
      if(!await crypto.subtle.verify({name:'ECDSA',hash:'SHA-256'},key,unhex(envelope.signature),bytes))return result('REJECTED_SIGNATURE');
      digest=hex(await crypto.subtle.digest('SHA-256',bytes));
    }catch{return result('REJECTED_INPUT');}
    try{
      await initialize();
      // Atomic conditional batch. Only a current challenge, matching issuer,
      // pinned source/order, and strictly newer positive may write. A
      // matching cancellation is terminal, including a late cancellation.
      // Duplicate nonce is never used to create a second record.
      const rows=await batch([
        q(`INSERT INTO operator_d1_evidence
          SELECT 1,?,?,?,?,?,?,1
          WHERE EXISTS(SELECT 1 FROM operator_d1_meta WHERE id=1 AND issuer=? AND database_id=?)
          AND EXISTS(SELECT 1 FROM operator_d1_challenges WHERE nonce=? AND consumed=0 AND expires_at>? AND ?<=expires_at AND ?>=issued_at-60000)
          ON CONFLICT(id) DO UPDATE SET state=excluded.state,
             observed_at=max(operator_d1_evidence.observed_at,excluded.observed_at),
             accepted_nonce=excluded.accepted_nonce,evidence_digest=excluded.evidence_digest,evidence_count=operator_d1_evidence.evidence_count+1
          WHERE operator_d1_evidence.source_hmac=excluded.source_hmac AND operator_d1_evidence.order_hmac=excluded.order_hmac
          AND (excluded.state='CANCELLED_TEST' OR
               (operator_d1_evidence.state!='CANCELLED_TEST' AND excluded.observed_at>operator_d1_evidence.observed_at))`,
          e.source,e.order,e.state,e.observedAt,e.nonce,digest,issuer,databaseId,e.nonce,stamp,e.observedAt,e.observedAt),
        q(`UPDATE operator_d1_challenges SET consumed=1 WHERE nonce=? AND consumed=0 AND
           EXISTS(SELECT 1 FROM operator_d1_evidence WHERE id=1 AND accepted_nonce=? AND source_hmac=? AND order_hmac=? AND evidence_digest=?)`,
          e.nonce,e.nonce,e.source,e.order,digest),
        q('SELECT state,evidence_count,accepted_nonce,evidence_digest FROM operator_d1_evidence WHERE id=1'),
      ]);
      const row=rows[2].results[0];
      if(row?.accepted_nonce!==e.nonce||row.evidence_digest!==digest)return result('REJECTED_REPLAY_STALE_OR_BINDING',row);
      // A replay of the same committed envelope returns the existing
      // diagnostic observation, never increments the record count.
      return result('TEST_EVIDENCE_RECORDED',row);
    }catch{return result('STORAGE_ERROR');}
  }
  async function status(){try{await initialize();return result('DURABLE_TEST_EVIDENCE_READ',(await batch([read]))[0].results[0]);}
    catch{return result('STORAGE_ERROR');}}
  return {challenge,accept,status};
}
async function bodyText(request){
  if(!request.body)return '';
  const reader=request.body.getReader();const chunks=[];let size=0;
  try{
    while(true){const {done,value}=await reader.read();if(done)break;
      size+=value.byteLength;if(size>4096)throw new Error('limit');chunks.push(value);}
    const output=new Uint8Array(size);let offset=0;
    for(const p of chunks){output.set(p,offset);offset+=p.byteLength;}
    return new TextDecoder('utf-8',{fatal:true}).decode(output);
  }finally{try{await reader.cancel();}catch{}reader.releaseLock();}
}
export default {
  async fetch(request,env){
    const url=new URL(request.url);
    if(url.hostname!=='127.0.0.1'||url.port!=='8792'||request.method!=='POST'||
      request.headers.has('origin')||url.search||!['/challenge','/accept','/status'].includes(url.pathname))
      return new Response('Not found',{status:404});
    try{
      const text=await bodyText(request);
      if(url.pathname!=='/accept'&&text!=='')return new Response('Not found',{status:404});
      const l=await createD1FixtureEvidence(env.LIVE_PROOF_DB,{issuerSpki:env.ISSUER_SPKI,databaseId:env.TARGET_DB});
      const value=url.pathname==='/challenge'?await l.challenge():url.pathname==='/status'?await l.status():await l.accept(JSON.parse(text));
      return Response.json(value,{headers:{'Cache-Control':'no-store'}});
    }catch{return Response.json(result('STOPPED'),{status:400,headers:{'Cache-Control':'no-store'}});}
  },
};
