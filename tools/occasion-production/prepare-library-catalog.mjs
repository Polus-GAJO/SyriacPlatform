// Trusted preparation of the first *metadata-only* publication input.
// Existing private R2 objects remain untouched. No archive GET, D1, Play,
// grant, signing, release or deployment operations occur in this module.
import {validateRuntimeConfig} from './runtime-config.mjs';
import {publication,stagedCatalogKey,stagedInventory} from './staged-wire.mjs';
import {readFirstEnvelope} from './publication-envelope.mjs';
import {createPublicationStorage,verifyObject} from './publication-r2.mjs';

export async function prepareLibraryCatalog({config,catalogPublicationApproved=false,fetchImpl=globalThis.fetch}={}){
  if(catalogPublicationApproved!==true)throw Error('Catalog publication not approved.');
  const {accessKeyId,secretAccessKey}=validateRuntimeConfig(config).r2;
  const storage=createPublicationStorage({accessKeyId,secretAccessKey},{fetchImpl});
  const before=await storage.inventory();
  if(!stagedInventory(before))throw Error('Staged inventory refused.');
  const size=before.find(o=>o.key===stagedCatalogKey).size;
  const bytes=await verifyObject(storage,stagedCatalogKey,size,publication.envelopeSha,{retain:true});
  readFirstEnvelope(bytes,publication.payloadSha,publication.envelopeSha);
  const after=await storage.inventory();
  if(!stagedInventory(after)||after.find(o=>o.key===stagedCatalogKey).size!==size)
    throw Error('Staged inventory changed.');
  // Only the exact public-metadata candidate is returned. No secret, archive,
  // receipt authority or archive-publication policy travels to the HTTP host.
  // The previously accepted complete archive readback is not repeated here.
  return bytes;
}
