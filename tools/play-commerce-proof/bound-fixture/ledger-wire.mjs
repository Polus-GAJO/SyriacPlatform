// Canonical runtime -> dedicated D1 test ledger commands. No raw purchase token.
import {sha256} from '../runtime-d1-fixture/wire.mjs';
export const DB_ID='2083ca21-04db-4217-829c-f32769724817';
export const SUBJECT='105590479189381455548';
export const ENDPOINT='https://syriac-commerce-bound-fixture.poles-gajuo.workers.dev/ledger';
export const validHex=v=>typeof v==='string'&&/^[a-f0-9]{64}$/.test(v);
const states=new Set(['PURCHASED_UNACKNOWLEDGED','PURCHASED_ACKNOWLEDGED','PENDING','CANCELLED','INDETERMINATE']);
export const flags=Object.freeze({grantsRealEntitlement:false,permitsAcknowledgement:false,permitsOccasionDownload:false});
export function canonicalCommand(v){
  if(!v||Array.isArray(v)||Object.keys(v).length!==7||v.version!==1||!validHex(v.fingerprint)||!validHex(v.nonce)||
    !Number.isSafeInteger(v.at)||v.at<0||!['ISSUE','CONSUME','OBSERVE','FINISH','FULFILL','ACK_ATTEMPT','GRANT','DOWNLOAD','PROBE'].includes(v.op))throw new Error('invalid command');
  if(v.op==='OBSERVE'||v.op==='FULFILL'){
    if(!validHex(v.source)||!states.has(v.state))throw new Error('invalid observation');
  }else if(v.op==='ACK_ATTEMPT'){
    if(!validHex(v.source)||v.state!=='')throw new Error('invalid ack request');
  }else if(v.op==='GRANT'){
    if(!validHex(v.source)||!validHex(v.state))throw new Error('invalid grant');
  }else if(v.source!==''||v.state!=='')throw new Error('unexpected fields');
  return JSON.stringify({version:1,op:v.op,fingerprint:v.fingerprint,nonce:v.nonce,source:v.source,state:v.state,at:v.at});
}
export const fresh=(v,now)=>Number.isSafeInteger(now)&&v.at>=now-60000&&v.at<=now+10000;
export async function audience(raw){return ENDPOINT+'?sha256='+await sha256(raw);}
