// Only the new dedicated free account can obtain the read-only gate status.
import {randomBytes} from 'node:crypto';
import {production as p,firstFreeRuntime} from './deployment-identity.mjs';
import {rpcPhase,canonicalBatch} from './rpc-contract.mjs';
import {freeReadyUrl,freeReadyAudience} from './first-free-library-worker.mjs';
import {meta} from './held-client.mjs';
import {boundedText,exact} from './held-wire.mjs';
export async function firstFreeBridgeStatus(tester,{fetchImpl=globalThis.fetch,now=Date.now}={}){
  if(!/^sha256:[a-f0-9]{64}$/.test(tester))throw Error('Free tester refused');
  const at=now(),nonce=randomBytes(32).toString('hex'),t=Math.floor(at/1000);
  const raw=canonicalBatch({version:1,phase:rpcPhase,databaseId:p.databaseId,authoritySha256:p.authoritySha256,nonce,at,
    ops:[{id:'installation_read',args:[tester,'0'.repeat(64),t,t]}]});
  if((await meta(fetchImpl,'email')).trim()!==firstFreeRuntime.email)throw Error('Free metadata identity refused');
  const jwt=await meta(fetchImpl,'identity?audience='+encodeURIComponent(await freeReadyAudience(raw)));
  if(!/^[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+$/.test(jwt))throw Error('Free token refused');
  const r=await fetchImpl(freeReadyUrl,{method:'POST',redirect:'error',signal:AbortSignal.timeout(15000),
    headers:{'Content-Type':'application/json',Authorization:'Bearer '+jwt},body:raw});
  if(r.status!==200){try{await r.body?.cancel();}catch{}throw Error('Free bridge status refused');}
  const b=JSON.parse(await boundedText(r.body,2048));
  if(!exact(b,['nonce','status'])||b.nonce!==nonce||!['FREE_BRIDGE_OPEN','FREE_BRIDGE_CLOSED'].includes(b.status))throw Error('Free bridge response refused');
  return b.status;
}
