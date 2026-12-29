// Only nonsecret Cloud Run deployment readback and one explicitly authorized
// temporary tester issuance; never logs an OAuth token, HTTP body or secret.
import {readFileSync} from 'node:fs';
import {pathToFileURL} from 'node:url';
import {SERVICE,ACCOUNT,ORIGIN} from '../../services/occasion-commerce/internal-app-integrity-host.mjs';
const PROJECT_ID='syriacplatform-commerce-prod';
const BUILDER='serviceAccount:syriac-occasion-builder@'+PROJECT_ID+'.iam.gserviceaccount.com';
const READ='serviceAccount:'+ACCOUNT;
const ACK='serviceAccount:syriac-occasion-play-ack@'+PROJECT_ID+'.iam.gserviceaccount.com';
const RUNTIME='serviceAccount:syriac-occasion-runtime@'+PROJECT_ID+'.iam.gserviceaccount.com';
const hex=v=>typeof v==='string'&&/^[a-f0-9]{64}$/.test(v);
function require(ok){if(!ok)throw Error('Deployment check refused');}
function rows(p){require(p&&Array.isArray(p.bindings??[]));const b=p.bindings??[];require(b.every(x=>typeof x.role==='string'&&Array.isArray(x.members)&&x.members.every(m=>typeof m==='string')));return b;}
export function projectPolicy(p){
  let builder=0;
  for(const r of rows(p)){
    require(!r.members.includes('allUsers')&&!r.members.includes('allAuthenticatedUsers'));
    for(const m of r.members){
      if([READ,ACK,RUNTIME].includes(m))require(false);
      if(m===BUILDER){require(r.role==='roles/run.builder'&&!r.condition);builder++;}
    }
  }
  require(builder===1);
}
export function privatePolicy(p){for(const r of rows(p))require(!r.members.includes('allUsers')&&!r.members.includes('allAuthenticatedUsers'));}
export function emptyPolicy(p){require(rows(p).length===0);}
export function privateBaseline(v){
  require(v?.metadata?.name==='syriac-occasion-production'&&typeof v.metadata.uid==='string'&&v.metadata.uid.length>0&&v.metadata.annotations?.['run.googleapis.com/invoker-iam-disabled']!=='true'&&v.spec?.template?.spec?.serviceAccountName===RUNTIME.slice(15)&&v.status?.latestReadyRevisionName&&v.status.latestReadyRevisionName===v.status.latestCreatedRevisionName);
  // Stable identity and revision only; not a display of production configuration.
  return v.metadata.uid+' '+v.status.latestReadyRevisionName;
}
export function owned(v,run,uid){
  require(/^[a-f0-9]{24}$/.test(run)&&typeof v?.metadata?.uid==='string'&&v.metadata.uid.length>0&&v.metadata.name===SERVICE&&v.metadata.labels?.['integrity-run']===run&&(!uid||uid===v.metadata.uid));
  return v.metadata.uid;
}
export function deployed(v,run,hash,expires,mode,uid=''){
  const id=owned(v,run,uid),a=v.metadata.annotations??{},spec=v.spec?.template?.spec,c=spec?.containers?.[0];
  const ta=v.spec?.template?.metadata?.annotations??{};
  require(hex(hash)&&/^[0-9]{13}$/.test(expires)&&['private','public'].includes(mode));
  require(a['run.googleapis.com/ingress']==='all'&&(a['run.googleapis.com/invoker-iam-disabled']==='true')===(mode==='public'));
  require(spec?.serviceAccountName===ACCOUNT&&spec.containers.length===1&&spec.containerConcurrency===1&&String(spec.timeoutSeconds)==='60');
  require(!spec.volumes?.length&&!c.volumeMounts?.length&&!c.command?.length&&!c.args?.length);
  require(c.ports?.length===1&&c.ports[0].containerPort===8080);
  require(c.env?.length===2&&c.env.every(x=>!Object.hasOwn(x,'valueFrom'))&&c.env.some(x=>x.name==='INTERNAL_OPERATOR_SHA256'&&x.value===hash)&&c.env.some(x=>x.name==='INTERNAL_OPERATOR_EXPIRES_AT'&&x.value===expires));
  require(a['run.googleapis.com/maxScale']==='1'&&ta['autoscaling.knative.dev/maxScale']==='1'&&(!ta['autoscaling.knative.dev/minScale']||ta['autoscaling.knative.dev/minScale']==='0'));
  require(v.status?.latestReadyRevisionName===SERVICE+'-'+run&&v.status.latestCreatedRevisionName===v.status.latestReadyRevisionName&&v.status.traffic?.length===1&&v.status.traffic[0].percent===100&&v.status.traffic[0].revisionName===v.status.latestReadyRevisionName);
  require(typeof v.status.url==='string'&&(v.status.url===ORIGIN||/^https:\/\/syriac-occasion-integrity-internal-[a-z0-9]+-ew\.a\.run\.app$/.test(v.status.url)));
  return id;
}
async function limited(res){
  const reader=res.body?.getReader();require(reader);let n=0;const b=[];
  try{for(;;){const {done,value}=await reader.read();if(done)break;n+=value.byteLength;require(n<=8192);b.push(Buffer.from(value));}return JSON.parse(new TextDecoder('utf-8',{fatal:true}).decode(Buffer.concat(b)));}
  finally{try{await reader.cancel();}catch{}reader.releaseLock();}
}
export async function requestSession(secret,fetchImpl=globalThis.fetch,now=Date.now){
  require(hex(secret));
  const request={method:'POST',redirect:'error',signal:AbortSignal.timeout(30000),headers:{'Content-Type':'application/json'},body:'{}'};
  // Exact deterministic URL compiled into V3; anonymous request must reach
  // our own narrow denial, not a different service or Google auth page.
  const denied=await fetchImpl(ORIGIN+'/internal-integrity/session',request);
  const denial=await limited(denied);
  require(denied.status===403&&Object.keys(denial).length===1&&denial.status==='INTERNAL_CHECK_REFUSED');
  const r=await fetchImpl(ORIGIN+'/internal-integrity/session',{...request,signal:AbortSignal.timeout(30000),headers:{...request.headers,Authorization:'Bearer '+secret}});
  if(r.status!==200){try{await r.body?.cancel();}catch{}throw Error('Session issuance HTTP '+r.status);}
  const b=await limited(r);
  require(Object.keys(b).length===3&&b.status==='SESSION_READY'&&hex(b.capability)&&b.capability!==secret&&Number.isSafeInteger(b.expiresAt)&&b.expiresAt>now()&&b.expiresAt<=now()+15*60_000+5000);
  return {capability:b.capability,expiresAt:b.expiresAt};
}
if(process.argv[1]&&pathToFileURL(process.argv[1]).href===import.meta.url){
  try{
    const [mode,...args]=process.argv.slice(2);
    const raw=readFileSync(0,'utf8');
    if(mode==='issue'){
      const result=await requestSession(raw.trim());
      console.log('INTERNAL VERIFICATION CODE (private; enter only on phone):');
      console.log(result.capability);
      console.log('CODE_EXPIRES_AT='+new Date(result.expiresAt).toISOString());
    }else{
      const value=JSON.parse(raw);
      if(mode==='project-policy')projectPolicy(value);
      else if(mode==='private-policy')privatePolicy(value);
      else if(mode==='empty-policy')emptyPolicy(value);
      else if(mode==='private-baseline')console.log(privateBaseline(value));
      else if(mode==='owned')console.log(owned(value,...args));
      else if(mode==='deployed')console.log(deployed(value,...args));
      else require(false);
    }
  }catch(e){const msg=typeof e?.message==='string'&&/^Session issuance HTTP [1-5][0-9]{2}$/.test(e.message)?e.message:'Internal deployment check refused';console.error('STOP: '+msg);process.exitCode=1;}
}
