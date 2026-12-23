// Actual second test fixture only. Durable test-only receipt precedes Ack.
// No production entitlement. All operations called by authenticated Worker.
import {flags} from './ledger-wire.mjs';
import {CONTENT,OBJECT,CONTENT_BYTES} from './artifact.mjs';
export const result=(status,extra={})=>({status,observedState:'NONE',evidenceCount:0,...extra,...flags});
const schema=[
 `CREATE TABLE IF NOT EXISTS bound_fixture_receipt (
 id INTEGER PRIMARY KEY CHECK(id=1),fingerprint TEXT NOT NULL,source TEXT NOT NULL,
 state TEXT NOT NULL CHECK(state IN('PURCHASED_UNACKNOWLEDGED','PURCHASED_ACKNOWLEDGED','CANCELLED')),
 outbox TEXT NOT NULL CHECK(outbox IN('READY','ATTEMPTED','CONFIRMED','REFUSED')),
 attempts INTEGER NOT NULL CHECK(attempts>=0),
 sequence INTEGER NOT NULL CHECK(sequence BETWEEN 1 AND 2),
 last_nonce TEXT NOT NULL, observed_at INTEGER NOT NULL) STRICT`,
 `CREATE TABLE IF NOT EXISTS bound_fixture_grant (
 id INTEGER PRIMARY KEY CHECK(id=1),fingerprint TEXT NOT NULL,source TEXT NOT NULL,
 nonce TEXT NOT NULL,grant_id TEXT NOT NULL,expires INTEGER NOT NULL,
 used INTEGER NOT NULL CHECK(used IN(0,1))) STRICT`,
];
const check=r=>{if(r?.success!==true||!Array.isArray(r.results))throw Error('D1');return r.results[0];};
const changed=r=>{check(r);return r.meta?.changes===1;};
const active=`EXISTS(SELECT 1 FROM bound_fixture_challenge WHERE id=1 AND fingerprint=? AND nonce=? AND expires>? AND used=1)`;
const eligible=`id=1 AND fingerprint=? AND source=? AND last_nonce=?`;
const auth=(c,now)=>[c.fingerprint,c.nonce,now];
const scope=c=>[c.fingerprint,c.source,c.nonce];
async function readObject(bucket){
 if(!bucket)throw Error('R2 not bound');
 const obj=await bucket.get(OBJECT);
 if(!obj||obj.size!==CONTENT_BYTES)throw Error('R2 object mismatch');
 const value=await obj.text();
 if(value!==CONTENT)throw Error('R2 object mismatch');
 return value;
}
export async function completeCommand(db,c,now,bucket){
 const q=(s,...p)=>db.prepare(s).bind(...p);
 const init=()=>schema.map(s=>q(s));
 if(c.op==='PROBE'){
   await readObject(bucket);return result('ARTIFACT_READY');
 }
 if(c.op==='DOWNLOAD'){
   const rows=await db.batch([...init(),q(`UPDATE bound_fixture_grant SET used=1
     WHERE id=1 AND fingerprint=? AND grant_id=? AND expires>? AND used=0
       AND EXISTS(SELECT 1 FROM bound_fixture_receipt r WHERE r.id=1
          AND r.fingerprint=bound_fixture_grant.fingerprint AND r.source=bound_fixture_grant.source
          AND r.state='PURCHASED_ACKNOWLEDGED' AND r.outbox='CONFIRMED')`,c.fingerprint,c.nonce,now)]);
   rows.forEach(check);
   if(!changed(rows[2]))return result('DOWNLOAD_REFUSED');
   return result('TEST_CONTENT_DOWNLOADED',{content:await readObject(bucket)});
 }
 if(c.op==='ACK_ATTEMPT'){
   const rows=await db.batch([...init(),q(`UPDATE bound_fixture_receipt SET outbox='ATTEMPTED',attempts=attempts+1
     WHERE ${eligible} AND state='PURCHASED_UNACKNOWLEDGED' AND outbox='READY' AND observed_at>=? AND ${active}`,
     ...scope(c),now-30000,...auth(c,now))]);
   rows.forEach(check);
   return result(changed(rows[2])?'ACK_ATTEMPT_RECORDED':'ACK_ATTEMPT_REFUSED');
 }
 if(c.op==='GRANT'){
   const rows=await db.batch([...init(),q(`INSERT INTO bound_fixture_grant SELECT 1,?,?,?,?,?,0
     WHERE ${active} AND EXISTS(SELECT 1 FROM bound_fixture_receipt WHERE ${eligible}
       AND state='PURCHASED_ACKNOWLEDGED' AND outbox='CONFIRMED' AND observed_at>=?)
     ON CONFLICT(id) DO UPDATE SET nonce=excluded.nonce,grant_id=excluded.grant_id,expires=excluded.expires,used=0
     WHERE bound_fixture_grant.fingerprint=excluded.fingerprint AND bound_fixture_grant.source=excluded.source
       AND bound_fixture_grant.nonce<>excluded.nonce`,
     c.fingerprint,c.source,c.nonce,c.state,now+120000,...auth(c,now),...scope(c),now-30000)]);
   rows.forEach(check);
   return result(changed(rows[2])?'TEST_GRANT_ISSUED':'GRANT_REFUSED');
 }
 if(c.op!=='FULFILL'||!['PURCHASED_UNACKNOWLEDGED','PURCHASED_ACKNOWLEDGED','CANCELLED'].includes(c.state))
   return result('FULFILLMENT_REFUSED');
 let mutation;
 if(c.state==='PURCHASED_UNACKNOWLEDGED'){
   mutation=q(`INSERT INTO bound_fixture_receipt SELECT 1,?,?,'PURCHASED_UNACKNOWLEDGED','READY',0,1,?,?
     WHERE ${active}
     ON CONFLICT(id) DO UPDATE SET
       outbox=CASE WHEN bound_fixture_receipt.last_nonce=excluded.last_nonce THEN bound_fixture_receipt.outbox ELSE 'READY' END,
       last_nonce=excluded.last_nonce,observed_at=excluded.observed_at
     WHERE bound_fixture_receipt.fingerprint=excluded.fingerprint AND bound_fixture_receipt.source=excluded.source
       AND bound_fixture_receipt.state='PURCHASED_UNACKNOWLEDGED'
       AND excluded.observed_at>=bound_fixture_receipt.observed_at`,c.fingerprint,c.source,c.nonce,c.at,...auth(c,now));
 } else if(c.state==='PURCHASED_ACKNOWLEDGED'){
   // Never manufacture ownership from an unbound acknowledged token.
   mutation=q(`UPDATE bound_fixture_receipt SET state='PURCHASED_ACKNOWLEDGED',outbox='CONFIRMED',
     last_nonce=?,observed_at=? WHERE id=1 AND fingerprint=? AND source=?
     AND state IN('PURCHASED_UNACKNOWLEDGED','PURCHASED_ACKNOWLEDGED')
     AND attempts>0 AND observed_at<=? AND ${active}`,
     c.nonce,c.at,c.fingerprint,c.source,c.at,...auth(c,now));
 }else{
   mutation=q(`INSERT INTO bound_fixture_receipt SELECT 1,?,?,'CANCELLED','REFUSED',0,1,?,?
     WHERE ${active}
     ON CONFLICT(id) DO UPDATE SET state='CANCELLED',outbox='REFUSED',
       sequence=CASE WHEN bound_fixture_receipt.state='CANCELLED' THEN bound_fixture_receipt.sequence ELSE 2 END,
       last_nonce=excluded.last_nonce,observed_at=excluded.observed_at
     WHERE bound_fixture_receipt.fingerprint=excluded.fingerprint AND bound_fixture_receipt.source=excluded.source
       AND excluded.observed_at>=bound_fixture_receipt.observed_at`,
     c.fingerprint,c.source,c.nonce,c.at,...auth(c,now));
 }
 const rows=await db.batch([...init(),mutation,q('SELECT fingerprint,source,state,outbox,attempts,sequence,last_nonce,observed_at FROM bound_fixture_receipt WHERE id=1')]);
 rows.forEach(check);const row=check(rows[3]);
 if(!changed(rows[2])||row?.fingerprint!==c.fingerprint||row.source!==c.source||row.state!==c.state||row.last_nonce!==c.nonce)
   return result('FULFILLMENT_REFUSED');
 return result('TEST_RECEIPT_COMMITTED',{observedState:row.state,evidenceCount:1,outbox:row.outbox,attempts:row.attempts,sequence:row.sequence});
}
