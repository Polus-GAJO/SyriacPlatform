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
import {PRODUCTION_INSTALLATION_SQL as I} from '../../services/occasion-commerce/production-installation-admission.mjs';
import {FREE_DOWNLOAD_SQL as F} from '../../services/occasion-commerce/free-download.mjs';

const permitted=new Set([I.expireChallenges,I.issue,I.consume,I.expireAdmissions,I.upsert,I.read,F.expire,F.issue,F.consume]);
// Only these nine statements, no schema, paid, ledger mode or authority
// operations. This host-side fence supplements (not replaces) the remote
// authenticated primary gate. Handles from other clients cannot be batched.
export function restrictFreeLibraryDatabase(db){
  if(db?.databaseId!==p.databaseId||typeof db.prepare!=='function'||typeof db.batch!=='function')
    throw Error('Free library primary refused.');
  const handles=new WeakMap();
  return Object.freeze({databaseId:p.databaseId,prepare(sql){
    if(!permitted.has(sql))throw Error('Free library SQL refused.');
    return Object.freeze({bind(...args){
      const handle=Object.freeze({});
      handles.set(handle,db.prepare(sql).bind(...args));return handle;
    }});
  },async batch(batch){
    if(!Array.isArray(batch)||batch.length<1||batch.length>3||batch.some(h=>!handles.has(h)))
      throw Error('Free library batch refused.');
    return db.batch(batch.map(h=>handles.get(h)));
  }});
}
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
