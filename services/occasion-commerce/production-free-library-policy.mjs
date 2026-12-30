// Explicit first internal library acceptance. No purchase-option guess,
// paid authority, receipt signing, or Play Publisher access. Branded free
// policy is valid only for installation admission, never paid/restore.
import {createHash} from 'node:crypto';
import {isVerifiedProductionCatalogReview} from './production-catalog-review.mjs';
import {isProductionFreeArchivePublicationPolicy,PRODUCTION_ARCHIVE_BUCKET} from './production-archive-publication.mjs';

const issued=new WeakSet();
export const isProductionFreeLibraryPolicy=policy=>issued.has(policy);
// Exact observed Google-decoded certificate set for the known test phone.
// No assertion that this set is universal. No upload key or production rollout.
export const FIRST_LIBRARY_CERTIFICATES=Object.freeze([
  '67d09e9e0fc712590f19ed7a1da629e68f5af3994d5384b8a4ae85c3c3d76fae',
  '734da7a5684ad2838a228ce02232614f8157c9575aef56000f36dd2afc6a10c6',
  'c18ca002d0ef12c5eecee3271cb9b382664cb71061256b7dd35b790228aabf93'
]);
export const FIRST_LIBRARY_VERSIONS=Object.freeze(['4']);
export function createProductionFreeLibraryPolicy({freeLibraryApproved,review,publicationPolicy,accountId,bucket,currentReview}={}){
  if(freeLibraryApproved!==true||typeof currentReview!=='function'||currentReview()!==review||
    !isVerifiedProductionCatalogReview(review)||review.catalog.catalogSequence!==1||
    typeof accountId!=='string'||!/^[a-f0-9]{32}$/.test(accountId)||bucket!==PRODUCTION_ARCHIVE_BUCKET||
    !isProductionFreeArchivePublicationPolicy(publicationPolicy,review,accountId,bucket))
    throw Error('First free library policy refused.');
  const free=review.catalog.entries.filter(e=>e.availability==='AVAILABLE'&&e.accessType==='FREE');
  if(free.length!==1||free[0].revision.occasionId!==370)throw Error('First free target refused.');
  const configurationDigest=createHash('sha256').update(JSON.stringify([
    'FIRST_INTERNAL_FREE_LIBRARY_V1',review.catalog,accountId,bucket,[...FIRST_LIBRARY_CERTIFICATES].sort(),FIRST_LIBRARY_VERSIONS
  ])).digest('hex');
  const policy=Object.freeze({review,accountId,bucket,configurationDigest,
    certificateSha256Hex:FIRST_LIBRARY_CERTIFICATES,allowedVersionCodes:FIRST_LIBRARY_VERSIONS,
    isCurrent:()=>currentReview()===review});
  issued.add(policy);
  return policy;
}
