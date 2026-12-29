// Cloud Shell read-only audit with the independently scoped production
// runtime credential. No secret version, D1, Worker, Cloud Run or Play write.
import {join,resolve} from 'node:path';
import {homedir} from 'node:os';
import {fileURLToPath} from 'node:url';
import {production as p} from './deployment-identity.mjs';
import {hashHex,catalogObjectKey,readFirstEnvelope,firstArchiveKey} from './publication-envelope.mjs';
import {createPublicationStorage,verifyObject} from './publication-r2.mjs';
import {readVerifiedRuntimeConfig,validateRuntimeConfig} from './runtime-config.mjs';
import {createProductionR2Reader} from './r2-reader.mjs';
import {prepareProductionArchivePublication,isProductionArchivePublicationPolicy} from '../../services/occasion-commerce/production-archive-publication.mjs';
const check=(v,m)=>{if(!v)throw Error(m);};
// Trusted local/host composition input only. Full private verification is not
// permission to publish, issue grants or create an entitlement authority.
// The temporary branded archive policy cannot escape this verification.
export async function readVerifiedPrivatePublication({config,payloadSha,envelopeSha,fetchImpl=globalThis.fetch}){
  const {accessKeyId,secretAccessKey}=validateRuntimeConfig(config).r2;
  const key=catalogObjectKey(payloadSha,envelopeSha);
  const storage=createPublicationStorage({accessKeyId,secretAccessKey},{fetchImpl});
  const inventory=await storage.inventory(),catalog=inventory.find(o=>o.key===key);
  check(inventory.length===3&&catalog&&catalog.size<=4*1024*1024+1024,'Exact staged inventory refused.');
  const bytes=await verifyObject(storage,key,catalog.size,envelopeSha,{retain:true});
  const signed=readFirstEnvelope(bytes,payloadSha,envelopeSha);
  const expected=signed.review.catalog.entries.map(e=>({key:firstArchiveKey(e),size:e.artifact.downloadSizeBytes}));
  check(expected.every(o=>inventory.some(r=>r.key===o.key&&r.size===o.size)),'Staged archive inventory differs.');
  // The signer and separately confirmed staging procedure approved the
  // exact candidate for this PRIVATE verification only; the returned
  // policy never escapes this process or activates content delivery.
  const policy=await prepareProductionArchivePublication({review:signed.review,authorPublicationApproved:true,
    accountId:p.accountId,bucket:p.bucket,openPrivateObject:createProductionR2Reader(config,{fetchImpl})});
  check(isProductionArchivePublicationPolicy(policy,signed.review,p.accountId,p.bucket),'Readback policy refused.');
  const after=await storage.inventory();
  check(after.length===inventory.length&&inventory.every(o=>after.some(r=>r.key===o.key&&r.size===o.size)),'Production inventory changed during verification.');
  return Object.freeze({signed:Object.freeze(signed),inventory:Object.freeze(after.map(o=>Object.freeze({...o}))),archiveCount:expected.length});
}
// Keep the live staged readiness contract unchanged: never return catalog
// bytes, the internal policy, or object credentials through the health route.
export async function auditPublication(args){
  const verified=await readVerifiedPrivatePublication(args);
  return {payloadSha:verified.signed.payloadSha,envelopeSha:verified.signed.envelopeSha,objects:verified.inventory.length,archives:verified.archiveCount};
}
async function main(){
  const [payloadSha,envelopeSha]=process.argv.slice(2);
  check(process.argv.length===4&&hashHex(payloadSha)&&hashHex(envelopeSha),'Use exact catalog payload and envelope digests.');
  const config=readVerifiedRuntimeConfig(join(homedir(),'.syriac-occasion-production-v1','runtime-config-v1.sha256'));
  const result=await auditPublication({config,payloadSha,envelopeSha});
  console.log('CATALOG_PAYLOAD_SHA256='+result.payloadSha+'\nCATALOG_ENVELOPE_SHA256='+result.envelopeSha);
  console.log('PRODUCTION PRIVATE STAGING VERIFIED / PINNED PUBLISHER / TWO EXACT ARCHIVES / RUNTIME READ ONLY');
  console.log('NO PUBLICATION / NO D1 CHANGE / NO PLAY WRITE / NO REAL ENTITLEMENT');
}
if(process.argv[1]&&resolve(process.argv[1])===fileURLToPath(import.meta.url))
  main().catch(()=>{console.error('STOP: Independent staged publication audit refused. Preserve existing objects and runtime secret.');process.exitCode=1;});
