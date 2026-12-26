// Read-only, exact transition from the broken signed public catalog to the corrected one.
// The original catalog is authenticated only as migration evidence; never usable for a build.
import {readFileSync} from 'node:fs';
import {join} from 'node:path';
import {createHash,verify} from 'node:crypto';
import {pathToFileURL} from 'node:url';
import {keyInfo} from '../../../services/occasion-commerce/installation-request.mjs';
import {verifyPublicDirectory} from './verify-public.mjs';
import {CORRECTED_CATALOG} from './d1-wire.mjs';
export const ORIGINAL_CATALOG='6a000a49e525af09bda36437a0c0408528f2d85dc9873b24c286d4b1bd749791';
const sha=b=>createHash('sha256').update(b).digest('hex');
const check=v=>{if(!v)throw Error('Fixture transition refused');};
export function verifyTransition(oldRoot,newRoot){
  const next=verifyPublicDirectory(newRoot);
  const dir=join(oldRoot,'app-assets','commerce-network'),newDir=join(newRoot,'app-assets','commerce-network');
  const oldBytes=readFileSync(join(dir,'config.json')),payload=readFileSync(join(dir,'catalog.json'));
  check(oldBytes.length<=4096&&payload.length<=16384&&sha(payload)===ORIGINAL_CATALOG);
  const prior=JSON.parse(oldBytes),current=JSON.parse(readFileSync(join(newDir,'config.json')));
  check(prior.catalogSha256===ORIGINAL_CATALOG&&next.catalogSha256===CORRECTED_CATALOG&&
    Object.keys(prior).sort().join()===Object.keys(current).sort().join()&&
    ['authorityHost','r2Host','bucket','publisherKeyId','decisionKeyId','decisionSpki'].every(k=>prior[k]===current[k])&&
    prior.publisherSpki!==current.publisherSpki&&prior.publisherSpki!==prior.decisionSpki);
  const sig=readFileSync(join(dir,'catalog-signature.hex'),'utf8');
  check(/^(?:[a-f0-9]{2}){8,80}$/.test(sig)&&verify('sha256',Buffer.concat([
    Buffer.from('SyriacPlatform/Occasions/RemoteCatalog/v1\nSANDBOX\n'+prior.publisherKeyId+'\n'),payload]),
    keyInfo(prior.publisherSpki).key,Buffer.from(sig,'hex')));
  return {...next,previousConfigSha256:sha(oldBytes)};
}
if(process.argv[1]&&import.meta.url===pathToFileURL(process.argv[1]).href){
  try{console.log(JSON.stringify(verifyTransition(process.argv[2],process.argv[3])));}
  catch{console.error('FIXTURE TRANSITION REFUSED');process.exitCode=1;}
}
