// Source-only handler for the real app's first internal verification.
// Not registered by any production, staged, or held host. No commerce runtime,
// admission proof, IAM mutation, content access, or entitlement operation.
import {createHash,randomBytes,timingSafeEqual} from 'node:crypto';
import {certificate,genuineIntegrityResponse,decodeStandardIntegrityResponse} from './play-integrity-transport.mjs';

const APP='org.syriacplatform', VERSION='3', WINDOW=120_000, SKEW=15_000;
const CERT_INVENTORY=new Set([
  '734da7a5684ad2838a228ce02232614f8157c9575aef56000f36dd2afc6a10c6',
  '67d09e9e0fc712590f19ed7a1da629e68f5af3994d5384b8a4ae85c3c3d76fae',
  'c18ca002d0ef12c5eecee3271cb9b382664cb71061256b7dd35b790228aabf93'
]);
const hex=v=>typeof v==='string'&&/^[a-f0-9]{64}$/.test(v);
const record=v=>v!==null&&typeof v==='object'&&!Array.isArray(v);
const exact=(v,keys)=>record(v)&&Object.keys(v).length===keys.length&&keys.every(k=>Object.hasOwn(v,k));
const digest=v=>createHash('sha256').update(v,'ascii').digest('hex');
const safeTime=v=>Number.isSafeInteger(v)&&v>0&&v<Number.MAX_SAFE_INTEGER-WINDOW;
export function internalAppRequestHash(id) {
  if(!hex(id))throw Error('Invalid internal challenge');
  return digest(['SyriacPlatform/Occasions/InternalAppIntegrity/v1',APP,VERSION,id].join('\n'));
}
const answer=(status,body)=>Response.json(body,{status,headers:{'Cache-Control':'no-store','X-Content-Type-Options':'nosniff'}});
const refused=()=>answer(403,{status:'INTERNAL_CHECK_REFUSED'});
async function readJson(request) {
  if(request.headers.get('content-type')!=='application/json')throw Error('Invalid content type');
  const reader=request.body?.getReader();if(!reader)throw Error('Missing body');
  const parts=[];let size=0;
  try {
    for(;;){
      const {done,value}=await reader.read();if(done)break;
      size+=value.byteLength;if(size>34000)throw Error('Body limit');
      parts.push(Buffer.from(value));
    }
    return JSON.parse(new TextDecoder('utf-8',{fatal:true}).decode(Buffer.concat(parts)));
  }finally{try{await reader.cancel();}catch{}reader.releaseLock();}
}
function observe(body,challenge,now) {
  const p=body?.tokenPayloadExternal,r=p?.requestDetails,a=p?.appIntegrity;
  if(!genuineIntegrityResponse(p)||!record(r)||!record(a)||!record(p.accountDetails)||!record(p.deviceIntegrity)||
    r.requestPackageName!==APP||r.requestHash!==internalAppRequestHash(challenge.id)||Object.hasOwn(r,'nonce')||
    typeof r.timestampMillis!=='string'||!/^[1-9][0-9]{0,15}$/.test(r.timestampMillis))return null;
  const timestamp=Number(r.timestampMillis);
  if(!safeTime(timestamp)||timestamp<challenge.issuedAt-SKEW||timestamp>challenge.expiresAt||
    timestamp>now+SKEW||now-timestamp>WINDOW)return null;
  if(a.packageName!==APP||a.versionCode!==VERSION||a.appRecognitionVerdict!=='PLAY_RECOGNIZED'||
    p.accountDetails.appLicensingVerdict!=='LICENSED'||!Array.isArray(p.deviceIntegrity.deviceRecognitionVerdict)||
    !p.deviceIntegrity.deviceRecognitionVerdict.includes('MEETS_DEVICE_INTEGRITY')||
    p.deviceIntegrity.deviceRecognitionVerdict.length>8||
    p.deviceIntegrity.deviceRecognitionVerdict.some(v=>!['MEETS_BASIC_INTEGRITY','MEETS_DEVICE_INTEGRITY',
      'MEETS_STRONG_INTEGRITY','MEETS_VIRTUAL_INTEGRITY'].includes(v)))return null;
  if(!Array.isArray(a.certificateSha256Digest)||a.certificateSha256Digest.length<1||
    a.certificateSha256Digest.length>8)return null;
  const observed=a.certificateSha256Digest.map(certificate).sort();
  if(new Set(observed).size!==observed.length||observed.some(x=>!CERT_INVENTORY.has(x)))return null;
  // Only an observation for reviewing an eventual release pin. Not an exact-set
  // production policy or admission credential, and no raw verdict is returned.
  return {status:'INTERNAL_INTEGRITY_OBSERVED',observedCertificateSha256:observed,
    productionAdmission:false,commerceEnabled:false};
}

/** One locally authorized session, one challenge and at most one provider
 * decode. The 256-bit tester capability is generated externally, delivered
 * privately and never compiled into the APK. Supply ONLY its SHA-256 digest.
 * Single-process use only: no multi-instance or restart-safe replay claim.
 * A future host must review TLS ingress, request limits and durable one-use
 * authorization separately; this factory itself opens no listener. */
export function createInternalAppIntegrityCheck({testerCapabilitySha256,expiresAt,getAccessToken,
    fetchImpl=globalThis.fetch,now=Date.now}={}) {
  if(!hex(testerCapabilitySha256)||typeof now!=='function'||typeof getAccessToken!=='function'||
    typeof fetchImpl!=='function'||!safeTime(now())||!safeTime(expiresAt)||
    expiresAt<=now()||expiresAt-now()>15*60_000)throw Error('Internal check configuration refused');
  const capabilityDigest=Buffer.from(testerCapabilitySha256,'hex');
  let challenge=null,consumed=false;
  function eligible(request) {
    const secret=request.headers.get('authorization')?.match(/^Bearer ([a-f0-9]{64})$/)?.[1];
    return safeTime(now())&&now()<expiresAt&&!!secret&&
      timingSafeEqual(Buffer.from(digest(secret),'hex'),capabilityDigest);
  }
  return Object.freeze({
    async handle(request) {
      try {
        if(!eligible(request)||request.method!=='POST')return refused();
        const url=new URL(request.url);
        if(url.search||url.hash||!['/internal-integrity/challenge','/internal-integrity/verify'].includes(url.pathname))return refused();
        const input=await readJson(request);
        if(!eligible(request)||consumed)return refused();
        if(url.pathname.endsWith('/challenge')){
          if(challenge!==null||!exact(input,[]))return refused();
          const issuedAt=now();
          challenge={id:randomBytes(32).toString('hex'),issuedAt,expiresAt:Math.min(issuedAt+WINDOW,expiresAt)};
          return answer(200,{status:'CHALLENGE_READY',id:challenge.id,expiresAt:challenge.expiresAt});
        }
        if(!challenge||now()>=challenge.expiresAt||!exact(input,['id','integrityToken'])||
          input.id!==challenge.id||typeof input.integrityToken!=='string'||
          !/^[!-~]{1,32768}$/.test(input.integrityToken))return refused();
        // No await between eligibility and consuming; concurrent calls cannot
        // repeat the provider request. Every provider failure consumes the session.
        consumed=true;
        const v=await decodeStandardIntegrityResponse({storeAppId:APP,integrityToken:input.integrityToken,getAccessToken,fetchImpl});
        if(!v.ok)return answer(502,{status:'PROVIDER_REFUSED',stage:v.stage,httpStatus:v.httpStatus});
        if(!eligible(request)||now()>=challenge.expiresAt)return refused();
        const observation=observe(v.body,challenge,now());
        return observation?answer(200,observation):answer(422,{status:'VERDICT_REFUSED'});
      }catch{return refused();}
    }
  });
}
