// Preparation-only production archive readback policy. No cloud credentials,
// network client, upload, listener, or production activation. The trusted
// host must provide its independently scoped private read-only R2 adapter.
import {createHash} from 'node:crypto';
import {exact} from './scope.mjs';
import {isVerifiedProductionCatalogReview} from './production-catalog-review.mjs';

export const PRODUCTION_FREE_APP='org.syriacplatform';
export const PRODUCTION_ARCHIVE_BUCKET='syriacplatform-occasions-production';
const issued=new WeakMap();
const sha=v=>typeof v==='string'&&/^sha256:[a-f0-9]{64}$/.test(v);
const check=(ok,message)=>{if(!ok)throw Error(message);};
function artifactValid(a){
  return exact(a,['format','archiveSha256','downloadSizeBytes','installedSizeBytes'])&&
    a.format==='ZIP'&&sha(a.archiveSha256)&&Number.isSafeInteger(a.downloadSizeBytes)&&
    a.downloadSizeBytes>=22&&a.downloadSizeBytes<=2147483648&&
    Number.isSafeInteger(a.installedSizeBytes)&&a.installedSizeBytes>0&&a.installedSizeBytes<=17179869184;
}
const objectKey=e=>'occasion-'+e.revision.occasionId+'-'+e.artifact.archiveSha256.slice(7)+'.zip';

// Testable streaming readback check. This result alone confers no authority;
// even a valid local digest does not attest what is stored in R2.
export async function verifyExactArchiveReadback({artifact,declaredBytes,body,signal}){
  check(artifactValid(artifact)&&declaredBytes===artifact.downloadSizeBytes&&
    typeof body?.[Symbol.asyncIterator]==='function','Archive readback metadata refused.');
  const digest=createHash('sha256');
  let total=0;
  for await(const chunk of body){
    signal?.throwIfAborted();
    check(chunk instanceof Uint8Array&&chunk.byteLength>0&&
      chunk.byteLength<=artifact.downloadSizeBytes-total,'Archive readback size refused.');
    total+=chunk.byteLength;
    digest.update(chunk);
  }
  signal?.throwIfAborted();
  check(total===artifact.downloadSizeBytes&&'sha256:'+digest.digest('hex')===artifact.archiveSha256,
    'Archive readback digest or size refused.');
}

// Require a real pinned review and explicit final approval before opening
// any archive. The adapter must read the exact authenticated private object
// (not metadata, ETag, a local copy or an anonymous/public URL), must enforce
// read-only credentials and honor cancellation and network limits. A passed
// audit is point-in-time evidence, not proof that the object cannot be
// overwritten later. Keep content-addressed keys immutable and separate
// publisher write access from the runtime's read-only credentials.
export async function prepareProductionArchivePublication(config={}){
  return preparePublication(config,false);
}

// A separately branded policy for the approved first free occasion only.
// It cannot satisfy the existing paid authority/ledger publication check.
export async function prepareProductionFreeArchivePublication(config={}){
  return preparePublication(config,true);
}
async function preparePublication({review,authorPublicationApproved,accountId,bucket,openPrivateObject}={},freeOnly){
  check(authorPublicationApproved===true&&isVerifiedProductionCatalogReview(review)&&
    typeof accountId==='string'&&/^[a-f0-9]{32}$/.test(accountId)&&bucket===PRODUCTION_ARCHIVE_BUCKET&&
    typeof openPrivateObject==='function','Production archive publication not approved.');
  const catalog=review.catalog;
  const entries=catalog.entries.filter(e=>e.availability==='AVAILABLE'&&(!freeOnly||e.accessType==='FREE'&&e.revision.occasionId===370));
  if(freeOnly)check(catalog.catalogSequence===1&&entries.length===1,'First free archive not approved.');
  check(entries.length>0&&entries.every(e=>artifactValid(e.artifact)),'No valid available production archives.');
  const keys=new Set();
  for(const entry of entries){
    const key=objectKey(entry);
    check(!keys.has(key),'Duplicate archive object.');
    keys.add(key);
    const signal=AbortSignal.timeout(300000);
    const result=await openPrivateObject(Object.freeze({accountId,bucket,objectKey:key,
      expectedBytes:entry.artifact.downloadSizeBytes,signal}));
    try {
      check(exact(result,['objectKey','declaredBytes','body'])&&result.objectKey===key,'Wrong private archive readback.');
      await verifyExactArchiveReadback({artifact:entry.artifact,declaredBytes:result.declaredBytes,body:result.body,signal});
    } finally {
      // A metadata mismatch can occur before iteration; do not leave the
      // underlying response open. The trusted adapter also owns its timeout.
      try{
        if(typeof result?.body?.destroy==='function')result.body.destroy();
        else if(typeof result?.body?.cancel==='function')await result.body.cancel();
      }catch{}
    }
  }
  // Exact full target and artifact; for both free and paid publications.
  // This policy alone cannot grant a download or any entitlement.
  const policy=Object.freeze(p=>{
    if(!exact(p,['channel','storeAppId','target','artifact','r2AccountId','bucket'])||
      p.channel!=='PRODUCTION'||p.storeAppId!==PRODUCTION_FREE_APP||p.r2AccountId!==accountId||p.bucket!==bucket||
      !exact(p.target,['channel','catalogSequence','revision','entitlementId','releaseNumber','archiveSha256'])||
      p.target.channel!=='PRODUCTION'||p.target.catalogSequence!==String(catalog.catalogSequence)||
      !exact(p.target.revision,['packageId','occasionId','contentVersion'])||!artifactValid(p.artifact))return false;
    const t=p.target,r=t.revision;
    const e=entries.find(e=>String(e.revision.occasionId)===r.occasionId);
    return !!e&&e.revision.packageId===r.packageId&&e.revision.contentVersion===r.contentVersion&&
      e.entitlementId===t.entitlementId&&String(e.releaseNumber)===t.releaseNumber&&e.artifact.archiveSha256===t.archiveSha256&&
      Object.keys(e.artifact).every(k=>e.artifact[k]===p.artifact[k]);
  });
  issued.set(policy,Object.freeze({review,accountId,bucket,freeOnly}));
  return policy;
}

// A caller-created callback or an old reviewed publication cannot stand in
// for the current successful production readback.
export function isProductionArchivePublicationPolicy(policy,review,accountId,bucket){
  const proof=issued.get(policy);
  return !!proof&&!proof.freeOnly&&proof.review===review&&proof.accountId===accountId&&proof.bucket===bucket;
}

// A full paid-capable policy cannot substitute for an explicitly restricted
// free-only policy at the installation-only authority boundary.
export function isProductionFreeArchivePublicationPolicy(policy,review,accountId,bucket){
  const proof=issued.get(policy);
  return !!proof&&proof.freeOnly===true&&proof.review===review&&proof.accountId===accountId&&proof.bucket===bucket;
}
