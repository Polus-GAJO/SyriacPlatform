// Cloud Shell operator-only, one finite isolated test; never activates a Play
// product, changes production gate/DB/Worker, writes R2, or calls Play APIs.
// First run, or guarded recovery of the exact existing finite lease. Preserve evidence.
import {spawnSync} from 'node:child_process';
import {readFileSync,writeFileSync,mkdirSync,mkdtempSync,copyFileSync,rmSync,rmdirSync,lstatSync,existsSync,renameSync} from 'node:fs';
import {homedir,tmpdir} from 'node:os';
import {join,resolve,dirname,relative} from 'node:path';
import {fileURLToPath} from 'node:url';
import {createInterface} from 'node:readline/promises';
import {randomBytes,randomUUID,generateKeyPairSync} from 'node:crypto';
import {isDeepStrictEqual} from 'node:util';
import {production as p} from './deployment-identity.mjs';
import {verifyProject,verifyPrivate,waitForAccountRead} from './prepare-free-library-identity.mjs';
import {readVerifiedRuntimeConfig,secretName as productionRuntimeSecret} from './runtime-config.mjs';
import {prepareLibraryCatalog} from './prepare-library-catalog.mjs';
import {readFirstEnvelope,digest} from './publication-envelope.mjs';
import {publication} from './staged-wire.mjs';
import {PAID_EMAIL,PAID_SERVICE,PAID_ORIGIN,PAID_TESTER,PAID_CONFIG_PATH,readPaidHostConfig} from './internal-paid-test-host.mjs';
import {buildInternalTestArchiveCapabilities} from '../../services/occasion-commerce/internal-test-archive-delivery.mjs';
import {createInternalTestLedgerSeed,createInternalTestGcsBackend,createInternalTestSnapshotDb,TEST_LEDGER_BUCKET,TEST_LEDGER_OBJECT} from '../../services/occasion-commerce/internal-test-ledger.mjs';
import {exact,boundedText} from './held-wire.mjs';
import {INTERNAL_TEST_SQL} from '../../services/occasion-commerce/internal-test-purchase-authority.mjs';

const check=(v,phase='Precheck')=>{if(!v)throw Error(phase);};
const root=resolve(fileURLToPath(new URL('../..',import.meta.url)));
export const TEST_SECRET='syriac-occasion-paid-test-v1', TEST_REVISION=PAID_SERVICE+'-test-v1';
export const RECOVERY_REVISION=PAID_SERVICE+'-test-v2';
const rolePrefix='projects/'+p.project+'/roles/',member='serviceAccount:'+PAID_EMAIL;
const mintRole='maddonoPaidTestTokenMintV1',ledgerRole='maddonoPaidTestLedgerV1';
const roles=Object.freeze({[mintRole]:['iam.serviceAccounts.getAccessToken'],
  [ledgerRole]:['storage.objects.create','storage.objects.delete','storage.objects.get']});
const providerAccounts=Object.freeze([
  {email:'syriac-occasion-play-read@'+p.project+'.iam.gserviceaccount.com',subject:p.playReadSubject},
  {email:'syriac-occasion-play-ack@'+p.project+'.iam.gserviceaccount.com',subject:p.playAckSubject}]);
const region=['--region='+p.region];
const storage='https://storage.googleapis.com',bucketUrl=storage+'/storage/v1/b/'+TEST_LEDGER_BUCKET;
function gcloud(args,stage,input,diagnosticPath){
  const r=spawnSync('gcloud',[...args,'--project='+p.project,'--quiet','--verbosity=error'],
    {input,encoding:'utf8',maxBuffer:8*1024*1024,timeout:15*60*1000});
  if(diagnosticPath){
    // Only the Cloud Run deployment command is eligible; no secret reads, tokens or private config.
    writeFileSync(diagnosticPath,JSON.stringify({stage,status:r.status,stderr:(r.stderr??'').slice(-65536)})+'\n',{flag:'wx',mode:0o600});
    if(r.error||r.status!==0)console.error('CLOUD RUN DEPLOYMENT DIAGNOSTIC RETAINED LOCALLY');
  }
  if(r.error||r.status!==0){
    const e=Error(stage);
    e.visibilityPending=!r.error&&/NOT_FOUND|does not exist|was not found|not found/i.test(r.stderr??'');
    throw e;
  }return r.stdout;
}
const json=(args,stage)=>JSON.parse(gcloud([...args,'--format=json'],stage));
const services=()=>json(['run','services','list',...region],'Service inventory').map(v=>v.metadata?.name);
const accounts=()=>json(['iam','service-accounts','list'],'Service-account inventory');
const secretNames=()=>json(['secrets','list'],'Secret inventory').map(v=>v.name.split('/').at(-1));
const describe=name=>json(['run','services','describe',name,...region],'Service read');
const runPolicy=name=>json(['run','services','get-iam-policy',name,...region],'Service policy');
const accountPolicy=email=>json(['iam','service-accounts','get-iam-policy',email],'Account policy');
const secretPolicy=name=>json(['secrets','get-iam-policy',name],'Secret policy');
const projectPolicy=()=>json(['projects','get-iam-policy',p.project],'Project policy');
const rows=v=>{check(Array.isArray(v?.bindings??[])&&(v.bindings??[]).every(b=>typeof b.role==='string'&&
  Array.isArray(b.members)&&b.members.every(m=>typeof m==='string')),'IAM policy');return v.bindings??[];};
const noGrant=v=>check(rows(v).every(b=>b.members.every(m=>![member,'allUsers','allAuthenticatedUsers'].includes(m))),'Unexpected public or test IAM grant');
function baseline(){
  verifyProject(json(['projects','describe',p.project],'Project identity'));
  const config=json(['config','list'],'Active operator configuration');
  check(!config.auth?.impersonate_service_account&&!config.auth?.access_token_file&&!config.auth?.credential_file_override&&
    !process.env.CLOUDSDK_AUTH_IMPERSONATE_SERVICE_ACCOUNT&&!process.env.CLOUDSDK_AUTH_ACCESS_TOKEN&&
    !process.env.CLOUDSDK_AUTH_ACCESS_TOKEN_FILE&&!process.env.CLOUDSDK_AUTH_CREDENTIAL_FILE_OVERRIDE,'Impersonated operator refused');
  const enabled=json(['services','list','--enabled'],'Enabled APIs').map(v=>v.config?.name);
  check(['run.googleapis.com','iamcredentials.googleapis.com','storage.googleapis.com','secretmanager.googleapis.com',
    'androidpublisher.googleapis.com','cloudbuild.googleapis.com'].every(n=>enabled.includes(n)),'Required existing APIs');
  const primary=verifyPrivate(describe(p.service),runPolicy(p.service));
  const catalog=describe('syriac-occasion-library-catalog');
  check(catalog.status?.latestReadyRevisionName==='syriac-occasion-library-catalog-metadata-v1'&&
    catalog.metadata?.annotations?.['run.googleapis.com/invoker-iam-disabled']==='true','Catalog identity');
  const policies=[projectPolicy(),secretPolicy(p.secret),secretPolicy(productionRuntimeSecret),runPolicy(p.service)];
  policies.forEach(noGrant);
  check(!services().includes('syriac-occasion-library-free')&&!services().includes('syriac-occasion-integrity-internal'),'Previous test still active');
  return {primary,catalogUid:catalog.metadata.uid,policies:policies.map(v=>v.etag)};
}
function verifyProviders(expectBinding=null){
  for(const a of providerAccounts){
    const v=json(['iam','service-accounts','describe',a.email],'Play account read');
    check(v.email===a.email&&String(v.uniqueId)===a.subject&&v.disabled!==true,'Play account identity');
    const policy=accountPolicy(a.email),bindings=rows(policy);
    if(expectBinding===null)check(bindings.length===0,'Unexpected existing Play account binding');
    else check(policy.version===3&&bindings.length===1&&isDeepStrictEqual(bindings[0],expectBinding),'Play account conditional grant differs');
  }
}
function verifyDedicated(){
  const a=json(['iam','service-accounts','describe',PAID_EMAIL],'Dedicated test account read');
  check(a.email===PAID_EMAIL&&a.projectId===p.project&&a.disabled!==true&&/^[0-9]{21}$/.test(a.uniqueId)&&
    a.displayName==='Maddono isolated paid test','Dedicated identity differs');
  check(rows(accountPolicy(PAID_EMAIL)).length===0&&
    json(['iam','service-accounts','keys','list','--iam-account='+PAID_EMAIL,'--managed-by=user'],'Dedicated key inventory').length===0,'Unexpected key or direct grant');
  return a.uniqueId;
}
const condition=expiry=>({title:'maddono_paid_test_v1',description:'Expires with the isolated test lease.',
  expression:'request.time < timestamp("'+new Date(expiry).toISOString()+'")'});
const binding=(role,expiry)=>({role,members:[member],condition:condition(expiry)});
async function api(url,method='GET',data=null,{missing=false,binary=false}={}){
  const token=gcloud(['auth','print-access-token'],'Operator Google OAuth').trim();
  check(/^[!-~]{20,4096}$/.test(token),'Operator access token');
  const r=await fetch(url,{method,redirect:'error',signal:AbortSignal.timeout(60000),
    headers:{Authorization:'Bearer '+token,...(data!==null?{'Content-Type':binary?'application/octet-stream':'application/json'}:{})},
    ...(data!==null?{body:binary?data:JSON.stringify(data)}:{})});
  if(missing&&r.status===404){await r.body?.cancel();return null;}
  if(r.status!==200){await r.body?.cancel();throw Error('Provider HTTP '+r.status);}
  return JSON.parse(await boundedText(r.body,262144));
}
async function bucketRead(){return api(bucketUrl,'GET',null,{missing:true});}
function verifyBucket(v){
  check(v?.name===TEST_LEDGER_BUCKET&&String(v.projectNumber)===p.projectNumber&&v.location==='EUROPE-WEST1'&&
    v.iamConfiguration?.uniformBucketLevelAccess?.enabled===true&&v.iamConfiguration?.publicAccessPrevention==='enforced'&&
    v.labels?.purpose==='maddono-paid-test'&&v.labels?.environment==='test'&&!v.versioning?.enabled,'Dedicated ledger bucket identity');
}
async function addLedgerBinding(expiry){
  const url=bucketUrl+'/iam',prior=await api(url+'?optionsRequestedPolicyVersion=3');
  noGrant(prior);check(typeof prior.etag==='string','Bucket IAM ETag');
  const grant=binding(rolePrefix+ledgerRole,expiry);
  const result=await api(url,'PUT',{version:3,etag:prior.etag,bindings:[...rows(prior),grant]});
  check(result.version===3&&rows(result).filter(b=>b.members.includes(member)).length===1&&
    rows(result).some(b=>isDeepStrictEqual(b,grant)),'Bucket scoped grant');
}
async function seedBucket(bytes){
  const url=storage+'/upload/storage/v1/b/'+TEST_LEDGER_BUCKET+'/o?uploadType=media&name='+TEST_LEDGER_OBJECT+'&ifGenerationMatch=0';
  const r=await api(url,'POST',bytes,{binary:true});
  check(r.bucket===TEST_LEDGER_BUCKET&&r.name===TEST_LEDGER_OBJECT&&Number(r.size)===bytes.length&&
    /^[1-9][0-9]+$/.test(r.generation),'Ledger seed readback');
  return r.generation;
}
export function stageSource(repo,stage){
  const seen=new Set();
  function add(path){
    if(seen.has(path))return;
    check(/^(tools\/occasion-production|services\/occasion-commerce)\/[a-z0-9-]+\.(mjs|json)$/.test(path),'Source dependency refused');
    const src=join(repo,path),st=lstatSync(src);
    check(st.isFile()&&!st.isSymbolicLink(),'Source file refused');seen.add(path);
    mkdirSync(dirname(join(stage,path)),{recursive:true});copyFileSync(src,join(stage,path));
    if(path.endsWith('.mjs'))for(const m of readFileSync(src,'utf8').matchAll(/\bfrom\s+['"](\.{1,2}\/[^'"]+)['"]/g))
      add(relative(repo,resolve(dirname(src),m[1])).replaceAll('\\','/'));
  }
  add('tools/occasion-production/internal-paid-test-host.mjs');
  add('services/occasion-commerce/production-publisher-pin.json');
  copyFileSync(join(repo,'tools/occasion-production/Dockerfile.paid-test'),join(stage,'Dockerfile'));
  return [...seen];
}
export function paidTemplateMismatches(v,pin,exposed,revision=TEST_REVISION){
  const t=v?.spec?.template,c=t?.spec?.containers?.[0],env=c?.env??[],mount=c?.volumeMounts??[],vol=t?.spec?.volumes??[];
  const mounted=vol.filter(x=>x.name===mount[0]?.name);
  const selected=mounted[0];
  // Cloud Run's update of test-v1 -> test-v2 retained the old unmounted
  // volume definition. Accept only one mount and at most one extra definition
  // of the EXACT same existing secret/version/path, with distinct names.
  // The original revision remains strict; other secret sources are refused.
  const ordinary=vol.length===1&&mounted.length===1;
  const duplicate=revision===RECOVERY_REVISION&&v?.status?.latestCreatedRevisionName===RECOVERY_REVISION&&
    vol.length===2&&mounted.length===1&&new Set(vol.map(x=>x.name)).size===2&&
    vol.every(x=>/^[a-z0-9-]{1,63}$/.test(x.name??'')&&x.name.startsWith(TEST_SECRET+'-')&&
      exact(x,['name','secret'])&&isDeepStrictEqual(x.secret,selected.secret));

  const checks={
    SERVICE:v?.metadata?.name===PAID_SERVICE,
    IDENTITY:t?.spec?.serviceAccountName===PAID_EMAIL,
    CONTAINERS:t?.spec?.containers?.length===1,
    ENV_NAMES:env.length===2,
    APPROVAL:env.some(e=>e.name==='PAID_TEST_APPROVED'&&e.value==='1'),
    CONFIG_PIN:env.some(e=>e.name==='PAID_TEST_CONFIG_SHA256'&&e.value===pin),
    MOUNT:mount.length===1&&mount[0].mountPath===dirname(PAID_CONFIG_PATH),
    VOLUME:ordinary||duplicate,
    SECRET:selected?.secret?.secretName===TEST_SECRET,
    SECRET_VERSION:selected?.secret?.items?.length===1&&selected.secret.items[0].key==='1'&&selected.secret.items[0].path==='config.json',
    TIMEOUT:Number(t?.spec?.timeoutSeconds)===120,
    CONCURRENCY:Number(t?.spec?.containerConcurrency)===1,
    MAX_SCALE:t?.metadata?.annotations?.['autoscaling.knative.dev/maxScale']==='1',
    INGRESS:(v?.metadata?.annotations?.['run.googleapis.com/invoker-iam-disabled']==='true')===exposed
  };
  return Object.entries(checks).filter(([,ok])=>!ok).map(([name])=>name);
}
function validatePaidTemplate(v,pin,exposed,revision=TEST_REVISION){
  const failures=paidTemplateMismatches(v,pin,exposed,revision);
  if(failures.length)console.error('PAID_TEMPLATE_MISMATCH='+failures.join(','));
  check(failures.length===0,'Paid test service configuration');
}
export function validatePaidService(v,pin,exposed,revision=TEST_REVISION){
  validatePaidTemplate(v,pin,exposed,revision);
  check([TEST_REVISION,RECOVERY_REVISION].includes(revision)&&v.status?.latestReadyRevisionName===revision&&
    v.status.latestCreatedRevisionName===revision&&v.status.traffic?.length===1&&
    v.status.traffic[0].revisionName===revision&&v.status.traffic[0].percent===100,'Paid test ready revision');
}
export function validateFailedFirstRevision(v,pin){
  validatePaidTemplate(v,pin,false);
  check(v.status?.latestCreatedRevisionName===TEST_REVISION&&!v.status.latestReadyRevisionName&&
    v.status.conditions?.some(c=>c.type==='Ready'&&c.status==='False'&&c.reason==='HealthCheckContainerError')&&
    (v.status.traffic??[]).every(t=>!t.revisionName||t.revisionName===TEST_REVISION),'Failed first revision differs');
}
async function verifyReady(c,token=null){
  const headers=token?{Authorization:'Bearer '+token}:{};
  const r=await fetch(PAID_ORIGIN+'/internal-ready',{headers,redirect:'error',signal:AbortSignal.timeout(120000)});
  check(r.status===200,'Paid readiness HTTP '+r.status);
  const v=JSON.parse(await boundedText(r.body,2048));
  check(exact(v,['status','versionCode','expiresAtMs','receiptPin','publicConfigSha256'])&&
    v.status==='INTERNAL_PAID_TEST_READY'&&v.versionCode===7&&v.expiresAtMs===c.expiresAtMs&&
    v.receiptPin==='sha256:'+c.receiptPin&&v.publicConfigSha256===c.publicConfigSha256,'Paid readiness pin');
  for(const path of ['/v1/purchase/challenge','/v1/restore/submit','/v1/download/grant','/v1/free-download/grant']){
    const probe=await fetch(PAID_ORIGIN+path,{method:'POST',headers:{...headers,'Content-Type':'application/json'},
      redirect:'error',body:'{}',signal:AbortSignal.timeout(15000)});
    await probe.body?.cancel();check(probe.status===404,'Unexpected production route');
  }
  // Invalid input has no signed tester proof and must not mint a purchase challenge.
  const bad=await fetch(PAID_ORIGIN+'/internal-test/v1/checkout-ready/challenge',{method:'POST',headers:{...headers,
    'Content-Type':'application/json'},body:'{}',redirect:'error',signal:AbortSignal.timeout(15000)});
  await bad.body?.cancel();check(bad.status===403,'Unsigned test request not refused');
}
function deployPrivate(stage,c,work,revision=TEST_REVISION){
  check([TEST_REVISION,RECOVERY_REVISION].includes(revision),'Unapproved deployment revision');
  try{gcloud(['run','deploy',PAID_SERVICE,...region,'--source='+stage,'--service-account='+PAID_EMAIL,
      '--build-service-account=projects/'+p.project+'/serviceAccounts/syriac-occasion-builder@'+p.project+'.iam.gserviceaccount.com',
      '--revision-suffix='+revision.slice(PAID_SERVICE.length+1),'--no-allow-unauthenticated','--invoker-iam-check','--ingress=all','--min-instances=0',
      '--max-instances=1','--concurrency=1','--cpu=1','--memory=512Mi','--timeout=120','--port=8080','--execution-environment=gen2',
      '--set-env-vars=PAID_TEST_APPROVED=1,PAID_TEST_CONFIG_SHA256='+c.runPin,
      '--set-secrets='+PAID_CONFIG_PATH+'='+TEST_SECRET+':1'],'Private test deployment',undefined,join(work,'cloud-run-deploy-'+randomUUID()+'.json'));
  }catch(e){
    try{
      const filter='resource.type="cloud_run_revision" AND resource.labels.service_name="'+PAID_SERVICE+'" AND resource.labels.revision_name="'+revision+'"';
      const events=json(['logging','read',filter,'--limit=50','--order=asc'],'Startup diagnostic read');
      const markers=events.map(v=>v.textPayload).filter(v=>typeof v==='string'&&/^MADDONO (?:PAID STARTUP PHASE=|INTERNAL PAID TEST STARTUP REFUSED AT )(?:CONFIG_FILES|CONFIG|CATALOG|ARCHIVE_READBACK|RUNTIME_IDENTITY|PLAY_READ_CREDENTIAL|PLAY_ACK_CREDENTIAL|LEDGER_BOOTSTRAP|HTTP_BOUNDARY)\s*$/.test(v));
      for(const marker of markers)console.log(marker.trim());
    }catch{console.error('STARTUP DIAGNOSTIC NOT AVAILABLE YET');}
    throw e;
  }
}
async function finishPrivate({work,receipt,c,before,save}){
  let exposed=false;
  try{
    console.log('PAID TEST: VERIFYING RETAINED PRIVATE SERVICE');
    const service=describe(PAID_SERVICE);validatePaidService(service,c.runPin,false,receipt.revision??TEST_REVISION);noGrant(runPolicy(PAID_SERVICE));
    check(!receipt.serviceUid||receipt.serviceUid===service.metadata.uid,'Paid service identity differs');
    receipt.serviceUid=service.metadata.uid;save();
    const anonymous=await fetch(PAID_ORIGIN+'/internal-ready',{redirect:'error',signal:AbortSignal.timeout(15000)});
    await anonymous.body?.cancel();check([401,403].includes(anonymous.status),'Private ingress not confirmed');
    console.log('PAID TEST: AUTHENTICATED PRIVATE READINESS');
    await verifyReady(c,gcloud(['auth','print-identity-token'],'Operator identity token').trim());
    check(isDeepStrictEqual(before,baseline()),'Protected baseline changed');
    // The only public app routes still require signed requests and exact
    // lease/tester/kind/receipt. No production routes are present.
    check(!existsSync(join(work,'maddono-internal-paid.properties')),'Prior public config; preserve it');
    console.log('PAID TEST: ENABLING TEST-ONLY INGRESS');
    exposed=true;
    gcloud(['run','services','update',PAID_SERVICE,...region,'--no-invoker-iam-check'],'Test ingress activation');
    validatePaidService(describe(PAID_SERVICE),c.runPin,true,receipt.revision??TEST_REVISION);noGrant(runPolicy(PAID_SERVICE));
    await verifyReady(c);
    check(isDeepStrictEqual(before,baseline()),'Protected baseline changed');
    verifyProviders(binding(rolePrefix+mintRole,c.expiresAtMs));
    writeFileSync(join(work,'maddono-internal-paid.properties'),c.publicConfig,{flag:'wx',mode:0o600});
    receipt.status='READY';save();
    console.log('PUBLIC_CONFIG_SHA256='+c.publicConfigSha256);
    console.log('EXPIRES_AT='+new Date(c.expiresAtMs).toISOString());
    console.log('MADDONO V7 INTERNAL PAID HOST READY / ONLY 379 / ONE TESTER / NO PLAY PURCHASE OR PRODUCT ACTIVATION');
    console.log('Only download maddono-internal-paid.properties from the isolated receipt directory. Never export the secret.');
    return true;
  }catch(e){
    if(exposed)try{gcloud(['run','services','update',PAID_SERVICE,...region,'--invoker-iam-check'],'Reclose test ingress');}
    catch{console.error('STOP: Verify test ingress is disabled in Cloud Run.');}
    throw e;
  }
}

async function closeIngress(state){
  const work=join(state,'internal-paid-test-v1');
  const path=join(work,'receipt.json');
  const prior=JSON.parse(readFileSync(path,'utf8'));
  check(['READY','DEPLOYING'].includes(prior.status)&&
    prior.tester===PAID_TESTER&&/^[0-9a-f]{64}$/.test(prior.runPin)&&typeof prior.serviceUid==='string',
    'Missing exact paid service receipt');
  const before=baseline();
  const service=describe(PAID_SERVICE);
  check(service.metadata?.uid===prior.serviceUid,'Paid service identity differs');
  validatePaidService(service,prior.runPin,service.metadata?.annotations?.['run.googleapis.com/invoker-iam-disabled']==='true',prior.revision??TEST_REVISION);
  noGrant(runPolicy(PAID_SERVICE));
  const rl=createInterface({input:process.stdin,output:process.stdout});
  try{check(await rl.question('Type CLOSE MADDONO INTERNAL PAID TEST to continue: ')==='CLOSE MADDONO INTERNAL PAID TEST','Cancelled');}
  finally{rl.close();}
  check(describe(PAID_SERVICE).metadata?.uid===prior.serviceUid,'Paid service changed');
  gcloud(['run','services','update',PAID_SERVICE,...region,'--invoker-iam-check'],'Close paid test ingress');
  const closed=describe(PAID_SERVICE);
  check(closed.metadata?.uid===prior.serviceUid,'Paid service identity differs');
  validatePaidService(closed,prior.runPin,false,prior.revision??TEST_REVISION);noGrant(runPolicy(PAID_SERVICE));
  const r=await fetch(PAID_ORIGIN+'/internal-ready',{redirect:'error',signal:AbortSignal.timeout(15000)});
  await r.body?.cancel();check([401,403].includes(r.status),'Anonymous ingress not confirmed closed');
  check(isDeepStrictEqual(before,baseline()),'Protected baseline changed');
  const tmp=join(work,'receipt-'+randomUUID()+'.tmp');
  writeFileSync(tmp,JSON.stringify({...prior,status:'CLOSED',closedAtMs:Date.now()})+'\n',{mode:0o600,flag:'wx'});
  renameSync(tmp,path);
  console.log('MADDONO INTERNAL PAID INGRESS CLOSED / CONDITIONAL GRANTS EXPIRE AT '+new Date(prior.expiresAtMs).toISOString());
  console.log('TEST LEDGER AND EVIDENCE RETAINED / PRIMARY AUTHORITY UNCHANGED');
}

const hex64=v=>typeof v==='string'&&/^[0-9a-f]{64}$/.test(v);
export function validateResumeReceipt(receipt,c,now=Date.now()){
  check(receipt?.status==='DEPLOYING'&&receipt.tester===PAID_TESTER&&
    /^[0-9]{21}$/.test(receipt.subject??'')&&/^[1-9][0-9]{0,29}$/.test(receipt.seedGeneration??'')&&
    Number.isSafeInteger(receipt.expiresAtMs)&&receipt.expiresAtMs-now>=3600000&&receipt.expiresAtMs-now<=86400000&&
    hex64(receipt.runPin)&&hex64(receipt.receiptPin)&&hex64(receipt.publicConfigSha256)&&
    receipt.databaseId===c.databaseId&&receipt.expiresAtMs===c.expiresAtMs&&receipt.runPin===c.runPin&&
    receipt.receiptPin===c.receiptPin&&receipt.publicConfigSha256===c.publicConfigSha256&&
    receipt.protected&&(!Object.hasOwn(receipt,'revision')||receipt.revision===RECOVERY_REVISION)&&(!Object.hasOwn(receipt,'serviceUid')||typeof receipt.serviceUid==='string'&&receipt.serviceUid.length>0),
    'Retained paid deployment receipt or lease differs');
}
function verifyRetainedRoles(){
  for(const [role,permissions] of Object.entries(roles)){
    const v=json(['iam','roles','describe',role],'Retained role readback');
    check(v.name===rolePrefix+role&&v.stage==='GA'&&!v.deleted&&
      isDeepStrictEqual([...v.includedPermissions].sort(),[...permissions].sort()),'Retained role permissions differ');
  }
}
function verifyRetainedSecret(receipt){
  const v=json(['secrets','describe',TEST_SECRET],'Retained secret identity');
  check([p.project,p.projectNumber].some(x=>v.name==='projects/'+x+'/secrets/'+TEST_SECRET)&&
    v.labels?.environment==='test'&&v.labels?.purpose==='maddono-paid-test'&&
    v.replication?.userManaged?.replicas?.length===1&&v.replication.userManaged.replicas[0].location===p.region,'Retained secret identity differs');
  const versions=json(['secrets','versions','list',TEST_SECRET],'Retained secret versions');
  check(versions.length===1&&versions[0].state==='ENABLED'&&versions[0].name.endsWith('/secrets/'+TEST_SECRET+'/versions/1'),'Retained secret version differs');
  const raw=gcloud(['secrets','versions','access','1','--secret='+TEST_SECRET],'Retained secret readback');
  const c=readPaidHostConfig(JSON.stringify(JSON.parse(raw))+'\n');
  validateResumeReceipt(receipt,c);
  return c;
}
function secretGrantState(expiry){
  const policy=secretPolicy(TEST_SECRET),grants=rows(policy);
  if(grants.length===0)return 'MISSING';
  check(policy.version===3&&grants.length===1&&isDeepStrictEqual(grants[0],binding('roles/secretmanager.secretAccessor',expiry)),'Retained secret scope differs');
  return 'EXACT';
}
async function verifyRetainedBucket(receipt,absent){
  verifyBucket(await bucketRead());
  const v=await api(bucketUrl+'/iam?optionsRequestedPolicyVersion=3');
  const grants=rows(v);
  check(v.version===3&&grants.every(b=>b.members.every(m=>m!=='allUsers'&&m!=='allAuthenticatedUsers'))&&
    grants.filter(b=>b.members.includes(member)).length===1&&
    grants.some(b=>isDeepStrictEqual(b,binding(rolePrefix+ledgerRole,receipt.expiresAtMs))),'Retained ledger grant differs');
  const backend=createInternalTestGcsBackend({getAccessToken:async()=>gcloud(['auth','print-access-token'],'Operator Google OAuth').trim()});
  const snapshot=await backend.read();
  if(absent)check(snapshot.generation===receipt.seedGeneration,'Ledger changed without service; inspect');
  const db=createInternalTestSnapshotDb({databaseId:receipt.databaseId,runPin:receipt.runPin,
    read:async()=>snapshot,replace:async()=>{throw Error('Unexpected ledger write');}});
  const checks=await db.batch([db.prepare(INTERNAL_TEST_SQL.pinRead).bind(),db.prepare(INTERNAL_TEST_SQL.decisionRead).bind()]);
  check(checks[1].results.length===0&&(!absent||checks[0].results.length===0),'Prior test ledger decision or initialization; inspect');
}
function existingPrivateService(receipt){
  if(!services().includes(PAID_SERVICE)){
    check(!receipt.serviceUid,'Retained service missing');return null;
  }
  const service=describe(PAID_SERVICE);
  noGrant(runPolicy(PAID_SERVICE));
  check(service.metadata?.annotations?.['run.googleapis.com/invoker-iam-disabled']!=='true','Existing service ingress not private; inspect');
  if(!service.status?.latestReadyRevisionName||service.status.latestReadyRevisionName!==service.status.latestCreatedRevisionName){
    const reason=service.status?.conditions?.find(c=>c.type==='Ready')?.reason;
    console.log('CLOUD_RUN_NOT_READY_REASON='+(/^[A-Za-z0-9_-]{1,100}$/.test(reason??'')?reason:'UNKNOWN'));
    // Only the operator-observed original container failure may be replaced.
    check(!receipt.revision,'Recovery revision not ready; inspect logs');
    validateFailedFirstRevision(service,receipt.runPin);
    check(typeof service.metadata.uid==='string'&&service.metadata.uid.length>0&&(!receipt.serviceUid||receipt.serviceUid===service.metadata.uid),'Failed service identity differs');
    return {metadata:service.metadata,failed:true};
  }
  validatePaidService(service,receipt.runPin,false,receipt.revision??TEST_REVISION);
  check(!receipt.serviceUid||receipt.serviceUid===service.metadata.uid,'Retained service identity differs');
  return service;
}
async function resumeDeployment(state){
  const work=join(state,'internal-paid-test-v1'),path=join(work,'receipt.json');
  const dir=lstatSync(work),st=lstatSync(path);
  check(dir.isDirectory()&&!dir.isSymbolicLink()&&dir.uid===process.getuid()&&(dir.mode&0o077)===0&&
    st.isFile()&&!st.isSymbolicLink()&&st.nlink===1&&st.uid===process.getuid()&&(st.mode&0o077)===0&&st.size<32768,'Protected paid deployment receipt');
  check(!existsSync(join(work,'maddono-internal-paid.properties')),'Prior public config; preserve it');
  const receipt=JSON.parse(readFileSync(path,'utf8'));
  const c=verifyRetainedSecret(receipt);
  const before=baseline();
  const checkExisting=async(initialRead=false)=>{
    check(isDeepStrictEqual(receipt.protected,before)&&(initialRead||isDeepStrictEqual(before,baseline())),'Protected baseline changed');
    const service=existingPrivateService(receipt);
    console.log('PAID TEST: VERIFYING RETAINED IDENTITY AND IAM');
    check(verifyDedicated()===receipt.subject,'Retained identity differs');
    verifyRetainedRoles();verifyProviders(binding(rolePrefix+mintRole,receipt.expiresAtMs));
    console.log('PAID TEST: VERIFYING RETAINED LEDGER');
    await verifyRetainedBucket(receipt,!service);
    console.log('PAID TEST: VERIFYING RETAINED SECRET GRANT');
    const secretGrant=secretGrantState(receipt.expiresAtMs);
    return {uid:service?.metadata.uid??null,failed:service?.failed===true,secretGrant};
  };
  const initial=await checkExisting(true);
  const lock=join(work,'resume.lock');
  // Use a local exclusive recovery lock. An old first-run process must have exited.
  const proc=spawnSync('ps',['-eo','pid=,args='],{encoding:'utf8',timeout:10000,maxBuffer:2*1024*1024});
  check(proc.status===0&&!proc.stdout.split('\n').some(row=>{
    const m=row.trim().match(/^(\d+)\s+(.*)$/);
    return m&&Number(m[1])!==process.pid&&/^(?:\S*\/)?node\s+\S*deploy-internal-paid-test\.mjs(?:\s|$)/.test(m[2]);
  }),'Prior paid deployment process still running');
  mkdirSync(lock,{mode:0o700});
  let stage;
  try{
    console.log('MADDONO V7 RETAINED PAID TEST / IDENTITY LEDGER SECRET VERIFIED');
    console.log('CLOUD_RUN_STATE='+(initial.failed?'FIRST_PRIVATE_REVISION_FAILED':initial.uid?'PRIVATE_READY':'ABSENT'));
    console.log('SECRET_GRANT='+initial.secretGrant);
    console.log('EXPIRES_AT='+new Date(receipt.expiresAtMs).toISOString());
    console.log('Resume the existing lease only. No new identity, roles, bucket, secret, Play change, or production gate change.');
    const rl=createInterface({input:process.stdin,output:process.stdout});
    try{check(await rl.question('Type RESUME MADDONO INTERNAL PAID TEST to continue: ')==='RESUME MADDONO INTERNAL PAID TEST','Cancelled');}
    finally{rl.close();}
    validateResumeReceipt(receipt,verifyRetainedSecret(receipt));
    check(isDeepStrictEqual(initial,await checkExisting())&&isDeepStrictEqual(receipt,JSON.parse(readFileSync(path,'utf8'))),'Retained deployment changed');
    function save(){
      const tmp=join(work,'receipt-'+randomUUID()+'.tmp');
      writeFileSync(tmp,JSON.stringify(receipt)+'\n',{mode:0o600,flag:'wx'});renameSync(tmp,path);
    }
    // Only the exact original conditional secret grant may be completed.
    if(initial.secretGrant==='MISSING'){
      const conditionPath=join(work,'condition.json'),st=lstatSync(conditionPath);
      check(st.isFile()&&!st.isSymbolicLink()&&st.nlink===1&&st.uid===process.getuid()&&(st.mode&0o077)===0&&st.size<4096&&
        isDeepStrictEqual(JSON.parse(readFileSync(conditionPath,'utf8')),condition(receipt.expiresAtMs)),'Retained condition differs');
      gcloud(['secrets','add-iam-policy-binding',TEST_SECRET,'--member='+member,'--role=roles/secretmanager.secretAccessor',
        '--condition-from-file='+conditionPath],'Complete retained secret conditional grant');
    }
    check(secretGrantState(receipt.expiresAtMs)==='EXACT','Retained secret grant not verified');
    if(!initial.uid||initial.failed){
      const cfg=readVerifiedRuntimeConfig(join(state,'runtime-config-v1.sha256'));
      const envelope=await prepareLibraryCatalog({config:cfg,catalogPublicationApproved:true});
      stage=mkdtempSync(join(tmpdir(),'maddono-paid-test-resume-'));
      stageSource(root,stage);writeFileSync(join(stage,'catalog-envelope.json'),envelope,{mode:0o600,flag:'wx'});
      check(isDeepStrictEqual({...initial,secretGrant:'EXACT'},await checkExisting()),'Retained resources changed');
      console.log('PAID TEST: RESUMING PRIVATE CLOUD RUN DEPLOYMENT ONLY');
      if(initial.failed){
        receipt.serviceUid=initial.uid;receipt.revision=RECOVERY_REVISION;save();
        deployPrivate(stage,c,work,RECOVERY_REVISION);
      }else deployPrivate(stage,c,work);
    }
    await finishPrivate({work,receipt,c,before,save});
  }finally{
    if(stage)rmSync(stage,{recursive:true,force:true});
    rmdirSync(lock);
  }
}

async function main(){
  process.umask(0o077);
  check(process.platform!=='win32'&&process.stdin.isTTY&&process.stdout.isTTY&&(process.argv.length===2||(process.argv.length===3&&['--close','--resume'].includes(process.argv[2]))),'Interactive Cloud Shell only');
  const state=join(homedir(),'.syriac-occasion-production-v1'),st=lstatSync(state);
  check(st.isDirectory()&&!st.isSymbolicLink()&&(st.mode&0o077)===0&&st.uid===process.getuid(),'Protected receipt directory');
  if(process.argv[2]==='--close')return closeIngress(state);
  const priorPath=join(state,'first-free-retirement-v1.json'),priorStat=lstatSync(priorPath);
  check(priorStat.isFile()&&!priorStat.isSymbolicLink()&&priorStat.nlink===1&&priorStat.uid===process.getuid()&&
    (priorStat.mode&0o077)===0&&priorStat.size<32768,'Protected previous retirement receipt');
  const prior=JSON.parse(readFileSync(priorPath,'utf8'));
  check(prior.kind==='MADDONO_FIRST_FREE_RETIREMENT_V1'&&prior.phase==='RETIRED'&&prior.project===p.project,
    'Previous test retirement receipt');
  if(process.argv[2]==='--resume')return resumeDeployment(state);
  const work=join(state,'internal-paid-test-v1');
  check(!existsSync(work),'Prior paid test receipt; preserve it');
  const before=baseline();verifyProviders();
  check(!services().includes(PAID_SERVICE)&&!accounts().some(a=>a.email===PAID_EMAIL)&&!secretNames().includes(TEST_SECRET)&&
    await bucketRead()===null,'Existing paid test resources; preserve them');
  const available=json(['iam','roles','list','--show-deleted'],'Role inventory');
  check(!available.some(r=>Object.keys(roles).some(k=>r.name===rolePrefix+k)),'Existing custom role; inspect');
  console.log('MADDONO V7 / ONE TESTER / OCCASION 379 / 23-HOUR LEASE');
  console.log('Creates a dedicated account, two narrowly scoped custom role definitions, one private ledger bucket, one finite secret and one Cloud Run service. Conditional grants expire automatically. Cloud build/usage may incur charges. No Play product activation, purchase, D1/Worker/R2 write or primary gate change.');
  const rl=createInterface({input:process.stdin,output:process.stdout});
  try{check(await rl.question('Type DEPLOY MADDONO INTERNAL PAID TEST to continue: ')==='DEPLOY MADDONO INTERNAL PAID TEST','Cancelled');}
  finally{rl.close();}
  check(isDeepStrictEqual(before,baseline()),'Protected baseline changed');
  verifyProviders();check(!services().includes(PAID_SERVICE)&&!accounts().some(a=>a.email===PAID_EMAIL)&&
    !secretNames().includes(TEST_SECRET)&&await bucketRead()===null,'Paid test inventory changed');
  let stage;
  // Generate after confirmation. A finite pool holds only the exact 379 GET
  // signatures; the existing R2 parent credential never enters this host.
  const expiresAtMs=Date.now()+23*3600000;
  const cfg=readVerifiedRuntimeConfig(join(state,'runtime-config-v1.sha256'));
  const envelope=await prepareLibraryCatalog({config:cfg,catalogPublicationApproved:true});
  const {review}=readFirstEnvelope(envelope,publication.payloadSha,publication.envelopeSha);
  const receiptKey=generateKeyPairSync('ec',{namedCurve:'prime256v1'});
  const raw=JSON.stringify({schema:1,databaseId:randomUUID(),tester:PAID_TESTER,expiresAtMs,sourceKeyHex:randomBytes(32).toString('hex'),
    receiptPrivatePkcs8Hex:receiptKey.privateKey.export({format:'der',type:'pkcs8'}).toString('hex'),
    archiveCapabilities:buildInternalTestArchiveCapabilities({approved:true,review,r2:cfg.r2,expiresAtMs})})+'\n';
  const c=readPaidHostConfig(raw);
  // Verify the actual local SQLite runtime before creating any cloud resource.
  const seed=await createInternalTestLedgerSeed(c.databaseId,c.runPin);
  const receipt={status:'DEPLOYING',tester:PAID_TESTER,expiresAtMs,databaseId:c.databaseId,runPin:c.runPin,
    publicConfigSha256:c.publicConfigSha256,receiptPin:c.receiptPin,protected:before};
  function save(){
    const tmp=join(work,'receipt-'+randomUUID()+'.tmp');
    writeFileSync(tmp,JSON.stringify(receipt)+'\n',{mode:0o600,flag:'wx'});
    renameSync(tmp,join(work,'receipt.json'));
  }
  try{
    // Entire upload context is a static source closure plus signed PUBLIC metadata.
    stage=mkdtempSync(join(tmpdir(),'maddono-paid-test-build-'));
    stageSource(root,stage);writeFileSync(join(stage,'catalog-envelope.json'),envelope,{mode:0o600,flag:'wx'});
    // Do not leave an empty non-retryable deployment directory if a local
    // tool, catalog read or static-source rehearsal failed before cloud work.
    check(isDeepStrictEqual(before,baseline()),'Protected baseline changed');
    verifyProviders();check(!services().includes(PAID_SERVICE)&&!accounts().some(a=>a.email===PAID_EMAIL)&&
      !secretNames().includes(TEST_SECRET)&&await bucketRead()===null,'Paid test inventory changed');
    mkdirSync(work,{mode:0o700});save();
    const conditionPath=join(work,'condition.json');
    writeFileSync(conditionPath,JSON.stringify(condition(expiresAtMs))+'\n',{mode:0o600,flag:'wx'});
    console.log('PAID TEST: CREATING DEDICATED IDENTITY AND MINIMAL CONDITIONAL PERMISSIONS');
    gcloud(['iam','service-accounts','create','syriac-occasion-paid-test','--display-name=Maddono isolated paid test'],'Dedicated identity creation');
    receipt.subject=await waitForAccountRead(verifyDedicated);save();
    for(const [role,permissions] of Object.entries(roles)){
      gcloud(['iam','roles','create',role,'--title='+role,'--description=Isolated expiring Maddono test only',
        '--permissions='+permissions.join(','),'--stage=GA'],'Narrow role creation');
      const v=json(['iam','roles','describe',role],'Role readback');
      check(v.name===rolePrefix+role&&v.stage==='GA'&&!v.deleted&&
        isDeepStrictEqual([...v.includedPermissions].sort(),[...permissions].sort()),'Role permissions differ');
    }
    for(const a of providerAccounts){
      gcloud(['iam','service-accounts','add-iam-policy-binding',a.email,'--member='+member,'--role='+rolePrefix+mintRole,
        '--condition-from-file='+conditionPath],'Temporary Play token mint grant');
    }
    verifyProviders(binding(rolePrefix+mintRole,expiresAtMs));
    console.log('PAID TEST: SEEDING THE PRIVATE TEST-ONLY LEDGER');
    const b=await api(storage+'/storage/v1/b?project='+p.project,'POST',{name:TEST_LEDGER_BUCKET,location:p.region,
      storageClass:'STANDARD',labels:{environment:'test',purpose:'maddono-paid-test'},
      iamConfiguration:{uniformBucketLevelAccess:{enabled:true},publicAccessPrevention:'enforced'},
      softDeletePolicy:{retentionDurationSeconds:'0'}});
    verifyBucket(b);verifyBucket(await bucketRead());
    receipt.seedGeneration=await seedBucket(seed);save();
    await addLedgerBinding(expiresAtMs);
    console.log('PAID TEST: INSTALLING FINITE SEPARATE CONFIGURATION');
    gcloud(['secrets','create',TEST_SECRET,'--replication-policy=user-managed','--locations='+p.region,
      '--labels=environment=test,purpose=maddono-paid-test','--data-file=-'],'Test config secret creation',raw);
    const versions=json(['secrets','versions','list',TEST_SECRET],'Test config versions');
    check(versions.length===1&&versions[0].state==='ENABLED'&&versions[0].name.endsWith('/secrets/'+TEST_SECRET+'/versions/1'),'Test config version');
    const readback=gcloud(['secrets','versions','access','1','--secret='+TEST_SECRET],'Test config readback');
    check(digest(JSON.stringify(JSON.parse(readback))+'\n')===c.runPin,'Test config readback differs');
    gcloud(['secrets','add-iam-policy-binding',TEST_SECRET,'--member='+member,'--role=roles/secretmanager.secretAccessor',
      '--condition-from-file='+conditionPath],'Test secret conditional grant');
    const policy=secretPolicy(TEST_SECRET);
    check(policy.version===3&&rows(policy).length===1&&isDeepStrictEqual(rows(policy)[0],binding('roles/secretmanager.secretAccessor',expiresAtMs)),'Test secret scope');
    check(isDeepStrictEqual(before,baseline()),'Protected baseline changed');
    console.log('PAID TEST: PRIVATE CLOUD RUN DEPLOYMENT');
    deployPrivate(stage,c,work);
    await finishPrivate({work,receipt,c,before,save});
  }finally{if(stage)rmSync(stage,{recursive:true,force:true});}
}
if(process.argv[1]&&resolve(process.argv[1])===fileURLToPath(import.meta.url))
  try{await main();}catch(e){console.error('STOP: Paid test host refused ('+(/^[A-Za-z0-9 /.:;-]{1,90}$/.test(e?.message??'')?e.message:'precheck')+'). Preserve receipts; do not blindly redeploy.');process.exitCode=1;}
