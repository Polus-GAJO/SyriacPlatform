// Standard Play Integrity restore admission; production is separately branded and opt-in.
// NOT a purchase reader, buyer identity, receipt, route, or entitlement.
// A future host must authenticate the installation signature and atomically
// consume a previously issued durable challenge BEFORE invoking verify().
import {createHash} from 'node:crypto';
import {exact,fields,nonceValid,positiveLong} from './scope.mjs';

import {restoreScope,isProductionPaidPolicy,PRODUCTION_STORE_APP,SAND_BOX_STORE_APP as APP} from './production-paid-policy.mjs';
const productionAdmissions=new WeakMap();
export const isProductionRestoreIntegrityAdmission=(value,policy)=>isProductionPaidPolicy(policy)&&productionAdmissions.get(value)===policy;
const DOMAIN='SyriacPlatform/Occasions/GooglePlayRestoreIntegrity/v1';
const bindingFields=['scope','operation','challenge','requestNonce','tokenHash'];
const MAX_AGE_MS=120000, FUTURE_SKEW_MS=15000, MAX_RESPONSE_BYTES=65536;
const record=v=>v!==null&&typeof v==='object'&&!Array.isArray(v);
const opaque=(v,max)=>typeof v==='string'&&v.length>0&&v.length<=max&&/^[\x21-\x7e]+$/.test(v);
const refused=()=>Object.freeze({status:'INTEGRITY_REFUSED',proof:null});
const approved=()=>Object.freeze({status:'RESTORE_APP_INTEGRITY_VERIFIED',grantsEntitlement:false});
const version=v=>typeof v==='string'&&positiveLong(v)===v;
const clock=v=>Number.isSafeInteger(v)&&v>=0&&v<=Number.MAX_SAFE_INTEGER-FUTURE_SKEW_MS;

// This frame is distinct from purchase, free-download and signing frames.
// The scope is resolved by the server, never accepted as client authority.
// tokenHash is SHA-256 of the exact candidate purchase token bytes (UTF-8).
export function restoreIntegrityRequestHash(binding) {
  if(!exact(binding,bindingFields)||binding.operation!=='RESTORE'||
      ![binding.challenge,binding.requestNonce,binding.tokenHash].every(nonceValid))
    throw Error('Invalid restore integrity binding');
  const s=restoreScope(binding.scope);
  return createHash('sha256').update([DOMAIN,...fields.map(k=>s[k]),binding.operation,
    binding.challenge,binding.requestNonce,binding.tokenHash].join('\n'),'ascii').digest('hex');
}

// Google supplies web-safe base64 cert digests, optionally padded. Configuration
// uses the 64 lowercase hex digits of the Play APP SIGNING certificate(s),
// never the upload certificate, installation key or content publisher key.
function certificate(v) {
  if(typeof v!=='string'||!/^[A-Za-z0-9_-]{43}=?$/.test(v))return null;
  const b=Buffer.from(v,'base64url');
  return b.length===32&&b.toString('base64url')===v.replace(/=$/,'')?b.toString('hex'):null;
}
function fresh(timestamp,now) {
  return clock(timestamp)&&clock(now)&&timestamp<=now+FUTURE_SKEW_MS&&now-timestamp<=MAX_AGE_MS;
}
function parseVerdict(body,hash,certs,versions,now,app) {
  const p=body?.tokenPayloadExternal;
  if(!record(p)||!record(p.requestDetails)||!record(p.appIntegrity)||
      !record(p.deviceIntegrity)||!record(p.accountDetails))return null;
  const r=p.requestDetails,a=p.appIntegrity;
  if(r.requestPackageName!==app||r.requestHash!==hash||
      Object.hasOwn(r,'nonce')||typeof r.timestampMillis!=='string'||
      !/^(0|[1-9][0-9]{0,15})$/.test(r.timestampMillis))return null;
  const timestamp=Number(r.timestampMillis);
  if(!fresh(timestamp,now)||a.appRecognitionVerdict!=='PLAY_RECOGNIZED'||a.packageName!==app||
      !versions.has(a.versionCode)||p.accountDetails.appLicensingVerdict!=='LICENSED')return null;
  if(!Array.isArray(a.certificateSha256Digest)||a.certificateSha256Digest.length!==certs.size)return null;
  const observed=new Set(a.certificateSha256Digest.map(certificate));
  if(observed.size!==certs.size||[...observed].some(v=>!certs.has(v)))return null;
  const devices=p.deviceIntegrity.deviceRecognitionVerdict;
  if(!Array.isArray(devices)||!devices.every(v=>typeof v==='string')||
      !devices.includes('MEETS_DEVICE_INTEGRITY'))return null;
  return timestamp;
}
async function boundedJson(res) {
  const reader=res.body?.getReader();
  if(!reader)throw Error('Missing provider body');
  const chunks=[];let total=0;
  try {
    for(;;) {
      const {done,value}=await reader.read();
      if(done)break;
      total+=value.byteLength;
      if(total>MAX_RESPONSE_BYTES)throw Error('Provider body limit');
      chunks.push(Buffer.from(value));
    }
    return JSON.parse(new TextDecoder('utf-8',{fatal:true}).decode(Buffer.concat(chunks)));
  } finally {try{await reader.cancel();}catch{}reader.releaseLock();}
}

export function createRestoreIntegrityAdmission(config) {
  if(config?.channel!=='SANDBOX'||config.storeAppId!==APP)throw Error('Invalid sandbox integrity configuration');
  return createIntegrityAdmission(config,null);
}
export function createProductionRestoreIntegrityAdmission(config) {
  if(!isProductionPaidPolicy(config?.policy)||config.channel!=='PRODUCTION'||config.storeAppId!==PRODUCTION_STORE_APP||
      typeof config.fetchImpl!=='function')throw Error('Production integrity disabled');
  const admission=createIntegrityAdmission(config,config.policy);
  productionAdmissions.set(admission,config.policy);
  return admission;
}
function createIntegrityAdmission({channel,storeAppId,certificateSha256Hex,
    allowedVersionCodes,getAccessToken,fetchImpl=globalThis.fetch,now=Date.now},policy) {
  if(!Array.isArray(certificateSha256Hex)||
      certificateSha256Hex.length<1||certificateSha256Hex.length>8||
      !Array.from(certificateSha256Hex).every(nonceValid)||new Set(certificateSha256Hex).size!==certificateSha256Hex.length||
      !Array.isArray(allowedVersionCodes)||allowedVersionCodes.length<1||allowedVersionCodes.length>32||
      !Array.from(allowedVersionCodes).every(version)||new Set(allowedVersionCodes).size!==allowedVersionCodes.length||typeof getAccessToken!=='function'||
      typeof fetchImpl!=='function'||typeof now!=='function')throw Error('Invalid integrity configuration');
  const certs=new Set(certificateSha256Hex),versions=new Set(allowedVersionCodes);
  const issued=new WeakMap();
  const accepts=b=>b?.scope?.channel===channel&&b.scope.storeAppId===storeAppId&&
    (!policy||policy.acceptsScope(b.scope));
  return Object.freeze({
    // Input is internal: no client-chosen expected hash, verdict, package or URL.
    // getAccessToken must use the playintegrity OAuth scope, supplied by the host.
    async verify(binding,integrityToken) {
      try {
        if(!accepts(binding)||!opaque(integrityToken,32768)||!clock(now()))return refused();
        const hash=restoreIntegrityRequestHash(binding);
        const auth=await getAccessToken();
        if(!opaque(auth,4096))return refused();
        const res=await fetchImpl('https://playintegrity.googleapis.com/v1/'+storeAppId+':decodeIntegrityToken',{
          method:'POST',redirect:'error',signal:AbortSignal.timeout(15000),
          headers:{Authorization:'Bearer '+auth,Accept:'application/json','Content-Type':'application/json'},
          body:JSON.stringify({integrity_token:integrityToken})
        });
        if(res.status!==200){try{await res.body?.cancel();}catch{}return refused();}
        const timestamp=parseVerdict(await boundedJson(res),hash,certs,versions,now(),storeAppId);
        if(timestamp===null)return refused();
        const proof=approved();
        issued.set(proof,{hash,timestamp});
        return Object.freeze({status:proof.status,proof});
      }catch{return refused();} // never return or log credentials, tokens or provider body
    },
    // Per-instance, in-process, exact-binding, one-use admission. This is NOT
    // durable anti-replay; the future host's challenge consumption is mandatory.
    consume(proof,binding) {
      try {
        const entry=issued.get(proof);
        if(!accepts(binding)||!entry||entry.hash!==restoreIntegrityRequestHash(binding)||!fresh(entry.timestamp,now()))return false;
        issued.delete(proof);return true;
      }catch{return false;}
    }
  });
}
