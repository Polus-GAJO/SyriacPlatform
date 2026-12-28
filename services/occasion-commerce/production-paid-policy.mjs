// Production store mapping candidate: no listener, credentials, purchase,
// data migration or permission changes. Only the fixed content publisher and
// audited private archive publication can create the production policy.
import {createGooglePlayOccasionResolver} from './catalog-binding.mjs';
import {exact,identifier,positiveLong,canonicalScope,sameScope} from './scope.mjs';
import {createHash,createPrivateKey,createPublicKey} from 'node:crypto';
import {isVerifiedProductionCatalogReview,readProductionPublisherPinCandidate} from './production-catalog-review.mjs';
import {PRODUCTION_FREE_APP,PRODUCTION_ARCHIVE_BUCKET,isProductionArchivePublicationPolicy} from './production-archive-publication.mjs';

export const PRODUCTION_STORE_APP=PRODUCTION_FREE_APP;
export const SAND_BOX_STORE_APP='org.syriacplatform.sandbox.commerce';
const policies=new WeakSet();
export const isProductionPaidPolicy=policy=>policies.has(policy);

export function restoreScope(value){
  const s=canonicalScope(value,value?.channel);
  if(s.store!=='GOOGLE_PLAY'||s.storeAppId!==(s.channel==='PRODUCTION'?PRODUCTION_STORE_APP:SAND_BOX_STORE_APP))
    throw Error('Wrong restore app/channel');
  return s;
}

// Trusted reviewed binding list must cover EVERY retained Android paid
// identity (even omitted/withdrawn products). No guessed purchase option,
// no client price, no product ID substitution or arbitrary extra mapping.
export function createProductionPaidPolicy({review,publicationPolicy,retainedBindings,accountId,bucket,currentReview,productionCommerceApproved}={}){
  if(productionCommerceApproved!==true||typeof currentReview!=='function'||currentReview()!==review||!isVerifiedProductionCatalogReview(review)||bucket!==PRODUCTION_ARCHIVE_BUCKET||
    !isProductionArchivePublicationPolicy(publicationPolicy,review,accountId,bucket)||
    !Array.isArray(retainedBindings)||retainedBindings.length!==review.retainedAndroidPaid.length||
    retainedBindings.length===0)throw Error('Production paid policy not approved');
  const ids=new Set();
  for(const b of retainedBindings){
    if(!exact(b,['occasionId','packageId','entitlementId','productId','purchaseOptionId'])||!identifier(b.purchaseOptionId))
      throw Error('Invalid reviewed production binding');
    const id=positiveLong(b.occasionId);
    if(ids.has(id)||!review.retainedAndroidPaid.some(e=>String(e.occasionId)===id&&
      e.packageId===b.packageId&&e.entitlementId===b.entitlementId&&e.productId===b.productId))
      throw Error('Unmatched retained production product');
    ids.add(id);
  }
  const resolver=createGooglePlayOccasionResolver({channel:'PRODUCTION',storeAppId:PRODUCTION_STORE_APP,
    acceptedCatalog:review.catalog,retainedBindings});
  // First host composition deliberately pins this exact reviewed snapshot.
  // Updating the host's ledger/catalog pin will require a reviewed transition.
  const configurationDigest=createHash('sha256').update(JSON.stringify([
    review.catalog,review.retainedAndroidPaid,retainedBindings.map(b=>[
      String(b.occasionId),b.packageId,b.entitlementId,b.productId,b.purchaseOptionId
    ]).sort((a,b)=>a[0].localeCompare(b[0],'en'))
  ])).digest('hex');
  const policy=Object.freeze({review,resolver,accountId,bucket,storeAppId:PRODUCTION_STORE_APP,configurationDigest,
    isCurrent:()=>currentReview()===review,
    acceptsScope(value){
      try{
        const s=restoreScope(value);
        if(s.channel!=='PRODUCTION'||currentReview()!==review)return false;
        const route=resolver.resolve({occasionId:s.occasionId,installationKeyFingerprint:s.installationKeyFingerprint,operation:'RECHECK'});
        return !!route&&sameScope(route.scope,s);
      }catch{return false;}
    },
    permitsArchive(target,artifact){
      return currentReview()===review&&publicationPolicy({channel:'PRODUCTION',storeAppId:PRODUCTION_STORE_APP,target,artifact,
        r2AccountId:accountId,bucket})===true;
    }});
  policies.add(policy);
  return policy;
}

// Dedicated receipt signing authority, deliberately distinct from the
// offline publisher. Pinning its public key on real clients is a later
// deployment gate; no production receipt key has been provisioned here.
export function assertProductionReceiptAuthority(authority){
  if(!exact(authority,['keyId','privateKey'])||authority.keyId!=='occasion-production-entitlement-v1')
    throw Error('Dedicated production receipt authority required');
  const key=authority.privateKey?.type==='private'?authority.privateKey:createPrivateKey(authority.privateKey);
  if(key.type!=='private'||key.asymmetricKeyType!=='ec'||key.asymmetricKeyDetails?.namedCurve!=='prime256v1'||
    createPublicKey(key).export({type:'spki',format:'der'}).toString('hex')===readProductionPublisherPinCandidate().publicKeySpkiHex)
    throw Error('Invalid production receipt authority');
  return Object.freeze({keyId:authority.keyId,privateKey:key});
}
