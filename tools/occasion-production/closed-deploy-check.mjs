// Nonsecret operator checks for the private production revision.
import {readFileSync} from 'node:fs';
import {fileURLToPath} from 'node:url';
import {resolve} from 'node:path';
import {production as p} from './deployment-identity.mjs';
import {validateService} from './held-deploy-check.mjs';
import {secretName} from './runtime-config.mjs';
import {rpcPhase} from './rpc-contract.mjs';
import {closedHealth} from './closed-wire.mjs';
import {exact} from './held-wire.mjs';
export const revision=p.service+'-closed-v1';
const check=x=>{if(!x)throw Error('Closed deployment identity refused');};
export function privatePolicy(v){
  check(Array.isArray(v?.bindings??[])&&(v.bindings??[]).every(b=>Array.isArray(b.members)&&b.members.every(m=>
    typeof m==='string'&&m!=='allUsers'&&m!=='allAuthenticatedUsers')));
}
export function closedService(v){
  const url=validateService(v,{phaseValue:rpcPhase,additionalMount:{path:'/run/secrets/occasion-runtime',secret:secretName}});
  check(v.status.latestReadyRevisionName===revision);return url;
}
export function closedHostHealth(v){
  const expect={...closedHealth,runtimeR2Read:true};
  check(exact(v,Object.keys(expect))&&Object.entries(expect).every(([k,x])=>v[k]===x));
}
if(process.argv[1]&&resolve(process.argv[1])===fileURLToPath(import.meta.url)){
  try{
    const v=JSON.parse(readFileSync(0,'utf8'));
    if(process.argv[2]==='service')console.log(closedService(v));
    else if(process.argv[2]==='private-policy')privatePolicy(v);
    else if(process.argv[2]==='health')closedHostHealth(v);
    else if(process.argv[2]==='baseline'){
      const url=validateService(v);const rev=v.status.latestReadyRevisionName;
      check(typeof rev==='string'&&rev.startsWith(p.service+'-')&&/^[a-z0-9-]+$/.test(rev)&&rev!==revision);
      console.log(url+' '+rev);
    }else check(false);
  }catch{console.error('STOP: closed deployment check refused.');process.exitCode=1;}
}
