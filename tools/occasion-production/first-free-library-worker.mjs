// Candidate deployment entry only. Replace the staged Worker's /batch route;
// never deploy alongside an accessible broad /batch route. Other held/staged
// probes keep their old closed-state semantics, including refusal after opening.
import {createStagedWorker} from './staged-worker.mjs';
import {createFirstFreeLibraryRpcWorker} from './rpc-worker.mjs';
import {rpcUrl} from './rpc-contract.mjs';
export function createFirstFreeLibraryWorker(options={}){
  const held=createStagedWorker(options),restricted=createFirstFreeLibraryRpcWorker(options);
  return {async fetch(req,env){
    if(req.url===rpcUrl)return restricted.fetch(req,env);
    return held.fetch(req,env);
  }};
}
export default createFirstFreeLibraryWorker();
