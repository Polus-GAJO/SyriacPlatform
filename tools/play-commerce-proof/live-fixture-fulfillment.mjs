// MO.6.4D.4: controlled operator-only live test fixture.
// The receipt IS the diagnostic item; never an Occasion license, app
// ownership, download or production entitlement. No public endpoint.
// Uses an explicit Console order/token pair, not automated device binding.
import {DatabaseSync} from 'node:sqlite';
import {createHmac,randomBytes} from 'node:crypto';
import {verifyFixturePurchase,FIXTURE_PACKAGE,FIXTURE_PRODUCT,FIXTURE_OPTION} from './verify-fixture-purchase.mjs';

const validToken=t=>typeof t==='string'&&/^[\x21-\x7e]{1,4096}$/.test(t)&&t!=='.'&&t!=='..';
const validOrder=o=>typeof o==='string'&&/^GPA\.\d{4}-\d{4}-\d{4}-\d{5}$/.test(o);
const positive='SIMULATED_PURCHASED_UNACKNOWLEDGED';
const confirmed='SIMULATED_PURCHASED_ALREADY_ACKNOWLEDGED';

export function openOperatorFixture(path,{key,lookup,acknowledge,now=Date.now}={}){
  if (!(key instanceof Uint8Array)||key.length!==32||typeof lookup!=='function'||
      (acknowledge!==undefined&&typeof acknowledge!=='function')) throw new Error('invalid operator boundary');
  const secret=Buffer.from(key);
  const hmac=(domain,value)=>createHmac('sha256',secret).update(domain+'\n'+FIXTURE_PACKAGE+'\n'+value).digest('hex');
  const db=new DatabaseSync(path);
  try{
    db.exec(`PRAGMA journal_mode=DELETE; PRAGMA synchronous=FULL;
      CREATE TABLE IF NOT EXISTS actual_fixture_meta(id INTEGER PRIMARY KEY CHECK(id=1),key_marker TEXT NOT NULL) STRICT;
      CREATE TABLE IF NOT EXISTS actual_fixture_receipts(
        source_id TEXT PRIMARY KEY, order_id_hmac TEXT UNIQUE NOT NULL, receipt_id TEXT UNIQUE,
        verdict TEXT NOT NULL CHECK(verdict IN ('NONE','FULFILLED','CANCELLED')),
        outbox TEXT NOT NULL CHECK(outbox IN ('NONE','READY','BLOCKED','ATTEMPTED','CONFIRMED','REFUSED')),
        attempts INTEGER NOT NULL CHECK(attempts>=0)
      ) STRICT;
      CREATE TABLE IF NOT EXISTS actual_fixture_ack_scope(
        id INTEGER PRIMARY KEY CHECK(id=1),source_id TEXT NOT NULL
      ) STRICT;`);
    const marker=hmac('SyriacPlatform/OperatorFixture/Key/v1','marker');
    db.prepare('INSERT OR IGNORE INTO actual_fixture_meta VALUES(1,?)').run(marker);
    if(db.prepare('SELECT key_marker FROM actual_fixture_meta WHERE id=1').get()?.key_marker!==marker)
      throw new Error('wrong fixture key');
  }catch(e){db.close();secret.fill(0);throw e;}
  const ackScope=db.prepare('SELECT source_id FROM actual_fixture_ack_scope WHERE id=1');
  const pinAck=db.prepare('INSERT OR IGNORE INTO actual_fixture_ack_scope VALUES(1,?)');
  const get=db.prepare('SELECT * FROM actual_fixture_receipts WHERE source_id=?');
  const byOrder=db.prepare('SELECT * FROM actual_fixture_receipts WHERE order_id_hmac=?');
  const put=db.prepare(`INSERT INTO actual_fixture_receipts VALUES(?,?,?,?,?,?)
    ON CONFLICT(source_id) DO UPDATE SET receipt_id=excluded.receipt_id,verdict=excluded.verdict,
      outbox=excluded.outbox,attempts=excluded.attempts`);
  function tx(fn){
    db.exec('BEGIN IMMEDIATE');
    try{const result=fn();db.exec('COMMIT');return result;}
    catch(e){try{db.exec('ROLLBACK');}catch{}throw e;}
  }
  const result=(status,row,http=null)=>Object.freeze({
    status,fixtureReceiptId:row?.receipt_id??null,
    fixtureReceiptState:row?.verdict??'NONE',acknowledgementOutbox:row?.outbox??'NONE',
    acknowledgementAttempts:row?.attempts??0,acknowledgementHttpStatus:http,
    grantsRealEntitlement:false,permitsOccasionDownload:false,
  });
  let busy=false;
  async function observed(token,orderId){
    let matches=false;
    const p=await verifyFixturePurchase(token,async scope=>{
      const reply=await lookup(scope);
      if(reply?.status===200&&typeof reply.body==='string'&&reply.body.length<=65536){
        try{matches=JSON.parse(reply.body)?.orderId===orderId;}catch{}
      }
      return reply;
    });
    if(![positive,confirmed,'PENDING','CANCELLED'].includes(p.status)) return 'UNVERIFIED';
    return matches?p.status:'ORDER_MISMATCH';
  }
  // One process is serialized here; the Cloud Shell launcher also holds
  // an exclusive OS file lock across process restarts/parallel invocations.
  async function run({token,orderId,allowAcknowledgement=false}={}){
    if(busy||!validToken(token)||!validOrder(orderId)||typeof allowAcknowledgement!=='boolean'||
       (allowAcknowledgement&&typeof acknowledge!=='function')) return result('REJECTED_INPUT_OR_BUSY');
    busy=true;
    let source,order,ackHttp=null;
    try{
      source=hmac('SyriacPlatform/OperatorFixture/Source/v1',token);
      order=hmac('SyriacPlatform/OperatorFixture/Order/v1',orderId);
      if(allowAcknowledgement&&ackScope.get()?.source_id&&ackScope.get().source_id!==source)
        return result('ONE_TEST_ORDER_LIMIT');
      const before=get.get(source), other=byOrder.get(order);
      if((before&&before.order_id_hmac!==order)||(other&&other.source_id!==source))
        return result('REJECTED_BINDING');
      const settle=state=>tx(()=>{
        const existing=get.get(source), previousOrder=byOrder.get(order);
        if((existing&&existing.order_id_hmac!==order)||(previousOrder&&previousOrder.source_id!==source))
          return {status:'REJECTED_BINDING',row:null};
        if(existing?.verdict==='CANCELLED') return {status:'CANCELLED',row:existing};
        let id=existing?.receipt_id??null, verdict=existing?.verdict??'NONE',
          box=existing?.outbox??'NONE', attempts=existing?.attempts??0;
        let status=state;
        if(state==='CANCELLED'){verdict='CANCELLED';box='REFUSED';}
        else if(state===positive){
          if(box==='CONFIRMED') return {status:'ACK_CONTRADICTION',row:existing};
          id??=randomBytes(16).toString('hex');
          verdict='FULFILLED';box='READY';status='FIXTURE_RECEIPT_COMMITTED';
        }else if(state===confirmed){
          if(!id||verdict!=='FULFILLED') return {status:'UNBOUND_ACKNOWLEDGED',row:null};
          box='CONFIRMED';status='ACKNOWLEDGEMENT_CONFIRMED';
        }else{
          // No positive or cancellation evidence: preserve historical receipt
          // but never treat it as fresh confirmation or dispatch permission.
          if(verdict==='FULFILLED'&&box!=='CONFIRMED') box='BLOCKED';
          if(!existing) return {status:state,row:null};
        }
        put.run(source,order,id,verdict,box,attempts);
        return {status,row:get.get(source)};
      });
      const first=settle(await observed(token,orderId));
      if(first.status!=='FIXTURE_RECEIPT_COMMITTED'||!allowAcknowledgement)
        return result(first.status,first.row);
      // Independent fresh authoritative read after durable fixture fulfillment.
      const start=now();
      const fresh=settle(await observed(token,orderId));
      const finish=now();
      if(fresh.status!=='FIXTURE_RECEIPT_COMMITTED') return result(fresh.status,fresh.row);
      if(!Number.isSafeInteger(start)||!Number.isSafeInteger(finish)||finish<start||finish-start>=30000)
        return result('FRESHNESS_REFUSED',fresh.row);
      // Re-read in the transaction; persist attempt BEFORE external write.
      const ready=tx(()=>{
        const row=get.get(source);
        if(!row||row.verdict!=='FULFILLED'||row.outbox!=='READY'||
          !row.receipt_id||row.receipt_id!==first.row.receipt_id) return false;
        pinAck.run(source);
        if(ackScope.get()?.source_id!==source) return false;
        put.run(source,order,row.receipt_id,row.verdict,'ATTEMPTED',row.attempts+1);
        return true;
      });
      if(!ready)return result('DURABLE_FULFILLMENT_REFUSED',get.get(source));
      try{
        const reply=await acknowledge(Object.freeze({packageName:FIXTURE_PACKAGE,
          productId:FIXTURE_PRODUCT,purchaseOptionId:FIXTURE_OPTION,token}));
        if(Number.isInteger(reply?.status)&&reply.status>=100&&reply.status<=599) ackHttp=reply.status;
      }catch{ /* no secret-bearing error, still recheck */ }
      // An HTTP success does not prove a purchase was acknowledged.
      // On uncertainty do not auto-retry; operator can explicitly rerun
      // using the same pair and fresh reads, never create a new receipt.
      const after=settle(await observed(token,orderId));
      if(after.status==='FIXTURE_RECEIPT_COMMITTED') return result('ACK_NOT_CONFIRMED',after.row,ackHttp);
      return result(after.status,after.row,ackHttp);
    }catch{
      // No raw DB/provider errors, IDs or tokens in output.
      return result('OPERATOR_STORAGE_OR_TRANSPORT_ERROR');
    }finally{busy=false;}
  }
  return Object.freeze({run,close(){db.close();secret.fill(0);}});
}
