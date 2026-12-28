// Private Cloud Run readiness with an independent full authenticated archive
// audit; no catalog serving, package download, checkout or entitlement routes.
import {createServer} from 'node:http';
import {readFileSync} from 'node:fs';
import {resolve} from 'node:path';
import {fileURLToPath} from 'node:url';
import {randomBytes} from 'node:crypto';
import {production as p} from './deployment-identity.mjs';
import {publication,stagedHealth,stagedUrl,canonicalStaged,stagedAudience} from './staged-wire.mjs';
import {rpcPhase} from './rpc-contract.mjs';
import {boundedText,exact} from './held-wire.mjs';
import {meta} from './held-client.mjs';
import {validateMountedAuthority} from './held-host.mjs';
import {validateRuntimeConfig} from './runtime-config.mjs';
import {auditPublication} from './audit-staged-publication.mjs';
export const stagedRevision=p.service+'-staged-v1';
export async function stagedProbe({fetchImpl=globalThis.fetch,now=Date.now}={}){
  if((await meta(fetchImpl,'email')).trim()!==p.runtimeEmail)throw Error('Runtime identity refused');
  const nonce=randomBytes(32).toString('hex');
  const raw=canonicalStaged({version:1,phase:rpcPhase,databaseId:p.databaseId,authoritySha256:p.authoritySha256,nonce,at:now(),payloadSha:publication.payloadSha,envelopeSha:publication.envelopeSha});
  const jwt=await meta(fetchImpl,'identity?audience='+encodeURIComponent(await stagedAudience(raw)));
  if(!/^[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+$/.test(jwt))throw Error('Runtime token refused');
  const r=await fetchImpl(stagedUrl,{method:'POST',redirect:'error',signal:AbortSignal.timeout(15000),headers:{'Content-Type':'application/json',Authorization:'Bearer '+jwt},body:raw});
  if(r.status!==200){try{await r.body?.cancel();}catch{}throw Error('Staged probe refused');}
  const b=JSON.parse(await boundedText(r.body,4096));
  if(!exact(b,[...Object.keys(stagedHealth),'nonce'])||b.nonce!==nonce||!Object.entries(stagedHealth).every(([k,v])=>b[k]===v))throw Error('Staged bridge identity refused');
  return stagedHealth;
}
export const stagedHostHealth=Object.freeze({...stagedHealth,runtimeR2Read:true,fullArchiveReadback:true});
export function createStagedHost({config,probe=stagedProbe,audit=auditPublication}={}){
  validateRuntimeConfig(config);
  return createServer(async(req,res)=>{
    const answer=(status,v)=>{res.writeHead(status,{'Content-Type':'application/json','Cache-Control':'no-store','X-Content-Type-Options':'nosniff'});res.end(JSON.stringify(v));};
    if(req.method!=='GET'||req.url!=='/health'){req.resume();return answer(403,{status:'COMMERCE_HELD'});}
    try{
      if(await probe()!==stagedHealth)throw Error('Bridge refused');
      const r=await audit({config,payloadSha:publication.payloadSha,envelopeSha:publication.envelopeSha});
      if(!exact(r,['payloadSha','envelopeSha','objects','archives'])||r.payloadSha!==publication.payloadSha||r.envelopeSha!==publication.envelopeSha||r.objects!==3||r.archives!==2)throw Error('Archive audit refused');
      if(await probe()!==stagedHealth)throw Error('Bridge changed');
      return answer(200,stagedHostHealth);
    }catch{return answer(503,{status:'PRODUCTION_STAGED_NOT_READY'});}
  });
}
if(process.argv[1]&&resolve(process.argv[1])===fileURLToPath(import.meta.url)){
  try{
    if(process.env.K_SERVICE!==p.service||process.env.K_REVISION!==stagedRevision||process.env.PRODUCTION_PHASE!==rpcPhase)throw Error('Wrong service');
    validateMountedAuthority(JSON.parse(readFileSync('/run/secrets/occasion-authority/config.json','utf8')));
    const config=validateRuntimeConfig(JSON.parse(readFileSync('/run/secrets/occasion-runtime/config.json','utf8')));
    const port=Number(process.env.PORT||8080);if(port!==8080)throw Error('Wrong port');
    createStagedHost({config}).listen(port,'0.0.0.0',()=>console.log('PRODUCTION STAGED HOST LISTENING / COMMERCE CLOSED'));
  }catch{console.error('PRODUCTION STAGED STARTUP REFUSED');process.exitCode=1;}
}
