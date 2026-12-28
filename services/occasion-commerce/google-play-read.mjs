// Actual ProductPurchaseV2 read adapter, transport separated from deployment.
// Only a server-authenticated installation/challenge may call read(); it does
// not accept a client package, product, correlation, response body or verdict.
import {createHmac} from 'node:crypto';
import {exact} from './scope.mjs';

import {isProductionPaidPolicy,restoreScope} from './production-paid-policy.mjs';
const verified=new WeakSet(), productionReaders=new WeakMap(), productionEvidence=new WeakMap();
export const isProductionPurchaseReader=(reader,policy)=>isProductionPaidPolicy(policy)&&productionReaders.get(reader)===policy;
export const isProductionGoogleObservation=(e,policy)=>isProductionPaidPolicy(policy)&&productionEvidence.get(e)===policy;
export const isVerifiedGoogleObservation=v=>v!==null&&typeof v==='object'&&verified.has(v);
export const validGooglePlayToken=t=>typeof t==='string'&&/^[\x21-\x7e]{1,4096}$/.test(t)&&!['.','..'].includes(t)&&!t.startsWith('GPA.');
const record=v=>v!==null&&typeof v==='object'&&!Array.isArray(v);
const has=(o,k)=>Object.hasOwn(o,k);
const result=state=>Object.freeze({state,evidence:null});
function completion(v) {
  if(typeof v!=='string'||!/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(?:\.\d{3}(?:\d{3}(?:\d{3})?)?)?Z$/.test(v))return false;
  const n=Date.parse(v);return Number.isFinite(n)&&new Date(n).toISOString().slice(0,19)===v.slice(0,19);
}
function classify(body,route) {
  if(!record(body))return 'INDETERMINATE';
  if(route.scope.channel==='SANDBOX'
    ? !record(body.testPurchaseContext)||body.testPurchaseContext.fopType!=='TEST'
    : has(body,'testPurchaseContext'))return 'ENVIRONMENT_MISMATCH';
  if(body.obfuscatedExternalAccountId!==route.correlation)return 'CORRELATION_MISMATCH';
  const lines=body.productLineItem;
  if(!Array.isArray(lines)||lines.length!==1||!record(lines[0]))return 'SCOPE_MISMATCH';
  const o=lines[0].productOfferDetails;
  if(lines[0].productId!==route.scope.productId||!record(o)||o.purchaseOptionId!==route.purchaseOptionId||
    o.quantity!==1||has(o,'offerId')||has(o,'rentOfferDetails')||has(o,'preorderOfferDetails'))return 'SCOPE_MISMATCH';
  const state=body.purchaseStateContext?.purchaseState;
  if(state==='PENDING'||state==='CANCELLED')return state;
  if(state!=='PURCHASED'||!completion(body.purchaseCompletionTime))return 'INDETERMINATE';
  if(o.refundableQuantity===0)return 'REFUNDED'; // exact single unit confirmed fully refunded
  if(o.refundableQuantity!==1||o.consumptionState!=='CONSUMPTION_STATE_YET_TO_BE_CONSUMED')return 'INDETERMINATE';
  if(body.acknowledgementState==='ACKNOWLEDGEMENT_STATE_PENDING')return 'PURCHASED_UNACKNOWLEDGED';
  if(body.acknowledgementState==='ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED')return 'PURCHASED_ACKNOWLEDGED';
  return 'INDETERMINATE';
}
async function boundedJson(res) {
  const reader=res.body?.getReader(); if(!reader)throw Error('Missing provider body');
  let count=0; const chunks=[];
  try {
    for(;;){const {done,value}=await reader.read();if(done)break;
      count+=value.byteLength;if(count>65536)throw Error('Provider body limit');
      chunks.push(Buffer.from(value));}
    return JSON.parse(new TextDecoder('utf-8',{fatal:true}).decode(Buffer.concat(chunks)));
  } finally {try{await reader.cancel();}catch{} reader.releaseLock();}
}

/** sourceKey is a dedicated persistent 256-bit secret, scoped to this ledger/environment.
 * Never rotate without an explicit source migration. The HMAC omits device/SKU
 * so the SAME store token cannot be bound twice to another product/installation.
 * App-side correlation is not a portable account identifier; new-device restore
 * needs a separately reviewed proof protocol, not a bypass of this check.
 */
export function createGooglePlayPurchaseReader(config) {return createReader(config,null);}
export function createProductionGooglePlayPurchaseReader({policy,sourceKey,getAccessToken,fetchImpl}={}) {
  if(!isProductionPaidPolicy(policy)||typeof fetchImpl!=='function')throw Error('Production reader disabled');
  const reader=createReader({resolver:policy.resolver,sourceKey,getAccessToken,fetchImpl},policy);
  productionReaders.set(reader,policy);return reader;
}
function createReader({resolver,sourceKey,getAccessToken,fetchImpl=globalThis.fetch},policy) {
  if(typeof resolver?.resolve!=='function'||!Buffer.isBuffer(sourceKey)||sourceKey.length!==32||
    typeof getAccessToken!=='function'||typeof fetchImpl!=='function') throw Error('Invalid Google purchase reader configuration');
  const key=Buffer.from(sourceKey);
  const sourceIdFor=(scope,token)=>createHmac('sha256',key).update(['SyriacPlatform/Occasions/GooglePlaySource/v1',
    scope.channel,scope.storeAppId,token].join('\n'),'utf8').digest('hex');
  return Object.freeze({
    // Internal scoped lookup only, no provider observation or proof. Never
    // expose sourceId to the client. The restore gate must first authenticate.
    locateRestoreSource(request) {
      try {
        if(!exact(request,['occasionId','installationKeyFingerprint','operation','token'])||
            !validGooglePlayToken(request.token)||request.operation!=='RECHECK')return null;
        const {token,...selection}=request,route=resolver.resolve(selection),scope=route?.scope;
        const selected=restoreScope(scope);
        if(policy?!policy.acceptsScope(selected):selected.channel!=='SANDBOX')return null;
        return Object.freeze({scope,sourceId:sourceIdFor(scope,token)});
      }catch{return null;}
    },
    async read(request) {
    if(!exact(request,['occasionId','installationKeyFingerprint','operation','token'])||!validGooglePlayToken(request.token))return result('REJECTED_INPUT');
    const {token,...selection}=request;
    try {
      const route=resolver.resolve(selection);
      if(!route||(policy&&!policy.acceptsScope(route.scope)))return result('UNAVAILABLE_BINDING');
      const {scope}=route;
      const auth=await getAccessToken();
      if(!validGooglePlayToken(auth))return result('INDETERMINATE');
      const url='https://androidpublisher.googleapis.com/androidpublisher/v3/applications/'+
        encodeURIComponent(scope.storeAppId)+'/purchases/productsv2/tokens/'+encodeURIComponent(token);
      const res=await fetchImpl(url,{method:'GET',redirect:'error',signal:AbortSignal.timeout(15000),
        headers:{Authorization:'Bearer '+auth,Accept:'application/json'}});
      if(res.status!==200){try{await res.body?.cancel();}catch{}return result('INDETERMINATE');}
      const state=classify(await boundedJson(res),route);
      if(!['PURCHASED_UNACKNOWLEDGED','PURCHASED_ACKNOWLEDGED','CANCELLED','REFUNDED'].includes(state))return result(state);
      const sourceId=sourceIdFor(scope,token);
      const evidence=Object.freeze({scope,sourceId,state});
      verified.add(evidence);if(policy)productionEvidence.set(evidence,policy);
      return Object.freeze({state,evidence});
    }catch{return result('INDETERMINATE');} // redact tokens, credentials, provider URL/body and exceptions
  }});
}
