// The authority receives a D1-compatible, immutable typed adapter only.
import {randomBytes} from 'node:crypto';
import {production as p,firstFreeRuntime} from './deployment-identity.mjs';
import {boundedText,exact} from './held-wire.mjs';
import {rpcUrl,rpcPhase,statementId,canonicalBatch,projectResult} from './rpc-contract.mjs';
import {rpcAudience} from './rpc-worker.mjs';
const META='http://metadata.google.internal/computeMetadata/v1/instance/service-accounts/default/';
export function createProductionRpcClient(options={}){return createClient(options,p.runtimeEmail);}
export function createFirstFreeLibraryRpcClient(options={}){return createClient(options,firstFreeRuntime.email);}
function createClient({fetchImpl=globalThis.fetch,now=Date.now}={},runtimeEmail){
  const bound=new WeakMap();
  async function meta(suffix){
    const r=await fetchImpl(META+suffix,{method:'GET',headers:{'Metadata-Flavor':'Google'},redirect:'error',signal:AbortSignal.timeout(5000)});
    if(r.status!==200||r.headers.get('Metadata-Flavor')!=='Google'){try{await r.body?.cancel();}catch{}throw Error('Runtime metadata refused');}
    return boundedText(r.body,8192);
  }
  return Object.freeze({
    databaseId:p.databaseId,
    prepare(sql){
      const id=statementId(sql);
      return Object.freeze({bind(...args){const op=Object.freeze({});bound.set(op,{id,args});return op;}});
    },
    async batch(handles){
      if(!Array.isArray(handles)||handles.some(h=>!bound.has(h)))throw Error('Unbound operation');
      const ops=handles.map(h=>bound.get(h)),nonce=randomBytes(32).toString('hex');
      const raw=canonicalBatch({version:1,phase:rpcPhase,databaseId:p.databaseId,authoritySha256:p.authoritySha256,nonce,at:now(),ops});
      if((await meta('email')).trim()!==runtimeEmail)throw Error('Runtime metadata identity refused');
      const jwt=await meta('identity?audience='+encodeURIComponent(await rpcAudience(raw)));
      if(!/^[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+$/.test(jwt))throw Error('Runtime token refused');
      const r=await fetchImpl(rpcUrl,{method:'POST',redirect:'error',signal:AbortSignal.timeout(15000),headers:{'Content-Type':'application/json',Authorization:'Bearer '+jwt},body:raw});
      if(r.status!==200){try{await r.body?.cancel();}catch{}throw Error('Production batch refused');}
      const body=JSON.parse(await boundedText(r.body,16384));
      if(!exact(body,['nonce','results'])||body.nonce!==nonce||!Array.isArray(body.results)||body.results.length!==ops.length)throw Error('Batch response refused');
      return body.results.map((result,i)=>projectResult(ops[i].id,result));
    }
  });
}
