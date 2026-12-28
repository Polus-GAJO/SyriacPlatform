// Nonsecret deployment checks for the private staged revision.
import {readFileSync} from 'node:fs';
import {fileURLToPath} from 'node:url';
import {resolve} from 'node:path';
import {validateService} from './held-deploy-check.mjs';
import {privatePolicy,closedService} from './closed-deploy-check.mjs';
import {secretName,readVerifiedRuntimeConfig} from './runtime-config.mjs';
import {rpcPhase} from './rpc-contract.mjs';
import {stagedRevision,stagedHostHealth} from './staged-host.mjs';
import {exact} from './held-wire.mjs';
const check=v=>{if(!v)throw Error('Staged deployment identity refused');};
export function stagedService(v){
  const url=validateService(v,{phaseValue:rpcPhase,additionalMount:{path:'/run/secrets/occasion-runtime',secret:secretName}});
  check(v.status.latestReadyRevisionName===stagedRevision);
  const spec=v.spec.template.spec;
  check(Number(spec.timeoutSeconds)===900&&Number(spec.containerConcurrency)===1);
  return url;
}
export function checkStagedHealth(v){
  check(exact(v,Object.keys(stagedHostHealth))&&Object.entries(stagedHostHealth).every(([k,x])=>v[k]===x));
}
if(process.argv[1]&&resolve(process.argv[1])===fileURLToPath(import.meta.url)){
  try{
    const mode=process.argv[2];
    if(mode==='runtime-config'){
      check(process.argv.length===4);
      readVerifiedRuntimeConfig(process.argv[3]);
      console.log('ORIGINAL RUNTIME SECRET VERSION 1 VERIFIED / NO ROTATION');
    }else{
      const v=JSON.parse(readFileSync(0,'utf8'));
      if(mode==='baseline')console.log(closedService(v));
      else if(mode==='service')console.log(stagedService(v));
      else if(mode==='private-policy')privatePolicy(v);
      else if(mode==='health')checkStagedHealth(v);
      else check(false);
    }
  }catch{console.error('STOP: staged deployment check refused.');process.exitCode=1;}
}
