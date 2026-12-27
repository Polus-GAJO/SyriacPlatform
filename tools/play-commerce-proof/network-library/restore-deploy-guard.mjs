// Pure validation of the fixed, isolated Cloud Run rollout. No provider writes.
import {readFileSync} from 'node:fs';
import {pathToFileURL} from 'node:url';
import {BASELINE,SERVICE,checkBaseline} from './checkout-window.mjs';
import {validTarget} from './restore-seed-wire.mjs';
const PROJECT='syriacplatform-commerce-test';
const RUNTIME='syriac-commerce-runtime@'+PROJECT+'.iam.gserviceaccount.com';
const SECRET='syriac-network-library-fixture-v1';
export const TARGET='155c7abb-b471-4a74-b1e9-5d9b80135c07';
export const QUIET=SERVICE+'-restore-v4-quiet';
export const MIGRATION=SERVICE+'-restore-v4-seed';
const ck=v=>{if(!v)throw Error('Restore deployment guard refused');};
const hexKey=v=>typeof v==='string'&&/^[a-f0-9]{182}$/.test(v);
const digest=v=>typeof v==='string'&&v.startsWith('europe-west1-docker.pkg.dev/'+PROJECT+'/')&&/@sha256:[a-f0-9]{64}$/.test(v);
export function assertTraffic(s,expected){
  ck([BASELINE,QUIET,MIGRATION].includes(expected)&&s.metadata?.name===SERVICE);
  for(const traffic of [s.spec?.traffic,s.status?.traffic]){
    ck(Array.isArray(traffic)&&traffic.length>=1&&traffic.every(t=>!t.tag&&Number.isInteger(t.percent??0)&&
      (t.percent??0)>=0&&(t.percent??0)<=100&&!t.latestRevision));
    const live=traffic.filter(t=>(t.percent??0)>0);
    ck(live.length===1&&live[0].revisionName===expected&&live[0].percent===100);
  }
}
function envOf(r){
  const env=r.spec?.containers?.[0]?.env;
  ck(Array.isArray(env)&&env.every(x=>Object.keys(x).length===2&&typeof x.name==='string'&&typeof x.value==='string'));
  const e=Object.fromEntries(env.map(x=>[x.name,x.value]));ck(Object.keys(e).length===env.length);return e;
}
function secretMount(r,required){
  const v=r.spec?.volumes??[],m=r.spec?.containers?.[0]?.volumeMounts??[];
  ck(Array.isArray(v)&&Array.isArray(m));
  if(!required){ck(v.length===0&&m.length===0);return;}
  ck(v.length===1&&m.length===1&&v[0].name===m[0].name&&m[0].mountPath==='/run/secrets/network-fixture'&&
    v[0].secret?.secretName===SECRET&&v[0].secret.items?.length===1&&
    String(v[0].secret.items[0].key)==='2'&&v[0].secret.items[0].path==='config.json');
}
function revisionDigest(r){
  const c=r.spec?.containers?.[0],d=r.status?.imageDigest??r.status?.containerStatuses?.[0]?.imageDigest??c?.image;
  ck(digest(d));return d;
}
export function baselineKey(r){
  checkBaseline(r);secretMount(r,true);
  ck(Number(r.spec?.timeoutSeconds)===240);
  const key=envOf(r).NETWORK_INSTALLATION_SPKI;ck(hexKey(key));return key;
}
export function revised(r,phase,originalKey,expectedImage){
  const name=phase==='QUIESCE'?QUIET:phase==='MIGRATION'?MIGRATION:null;
  ck(name&&r.metadata?.name===name&&r.metadata?.labels?.['serving.knative.dev/service']===SERVICE&&
    r.status?.conditions?.some(c=>c.type==='Ready'&&c.status==='True')&&r.spec?.containers?.length===1&&
    r.spec?.serviceAccountName===RUNTIME&&Number(r.spec?.timeoutSeconds)===240&&
    Number(r.spec?.containerConcurrency)===2&&Number(r.metadata?.annotations?.['autoscaling.knative.dev/maxScale'])===1);
  const e=envOf(r),c=r.spec.containers[0];
  ck(c.ports?.length===1&&c.ports[0].containerPort===8080&&!(c.command?.length)&&!(c.args?.length));
  ck(e.RESTORE_TEST_PHASE===phase&&validTarget(TARGET));
  if(phase==='QUIESCE'){ck(Object.keys(e).length===1);secretMount(r,false);}
  else {
    ck(Object.keys(e).length===4&&e.RESTORE_TARGET_DB===TARGET&&hexKey(originalKey)&&
      e.RESTORE_ORIGINAL_SPKI===originalKey&&e.RESTORE_LEGACY_QUIESCED==='OPERATOR_VERIFIED_OLD_PRIMARY_QUIESCED');
    secretMount(r,true);
  }
  const d=revisionDigest(r);if(expectedImage!==undefined)ck(d===expectedImage);
  return d;
}
if(process.argv[1]&&import.meta.url===pathToFileURL(process.argv[1]).href){
  try{
    const [mode,file,arg,image]=process.argv.slice(2),r=JSON.parse(readFileSync(file,'utf8'));
    if(mode==='traffic')assertTraffic(r,arg);
    else if(mode==='baseline')console.log(baselineKey(r));
    else if(mode==='quiet')console.log(revised(r,'QUIESCE',undefined,arg));
    else if(mode==='migration')console.log(revised(r,'MIGRATION',arg,image));
    else throw Error('Unknown command');
  }catch{console.error('RESTORE DEPLOYMENT GUARD REFUSED');process.exitCode=1;}
}
