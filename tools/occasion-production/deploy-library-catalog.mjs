// One explicitly approved metadata publication. The original private Cloud
// Run authority, R2 objects, D1 gate/Worker, Play and secret versions are untouched.
// All gcloud stdout/stderr containing credentials or provider details stays local.
import {spawnSync} from 'node:child_process';
import {readFileSync,writeFileSync,mkdirSync,mkdtempSync,copyFileSync,rmSync,rmdirSync,existsSync} from 'node:fs';
import {join,resolve} from 'node:path';
import {homedir,tmpdir} from 'node:os';
import {fileURLToPath} from 'node:url';
import {createInterface} from 'node:readline/promises';
import {production as p} from './deployment-identity.mjs';
import {readVerifiedRuntimeConfig,secretName} from './runtime-config.mjs';
import {prepareLibraryCatalog} from './prepare-library-catalog.mjs';
import {readFirstEnvelope,digest} from './publication-envelope.mjs';
import {publication} from './staged-wire.mjs';
import {CATALOG_HISTORY_PATH,CATALOG_HISTORY_TYPE,encodeCatalogHistory} from '../../services/occasion-commerce/production-catalog-delivery.mjs';
import {service,revision,account,origin} from './library-catalog-release.mjs';
import {stagedService} from './staged-deploy-check.mjs';
import {privatePolicy} from './closed-deploy-check.mjs';
const check=(v,m)=>{if(!v)throw Error(m??'Catalog deployment refused.');};
const builder='syriac-occasion-builder@'+p.project+'.iam.gserviceaccount.com';
const gcloud=(args)=>{const r=spawnSync('gcloud',[...args,'--project='+p.project,'--quiet'],
  {encoding:'utf8',maxBuffer:4*1024*1024});
  check(!r.error&&r.status===0,'Cloud command refused.');return r.stdout;};
const json=args=>JSON.parse(gcloud([...args,'--format=json']));
const runArgs=['--region='+p.region];
const describe=name=>json(['run','services','describe',name,...runArgs]);
const policy=name=>json(['run','services','get-iam-policy',name,...runArgs]);
const listServices=()=>json(['run','services','list',...runArgs]);
const listAccounts=()=>json(['iam','service-accounts','list']);
const secretPolicy=name=>json(['secrets','get-iam-policy',name]);
const proj=()=>json(['projects','get-iam-policy',p.project]);
const noGrant=(v)=>{check(Array.isArray(v?.bindings??[]));check((v.bindings??[]).every(row=>Array.isArray(row.members)&&
  !row.members.includes('serviceAccount:'+account)&&!row.members.includes('allUsers')&&!row.members.includes('allAuthenticatedUsers')));};
export function validateCatalogService(v,{publicAccess=false}={}){
  const t=v?.spec?.template,c=t?.spec?.containers?.[0],a=v?.metadata?.annotations??{};
  check(v?.metadata?.name===service&&t.spec?.serviceAccountName===account&&t.spec.containers.length===1&&
    (c.env??[]).length===0&&(c.volumeMounts??[]).length===0&&(t.spec.volumes??[]).length===0&&
    Number(t.spec.timeoutSeconds)===30&&Number(t.spec.containerConcurrency)===4&&
    t.metadata?.annotations?.['autoscaling.knative.dev/maxScale']==='1'&&
    v.status?.latestReadyRevisionName===revision&&v.status?.latestCreatedRevisionName===revision&&
    v.status?.traffic?.length===1&&v.status.traffic[0].revisionName===revision&&v.status.traffic[0].percent===100&&
    (a['run.googleapis.com/invoker-iam-disabled']==='true')===publicAccess&&
    (v.status.url===origin||new RegExp('^https://'+service+'-[a-z0-9]+-ew\\.a\\.run\\.app$').test(v.status.url??'')),
    'Catalog service configuration refused.');
  return origin;
}
export function catalogStageFiles(){
  return ['tools/occasion-production/library-catalog-release.mjs','tools/occasion-production/library-catalog-host.mjs',
    'tools/occasion-production/publication-envelope.mjs','tools/occasion-production/staged-wire.mjs',
    'tools/occasion-production/deployment-identity.mjs','tools/occasion-production/closed-wire.mjs',
    'tools/occasion-production/held-wire.mjs','tools/occasion-production/rpc-contract.mjs','tools/occasion-production/rpc-vocabulary.mjs',
    'services/occasion-commerce/production-catalog-review.mjs','services/occasion-commerce/production-catalog-delivery.mjs',
    'services/occasion-commerce/scope.mjs','services/occasion-commerce/production-publisher-pin.json'];
}
export async function verifyCatalogResponse({envelopeBytes,fetchImpl=globalThis.fetch,token}={}){
  const {envelope}=readFirstEnvelope(envelopeBytes,publication.payloadSha,publication.envelopeSha);
  const expected=encodeCatalogHistory([envelope]);
  const headers={Accept:CATALOG_HISTORY_TYPE,'Accept-Encoding':'identity',...(token?{Authorization:'Bearer '+token}:{})};
  const r=await fetchImpl(origin+CATALOG_HISTORY_PATH,{method:'GET',headers,redirect:'error',signal:AbortSignal.timeout(30000)});
  check(r.status===200&&r.headers.get('content-type')===CATALOG_HISTORY_TYPE&&
    r.headers.get('cache-control')==='no-store'&&r.headers.get('content-length')===String(expected.length)&&!r.headers.has('content-range')&&
    (!r.headers.has('content-encoding')||r.headers.get('content-encoding')==='identity'),'Catalog response refused.');
  const chunks=[];let size=0;
  for await(const c of r.body){size+=c.length;check(size<=expected.length,'Catalog byte count refused.');chunks.push(Buffer.from(c));}
  check(Buffer.concat(chunks).equals(expected),'Catalog history bytes changed.');
  for(const path of ['/v1/installation/challenge','/v1/free-download/challenge','/v1/purchase/challenge','/v1/restore','/health']){
    const refused=await fetchImpl(origin+path,{method:'GET',headers,redirect:'error',signal:AbortSignal.timeout(15000)});
    await refused.body?.cancel();check(refused.status===404,'Unexpected catalog route.');
  }
  return {bytes:size,sha256:digest(expected)};
}
function privateBaseline(){
  const v=describe(p.service);check(stagedService(v));privatePolicy(policy(p.service));
  return {url:v.status.url,revision:v.status.latestReadyRevisionName};
}
// Reconstruct the exact canonical signed envelope from the public SOC1
// response, verify both pinned digests and signature, and check the receipt.
// No private runtime config, R2, Play, IAM write or service update.
export function catalogEnvelopeFromHistory(wire){
  check(Buffer.isBuffer(wire)&&wire.length>=20&&wire.length<=2*1024*1024+1024,
    'Catalog history size refused.');
  check(wire.readUInt32BE(0)===0x534f4331&&wire.readUInt32BE(4)===1,'Catalog history frame refused.');
  let offset=8;
  const take=(max)=>{
    check(offset+4<=wire.length,'Truncated catalog field.');
    const n=wire.readUInt32BE(offset);offset+=4;
    check(n>0&&n<=max&&offset+n<=wire.length,'Catalog field refused.');
    const value=wire.subarray(offset,offset+n);offset+=n;return value;
  };
  const keyId=take(64).toString('utf8'),payload=take(2*1024*1024),signature=take(80);
  check(offset===wire.length,'Trailing catalog history data.');
  const bytes=Buffer.from(JSON.stringify({keyId,payloadHex:payload.toString('hex'),signatureHex:signature.toString('hex')})+'\n');
  const {envelope}=readFirstEnvelope(bytes,publication.payloadSha,publication.envelopeSha);
  check(encodeCatalogHistory([envelope]).equals(wire),'Catalog history framing differs.');
  return bytes;
}
export async function verifyPublishedCatalog({receipt,fetchImpl=globalThis.fetch}){
  check(receipt&&Object.keys(receipt).sort().join(',')==='bytes,origin,revision,sha256'&&
    receipt.origin===origin&&receipt.revision===revision&&Number.isSafeInteger(receipt.bytes)&&
    receipt.bytes>=20&&receipt.bytes<=2*1024*1024+1024&&/^[a-f0-9]{64}$/.test(receipt.sha256),
    'Catalog receipt refused.');
  const r=await fetchImpl(origin+CATALOG_HISTORY_PATH,{method:'GET',
    headers:{Accept:CATALOG_HISTORY_TYPE,'Accept-Encoding':'identity'},
    redirect:'error',signal:AbortSignal.timeout(30000)});
  check(r.status===200&&r.headers.get('content-length')===String(receipt.bytes)&&
    r.headers.get('content-type')===CATALOG_HISTORY_TYPE&&r.headers.get('cache-control')==='no-store'&&
    !r.headers.has('content-range')&&(!r.headers.has('content-encoding')||r.headers.get('content-encoding')==='identity'),
    'Public catalog response refused.');
  let size=0;const chunks=[];
  for await(const c of r.body){size+=c.length;check(size<=receipt.bytes);chunks.push(Buffer.from(c));}
  const wire=Buffer.concat(chunks);
  check(size===receipt.bytes&&digest(wire)===receipt.sha256,'Public catalog receipt digest differs.');
  const envelopeBytes=catalogEnvelopeFromHistory(wire);
  const result=await verifyCatalogResponse({envelopeBytes,fetchImpl});
  check(result.bytes===receipt.bytes&&result.sha256===receipt.sha256,'Public catalog readback differs.');
  return result;
}
async function verifyExisting(){
  const state=join(homedir(),'.syriac-occasion-production-v1');
  const receipt=JSON.parse(readFileSync(join(state,'catalog-metadata-v1'),'utf8'));
  check(readFileSync(join(state,'project-number'),'utf8').trim()===p.projectNumber);
  const project=json(['projects','describe',p.project]);
  check(String(project.projectNumber)===p.projectNumber&&project.projectId===p.project&&project.lifecycleState==='ACTIVE');
  const base=privateBaseline();
  validateCatalogService(describe(service),{publicAccess:true});privatePolicy(policy(service));
  noGrant(proj());noGrant(secretPolicy(secretName));noGrant(secretPolicy(p.secret));
  const keys=json(['iam','service-accounts','keys','list','--iam-account='+account,'--managed-by=user']);
  check(Array.isArray(keys)&&keys.length===0);
  const result=await verifyPublishedCatalog({receipt});
  validateCatalogService(describe(service),{publicAccess:true});privatePolicy(policy(service));
  check(JSON.stringify(privateBaseline())===JSON.stringify(base));
  console.log('CATALOG_URL='+origin);
  console.log('CATALOG_HISTORY_SHA256='+result.sha256+' / BYTES='+result.bytes);
  console.log('MADDONO CATALOG METADATA VERIFIED LIVE / PRIVATE AUTHORITY UNCHANGED / BUSINESS ROUTES REFUSED');
  if(existsSync(join(state,'catalog-metadata-deploy.lock')))console.log('PRIOR DEPLOYMENT LOCK PRESERVED / NO REDEPLOY');
  console.log('READ ONLY / NO CLOUD OR PLAY WRITE');
}
async function operatorConfirm(){
  const r=createInterface({input:process.stdin,output:process.stdout});
  try{return await r.question('Type PUBLISH APPROVED MADDONO CATALOG METADATA to continue: ');}finally{r.close();}
}
async function main(){
  check(process.argv.length===2&&process.stdin.isTTY,'Interactive Cloud Shell required.');
  const root=resolve(fileURLToPath(new URL('../..',import.meta.url)));
  const state=join(homedir(),'.syriac-occasion-production-v1');
  const receipt=join(state,'catalog-metadata-v1'),lock=join(state,'catalog-metadata-deploy.lock');
  check(readFileSync(join(state,'project-number'),'utf8').trim()===p.projectNumber&&
    readFileSync(join(state,'staged-host-deploy-v1'),'utf8').trim()===p.service+'-staged-v1','Staged receipt missing.');
  const project=json(['projects','describe',p.project]);check(String(project.projectNumber)===p.projectNumber&&project.projectId===p.project&&project.lifecycleState==='ACTIVE');
  const base=privateBaseline();
  check(!existsSync(receipt),'Existing receipt: do not redeploy blindly.');
  const services=listServices(),accounts=listAccounts();
  check(Array.isArray(services)&&!services.some(v=>v.metadata?.name===service),'Existing catalog service: inspect before retry.');
  check(Array.isArray(accounts)&&!accounts.some(v=>v.email===account)&&accounts.some(v=>v.email===builder&&v.uniqueId===p.builderSubject),'Service account inventory refused.');
  noGrant(proj());noGrant(secretPolicy(secretName));noGrant(secretPolicy(p.secret));
  console.log('FIRST SIGNED CATALOG METADATA / 370 + 379 / NO ARCHIVE OR BUSINESS ACCESS');
  console.log('Creates one dedicated service account without roles, one bounded Cloud Run service, public metadata only. Cloud build/usage may incur charges.');
  check(await operatorConfirm()==='PUBLISH APPROVED MADDONO CATALOG METADATA','Confirmation refused.');
  mkdirSync(lock,{mode:0o700});
  let stage,published=false;
  try{
    check(JSON.stringify(privateBaseline())===JSON.stringify(base));
    check(!listServices().some(v=>v.metadata?.name===service)&&!listAccounts().some(v=>v.email===account));
    console.log('CATALOG: VERIFYING EXACT SIGNED METADATA');
    const config=readVerifiedRuntimeConfig(join(state,'runtime-config-v1.sha256'));
    const envelopeBytes=await prepareLibraryCatalog({config,catalogPublicationApproved:true});
    stage=mkdtempSync(join(tmpdir(),'maddono-catalog-'));
    mkdirSync(join(stage,'tools/occasion-production'),{recursive:true});
    mkdirSync(join(stage,'services/occasion-commerce'),{recursive:true});
    for(const path of catalogStageFiles())copyFileSync(join(root,path),join(stage,path));
    copyFileSync(join(root,'tools/occasion-production/Dockerfile.catalog'),join(stage,'Dockerfile'));
    writeFileSync(join(stage,'catalog-envelope.json'),envelopeBytes,{mode:0o600,flag:'wx'});
    // Only the exact metadata snapshot and minimal verifier source are uploaded.
    writeFileSync(receipt,'STARTED\n',{mode:0o600,flag:'wx'});
    console.log('CATALOG: CREATING METADATA-ONLY SERVICE IDENTITY');
    gcloud(['iam','service-accounts','create','syriac-occasion-catalog','--display-name=Maddono metadata only']);
    noGrant(proj());noGrant(secretPolicy(secretName));noGrant(secretPolicy(p.secret));
    const keys=json(['iam','service-accounts','keys','list','--iam-account='+account,'--managed-by=user']);
    check(Array.isArray(keys)&&keys.length===0,'Unexpected user-managed key.');
    console.log('CATALOG: DEPLOYING PRIVATE METADATA IMAGE');
    gcloud(['run','deploy',service,...runArgs,'--source='+stage,'--service-account='+account,
      '--build-service-account=projects/'+p.project+'/serviceAccounts/'+builder,
      '--revision-suffix=metadata-v1','--no-allow-unauthenticated','--invoker-iam-check','--ingress=all',
      '--min-instances=0','--max-instances=1','--cpu=1','--memory=512Mi','--concurrency=4','--timeout=30',
      '--port=8080','--execution-environment=gen2']);
    validateCatalogService(describe(service));privatePolicy(policy(service));
    const anonymous=await fetch(origin+CATALOG_HISTORY_PATH,{headers:{Accept:CATALOG_HISTORY_TYPE},redirect:'error',signal:AbortSignal.timeout(30000)});
    await anonymous.body?.cancel();check([401,403].includes(anonymous.status),'Private staging not confirmed.');
    const token=gcloud(['auth','print-identity-token']).trim();
    check(/^[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+$/.test(token));
    console.log('CATALOG: VERIFYING PRIVATE HTTPS AND REFUSED ROUTES');
    const reviewed=await verifyCatalogResponse({envelopeBytes,token});
    check(JSON.stringify(privateBaseline())===JSON.stringify(base));
    // Exactly this metadata service, not the private authority. No allUsers role.
    console.log('CATALOG: ENABLING PUBLIC METADATA ONLY');
    published=true;
    gcloud(['run','services','update',service,...runArgs,'--no-invoker-iam-check']);
    validateCatalogService(describe(service),{publicAccess:true});privatePolicy(policy(service));
    const publicResult=await verifyCatalogResponse({envelopeBytes});
    check(JSON.stringify(publicResult)===JSON.stringify(reviewed)&&JSON.stringify(privateBaseline())===JSON.stringify(base));
    noGrant(proj());noGrant(secretPolicy(secretName));noGrant(secretPolicy(p.secret));
    writeFileSync(receipt,JSON.stringify({origin,revision,...publicResult})+'\n',{mode:0o600});
    console.log('CATALOG_URL='+origin);
    console.log('CATALOG_HISTORY_SHA256='+publicResult.sha256+' / BYTES='+publicResult.bytes);
    console.log('MADDONO CATALOG METADATA LIVE / PRIVATE AUTHORITY UNCHANGED / DOWNLOAD AND COMMERCE CLOSED');
  }catch(error){
    if(published){
      // Fail closed if the public readback was refused; never delete a service or role.
      try{gcloud(['run','services','update',service,...runArgs,'--invoker-iam-check']);console.error('Catalog public access re-disabled.');}
      catch{console.error('STOP: Confirm catalog public access was disabled in Cloud Run.');}
    }
    throw error;
  }finally{
    if(stage)rmSync(stage,{recursive:true,force:true});
    rmdirSync(lock);
  }
}
if(process.argv[1]&&resolve(process.argv[1])===fileURLToPath(import.meta.url)){
  try{if(process.argv.length===3&&process.argv[2]==='--verify-existing')await verifyExisting();else await main();}catch{console.error('STOP: Catalog metadata deployment refused or incomplete. Preserve receipts; do not retry blindly.');process.exitCode=1;}
}
