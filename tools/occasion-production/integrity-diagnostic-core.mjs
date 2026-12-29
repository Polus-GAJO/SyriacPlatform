// Operator-only, standalone observation. Never imports the production commerce runtime.
import {createHash,createPublicKey,generateKeyPairSync,randomBytes,privateDecrypt,constants,createDecipheriv} from 'node:crypto';

export const APP='org.syriacplatform', VERSION='2', PROJECT='879756913301';
export const PROJECT_ID='syriacplatform-commerce-prod';
export const ACCOUNT='syriac-occasion-play-read@syriacplatform-commerce-prod.iam.gserviceaccount.com';
export const SUBJECT='107253850214374860027';
export const SCOPE='https://www.googleapis.com/auth/playintegrity';
export const WINDOW=20*60_000, FRESH=5*60_000, SKEW=30_000;
const KIND='MADDONO_INTEGRITY_CHALLENGE_V2', ENVELOPE='MADDONO_INTEGRITY_ENVELOPE_V2';
export const INVENTORY=Object.freeze([
  '734da7a5684ad2838a228ce02232614f8157c9575aef56000f36dd2afc6a10c6',
  '67d09e9e0fc712590f19ed7a1da629e68f5af3994d5384b8a4ae85c3c3d76fae',
  'c18ca002d0ef12c5eecee3271cb9b382664cb71061256b7dd35b790228aabf93'
]);
const record=v=>v!==null&&typeof v==='object'&&!Array.isArray(v);
export const hex=v=>typeof v==='string'&&/^[0-9a-f]{64}$/.test(v);
const exact=(v,fields)=>record(v)&&Object.keys(v).sort().join(',')===fields.slice().sort().join(',');
export const hash=bytes=>createHash('sha256').update(bytes).digest('hex');
const fail=()=>{throw Error('Diagnostic contract refused.');};
const b64=(s,min,max)=>{
  if(typeof s!=='string'||s.length>Math.ceil(max*4/3)+2||!/^[A-Za-z0-9_-]+$/.test(s))fail();
  const b=Buffer.from(s,'base64url');
  if(b.length<min||b.length>max||b.toString('base64url')!==s)fail();
  return b;
};
const safeTime=v=>Number.isSafeInteger(v)&&v>0;
const timestamp=s=>typeof s==='string'&&/^[1-9][0-9]{0,15}$/.test(s)&&safeTime(Number(s))?Number(s):null;
export function makeChallenge(now=Date.now()){
  if(!safeTime(now))fail();
  const {publicKey,privateKey}=generateKeyPairSync('rsa',{modulusLength:3072,publicExponent:65537});
  const value={kind:KIND,packageName:APP,versionCode:VERSION,projectNumber:PROJECT,
    id:randomBytes(32).toString('hex'),issuedAt:now,expiresAt:now+WINDOW,
    receiverKey:publicKey.export({format:'der',type:'spki'}).toString('base64url')};
  return {value,bytes:Buffer.from(JSON.stringify(value),'utf8'),privateKey:privateKey.export({type:'pkcs8',format:'pem'})};
}
export function parseChallenge(bytes,now=Date.now()){
  if(!Buffer.isBuffer(bytes)||bytes.length<1||bytes.length>4096||!safeTime(now))fail();
  const v=JSON.parse(bytes.toString('utf8'));
  if(!exact(v,['kind','packageName','versionCode','projectNumber','id','issuedAt','expiresAt','receiverKey'])||
    v.kind!==KIND||v.packageName!==APP||v.versionCode!==VERSION||v.projectNumber!==PROJECT||!hex(v.id)||
    !safeTime(v.issuedAt)||!safeTime(v.expiresAt)||v.expiresAt-v.issuedAt!==WINDOW||
    now<v.issuedAt-SKEW||now>v.expiresAt)fail();
  // The canonical byte encoding is the request hash input. Reject changes, duplicates or whitespace.
  if(!Buffer.from(JSON.stringify(v),'utf8').equals(bytes))fail();
  const key=createPublicKey({key:b64(v.receiverKey,1,768),format:'der',type:'spki'});
  if(key.asymmetricKeyType!=='rsa'||key.asymmetricKeyDetails.modulusLength!==3072||
    key.asymmetricKeyDetails.publicExponent!==65537n||
    key.export({format:'der',type:'spki'}).toString('base64url')!==v.receiverKey)fail();
  return v;
}
export function unwrap({bytes,privateKey,envelope,now=Date.now()}){
  const c=parseChallenge(bytes,now), h=hash(bytes);
  if(!Buffer.isBuffer(envelope)||envelope.length>100000)fail();
  if(createPublicKey(privateKey).export({format:'der',type:'spki'}).toString('base64url')!==c.receiverKey)fail();
  const v=JSON.parse(envelope.toString('utf8'));
  if(!exact(v,['kind','requestHash','wrappedKey','iv','ciphertext'])||v.kind!==ENVELOPE||v.requestHash!==h||
    !Buffer.from(JSON.stringify(v),'utf8').equals(envelope))fail();
  const wrapped=b64(v.wrappedKey,384,384),iv=b64(v.iv,12,12),ciphertext=b64(v.ciphertext,17,65552);
  let key,plain;
  try{
    key=privateDecrypt({key:privateKey,padding:constants.RSA_PKCS1_OAEP_PADDING,oaepHash:'sha256'},wrapped);
    if(key.length!==32)fail();
    const decipher=createDecipheriv('aes-256-gcm',key,iv,{authTagLength:16});
    decipher.setAAD(Buffer.from(h,'ascii'));decipher.setAuthTag(ciphertext.subarray(-16));
    plain=Buffer.concat([decipher.update(ciphertext.subarray(0,-16)),decipher.final()]);
    if(plain.length<1||plain.length>65536||plain.some(b=>b<33||b>126))fail();
    return plain.toString('ascii');
  } finally{key?.fill(0);plain?.fill(0);}
}
const oneOf=(v,allowed)=>typeof v==='string'&&allowed.includes(v)?v:'OTHER_OR_MISSING';
const appLabels=['PLAY_RECOGNIZED','UNRECOGNIZED_VERSION','UNEVALUATED'];
const licenseLabels=['LICENSED','UNLICENSED','UNEVALUATED'];
const deviceLabels=['MEETS_BASIC_INTEGRITY','MEETS_DEVICE_INTEGRITY','MEETS_STRONG_INTEGRITY','MEETS_VIRTUAL_INTEGRITY'];
function certificate(s) {
  // Google returns URL-safe base64 with or without terminal padding.
  if(typeof s!=='string'||!(/^[A-Za-z0-9_-]{43}=?$/).test(s))fail();
  return b64(s.replace(/=$/,''),32,32).toString('hex');
}
export function observe(response,bytes,now=Date.now()){
  const c=parseChallenge(bytes,now);
  const p=response?.tokenPayloadExternal;
  if(!record(p)||!record(p.requestDetails))fail();
  const t=timestamp(p.requestDetails.timestampMillis);
  if(p.requestDetails.requestPackageName!==APP||p.requestDetails.requestHash!==hash(bytes)||
    t===null||t<c.issuedAt-SKEW||t>c.expiresAt||now-t>FRESH||t>now+SKEW)fail();
  // Test overrides, even when claiming a positive verdict, are not genuine evidence.
  if(p.testingDetails!==undefined&&(!exact(p.testingDetails,['isTestingResponse'])||p.testingDetails.isTestingResponse!==false))fail();
  const a=p.appIntegrity, l=p.accountDetails, d=p.deviceIntegrity;
  if(!record(a)||!record(l)||!record(d))fail();
  const recognition=oneOf(a.appRecognitionVerdict,appLabels), licensing=oneOf(l.appLicensingVerdict,licenseLabels);
  let certs=[], certsKnown=false;
  if(a.certificateSha256Digest!==undefined){
    if(!Array.isArray(a.certificateSha256Digest)||a.certificateSha256Digest.length<1||a.certificateSha256Digest.length>8)fail();
    certs=a.certificateSha256Digest.map(certificate).sort();
    if(new Set(certs).size!==certs.length)fail();
    certsKnown=certs.every(x=>INVENTORY.includes(x));
  }
  if(![undefined,'org.syriacplatform'].includes(a.packageName))fail();
  if(a.versionCode!==undefined&&a.versionCode!==VERSION)fail();
  const rawDevices=d.deviceRecognitionVerdict??[];
  if(!Array.isArray(rawDevices)||rawDevices.length>8||rawDevices.some(x=>typeof x!=='string')||
    new Set(rawDevices).size!==rawDevices.length)fail();
  const devices=rawDevices.map(x=>oneOf(x,deviceLabels));
  const positive=recognition==='PLAY_RECOGNIZED'&&licensing==='LICENSED'&&devices.includes('MEETS_DEVICE_INTEGRITY')&&
    !devices.includes('OTHER_OR_MISSING')&&a.packageName===APP&&a.versionCode===VERSION&&certsKnown;
  // This classification is only an observation; no authorization or exact-set policy is constructed.
  return {status:positive?'POSITIVE_DIAGNOSTIC_OBSERVATION':'DIAGNOSTIC_REVIEW_REQUIRED',
    requestBound:true,packageMatched:a.packageName===APP,versionMatched:a.versionCode===VERSION,
    recognition,licensing,devices,observedCertificateSha256:certs,allObservedCertificatesInInventory:certsKnown,
    testingOverride:false,productionAdmission:false,commerceEnabled:false};
}
async function jsonCall(url,token,body,fetchImpl=fetch){
  if(typeof token!=='string'||!(/^[!-~]{20,8192}$/).test(token))fail();
  const res=await fetchImpl(url,{method:'POST',redirect:'error',signal:AbortSignal.timeout(25_000),
    headers:{authorization:'Bearer '+token,'content-type':'application/json'},body:JSON.stringify(body)});
  if(res.status!==200){await res.body?.cancel();throw Error('Provider HTTP '+res.status);}
  // Google's response is small. Limit even when Content-Length is absent.
  const reader=res.body.getReader();let size=0;const parts=[];
  try{for(;;){const {done,value}=await reader.read();if(done)break;size+=value.byteLength;if(size>131072){await reader.cancel();fail();}parts.push(value);}
    return JSON.parse(Buffer.concat(parts).toString('utf8'));
  } finally{reader.releaseLock();}
}
export async function mint(operatorToken,fetchImpl=fetch){
  const v=await jsonCall('https://iamcredentials.googleapis.com/v1/projects/-/serviceAccounts/'+ACCOUNT+':generateAccessToken',
    operatorToken,{scope:[SCOPE],lifetime:'600s'},fetchImpl);
  if(!record(v)||typeof v.accessToken!=='string'||!(/^[!-~]{20,8192}$/).test(v.accessToken)||
    typeof v.expireTime!=='string'||!Number.isFinite(Date.parse(v.expireTime))||
    Date.parse(v.expireTime)<Date.now()||Date.parse(v.expireTime)>Date.now()+650000)fail();
  return v.accessToken;
}
export const decode=(token,accessToken,fetchImpl=fetch)=>jsonCall(
  'https://playintegrity.googleapis.com/v1/'+APP+':decodeIntegrityToken',accessToken,{integrity_token:token},fetchImpl);

const TOKEN_MINT_PERMISSION='iam.serviceAccounts.getAccessToken';
// Read-only IAM permission query on exactly the preflight's target and caller.
// Does not mint a service-account token, change policy or call Play.
export async function testMintPermission(operatorToken,fetchImpl=fetch){
  const v=await jsonCall('https://iam.googleapis.com/v1/projects/'+PROJECT_ID+'/serviceAccounts/'+ACCOUNT+':testIamPermissions',
    operatorToken,{permissions:[TOKEN_MINT_PERMISSION]},fetchImpl);
  if(!record(v)||Object.keys(v).some(k=>k!=='permissions'))fail();
  if(!Object.hasOwn(v,'permissions'))return false;
  if(!Array.isArray(v.permissions)||v.permissions.length>1||
    v.permissions.some(x=>x!==TOKEN_MINT_PERMISSION))fail();
  return v.permissions.length===1;
}
