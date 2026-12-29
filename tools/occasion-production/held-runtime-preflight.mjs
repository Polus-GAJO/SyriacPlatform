// A read-only operator preflight for the future production runtime.
// No listener, catalog serving, D1 network access, provider access token,
// purchase option guess, download/signing, IAM change or activation.
import {createHash} from 'node:crypto';
import {readFileSync} from 'node:fs';
import {join,resolve} from 'node:path';
import {homedir} from 'node:os';
import {fileURLToPath} from 'node:url';
import {production as p} from './deployment-identity.mjs';
import {publication,stagedInventory,stagedCatalogKey,stagedArchives} from './staged-wire.mjs';
import {readVerifiedRuntimeConfig} from './runtime-config.mjs';
import {readVerifiedPrivatePublication} from './audit-staged-publication.mjs';
import {firstArchiveKey} from './publication-envelope.mjs';
import {encodeCatalogHistory} from '../../services/occasion-commerce/production-catalog-delivery.mjs';
import {PRODUCTION_FREE_APP} from '../../services/occasion-commerce/production-archive-publication.mjs';
import {isVerifiedProductionCatalogReview} from '../../services/occasion-commerce/production-catalog-review.mjs';
import {rehearseHeldCommerceSchema} from './held-commerce-schema.mjs';

const check=(v,m)=>{if(!v)throw Error(m);};
const sha256=bytes=>createHash('sha256').update(bytes).digest('hex');

export async function prepareHeldRuntimePreflight({config,fetchImpl=globalThis.fetch}={}){
  // Rehearse only against a fresh in-memory SQLite baseline; no typed RPC
  // call to the actual D1 bridge is allowed or needed while its gate is closed.
  const schema=await rehearseHeldCommerceSchema();
  const verified=await readVerifiedPrivatePublication({config,payloadSha:publication.payloadSha,envelopeSha:publication.envelopeSha,fetchImpl});
  const {review,envelope,catalogKey,payloadSha,envelopeSha}=verified.signed;
  check(payloadSha===publication.payloadSha&&envelopeSha===publication.envelopeSha&&catalogKey===stagedCatalogKey&&
    stagedInventory(verified.inventory)&&verified.archiveCount===2&&
    isVerifiedProductionCatalogReview(review),'Pinned private staging differs.');
  const entries=review.catalog.entries;
  check(review.catalog.catalogSequence===1&&review.grantsDownload===false&&review.productionTrustEnabled===false&&
    entries.length===2&&entries.every((e,i)=>firstArchiveKey(e)===stagedArchives[i].key&&
      e.artifact.downloadSizeBytes===stagedArchives[i].size&&e.artifact.archiveSha256==='sha256:'+stagedArchives[i].sha),
    'Reviewed archive identity differs.');
  const bindings=review.retainedAndroidPaid;
  check(bindings.length===1&&bindings[0].occasionId===379&&bindings[0].packageId==='org.syriacplatform.occasion379'&&
    bindings[0].entitlementId==='occasion-379'&&bindings[0].productId==='occasion_379','Paid identity differs.');
  // Exercise the same SOC1 binary framing expected by Android, without
  // creating a delivery handler or setting publicationApproved=true.
  const history=encodeCatalogHistory([envelope]);
  const result=Object.freeze({status:'PRODUCTION_RUNTIME_PREFLIGHT_HELD',catalogSequence:1,
    catalogPayloadSha256:payloadSha,catalogEnvelopeSha256:envelopeSha,catalogHistoryBytes:history.length,
    catalogHistorySha256:sha256(history),archiveCount:2,storeAppId:PRODUCTION_FREE_APP,
    freeOccasionId:370,paidOccasionId:379,paidProductId:bindings[0].productId,
    // Purchase option and Play certificate/version are independent of the
    // signed catalog and require review of the actual future Play app.
    purchaseOptionReviewed:false,playAdmissionReviewed:false,
    schemaRehearsal:schema,publicationEnabled:false,commerceEnabled:false});
  history.fill(0);
  return result;
}

async function main(){
  check(process.argv.length===2,'No arguments accepted.');
  const state=join(homedir(),'.syriac-occasion-production-v1');
  // Local intent alone is not evidence of live health; operator already
  // confirmed the staged host. Do not adopt or recreate a missing receipt.
  check(readFileSync(join(state,'staged-host-deploy-v1'),'utf8').trim()===p.service+'-staged-v1',
    'Staged host receipt refused.');
  const config=readVerifiedRuntimeConfig(join(state,'runtime-config-v1.sha256'));
  const ready=await prepareHeldRuntimePreflight({config});
  console.log(JSON.stringify(ready));
  console.log('PRODUCTION HELD RUNTIME PREFLIGHT VERIFIED / EXACT CATALOG HISTORY / LOCAL EMPTY COMMERCE SCHEMA');
  console.log('NO D1 CHANGE / NO R2 WRITE / NO DEPLOY / NO PLAY ACCESS / NO PUBLICATION / NO REAL ENTITLEMENT');
}
if(process.argv[1]&&resolve(process.argv[1])===fileURLToPath(import.meta.url))
  main().catch(()=>{console.error('STOP: Held production runtime preflight refused. Preserve the existing resources and receipts.');process.exitCode=1;});
