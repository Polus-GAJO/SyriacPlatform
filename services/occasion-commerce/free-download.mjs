// Free delivery candidates. No listener, Play calls, paid rights, actual
// credentials or production activation. Stored publication/admission policy
// must be supplied by the trusted host, never by request fields.
import {createHash,randomBytes,verify} from 'node:crypto';
import {exact,identifier,nonceValid,positiveLong} from './scope.mjs';
import {keyInfo} from './installation-request.mjs';
import {createExactR2Signer} from './paid-download.mjs';
import {isFirstFreeCapabilities} from './first-free-capabilities.mjs';
import {isVerifiedSandboxCatalogReview,isVerifiedProductionCatalogReview} from './production-catalog-review.mjs';

import {PRODUCTION_FREE_APP,PRODUCTION_ARCHIVE_BUCKET,isProductionArchivePublicationPolicy,isProductionFreeArchivePublicationPolicy} from './production-archive-publication.mjs';
export {PRODUCTION_FREE_APP,PRODUCTION_ARCHIVE_BUCKET};
const ttl=120, hash=v=>createHash('sha256').update(v).digest('hex');
const sha=v=>typeof v==='string'&&/^sha256:[a-f0-9]{64}$/.test(v);
const decimal=v=>{
  if(typeof v!=='string'||BigInt(positiveLong(v))>BigInt(Number.MAX_SAFE_INTEGER))throw Error('Target integer');
  return v;
};
function targetOf(t){
  if(!exact(t,['channel','catalogSequence','revision','entitlementId','releaseNumber','archiveSha256'])||
    !['SANDBOX','PRODUCTION'].includes(t.channel)||!exact(t.revision,['packageId','occasionId','contentVersion'])||
    !identifier(t.revision.packageId)||!identifier(t.entitlementId)||
    !sha(t.revision.contentVersion)||!sha(t.archiveSha256))throw Error('Invalid free target');
  return Object.freeze({channel:t.channel,catalogSequence:decimal(t.catalogSequence),
    revision:Object.freeze({packageId:t.revision.packageId,occasionId:decimal(t.revision.occasionId),
      contentVersion:t.revision.contentVersion}),entitlementId:t.entitlementId,
    releaseNumber:decimal(t.releaseNumber),archiveSha256:t.archiveSha256});
}
const sandboxAppValid=v=>identifier(v)&&/^org\.syriacplatform\.(?:sandbox|test)\.[A-Za-z0-9_]+(?:\.[A-Za-z0-9_]+)*$/.test(v);
const appValid=(v,channel)=>channel==='PRODUCTION'?v===PRODUCTION_FREE_APP:channel==='SANDBOX'&&sandboxAppValid(v);
const parts=t=>[t.channel,t.catalogSequence,t.revision.packageId,t.revision.occasionId,
  t.revision.contentVersion,t.entitlementId,t.releaseNumber,t.archiveSha256];

// Distinct domain from paid checkout, reconciliation and download proofs.
export function freeDownloadRequestInput(storeAppId,raw,fingerprint,challenge,nonce){
  const target=targetOf(raw);
  if(!appValid(storeAppId,target.channel)||!sha(fingerprint)||![challenge,nonce].every(nonceValid))throw Error('Free proof input');
  return Buffer.from(['SyriacPlatform/Occasions/FreeDownloadRequest/v1',storeAppId,fingerprint,
    ...parts(target),challenge,nonce].join('\n'),'ascii');
}

// Separate schema; existing D1 adapter/migrations deliberately untouched.
// A future host must pin this SQL vocabulary to an isolated database.
export const FREE_DOWNLOAD_SQL=Object.freeze({
  schema:`CREATE TABLE IF NOT EXISTS occasion_commerce_v1_free_download_challenges(
    challenge_hash TEXT PRIMARY KEY,binding_hash TEXT NOT NULL UNIQUE,expires_at INTEGER NOT NULL) STRICT`,
  index:`CREATE INDEX IF NOT EXISTS occasion_commerce_v1_free_download_expiry
    ON occasion_commerce_v1_free_download_challenges(expires_at)`,
  expire:`DELETE FROM occasion_commerce_v1_free_download_challenges WHERE expires_at<=?`,
  issue:`INSERT INTO occasion_commerce_v1_free_download_challenges(challenge_hash,binding_hash,expires_at)
    SELECT ?,?,? WHERE (SELECT count(*) FROM occasion_commerce_v1_free_download_challenges)<4096`,
  consume:`DELETE FROM occasion_commerce_v1_free_download_challenges
    WHERE challenge_hash=? AND binding_hash=? AND expires_at>?`
});
const refused=()=>Object.freeze({status:'FREE_DOWNLOAD_REFUSED',grant:null});
const checked=(r,count)=>{
  if(!Array.isArray(r)||r.length!==count||r.some(x=>x?.success!==true))throw Error('Challenge storage');
  return r;
};

// Preserve the existing sandbox factory. Production cannot be selected by
// changing its channel flag, app ID, or storage bucket.
export function createFreeDownloadGate(config={}){
  if(config.channel!=='SANDBOX'||!sandboxAppValid(config.storeAppId)||config.r2?.bucket!=='syriacplatform-sandbox')
    throw Error('Invalid or disabled free delivery configuration');
  return createGate(config,isVerifiedSandboxCatalogReview);
}

// Separate, explicit production composition candidate. These are trusted
// host inputs, not HTTP fields. No default admission or publication approval.
// Even an authentic signed catalog is NOT an uploaded/approved archive and
// possession of a self-generated key is NOT app/device admission.
export function createProductionFreeDownloadGate(config={}){
  if(config.channel!=='PRODUCTION'||config.storeAppId!==PRODUCTION_FREE_APP||
    config.r2?.bucket!==PRODUCTION_ARCHIVE_BUCKET||config.productionDeliveryApproved!==true||
    typeof config.currentReview!=='function')
    throw Error('Invalid or disabled production free delivery configuration');
  const runtime=Object.freeze({...config,r2:Object.freeze({...config.r2})});
  const allowedReview=review=>isVerifiedProductionCatalogReview(review)&&
    (isProductionArchivePublicationPolicy(runtime.publicationApproved,review,runtime.r2.accountId,runtime.r2.bucket)||
    isProductionFreeArchivePublicationPolicy(runtime.publicationApproved,review,runtime.r2.accountId,runtime.r2.bucket));
  if(!allowedReview(runtime.currentReview()))throw Error('Invalid or disabled production free delivery configuration');
  return createGate(runtime,allowedReview);
}
function createGate({channel,storeAppId,db,currentReview,publicationApproved,
  installationAdmitted,r2,now=()=>Math.floor(Date.now()/1000)},isVerifiedReview){
  if(typeof db?.prepare!=='function'||typeof db?.batch!=='function'||typeof currentReview!=='function'||
    typeof publicationApproved!=='function'||typeof installationAdmitted!=='function'||typeof now!=='function')
    throw Error('Invalid or disabled free delivery configuration');
  const pool=r2.capabilities;
  if(pool!==undefined&&(channel!=='PRODUCTION'||!isFirstFreeCapabilities(pool)||pool.accountId!==r2.accountId||
    pool.bucket!==r2.bucket||!isProductionFreeArchivePublicationPolicy(publicationApproved,currentReview(),r2.accountId,r2.bucket)))
    throw Error('Free capabilities refused');
  const presign=pool===undefined?createExactR2Signer(r2):null,q=(sql,...args)=>db.prepare(sql).bind(...args);
  const seconds=()=>{
    const n=now();if(!Number.isSafeInteger(n)||n<0||n>253402300679)throw Error('Clock');return n;
  };
  function resolve(request){
    const target=targetOf(request.target),{key,fingerprint}=keyInfo(request.publicKeySpki);
    if(target.channel!==channel)throw Error('Wrong distribution channel');
    const nonce=request.requestNonce;
    if(!nonceValid(nonce))throw Error('Nonce');
    // The host must own a cached, immutable verified snapshot from its
    // independently maintained current sequence/floor and trusted publisher.
    const review=currentReview();
    if(!isVerifiedReview(review))throw Error('Unverified catalog');
    const selected=review.freeTarget({...target,catalogSequence:Number(target.catalogSequence),
      revision:{...target.revision,occasionId:Number(target.revision.occasionId)},releaseNumber:Number(target.releaseNumber)});
    if(!selected||selected.artifact.downloadSizeBytes<22||selected.artifact.downloadSizeBytes>2147483648||
      selected.artifact.installedSizeBytes>17179869184)throw Error('Unavailable artifact');
    const admission=Object.freeze({channel,storeAppId,installationKeyFingerprint:fingerprint});
    const publication=Object.freeze({channel,storeAppId,target,artifact:selected.artifact,
      ...(channel==='PRODUCTION'?{r2AccountId:r2.accountId,bucket:r2.bucket}:{})});
    return {target,key,fingerprint,nonce,review,admission,publication};
  }
  const stillCurrent=s=>currentReview()===s.review;
  // These are independent host policies. Possessing a self-generated key is
  // not app attestation. Host admission must also impose rate and cost bounds.
  async function allowed(s){
    if(!stillCurrent(s)||await publicationApproved(s.publication)!==true||
      await installationAdmitted(s.admission)!==true)return false;
    return stillCurrent(s);
  }
  return Object.freeze({
    async initialize(){checked(await db.batch([q(FREE_DOWNLOAD_SQL.schema),q(FREE_DOWNLOAD_SQL.index)]),2);},
    async issue(request){
      try{
        if(!exact(request,['target','publicKeySpki','requestNonce']))return null;
        const selected=resolve(request);
        if(!await allowed(selected))return null;
        const t=seconds(),challenge=randomBytes(32).toString('hex');
        const message=freeDownloadRequestInput(storeAppId,selected.target,selected.fingerprint,challenge,selected.nonce);
        const rows=checked(await db.batch([q(FREE_DOWNLOAD_SQL.expire,t),
          q(FREE_DOWNLOAD_SQL.issue,hash(challenge),hash(message),t+ttl)]),2);
        return rows[1].meta?.changes===1&&stillCurrent(selected)?Object.freeze({challenge,expiresAt:t+ttl}):null;
      }catch{return null;}
    },
    async submit(request){
      try{
        if(!exact(request,['target','publicKeySpki','requestNonce','challenge','signature'])||
          !nonceValid(request.challenge)||typeof request.signature!=='string'||
          !/^(?:[a-f0-9]{2}){8,80}$/.test(request.signature))return refused();
        const s=resolve(request),challenge=request.challenge;
        const message=freeDownloadRequestInput(storeAppId,s.target,s.fingerprint,challenge,s.nonce);
        if(!verify('sha256',message,s.key,Buffer.from(request.signature,'hex')))return refused();
        // Consume BEFORE asynchronous policy checks. Replays and races can
        // never produce two grants from the same exact signed challenge.
        const rows=checked(await db.batch([q(FREE_DOWNLOAD_SQL.consume,hash(challenge),hash(message),seconds())]),1);
        if(rows[0].meta?.changes!==1||!await allowed(s)||!stillCurrent(s))return refused();
        const t=seconds(),signed=pool?pool.sign(s.target,t):{url:presign(s.target,t),issuedAt:t};
        return Object.freeze({status:'FREE_DOWNLOAD_GRANTED',grant:Object.freeze({schemaVersion:1,target:s.target,
          installationKeyFingerprint:s.fingerprint,requestNonce:s.nonce,url:signed.url,
          expiresAt:new Date((signed.issuedAt+ttl)*1000).toISOString(),expiresInSeconds:ttl})});
      }catch{return refused();}
    }
  });
}
