// Isolated test-only native Integrity decode credential adapter. Not a live
// server, IAM grant, or deployment. The existing Play read/ack credentials
// are never reused for Integrity. No service-account key or client OAuth.
import {textBounded} from '../runtime-d1-fixture/wire.mjs';
import {createRestoreIntegrityAdmission} from '../../../services/occasion-commerce/play-integrity-admission.mjs';

const APP='org.syriacplatform.sandbox.commerce';
const IAM='https://iamcredentials.googleapis.com/v1/projects/-/serviceAccounts/syriac-commerce-verifier@syriacplatform-commerce-test.iam.gserviceaccount.com:generateAccessToken';
const DECODE='https://playintegrity.googleapis.com/v1/'+APP+':decodeIntegrityToken';
const SCOPE='https://www.googleapis.com/auth/playintegrity';
const opaque=(v,max)=>typeof v==='string'&&v.length>=1&&v.length<=max&&/^[\x21-\x7e]+$/.test(v);
const check=v=>{if(!v)throw Error('Restore Integrity credential or route refused');};

/** Caller must supply the independently reviewed Play APP SIGNING certificate
 * SHA-256, never the upload-key certificate. Future version 4 only; no current
 * app, debug APK, or real production project may use this composition.
 * The host must inject the existing dedicated runtime identity-checking
 * metadata token supplier; there is no default or arbitrary account. */
export function createSandboxIntegrityDecodeTransport({fetchImpl=globalThis.fetch,getRuntimeToken}){
  check(typeof fetchImpl==='function'&&typeof getRuntimeToken==='function');
  const getAccessToken=async()=>{
    const access=await getRuntimeToken();check(opaque(access,4096));
    const response=await fetchImpl(IAM,{method:'POST',redirect:'error',signal:AbortSignal.timeout(15000),
      headers:{Authorization:'Bearer '+access,'Content-Type':'application/json',Accept:'application/json'},
      body:JSON.stringify({scope:[SCOPE],lifetime:'600s'})});
    if(response.status!==200){try{await response.body?.cancel();}catch{}throw Error('Restore Integrity credential refused');}
    const body=JSON.parse(await textBounded(response.body,8192));
    check(opaque(body?.accessToken,4096));
    return body.accessToken;
  };
  const decode=async(url,opts)=>{
    check(url===DECODE&&opts?.method==='POST'&&opts.redirect==='error'&&typeof opts.body==='string');
    const body=JSON.parse(opts.body);
    check(body&&typeof body==='object'&&!Array.isArray(body)&&Object.keys(body).length===1&&
      opaque(body.integrity_token,32768));
    return fetchImpl(url,opts);
  };
  return Object.freeze({getAccessToken,decode});
}
export function createSandboxRestoreIntegrityAdmission({
  certificateSha256Hex,fetchImpl=globalThis.fetch,getRuntimeToken,now=Date.now
}){
  const {getAccessToken,decode}=createSandboxIntegrityDecodeTransport({fetchImpl,getRuntimeToken});
  return createRestoreIntegrityAdmission({channel:'SANDBOX',storeAppId:APP,certificateSha256Hex,
    allowedVersionCodes:['4'],getAccessToken,fetchImpl:decode,now});
}
