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
export const RUNTIME_REV=SERVICE+'-restore-v4-runtime';
// Exact sorted set independently observed on the native v4 Integrity diagnostic,
// matching all three public Play app-signing certificate fingerprints.
export const REVIEWED_CERTIFICATES=Object.freeze([
  '61d8fe25144ed9125982c2834295291dfe54d1b05062e2992f5a934a0190a51d',
  '8c69246d1cfe1bc8e1cc8178acacd5488e748db29be8bf7d4fad3d04b33a070f',
  'a6a9fbcbe800595252634044fc892b6de12116862abdf0491abe0b5af7e96e74'
]);
const ck=(v,why='GENERAL')=>{if(!v)throw Error('RESTORE_GUARD_'+why);};
const hexKey=v=>typeof v==='string'&&/^[a-f0-9]{182}$/.test(v);
const digest=v=>typeof v==='string'&&v.startsWith('europe-west1-docker.pkg.dev/'+PROJECT+'/')&&/@sha256:[a-f0-9]{64}$/.test(v);
export function assertTraffic(s,expected){
  ck([BASELINE,QUIET,MIGRATION,RUNTIME_REV].includes(expected)&&s.metadata?.name===SERVICE);
  for(const traffic of [s.spec?.traffic,s.status?.traffic]){
    ck(Array.isArray(traffic)&&traffic.length>=1&&traffic.every(t=>!t.tag&&Number.isInteger(t.percent??0)&&
      (t.percent??0)>=0&&(t.percent??0)<=100&&!t.latestRevision));
    const live=traffic.filter(t=>(t.percent??0)>0);
    ck(live.length===1&&live[0].revisionName===expected&&live[0].percent===100);
  }
}
// No-traffic rollout can leave service-level latestReady pointing to an
// earlier known revision. Explicit revision routing does not use that alias.
// The caller must independently validate the new immutable Ready revision
// (revised(...,'RUNTIME',...)) before invoking this routing guard.
export function assertRuntimeRouting(s,expected){
  ck([QUIET,RUNTIME_REV].includes(expected),'RUNTIME_TRAFFIC_TARGET');
  assertTraffic(s,expected);
  ck(s.status?.latestCreatedRevisionName===RUNTIME_REV,'LATEST_CREATED');
  ck(s.spec?.template?.metadata?.name===RUNTIME_REV,'TEMPLATE_REVISION');
  ck(Number.isSafeInteger(Number(s.metadata?.generation))&&Number(s.metadata.generation)>0&&
    Number(s.status?.observedGeneration)===Number(s.metadata.generation)&&
    s.status?.conditions?.some(c=>c.type==='Ready'&&c.status==='True'),'SERVICE_RECONCILIATION');
  ck([QUIET,MIGRATION,RUNTIME_REV].includes(s.status?.latestReadyRevisionName),'LATEST_READY_UNKNOWN');
}
function envOf(r){
  const env=r.spec?.containers?.[0]?.env;
  ck(Array.isArray(env)&&env.every(x=>Object.keys(x).length===2&&typeof x.name==='string'&&typeof x.value==='string'));
  const e=Object.fromEntries(env.map(x=>[x.name,x.value]));ck(Object.keys(e).length===env.length);return e;
}
function secretMount(r,required){
  const v=r.spec?.volumes??[],m=r.spec?.containers?.[0]?.volumeMounts??[];
  ck(Array.isArray(v)&&Array.isArray(m),'VOLUME_SHAPE');
  if(!required){ck(v.length===0&&m.length===0,'QUIESCENT_VOLUME_REMAINS');return;}
  ck(!r.metadata?.annotations?.['run.googleapis.com/secrets'],'SECRET_ALIAS');
  // Observed immutable baseline has TWO references to the identical secret
  // and version, but exactly one mount. The unmounted reference is harmless
  // here; it must not be carried into the secret-free quiescent revision.
  ck(v.length>=1&&v.length<=2&&m.length===1,'VOLUME_COUNT');
  ck(v.every(x=>typeof x.name==='string'&&x.name.length>0&&
    Object.keys(x).every(k=>k==='name'||k==='secret'))&&new Set(v.map(x=>x.name)).size===v.length,
    'VOLUME_IDENTITY');
  ck(m[0].mountPath==='/run/secrets/network-fixture'&&v.some(x=>x.name===m[0].name),'MOUNT_IDENTITY');
  ck(v.every(x=>x.secret?.secretName===SECRET&&x.secret.optional!==true&&
    x.secret.items?.length===1&&String(x.secret.items[0].key)==='2'&&x.secret.items[0].path==='config.json'),
    'SECRET_REFERENCE');
}
function revisionDigest(r){
  const c=r.spec?.containers?.[0],d=r.status?.imageDigest??r.status?.containerStatuses?.[0]?.imageDigest??c?.image;
  ck(digest(d),'IMAGE_DIGEST');return d;
}
export function baselineKey(r){
  try{checkBaseline(r);}catch{ck(false,'LEGACY_BASELINE');}
  secretMount(r,true);
  ck(Number(r.spec?.timeoutSeconds)===240,'BASELINE_TIMEOUT');
  const key=envOf(r).NETWORK_INSTALLATION_SPKI;ck(hexKey(key));return key;
}
export function revised(r,phase,originalKey,expectedImage){
  const name=phase==='QUIESCE'?QUIET:phase==='MIGRATION'?MIGRATION:phase==='RUNTIME'?RUNTIME_REV:null;
  ck(name&&r.metadata?.name===name&&r.metadata?.labels?.['serving.knative.dev/service']===SERVICE&&
    r.status?.conditions?.some(c=>c.type==='Ready'&&c.status==='True')&&r.spec?.containers?.length===1&&
    r.spec?.serviceAccountName===RUNTIME&&Number(r.spec?.timeoutSeconds)===240&&
    Number(r.spec?.containerConcurrency)===2&&Number(r.metadata?.annotations?.['autoscaling.knative.dev/maxScale'])===1,'REVISION_SHAPE');
  const e=envOf(r),c=r.spec.containers[0];
  ck(c.ports?.length===1&&c.ports[0].containerPort===8080&&!(c.command?.length)&&!(c.args?.length),'CONTAINER_ENTRYPOINT');
  ck(e.RESTORE_TEST_PHASE===phase&&validTarget(TARGET),'PHASE');
  if(phase==='QUIESCE'){ck(Object.keys(e).length===1);secretMount(r,false);}
  else if(phase==='RUNTIME'){
    ck(Object.keys(e).length===3&&e.RESTORE_TARGET_DB===TARGET&&
      e.RESTORE_REVIEWED_CERTIFICATE_SET===JSON.stringify(REVIEWED_CERTIFICATES),'RUNTIME_CERTIFICATES');
    secretMount(r,true);
  }
  else {
    ck(Object.keys(e).length===4&&e.RESTORE_TARGET_DB===TARGET&&hexKey(originalKey)&&
      e.RESTORE_ORIGINAL_SPKI===originalKey&&e.RESTORE_LEGACY_QUIESCED==='OPERATOR_VERIFIED_OLD_PRIMARY_QUIESCED');
    secretMount(r,true);
  }
  const d=revisionDigest(r);if(expectedImage!==undefined)ck(d===expectedImage,'IMAGE_CHANGED');
  return d;
}
if(process.argv[1]&&import.meta.url===pathToFileURL(process.argv[1]).href){
  try{
    const [mode,file,arg,image]=process.argv.slice(2);
    if(mode==='certificates'){
      ck(file===undefined);console.log(JSON.stringify(REVIEWED_CERTIFICATES));
    }else{
    const r=JSON.parse(readFileSync(file,'utf8'));
    if(mode==='traffic')assertTraffic(r,arg);
    else if(mode==='runtime-routing')assertRuntimeRouting(r,arg);
    else if(mode==='baseline')console.log(baselineKey(r));
    else if(mode==='quiet')console.log(revised(r,'QUIESCE',undefined,arg));
    else if(mode==='migration')console.log(revised(r,'MIGRATION',arg,image));
    else if(mode==='runtime')console.log(revised(r,'RUNTIME',undefined,arg));
    else throw Error('Unknown command');
    }
  }catch(e){
    const reason=/^RESTORE_GUARD_[A-Z_]+$/.test(e?.message??'')?e.message:'RESTORE_GUARD_UNCLASSIFIED';
    console.error('RESTORE DEPLOYMENT GUARD REFUSED: '+reason);process.exitCode=1;
  }
}

