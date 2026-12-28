import {production as p} from './deployment-identity.mjs';
import {canonicalProbe} from './held-wire.mjs';
import {rpcPhase} from './rpc-contract.mjs';
export const closedUrl=p.workerUrl.replace(/\/probe$/,'/closed');
export const closedHealth=Object.freeze({status:'PRODUCTION_CLOSED_READY',databaseId:p.databaseId,
  authoritySha256:p.authoritySha256,r2Empty:true,gateEnabled:false,nonceCount:0,commerceEnabled:false});
export const closedGateRow=Object.freeze({singleton:1,target_db:p.databaseId,runtime_subject:p.runtimeSubject,
  authority_sha256:p.authoritySha256,phase:rpcPhase,enabled:0});
export function canonicalClosed(v){
  // Reuse the canonical validated probe shape with a different phase/audience.
  if(v?.phase!==rpcPhase)throw Error('Closed probe refused');
  return canonicalProbe({...v,phase:p.phase}).replace('"phase":"'+p.phase+'"','"phase":"'+rpcPhase+'"');
}
export async function closedAudience(raw){
  const digest=await crypto.subtle.digest('SHA-256',new TextEncoder().encode(raw));
  return closedUrl+'?sha256='+Array.from(new Uint8Array(digest),b=>b.toString(16).padStart(2,'0')).join('');
}
