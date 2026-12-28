// Private Cloud Run readiness service. No catalogue, content, purchase,
// receipt signing, Play calls or runtime credentials served to HTTP clients.
import {createServer} from 'node:http';
import {readFileSync} from 'node:fs';
import {resolve} from 'node:path';
import {fileURLToPath} from 'node:url';
import {production as p,heldHealth} from './deployment-identity.mjs';
import {heldProbe} from './held-client.mjs';
import {publicAuthority} from './authority-identity.mjs';
export function validateMountedAuthority(value){
  const pub=publicAuthority(value);
  if(pub.spkiHex!==p.authoritySpkiHex||pub.spkiSha256!==p.authoritySha256)throw Error('Authority pin differs.');
}
export function createHeldHost({probe=heldProbe}={}){
  return createServer(async(req,res)=>{
    const answer=(status,v)=>{res.writeHead(status,{'Content-Type':'application/json','Cache-Control':'no-store','X-Content-Type-Options':'nosniff'});res.end(JSON.stringify(v));};
    if(req.method!=='GET'||req.url!=='/health'){req.resume();return answer(403,{status:'COMMERCE_HELD'});}
    try{
      const result=await probe();
      if(result!==heldHealth)throw Error('Probe refused.');
      return answer(200,heldHealth);
    }catch{return answer(503,{status:'PRODUCTION_HELD_NOT_READY'});}
  });
}
if(process.argv[1]&&resolve(process.argv[1])===fileURLToPath(import.meta.url)){
  try{
    if(process.env.K_SERVICE!==p.service||process.env.PRODUCTION_PHASE!==p.phase)throw Error('Wrong service.');
    validateMountedAuthority(JSON.parse(readFileSync('/run/secrets/occasion-authority/config.json','utf8')));
    const port=Number(process.env.PORT||8080);if(port!==8080)throw Error('Wrong port.');
    createHeldHost().listen(port,'0.0.0.0',()=>console.log('PRODUCTION HELD HOST LISTENING / COMMERCE CLOSED'));
  }catch{console.error('PRODUCTION HELD STARTUP REFUSED');process.exitCode=1;}
}
