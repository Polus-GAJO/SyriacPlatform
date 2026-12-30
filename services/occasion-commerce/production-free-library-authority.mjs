// Real installation + free occasion 370 only, using the existing durable
// admission and free download contracts. No paid/restore/checkout routes,
// receipt key, source HMAC, paid ledger or Publisher API. The caller is a
// reviewed private runtime; no startup side effects, listener or deployment.
import {createHash} from 'node:crypto';
import {isProductionFreeLibraryPolicy} from './production-free-library-policy.mjs';
import {isProductionFreeArchivePublicationPolicy,PRODUCTION_FREE_APP} from './production-archive-publication.mjs';
import {createProductionInstallationIntegrityAdmission} from './play-integrity-admission.mjs';
import {createProductionInstallationAdmission} from './production-installation-admission.mjs';
import {createProductionFreeDownloadGate} from './free-download.mjs';
import {createCommerceHttpBoundary} from './http-boundary.mjs';

const unavailable=()=>new Response('{"status":"REQUEST_REFUSED"}',{status:503,headers:{
  'Content-Type':'application/json; charset=utf-8','Cache-Control':'no-store, private','X-Content-Type-Options':'nosniff'}});
export function createProductionFreeLibraryAuthority({freeLibraryApproved=false,authorityHost,databaseId,db,policy,publicationPolicy,r2,
  live,installationAllowed,admit,getIntegrityAccessToken,fetchIntegrity,now=()=>Math.floor(Date.now()/1000)}={}){
  if(freeLibraryApproved!==true||typeof authorityHost!=='string'||
    !/^(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z0-9]{2,63}$/.test(authorityHost)||
    typeof databaseId!=='string'||!/^[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}$/.test(databaseId)||db?.databaseId!==databaseId||
    typeof db.prepare!=='function'||typeof db.batch!=='function'||!isProductionFreeLibraryPolicy(policy)||!policy.isCurrent()||
    !isProductionFreeArchivePublicationPolicy(publicationPolicy,policy.review,policy.accountId,policy.bucket)||
    r2?.accountId!==policy.accountId||r2.bucket!==policy.bucket||
    ![live,installationAllowed,admit,getIntegrityAccessToken,fetchIntegrity,now].every(f=>typeof f==='function'))
    throw Error('Free library authority refused.');
  // Deliberately distinct from the paid authority pin. Use only the existing
  // short-lived installation admission rows; no immutable paid pin/mode write.
  const authorityPin=createHash('sha256').update(JSON.stringify([
    'FIRST_INTERNAL_FREE_LIBRARY_ADMISSION_V1',authorityHost,databaseId,policy.configurationDigest
  ])).digest('hex');
  const current=async()=>{try{return policy.isCurrent()&&await live()===true&&policy.isCurrent();}catch{return false;}};
  const integrity=createProductionInstallationIntegrityAdmission({policy,channel:'PRODUCTION',storeAppId:PRODUCTION_FREE_APP,
    certificateSha256Hex:policy.certificateSha256Hex,allowedVersionCodes:policy.allowedVersionCodes,
    getAccessToken:getIntegrityAccessToken,fetchImpl:fetchIntegrity,now:()=>now()*1000});
  const installationGate=createProductionInstallationAdmission({policy,db,authorityPin,integrity,live:current,installationAllowed,now});
  const freeDownloadGate=createProductionFreeDownloadGate({channel:'PRODUCTION',storeAppId:PRODUCTION_FREE_APP,
    productionDeliveryApproved:true,db,r2,currentReview:()=>policy.isCurrent()?policy.review:null,
    publicationApproved:publicationPolicy,installationAdmitted:id=>installationGate.isAdmitted(id),now});
  const handle=createCommerceHttpBoundary({authorityHost,freeLibraryOnly:true,purchaseGate:null,downloadGate:null,
    installationGate,freeDownloadGate,admit:async(req,kind)=>{
      const release=await admit(req,kind);
      if(typeof release!=='function')return null;
      if(await current())return release;
      try{await release();}catch{}
      return null;
    }});
  // All corresponding tables/indexes already exist in the reviewed production
  // D1 schema. No initialize(), ledger mode, authority INSERT or other DDL.
  return async request=>{
    const response=await handle(request);
    if(response.status===200&&!await current()){
      try{await response.body?.cancel();}catch{}
      return unavailable();
    }
    return response;
  };
}
