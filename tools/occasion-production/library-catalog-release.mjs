// Metadata-only deployment image. No runtime configuration, API credentials,
// archive data, authority key, database or cloud permissions in this image.
import {readFileSync} from 'node:fs';
import {fileURLToPath} from 'node:url';
import {resolve} from 'node:path';
import {createLibraryCatalogHost} from './library-catalog-host.mjs';
import {production as p} from './deployment-identity.mjs';
export const service='syriac-occasion-library-catalog';
export const revision=service+'-metadata-v1';
export const account='syriac-occasion-catalog@'+p.project+'.iam.gserviceaccount.com';
export const origin='https://'+service+'-'+p.projectNumber+'.'+p.region+'.run.app';
export function startCatalogRelease({environment=process.env,envelopeBytes}={}){
  if(environment.K_SERVICE!==service||environment.K_REVISION!==revision||environment.PORT!=='8080')
    throw Error('Catalog release identity refused.');
  return createLibraryCatalogHost({catalogPublicationApproved:true,envelopeBytes});
}
if(process.argv[1]&&resolve(process.argv[1])===fileURLToPath(import.meta.url)){
  try{
    const bytes=readFileSync(new URL('../../catalog-envelope.json',import.meta.url));
    startCatalogRelease({envelopeBytes:bytes}).listen(8080,'0.0.0.0',()=>console.log('FIRST SIGNED CATALOG READY / METADATA ONLY'));
  }catch{console.error('CATALOG STARTUP REFUSED');process.exitCode=1;}
}
