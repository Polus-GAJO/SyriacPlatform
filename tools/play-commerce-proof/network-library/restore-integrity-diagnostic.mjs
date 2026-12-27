// Operator-only original-installation diagnostic, BEFORE runtime certificate
// pin selection. Never returns a proof accepted by an entitlement gate.
import {createHash,verify} from 'node:crypto';
import {keyInfo} from '../../../services/occasion-commerce/installation-request.mjs';
import {nonceValid,exact} from '../../../services/occasion-commerce/scope.mjs';
import {textBounded} from '../runtime-d1-fixture/wire.mjs';
import {createSandboxIntegrityDecodeTransport} from './restore-integrity-google.mjs';
const APP='org.syriacplatform.sandbox.commerce';
const hash=v=>createHash('sha256').update(v).digest('hex');
const time=v=>typeof v==='string'&&/^[1-9][0-9]{12,15}$/.test(v)&&Number.isSafeInteger(Number(v));
const fresh=(v,now)=>time(v)&&Number.isSafeInteger(now)&&Number(v)<=now+15000&&now-Number(v)<=120000;
const opaque=(v,max)=>typeof v==='string'&&v.length>=1&&v.length<=max&&/^[\x21-\x7e]+$/.test(v);
const digest=v=>{
  if(typeof v!=='string'||!/^[A-Za-z0-9_-]{43}=?$/.test(v))return null;
  const b=Buffer.from(v,'base64url');
  return b.length===32&&b.toString('base64url')===v.replace(/=$/,'')?b.toString('hex'):null;
};
export function diagnosticFrame(spki,nonce,timestampMillis){
  if(!nonceValid(nonce)||!time(timestampMillis))throw Error('Diagnostic refused');
  return Buffer.from(['SyriacPlatform/Occasions/RestoreDiagnostic/v1',APP,'4',
    keyInfo(spki).fingerprint,nonce,timestampMillis].join('\n'),'ascii');
}
export function createRestoreIntegrityDiagnostic({originalInstallationSpki,getRuntimeToken,fetchImpl=globalThis.fetch,now=Date.now}){
  const {key}=keyInfo(originalInstallationSpki);
  const {getAccessToken,decode}=createSandboxIntegrityDecodeTransport({getRuntimeToken,fetchImpl});
  // In-memory replay budget for this single-instance diagnostic. Google standard
  // token replay protection is also applied. No claim of durable replay state.
  const seen=new Map();
  return async r=>{
    try{
      const t=now();
      if(!exact(r,['publicKeySpki','requestNonce','timestampMillis','signature','integrityToken'])||
        r.publicKeySpki!==originalInstallationSpki||!nonceValid(r.requestNonce)||!fresh(r.timestampMillis,t)||
        typeof r.signature!=='string'||!/^(?:[a-f0-9]{2}){8,80}$/.test(r.signature)||
        !opaque(r.integrityToken,32768))return null;
      const frame=diagnosticFrame(originalInstallationSpki,r.requestNonce,r.timestampMillis);
      if(!verify('sha256',frame,key,Buffer.from(r.signature,'hex')))return null;
      for(const [n,expires] of seen)if(expires<t)seen.delete(n);
      if(seen.has(r.requestNonce)||seen.size>=16)return null;
      seen.set(r.requestNonce,Number(r.timestampMillis)+120000);
      const access=await getAccessToken();
      const res=await decode('https://playintegrity.googleapis.com/v1/'+APP+':decodeIntegrityToken',{
        method:'POST',redirect:'error',signal:AbortSignal.timeout(15000),
        headers:{Authorization:'Bearer '+access,Accept:'application/json','Content-Type':'application/json'},
        body:JSON.stringify({integrity_token:r.integrityToken})});
      if(res.status!==200){try{await res.body?.cancel();}catch{}return null;}
      const p=JSON.parse(await textBounded(res.body,65536))?.tokenPayloadExternal;
      const d=p?.requestDetails,a=p?.appIntegrity;
      if(!d||!a||d.requestPackageName!==APP||d.requestHash!==hash(frame)||Object.hasOwn(d,'nonce')||
        !fresh(d.timestampMillis,now())||Number(d.timestampMillis)<Number(r.timestampMillis)-15000||
        a.packageName!==APP||a.versionCode!=='4'||a.appRecognitionVerdict!=='PLAY_RECOGNIZED'||
        p.accountDetails?.appLicensingVerdict!=='LICENSED'||
        !Array.isArray(p.deviceIntegrity?.deviceRecognitionVerdict)||
        !p.deviceIntegrity.deviceRecognitionVerdict.includes('MEETS_DEVICE_INTEGRITY')||
        !Array.isArray(a.certificateSha256Digest)||a.certificateSha256Digest.length<1||a.certificateSha256Digest.length>8)return null;
      const certs=a.certificateSha256Digest.map(digest);
      if(certs.includes(null)||new Set(certs).size!==certs.length)return null;
      return Object.freeze({status:'V4_INTEGRITY_DIAGNOSTIC_ONLY',certificateSha256Hex:certs.sort(),grantsEntitlement:false});
    }catch{return null;}
  };
}
