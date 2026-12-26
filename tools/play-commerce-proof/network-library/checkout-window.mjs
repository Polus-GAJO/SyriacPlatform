// Guard immutable corrected test revisions. No cloud I/O or secrets.
import {readFileSync} from 'node:fs';
import {isDeepStrictEqual} from 'node:util';
import {pathToFileURL} from 'node:url';
export const SERVICE='syriac-commerce-network-library';
export const BASELINE=SERVICE+'-00003-tn9';
export const DB='445d1ac4-8d31-4160-96bc-540cf79015b6';
const RUNTIME='syriac-commerce-runtime@syriacplatform-commerce-test.iam.gserviceaccount.com';
const check=x=>{if(!x)throw Error('Corrected checkout revision guard refused');};
const futureName=n=>typeof n==='string'&&new RegExp('^'+SERVICE+'-paid-[0-9]{10}$').test(n);
export function activeRevision(s){
  const t=s.status?.traffic;
  check(s.metadata?.name===SERVICE&&Array.isArray(t)&&t.length===1&&
    t[0].percent===100&&!t[0].tag&&(t[0].revisionName===BASELINE||futureName(t[0].revisionName)));
  return t[0].revisionName;
}
function readRevision(r){
  const n=r.metadata?.name,containers=r.spec?.containers;
  check((n===BASELINE||futureName(n))&&r.metadata?.labels?.['serving.knative.dev/service']===SERVICE&&
    r.spec?.serviceAccountName===RUNTIME&&containers?.length===1&&
    r.status?.conditions?.some(c=>c.type==='Ready'&&c.status==='True'));
  const c=containers[0];
  const entries=c.env;
  check(Array.isArray(entries)&&entries.length===4&&entries.every(e=>Object.keys(e).length===2&&typeof e.value==='string'));
  const env=Object.fromEntries(entries.map(e=>[e.name,e.value]));
  check(Object.keys(env).length===4&&env.NETWORK_TARGET_DB===DB&&env.NETWORK_FIXTURE_GENERATION==='2'&&
    /^[a-f0-9]{182}$/.test(env.NETWORK_INSTALLATION_SPKI??'')&&/^(?:0|[0-9]{13})$/.test(env.NETWORK_ACK_UNTIL??''));
  const expiry=Number(env.NETWORK_ACK_UNTIL);
  check(n===BASELINE?expiry===0:expiry>0);
  const digest=r.status?.imageDigest??r.status?.containerStatuses?.[0]?.imageDigest??c.image;
  check(typeof digest==='string'&&/@sha256:[a-f0-9]{64}$/.test(digest));
  // Normalize only the intentional env change and image spelling. The digest,
  // phone ID, secrets, other env, and full runtime configuration must match.
  const spec=structuredClone(r.spec);
  spec.containers[0].image=digest;
  spec.containers[0].env=entries.map(e=>e.name==='NETWORK_ACK_UNTIL'?{...e,value:'0'}:e).sort((a,b)=>a.name.localeCompare(b.name));
  return {n,expiry,spec};
}
export function checkBaseline(r){const b=readRevision(r);check(b.n===BASELINE);return b;}
export function checkCandidate(baseline,candidate,name,deadline=null){
  const b=checkBaseline(baseline),c=readRevision(candidate);
  check(c.n===name&&futureName(name)&&isDeepStrictEqual(b.spec,c.spec));
  if(deadline!==null)check(c.expiry===deadline&&deadline>Date.now()&&deadline<=Date.now()+3600000);
  return c;
}
if(process.argv[1]&&import.meta.url===pathToFileURL(process.argv[1]).href){
  try {
    const [mode,first,second,name,deadline]=process.argv.slice(2);
    const parse=p=>JSON.parse(readFileSync(p,'utf8'));
    if(mode==='active')console.log(activeRevision(parse(first)));
    else if(mode==='baseline')checkBaseline(parse(first));
    else if(mode==='candidate')checkCandidate(parse(first),parse(second),name,deadline===undefined?null:Number(deadline));
    else throw Error('Unknown mode');
  } catch {console.error('CHECKOUT REVISION GUARD REFUSED');process.exitCode=1;}
}
