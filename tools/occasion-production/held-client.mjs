import {randomBytes} from 'node:crypto';
import {production as p,heldHealth} from './deployment-identity.mjs';
import {canonicalProbe,boundedText,audience,exact} from './held-wire.mjs';
const META='http://metadata.google.internal/computeMetadata/v1/instance/service-accounts/default/';
export async function meta(fetchImpl,suffix){
  const r=await fetchImpl(META+suffix,{method:'GET',headers:{'Metadata-Flavor':'Google'},redirect:'error',signal:AbortSignal.timeout(5000)});
  if(r.status!==200||r.headers.get('Metadata-Flavor')!=='Google'){try{await r.body?.cancel();}catch{}throw Error('Metadata refused.');}
  return boundedText(r.body,8192);
}
export async function heldProbe({fetchImpl=globalThis.fetch,now=Date.now}={}){
  const nonce=randomBytes(32).toString('hex');
  const raw=canonicalProbe({version:1,phase:p.phase,databaseId:p.databaseId,authoritySha256:p.authoritySha256,nonce,at:now()});
  if((await meta(fetchImpl,'email')).trim()!==p.runtimeEmail)throw Error('Runtime identity refused.');
  const jwt=await meta(fetchImpl,'identity?audience='+encodeURIComponent(await audience(raw)));
  if(!/^[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+$/.test(jwt))throw Error('Runtime token refused.');
  const r=await fetchImpl(p.workerUrl,{method:'POST',redirect:'error',signal:AbortSignal.timeout(15000),
    headers:{'Content-Type':'application/json',Authorization:'Bearer '+jwt},body:raw});
  if(r.status!==200){try{await r.body?.cancel();}catch{}throw Error('Production probe refused.');}
  const body=JSON.parse(await boundedText(r.body,2048));
  if(!exact(body,[...Object.keys(heldHealth),'nonce'])||body.nonce!==nonce||
    !Object.entries(heldHealth).every(([k,v])=>body[k]===v))throw Error('Production probe identity refused.');
  return heldHealth;
}
