// Internal single-use challenge gate. No public route, attestation claim,
// credentials or purchase writes. A future HTTP adapter must enforce TLS,
// request limits and issuance rate limits before these methods.
import {createHash,createPublicKey,randomBytes,verify} from 'node:crypto';
import {canonicalScope,channels,exact,fields,nonceValid,positiveLong} from './scope.mjs';

const domain='SyriacPlatform/Occasions/PurchaseRequest/v1';
const digest=v=>createHash('sha256').update(v).digest('hex');
const operationValid=v=>v==='CLAIM'||v==='RECHECK';
const tokenValid=v=>typeof v==='string'&&/^[\x21-\x7e]{1,4096}$/.test(v)&&!['.','..'].includes(v)&&!v.startsWith('GPA.');
const derHex=(value,min,max)=>typeof value==='string'&&value.length%2===0&&
  value.length>=min*2&&value.length<=max*2&&/^[a-f0-9]+$/.test(value);
export function keyInfo(spki) {
  if(!derHex(spki,91,91))throw Error('Invalid key');
  const bytes=Buffer.from(spki,'hex'),key=createPublicKey({key:bytes,format:'der',type:'spki'});
  if(key.asymmetricKeyType!=='ec'||key.asymmetricKeyDetails?.namedCurve!=='prime256v1'||
    !key.export({type:'spki',format:'der'}).equals(bytes))throw Error('Invalid key');
  return {key,fingerprint:'sha256:'+digest(bytes)};
}
export function installationRequestInput(scope,operation,challenge,requestNonce,tokenHash) {
  const s=canonicalScope(scope,scope?.channel);
  if(s.store!=='GOOGLE_PLAY'||!operationValid(operation)||![challenge,requestNonce,tokenHash].every(nonceValid))
    throw Error('Invalid proof input');
  return Buffer.from([domain,...fields.map(k=>s[k]),operation,challenge,requestNonce,tokenHash].join('\n'),'ascii');
}
const schema=`CREATE TABLE IF NOT EXISTS occasion_commerce_v1_challenges(
  challenge_hash TEXT PRIMARY KEY, binding_hash TEXT NOT NULL UNIQUE,
  expires_at INTEGER NOT NULL
) STRICT`;
const expiryIndex='CREATE INDEX IF NOT EXISTS occasion_commerce_v1_challenge_expiry ON occasion_commerce_v1_challenges(expires_at)';
const refuse=status=>Object.freeze({status,signedDecision:null});
function checked(r,count) {
  if(!Array.isArray(r)||r.length!==count||r.some(x=>x?.success!==true))throw Error('Challenge persistence unavailable');
  return r;
}
export function createInstallationRequestGate({channel,db,resolver,reconcile,now=()=>Math.floor(Date.now()/1000)}) {
  if(!channels.includes(channel)||typeof db?.prepare!=='function'||typeof db?.batch!=='function'||
    typeof resolver?.resolve!=='function'||typeof reconcile!=='function'||typeof now!=='function')
    throw Error('Invalid request gate configuration');
  const q=(sql,...params)=>db.prepare(sql).bind(...params);
  function seconds(){const t=now();if(!Number.isSafeInteger(t)||t<0||t>Number.MAX_SAFE_INTEGER-120)throw Error('Invalid clock');return t;}
  function resolve({occasionId,publicKeySpki,operation,requestNonce}) {
    if(!operationValid(operation)||!nonceValid(requestNonce))throw Error('Invalid request');
    const {key,fingerprint}=keyInfo(publicKeySpki);
    const claim={occasionId:positiveLong(occasionId),installationKeyFingerprint:fingerprint,operation};
    const route=resolver.resolve(claim);
    const scope=canonicalScope(route?.scope,channel);
    if(scope.occasionId!==claim.occasionId||scope.installationKeyFingerprint!==fingerprint||scope.store!=='GOOGLE_PLAY')
      throw Error('Scope mismatch');
    return {scope,key,claim};
  }
  return Object.freeze({
    async initialize(){checked(await db.batch([q(schema),q(expiryIndex)]),2);},
    async issue(request) {
      try {
        if(!exact(request,['occasionId','publicKeySpki','operation','requestNonce','tokenHash'])||
          !nonceValid(request.tokenHash))return null;
        const {scope}=resolve(request),t=seconds(),challenge=randomBytes(32).toString('hex'),expiresAt=t+120;
        const message=installationRequestInput(scope,request.operation,challenge,request.requestNonce,request.tokenHash);
        // Bound anonymous storage, remove only expired challenges. Admission
        // is atomic across instances; no caller can choose a challenge ID.
        const rows=checked(await db.batch([q('DELETE FROM occasion_commerce_v1_challenges WHERE expires_at<=?',t),
          q(`INSERT INTO occasion_commerce_v1_challenges(challenge_hash,binding_hash,expires_at)
            SELECT ?,?,? WHERE (SELECT count(*) FROM occasion_commerce_v1_challenges)<4096`,
            digest(challenge),digest(message),expiresAt)]),2);
        if(rows[1].meta?.changes!==1)return null;
        return Object.freeze({challenge,expiresAt});
      }catch{return null;}
    },
    async submit(request) {
      try {
        if(!exact(request,['occasionId','publicKeySpki','operation','requestNonce','challenge','token','signature'])||
          !nonceValid(request.challenge)||!tokenValid(request.token)||!derHex(request.signature,8,80))
          return refuse('REQUEST_REFUSED');
        const {scope,key,claim}=resolve(request);
        const message=installationRequestInput(scope,request.operation,request.challenge,request.requestNonce,digest(request.token));
        if(!verify('sha256',message,key,Buffer.from(request.signature,'hex')))return refuse('REQUEST_REFUSED');
        // Consume atomically BEFORE the provider call. Fresh authority nonce
        // also belongs to this exact signed message. Replaying it with a
        // different challenge cannot replay an earlier signed statement
        // into another client coordinator's fresh request.
        const rows=checked(await db.batch([q(`DELETE FROM occasion_commerce_v1_challenges
          WHERE challenge_hash=? AND binding_hash=? AND expires_at>?`,digest(request.challenge),digest(message),seconds())]),1);
        if(rows[0].meta?.changes!==1)return refuse('REQUEST_REFUSED');
        return await reconcile({...claim,token:request.token,requestNonce:request.requestNonce});
      }catch{return refuse('REQUEST_REFUSED');}
    }
  });
}
