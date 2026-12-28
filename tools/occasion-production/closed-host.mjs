// Private service proving the mounted production secrets, exact closed
// bridge and actual read-only R2 credential. No commerce HTTP routes.
import {createServer} from 'node:http';
import {readFileSync} from 'node:fs';
import {resolve} from 'node:path';
import {fileURLToPath} from 'node:url';
import {randomBytes} from 'node:crypto';
import {production as p} from './deployment-identity.mjs';
import {closedHealth,closedUrl,canonicalClosed,closedAudience} from './closed-wire.mjs';
import {rpcPhase} from './rpc-contract.mjs';
import {boundedText,exact} from './held-wire.mjs';
import {meta} from './held-client.mjs';
import {validateMountedAuthority} from './held-host.mjs';
import {validateRuntimeConfig,verifyEmptyR2} from './runtime-config.mjs';
export async function closedProbe({fetchImpl=globalThis.fetch,now=Date.now}={}){
  const nonce=randomBytes(32).toString('hex');
  const raw=canonicalClosed({version:1,phase:rpcPhase,databaseId:p.databaseId,authoritySha256:p.authoritySha256,nonce,at:now()});
  if((await meta(fetchImpl,'email')).trim()!==p.runtimeEmail)throw Error('Runtime identity refused');
  const jwt=await meta(fetchImpl,'identity?audience='+encodeURIComponent(await closedAudience(raw)));
  if(!/^[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+$/.test(jwt))throw Error('Runtime token refused');
  const r=await fetchImpl(closedUrl,{method:'POST',redirect:'error',signal:AbortSignal.timeout(15000),
    headers:{'Content-Type':'application/json',Authorization:'Bearer '+jwt},body:raw});
  if(r.status!==200){try{await r.body?.cancel();}catch{}throw Error('Closed probe refused');}
  const body=JSON.parse(await boundedText(r.body,2048));
  if(!exact(body,[...Object.keys(closedHealth),'nonce'])||body.nonce!==nonce||
    !Object.entries(closedHealth).every(([k,v])=>body[k]===v))throw Error('Closed probe identity refused');
  return closedHealth;
}
export function createClosedHost({config,probe=closedProbe,checkR2=verifyEmptyR2}={}){
  const {accessKeyId,secretAccessKey}=validateRuntimeConfig(config).r2;
  return createServer(async(req,res)=>{
    const answer=(status,v)=>{res.writeHead(status,{'Content-Type':'application/json','Cache-Control':'no-store','X-Content-Type-Options':'nosniff'});res.end(JSON.stringify(v));};
    if(req.method!=='GET'||req.url!=='/health'){req.resume();return answer(403,{status:'COMMERCE_HELD'});}
    try{
      if(await probe()!==closedHealth)throw Error('Probe refused');
      await checkR2(accessKeyId,secretAccessKey);
      return answer(200,{...closedHealth,runtimeR2Read:true});
    }catch{return answer(503,{status:'PRODUCTION_CLOSED_NOT_READY'});}
  });
}
if(process.argv[1]&&resolve(process.argv[1])===fileURLToPath(import.meta.url)){
  try{
    if(process.env.K_SERVICE!==p.service||process.env.PRODUCTION_PHASE!==rpcPhase)throw Error('Wrong service');
    validateMountedAuthority(JSON.parse(readFileSync('/run/secrets/occasion-authority/config.json','utf8')));
    const config=validateRuntimeConfig(JSON.parse(readFileSync('/run/secrets/occasion-runtime/config.json','utf8')));
    const port=Number(process.env.PORT||8080);if(port!==8080)throw Error('Wrong port');
    createClosedHost({config}).listen(port,'0.0.0.0',()=>console.log('PRODUCTION CLOSED HOST LISTENING / COMMERCE CLOSED'));
  }catch{console.error('PRODUCTION CLOSED STARTUP REFUSED');process.exitCode=1;}
}
