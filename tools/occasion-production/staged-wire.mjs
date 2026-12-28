// Public, immutable identity of the first author-signed and independently
// verified private publication. Not download or checkout permission.
import {production as p} from './deployment-identity.mjs';
import {canonicalClosed,closedHealth} from './closed-wire.mjs';
export const publication=Object.freeze({runId:'fabd846d09ff4f45a0e7d8c141cc1902',
  payloadSha:'88a1a0ab46f2a6d9c66ba71eb064db76f6f933b05cefc4e79d9d53f049836b8b',
  envelopeSha:'b318353e5b4f01e0dea2c1d57bed27e8ccaf6757c8a37f7968387f0a56adda84'});
const archive=(id,sha,size)=>Object.freeze({key:'occasion-'+id+'-'+sha+'.zip',sha,size});
export const stagedArchives=Object.freeze([
  archive(370,'b81e1fdf4548339097e80f20c33fa328933b55156a222fb2f4e43ebaeb5c7672',51789468),
  archive(379,'193d3a20b0682e60268aabacb799f5cabfc4206bcc85c613ade2542ec5f7bd9b',76775490)
]);
export const stagedCatalogKey='catalog-v1-'+publication.payloadSha+'-'+publication.envelopeSha+'.json';
export const stagedUrl=p.workerUrl.replace(/\/probe$/,'/staged');
export const stagedHealth=Object.freeze({...closedHealth,status:'PRODUCTION_STAGED_READY',r2Empty:false,
  catalogSequence:1,catalogPayloadSha256:publication.payloadSha,catalogEnvelopeSha256:publication.envelopeSha,archiveCount:2,objectCount:3});
// The envelope's bytes are bound by the exact digest, not by a guessed
// byte count. The runtime independently hashes every complete object.
export function stagedInventory(rows){
  return Array.isArray(rows)&&rows.length===3&&new Set(rows.map(r=>r?.key)).size===3&&
    stagedArchives.every(a=>rows.some(r=>r.key===a.key&&r.size===a.size))&&
    rows.some(r=>r?.key===stagedCatalogKey&&Number.isSafeInteger(r.size)&&r.size>0&&r.size<=4*1024*1024+1024);
}
export function canonicalStaged(v){
  const {payloadSha,envelopeSha,...base}=v??{};
  if(payloadSha!==publication.payloadSha||envelopeSha!==publication.envelopeSha)throw Error('Staged publication refused');
  return JSON.stringify({...JSON.parse(canonicalClosed(base)),payloadSha,envelopeSha});
}
export async function stagedAudience(raw){
  const digest=await crypto.subtle.digest('SHA-256',new TextEncoder().encode(raw));
  return stagedUrl+'?sha256='+Array.from(new Uint8Array(digest),b=>b.toString(16).padStart(2,'0')).join('');
}
