// Production-only Google identity verifier; same fixed JWKS/RS256 proof
// design as the validated sandbox, with a different immutable identity.
import {production as p,firstFreeRuntime} from './deployment-identity.mjs';
import {boundedText} from './held-wire.mjs';
const JWKS = 'https://www.googleapis.com/oauth2/v3/certs';
const b64url = /^[A-Za-z0-9_-]+$/;
function bytes(value) {
  if(typeof value!=='string'||!b64url.test(value)||value.length%4===1)throw new Error('encoding');
  const s=atob(value.replace(/-/g,'+').replace(/_/g,'/'));
  const result=Uint8Array.from(s,c=>c.charCodeAt(0));
  // Reject noncanonical base64url encodings.
  if(btoa(s).replace(/=/g,'').replace(/\+/g,'-').replace(/\//g,'_')!==value)throw new Error('encoding');
  return result;
}
const decode=value=>JSON.parse(new TextDecoder('utf-8',{fatal:true}).decode(bytes(value)));
export async function authenticateProductionRuntime(jwt,{audience,now=Date.now(),fetchImpl=globalThis.fetch,batch=false,closed=false,staged=false,firstFree=false,freeReady=false}) {
  try {
    if([batch,closed,staged,freeReady].filter(v=>v===true).length>1||
      (firstFree===true&&batch!==true&&freeReady!==true)||(freeReady===true&&firstFree!==true))return false;
    const identity=firstFree===true?firstFreeRuntime:{subject:p.runtimeSubject,email:p.runtimeEmail};
    const endpoint=freeReady===true?p.workerUrl.replace(/\/probe$/,'/free-ready'):batch===true?p.workerUrl.replace(/\/probe$/,'/batch'):closed===true?p.workerUrl.replace(/\/probe$/,'/closed'):staged===true?p.workerUrl.replace(/\/probe$/,'/staged'):p.workerUrl;
    if(typeof audience!=='string'||!audience.startsWith(endpoint+'?sha256=')||!(/^[a-f0-9]{64}$/.test(audience.slice(endpoint.length+8)))||typeof jwt!=='string'||jwt.length>8192)return false;
    const parts=jwt.split('.');
    if(parts.length!==3)return false;
    const h=decode(parts[0]),c=decode(parts[1]),sig=bytes(parts[2]);
    if(!h||!c||Array.isArray(h)||Array.isArray(c)||Object.keys(h).some(k=>!['alg','kid','typ'].includes(k))||
      h.alg!=='RS256'||(h.typ!==undefined&&h.typ!=='JWT')||
      typeof h.kid!=='string'||!/^[A-Za-z0-9_-]{1,128}$/.test(h.kid)||sig.length<256||sig.length>512)return false;
    const seconds=Math.floor(now/1000);
    if(c.iss!=='https://accounts.google.com'||c.aud!==audience||c.sub!==identity.subject||c.azp!==identity.subject||
      (c.email!==undefined&&(c.email!==identity.email||c.email_verified!==true))||
      !Number.isSafeInteger(c.iat)||!Number.isSafeInteger(c.exp)||c.exp<=seconds||
      c.iat>seconds+30||c.iat<seconds-300||c.exp<=c.iat||c.exp-c.iat>3660||
      (c.nbf!==undefined&&(!Number.isSafeInteger(c.nbf)||c.nbf>seconds)))return false;
    const response=await fetchImpl(JWKS,{method:'GET',redirect:'error',signal:AbortSignal.timeout(6000),
      headers:{Accept:'application/json'}});
    if(response.status!==200){try{await response.body?.cancel();}catch{}return false;}
    const jwks=JSON.parse(await boundedText(response.body,65536));
    if(!Array.isArray(jwks?.keys))return false;
    const matches=jwks.keys.filter(k=>k?.kid===h.kid);
    if(matches.length!==1)return false;
    const k=matches[0];
    if(k.kty!=='RSA'||(k.alg!==undefined&&k.alg!=='RS256')||(k.use!==undefined&&k.use!=='sig')||
      bytes(k.n).length<256||bytes(k.n).length>512||typeof k.e!=='string'||bytes(k.e).length>8)return false;
    const key=await crypto.subtle.importKey('jwk',{kty:'RSA',n:k.n,e:k.e,alg:'RS256',ext:true},
      {name:'RSASSA-PKCS1-v1_5',hash:'SHA-256'},false,['verify']);
    return await crypto.subtle.verify('RSASSA-PKCS1-v1_5',key,sig,new TextEncoder().encode(parts[0]+'.'+parts[1]));
  } catch {return false;}
}
