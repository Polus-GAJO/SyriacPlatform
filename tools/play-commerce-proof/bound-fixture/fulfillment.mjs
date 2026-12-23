// Test-only orchestration. No acknowledgement until durable correlated
// receipt and a fresh verified read. No download before confirmed re-read.
import {randomBytes} from 'node:crypto';
import {sourceOf} from './protocol.mjs';
import {flags} from './ledger-wire.mjs';
const result=(status,extra={})=>({status,...extra,...flags});
export function createTestFulfillment({ledger,provider,authority,ackEnabled=false,now=Date.now}){
 if(typeof authority!=='function')throw Error('test authority required');
 return async function fulfill(p,nonce,token){
   const source=sourceOf(token);
   const record=async state=>ledger('FULFILL',p,nonce,source,state);
   const observe=async()=>{
     const start=now();const r=await provider.read(token,p.correlation);
     if(r.http!==200||now()-start>=30000||now()<start)return 'INDETERMINATE';
     return r.state;
   };
   try{
     let state=await observe(),rec;
     const denial=async()=>{
       const r=await record('CANCELLED');
       if(r.status!=='TEST_RECEIPT_COMMITTED')return result('FULFILLMENT_REFUSED');
       return result('TEST_PURCHASE_CANCELLED',{observedState:'CANCELLED',...authority({
         fingerprint:p.fingerprint,nonce,grant:'0'.repeat(64),sequence:r.sequence,state:'DENIED_TEST'})});
     };
     if(state==='CANCELLED')return await denial();
     if(state==='PENDING')return result('TEST_PAYMENT_PENDING');
     if(!['PURCHASED_UNACKNOWLEDGED','PURCHASED_ACKNOWLEDGED'].includes(state))return result('PURCHASE_NOT_VERIFIED');
     rec=await record(state);
     if(rec.status!=='TEST_RECEIPT_COMMITTED')return result('FULFILLMENT_REFUSED');
     if(state==='PURCHASED_UNACKNOWLEDGED'){
       if(!ackEnabled)return result('TEST_RECEIPT_COMMITTED_ACK_DISABLED');
       // Confirm current store state after the durable right, then record
       // a single attempt before calling the provider. No blind retries.
       state=await observe();
       if(state==='CANCELLED')return await denial();
       if(!['PURCHASED_UNACKNOWLEDGED','PURCHASED_ACKNOWLEDGED'].includes(state))return result('ACK_NOT_READY');
       rec=await record(state);
       if(rec.status!=='TEST_RECEIPT_COMMITTED')return result('FULFILLMENT_REFUSED');
       if(state==='PURCHASED_UNACKNOWLEDGED'){
         const attempt=await ledger('ACK_ATTEMPT',p,nonce,source);
         if(attempt.status!=='ACK_ATTEMPT_RECORDED')return result('ACK_NOT_READY');
         await provider.acknowledge(token);
         // External write HTTP status never proves acknowledgement.
         state=await observe();
         if(state==='CANCELLED')return await denial();
         if(state!=='PURCHASED_ACKNOWLEDGED')return result('ACK_NOT_CONFIRMED');
         rec=await record(state);
       }
     }
     if(rec.status!=='TEST_RECEIPT_COMMITTED'||rec.outbox!=='CONFIRMED'||rec.observedState!=='PURCHASED_ACKNOWLEDGED'||rec.sequence!==1)
       return result('ACK_NOT_CONFIRMED');
     const grant=randomBytes(32).toString('hex');
     const g=await ledger('GRANT',p,nonce,source,grant);
     if(g.status!=='TEST_GRANT_ISSUED')return result('GRANT_REFUSED');
     return result('BOUND_TEST_RIGHT_READY',{acknowledgementConfirmed:true,observedState:state,
       ...authority({fingerprint:p.fingerprint,nonce,grant,sequence:rec.sequence,state:'OWNED_TEST'})});
   }catch{return result('INDETERMINATE');}
   finally{try{await ledger('FINISH',p,nonce);}catch{}}
 };
}
