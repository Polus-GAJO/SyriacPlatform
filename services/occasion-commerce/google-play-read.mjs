// Actual ProductPurchaseV2 read adapter, transport separated from deployment.
// Only a server-authenticated installation/challenge may call read(); it does
// not accept a client package, product, correlation, response body or verdict.
import {createHash,createHmac} from 'node:crypto';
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
function classify(body,route,expectTest=route.scope.channel==='SANDBOX') {
  if(!record(body))return 'INDETERMINATE';
  if(expectTest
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

async function readProviderBody(storeAppId,token,getAccessToken,fetchImpl) {
  const auth=await getAccessToken();
  if(!validGooglePlayToken(auth))return null;
  const url='https://androidpublisher.googleapis.com/androidpublisher/v3/applications/'+
    encodeURIComponent(storeAppId)+'/purchases/productsv2/tokens/'+encodeURIComponent(token);
  const res=await fetchImpl(url,{method:'GET',redirect:'error',signal:AbortSignal.timeout(15000),
    headers:{Authorization:'Bearer '+auth,Accept:'application/json'}});
  if(res.status!==200){try{await res.body?.cancel();}catch{}return null;}
  return boundedJson(res);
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
      const state=classify(await readProviderBody(scope.storeAppId,token,getAccessToken,fetchImpl),route);
      if(!['PURCHASED_UNACKNOWLEDGED','PURCHASED_ACKNOWLEDGED','CANCELLED','REFUNDED'].includes(state))return result(state);
      const sourceId=sourceIdFor(scope,token);
      const evidence=Object.freeze({scope,sourceId,state});
      verified.add(evidence);if(policy)productionEvidence.set(evidence,policy);
      return Object.freeze({state,evidence});
    }catch{return result('INDETERMINATE');} // redact tokens, credentials, provider URL/body and exceptions
  }});
}


// Real M'ad'dono app, license-test purchase only. Not a SANDBOX or
// PRODUCTION entitlement scope; deliberately never registers in either
// existing evidence brand, even with the same store app and product ID.
// Server-only component; a future caller must authenticate the installation
// and consume its request challenge before calling read(). No listener,
// acknowledgement, receipt, ledger, or download authority is created here.
const internalTestEvidence=new WeakMap();
export const INTERNAL_TEST_BINDING=Object.freeze({
  storeAppId:'org.syriacplatform',productId:'occasion_379',purchaseOptionId:'occasion-379-buy',
  packageId:'org.syriacplatform.occasion379',occasionId:'379',entitlementId:'occasion-379',
  regionCode:'CH'
});
const validFingerprint=v=>typeof v==='string'&&/^sha256:[a-f0-9]{64}$/.test(v);
const maxTestLeaseMs=24*60*60*1000;
export const isInternalTestGoogleObservation=(e,reader)=>{
  const proof=internalTestEvidence.get(e);
  try{return !!proof&&proof.reader===reader&&proof.active();}catch{return false;}
};

// Distinct stable test correlation, never the production checkout correlation.
// Keep fields and order in sync with a later real-app test checkout adapter.
export function internalTestCheckoutCorrelation(installationKeyFingerprint){
  if(!validFingerprint(installationKeyFingerprint))throw Error('Invalid test installation');
  const b=INTERNAL_TEST_BINDING;
  return createHash('sha256').update(['SyriacPlatform/Occasions/InternalTestCheckout/v1',
    b.storeAppId,b.productId,b.purchaseOptionId,b.packageId,b.occasionId,b.entitlementId,
    b.regionCode,installationKeyFingerprint].join('\n'),'ascii').digest('hex');
}

export function createInternalTestGooglePlayPurchaseReader(config={}){
  const {approved,installationKeyFingerprint,expiresAtMs,sourceKey,getAccessToken,fetchImpl,now=Date.now}=config;
  if(approved!==true||!validFingerprint(installationKeyFingerprint)||
    !Buffer.isBuffer(sourceKey)||sourceKey.length!==32||typeof getAccessToken!=='function'||
    typeof fetchImpl!=='function'||typeof now!=='function'||!Number.isSafeInteger(expiresAtMs))
    throw Error('Internal test reader disabled');
  const start=now();
  if(!Number.isSafeInteger(start)||expiresAtMs<=start||expiresAtMs-start>maxTestLeaseMs)
    throw Error('Invalid internal test lease');
  const active=()=>{const t=now();return Number.isSafeInteger(t)&&t>=start&&t<expiresAtMs;};
  const key=Buffer.from(sourceKey);
  const binding=Object.freeze({...INTERNAL_TEST_BINDING,installationKeyFingerprint});
  const route=Object.freeze({scope:binding,purchaseOptionId:binding.purchaseOptionId,
    correlation:internalTestCheckoutCorrelation(installationKeyFingerprint)});
  const reader=Object.freeze({
    async read(request){
      if(!exact(request,['occasionId','installationKeyFingerprint','operation','token'])||
        request.occasionId!==binding.occasionId||request.installationKeyFingerprint!==installationKeyFingerprint||
        !['CLAIM','RECHECK'].includes(request.operation)||!validGooglePlayToken(request.token))
        return result('REJECTED_INPUT');
      try{
        if(!active())return result('TEST_LEASE_CLOSED');
        // Recheck immediately before calling the API, including after a
        // slow credential mint. No provider read when the lease has expired.
        const body=await readProviderBody(binding.storeAppId,request.token,async()=>{
          const auth=await getAccessToken();
          return active()?auth:null;
        },fetchImpl);
        if(!active())return result('TEST_LEASE_CLOSED');
        const state=classify(body,route,true);
        if(!['PENDING','CANCELLED','REFUNDED','PURCHASED_UNACKNOWLEDGED','PURCHASED_ACKNOWLEDGED'].includes(state))
          return result(state);
        // Google reports region of the grant; pending/cancelled responses
        // may not include it. Positive or refunded purchased units must.
        if((state!=='PENDING'&&state!=='CANCELLED'||has(body,'regionCode'))&&body.regionCode!==binding.regionCode)
          return result('REGION_MISMATCH');
        if(state==='PENDING')return result(state);
        const sourceId=createHmac('sha256',key).update(['SyriacPlatform/Occasions/InternalTestGooglePlaySource/v1',
          binding.storeAppId,request.token].join('\n'),'utf8').digest('hex');
        const evidence=Object.freeze({kind:'INTERNAL_TEST_ONLY',binding,sourceId,state});
        internalTestEvidence.set(evidence,{reader,active});
        return Object.freeze({state,evidence});
      }catch{return result('INDETERMINATE');}
    }
  });
  return reader;
}
