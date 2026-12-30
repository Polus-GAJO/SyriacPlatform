// Preparation only. No listener, deployment, IAM, D1 schema/mode or paid
// operations. The reviewed host must supply its live primary check and budget.
import {production as p} from './deployment-identity.mjs';
import {validateRuntimeConfig} from './runtime-config.mjs';
import {publication,stagedInventory} from './staged-wire.mjs';
import {readFirstEnvelope} from './publication-envelope.mjs';
import {createPublicationStorage} from './publication-r2.mjs';
import {prepareLibraryCatalog} from './prepare-library-catalog.mjs';
import {createProductionR2Reader} from './r2-reader.mjs';
import {prepareProductionFreeArchivePublication} from '../../services/occasion-commerce/production-archive-publication.mjs';
import {createProductionFreeLibraryPolicy} from '../../services/occasion-commerce/production-free-library-policy.mjs';
import {createProductionFreeLibraryAuthority} from '../../services/occasion-commerce/production-free-library-authority.mjs';

import {restrictFreeLibraryDatabase} from './first-free-library-db.mjs';
export {restrictFreeLibraryDatabase} from './first-free-library-db.mjs';
export async function prepareFreeLibraryAuthority({config,catalogPublicationApproved=false,freeLibraryApproved=false,
  testerFingerprints,authorityHost,db,live,admit,getIntegrityAccessToken,fetchIntegrity,
  fetchImpl=globalThis.fetch,now=()=>Math.floor(Date.now()/1000)}={}){
  if(catalogPublicationApproved!==true||freeLibraryApproved!==true||
    !Array.isArray(testerFingerprints)||testerFingerprints.length<1||testerFingerprints.length>100||
    !testerFingerprints.every(s=>typeof s==='string'&&/^sha256:[a-f0-9]{64}$/.test(s))||
    new Set(testerFingerprints).size!==testerFingerprints.length||
    ![live,admit,getIntegrityAccessToken,fetchIntegrity,fetchImpl,now].every(f=>typeof f==='function'))
    throw Error('Internal free library approval or tester list refused.');
  const testers=new Set(testerFingerprints),restricted=restrictFreeLibraryDatabase(db);
  const {r2}=validateRuntimeConfig(config);
  const envelope=await prepareLibraryCatalog({config,catalogPublicationApproved,fetchImpl});
  const {review}=readFirstEnvelope(envelope,publication.payloadSha,publication.envelopeSha);
  const publicationPolicy=await prepareProductionFreeArchivePublication({review,authorPublicationApproved:true,
    accountId:p.accountId,bucket:p.bucket,openPrivateObject:createProductionR2Reader(config,{fetchImpl})});
  const storage=createPublicationStorage(r2,{fetchImpl});
  if(!stagedInventory(await storage.inventory()))throw Error('Staged inventory changed.');
  const policy=createProductionFreeLibraryPolicy({freeLibraryApproved,review,publicationPolicy,
    accountId:p.accountId,bucket:p.bucket,currentReview:()=>review});
  return createProductionFreeLibraryAuthority({freeLibraryApproved,authorityHost,databaseId:p.databaseId,db:restricted,
    policy,publicationPolicy,r2,live,installationAllowed:id=>testers.has(id.installationKeyFingerprint),
    admit,getIntegrityAccessToken,fetchIntegrity,now});
}
