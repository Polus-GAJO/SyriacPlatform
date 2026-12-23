// Trusted backend only; no caller-selected package, product, option or URL.
import {PACKAGE,PRODUCT,OPTION,validToken,hex64} from './protocol.mjs';
import {textBounded} from '../runtime-d1-fixture/wire.mjs';

const IAM='https://iamcredentials.googleapis.com/v1/projects/-/serviceAccounts/syriac-commerce-verifier@syriacplatform-commerce-test.iam.gserviceaccount.com:generateAccessToken';
const ROOT='https://androidpublisher.googleapis.com/androidpublisher/v3/applications/'+PACKAGE+'/purchases/';
const bearer=t=>({Authorization:'Bearer '+t,Accept:'application/json'});
const record=x=>x!==null&&typeof x==='object'&&!Array.isArray(x);
const has=(o,k)=>Object.hasOwn(o,k);
const result=(state,http=null)=>({state,http});
function completionTime(v){
  if(typeof v!=='string'||!/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(?:\.\d{3}(?:\d{3}(?:\d{3})?)?)?Z$/.test(v))return false;
  const n=Date.parse(v);return Number.isFinite(n)&&new Date(n).toISOString().slice(0,19)===v.slice(0,19);
}
export function classifyBoundPurchase(body,correlation){
  if(!hex64(correlation)||!record(body)||!record(body.testPurchaseContext)||body.testPurchaseContext.fopType!=='TEST')return 'REJECTED_NOT_TEST';
  if(body.obfuscatedExternalAccountId!==correlation)return 'REJECTED_CORRELATION';
  const lines=body.productLineItem;
  if(!Array.isArray(lines)||lines.length!==1||!record(lines[0]))return 'REJECTED_SCOPE';
  const o=lines[0].productOfferDetails;
  if(lines[0].productId!==PRODUCT||!record(o)||o.purchaseOptionId!==OPTION||o.quantity!==1||
     has(o,'offerId')||has(o,'rentOfferDetails')||has(o,'preorderOfferDetails'))return 'REJECTED_SCOPE';
  const state=body.purchaseStateContext?.purchaseState;
  if(state==='PENDING'||state==='CANCELLED')return state;
  if(state!=='PURCHASED'||o.refundableQuantity!==1||
    o.consumptionState!=='CONSUMPTION_STATE_YET_TO_BE_CONSUMED'||
    !completionTime(body.purchaseCompletionTime))return 'REJECTED_COMPLETION';
  if(body.acknowledgementState==='ACKNOWLEDGEMENT_STATE_PENDING')return 'PURCHASED_UNACKNOWLEDGED';
  if(body.acknowledgementState==='ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED')return 'PURCHASED_ACKNOWLEDGED';
  return 'INDETERMINATE';
}
export function createBoundProvider({fetchImpl=globalThis.fetch,getRuntimeAccessToken}){
  async function scoped(){
    const runtime=await getRuntimeAccessToken();
    if(!validToken(runtime))throw new Error('identity');
    const res=await fetchImpl(IAM,{method:'POST',redirect:'error',signal:AbortSignal.timeout(15000),
      headers:{...bearer(runtime),'Content-Type':'application/json'},
      body:JSON.stringify({scope:['https://www.googleapis.com/auth/androidpublisher'],lifetime:'600s'})});
    if(res.status!==200){try{await res.body?.cancel();}catch{}throw new Error('IAM');}
    const obj=JSON.parse(await textBounded(res.body,8192));
    if(!validToken(obj?.accessToken))throw new Error('credential');
    return obj.accessToken;
  }
  return {async read(token,correlation){
    if(!validToken(token)||!hex64(correlation))return result('REJECTED_INPUT');
    try{
      const auth=await scoped();
      const res=await fetchImpl(ROOT+'productsv2/tokens/'+encodeURIComponent(token),{method:'GET',redirect:'error',
        signal:AbortSignal.timeout(15000),headers:bearer(auth)});
      if(res.status!==200){try{await res.body?.cancel();}catch{}return result('INDETERMINATE',res.status);}
      return result(classifyBoundPurchase(JSON.parse(await textBounded(res.body,65536)),correlation),200);
    }catch{return result('INDETERMINATE');}
  },async acknowledge(token){
    // Only the trusted orchestration invokes this after the durable attempt.
    // This method never accepts a caller-selected package or SKU.
    if(!validToken(token))return null;
    try{
      const auth=await scoped();
      const res=await fetchImpl(ROOT+'products/'+PRODUCT+'/tokens/'+encodeURIComponent(token)+':acknowledge',{
        method:'POST',redirect:'error',signal:AbortSignal.timeout(15000),
        headers:{...bearer(auth),'Content-Type':'application/json'},body:'{}'});
      try{await res.body?.cancel();}catch{}
      return res.status;
    }catch{return null;}
  }};
}
