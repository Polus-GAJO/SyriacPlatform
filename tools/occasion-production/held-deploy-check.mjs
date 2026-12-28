// Nonsecret deployment guards. No IAM writes in this module.
import {readFileSync} from 'node:fs';
import {production as p,publicPinText,heldHealth} from './deployment-identity.mjs';
import {checkAuthorityMetadata,checkAuthorityVersions} from './authority-identity.mjs';
const builder='serviceAccount:syriac-occasion-builder@'+p.project+'.iam.gserviceaccount.com';
const runtime='serviceAccount:'+p.runtimeEmail;
const play=['syriac-occasion-play-read','syriac-occasion-play-ack'].map(x=>'serviceAccount:'+x+'@'+p.project+'.iam.gserviceaccount.com');
function refuse(){throw Error('Deployment identity refused.');}
export function policyState(value,kind){
  const rows=value?.bindings??[];
  if(!Array.isArray(rows)||rows.some(r=>typeof r.role!=='string'||!Array.isArray(r.members)))refuse();
  let has=false;
  for(const r of rows){
    if(r.members.some(m=>m==='allUsers'||m==='allAuthenticatedUsers'))refuse();
    for(const member of r.members){
      if(kind==='project'&&[builder,runtime,...play].includes(member)){
        if(member!==builder||r.role!=='roles/run.builder'||r.condition||has)refuse();
        has=true;
      }
      if(kind==='secret'){
        if(member!==runtime||r.role!=='roles/secretmanager.secretAccessor'||r.condition||has)refuse();
        has=true;
      }
    }
  }
  return has?'PRESENT':'ABSENT';
}
export function validateService(value,{phaseValue=p.phase,additionalMount=null}={}){
  const spec=value?.spec,template=spec?.template?.spec,containers=template?.containers,c=containers?.[0];
  const env=c?.env??[],volumes=template?.volumes??[];
  const mount=c?.volumeMounts??[];
  const phase=env.filter(v=>v.name==='PRODUCTION_PHASE');
  const authorityMount=mount.filter(v=>v.mountPath==='/run/secrets/occasion-authority');
  const authorityVolume=volumes.filter(v=>v.name===authorityMount[0]?.name);
  if(value?.metadata?.name!==p.service||template?.serviceAccountName!==p.runtimeEmail||
    containers?.length!==1||phase.length!==1||phase[0].value!==phaseValue||
    authorityMount.length!==1||authorityVolume.length!==1||authorityVolume[0]?.secret?.secretName!==p.secret||
    authorityVolume[0]?.secret?.items?.length!==1||
    authorityVolume[0].secret.items[0].key!=='1'||authorityVolume[0].secret.items[0].path!=='config.json'||
    value.metadata?.annotations?.['run.googleapis.com/invoker-iam-disabled']==='true'||
    !value.status?.latestReadyRevisionName||!value.status?.latestCreatedRevisionName||
    value.status.latestReadyRevisionName!==value.status.latestCreatedRevisionName||
    value.status?.traffic?.length!==1||value.status.traffic[0].percent!==100||
    value.status.traffic[0].revisionName!==value.status.latestReadyRevisionName)refuse();
  if(additionalMount){
    const extra=mount.filter(v=>v.mountPath===additionalMount.path);
    const vols=volumes.filter(v=>v.name===extra[0]?.name);
    if(env.length!==1||mount.length!==2||extra.length!==1||vols.length!==1||
      extra[0].name===authorityMount[0].name||vols[0]?.secret?.secretName!==additionalMount.secret||
      vols[0].secret.items?.length!==1||vols[0].secret.items[0].key!=='1'||
      vols[0].secret.items[0].path!=='config.json')refuse();
  }
  const url=value.status.url;
  if(typeof url!=='string'||!/^https:\/\/syriac-occasion-production-(?:[a-z0-9]+-ew\.a|879756913301\.europe-west1)\.run\.app$/.test(url))refuse();
  return url;
}
if(process.argv[1]?.endsWith('held-deploy-check.mjs')){
  try{
    const mode=process.argv[2];
    if(mode==='pin'){
      if(readFileSync(0,'utf8').trim()!==publicPinText)refuse();
    }else{
      const value=JSON.parse(readFileSync(0,'utf8'));
      if(mode==='project-policy'||mode==='secret-policy')console.log(policyState(value,mode.replace('-policy','')));
      else if(mode==='metadata')checkAuthorityMetadata(value,p.projectNumber);
      else if(mode==='versions')checkAuthorityVersions(value,p.projectNumber);
      else if(mode==='service')console.log(validateService(value));
      else if(mode==='health'){
        if(Object.keys(value).length!==Object.keys(heldHealth).length||!Object.entries(heldHealth).every(([k,v])=>value[k]===v))refuse();
      }else refuse();
    }
  }catch{console.error('STOP: held deployment check refused.');process.exitCode=1;}
}
