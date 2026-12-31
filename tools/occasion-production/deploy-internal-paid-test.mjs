// Cloud Shell operator-only, one finite isolated test; never activates a Play
// product, changes production gate/DB/Worker, writes R2, or calls Play APIs.
// First run only. On any partial failure preserve receipts and inspect.
import {spawnSync} from 'node:child_process';
import {readFileSync,writeFileSync,mkdirSync,mkdtempSync,copyFileSync,rmSync,lstatSync,existsSync,renameSync} from 'node:fs';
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
import {createInternalTestLedgerSeed,TEST_LEDGER_BUCKET,TEST_LEDGER_OBJECT} from '../../services/occasion-commerce/internal-test-ledger.mjs';
import {exact,boundedText} from './held-wire.mjs';

const check=(v,phase='Precheck')=>{if(!v)throw Error(phase);};
const root=resolve(fileURLToPath(new URL('../..',import.meta.url)));
export const TEST_SECRET='syriac-occasion-paid-test-v1', TEST_REVISION=PAID_SERVICE+'-test-v1';
const rolePrefix='projects/'+p.project+'/roles/',member='serviceAccount:'+PAID_EMAIL;
const mintRole='maddonoPaidTestTokenMintV1',ledgerRole='maddonoPaidTestLedgerV1';
const roles=Object.freeze({[mintRole]:['iam.serviceAccounts.getAccessToken'],
  [ledgerRole]:['storage.objects.create','storage.objects.delete','storage.objects.get']});
const providerAccounts=Object.freeze([
  {email:'syriac-occasion-play-read@'+p.project+'.iam.gserviceaccount.com',subject:p.playReadSubject},
  {email:'syriac-occasion-play-ack@'+p.project+'.iam.gserviceaccount.com',subject:p.playAckSubject}]);
const region=['--region='+p.region];
const storage='https://storage.googleapis.com',bucketUrl=storage+'/storage/v1/b/'+TEST_LEDGER_BUCKET;
function gcloud(args,stage,input){
  const r=spawnSync('gcloud',[...args,'--project='+p.project,'--quiet','--verbosity=error'],
    {input,encoding:'utf8',maxBuffer:8*1024*1024,timeout:15*60*1000});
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
export function validatePaidService(v,pin,exposed){
  const t=v?.spec?.template,c=t?.spec?.containers?.[0],env=c?.env??[],mount=c?.volumeMounts??[],vol=t?.spec?.volumes??[];
  check(v?.metadata?.name===PAID_SERVICE&&t?.spec?.serviceAccountName===PAID_EMAIL&&t.spec.containers.length===1&&
    env.length===2&&env.some(e=>e.name==='PAID_TEST_APPROVED'&&e.value==='1')&&
    env.some(e=>e.name==='PAID_TEST_CONFIG_SHA256'&&e.value===pin)&&
    mount.length===1&&mount[0].mountPath===dirname(PAID_CONFIG_PATH)&&vol.length===1&&vol[0].name===mount[0].name&&
    vol[0].secret?.secretName===TEST_SECRET&&vol[0].secret.items?.length===1&&
    vol[0].secret.items[0].key==='1'&&vol[0].secret.items[0].path==='config.json'&&
    Number(t.spec.timeoutSeconds)===120&&Number(t.spec.containerConcurrency)===1&&
    t.metadata?.annotations?.['autoscaling.knative.dev/maxScale']==='1'&&
    v.status?.latestReadyRevisionName===TEST_REVISION&&v.status.latestCreatedRevisionName===TEST_REVISION&&
    v.status.traffic?.length===1&&v.status.traffic[0].revisionName===TEST_REVISION&&v.status.traffic[0].percent===100&&
    (v.metadata?.annotations?.['run.googleapis.com/invoker-iam-disabled']==='true')===exposed,'Paid test service configuration');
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
  validatePaidService(service,prior.runPin,service.metadata?.annotations?.['run.googleapis.com/invoker-iam-disabled']==='true');
  noGrant(runPolicy(PAID_SERVICE));
  const rl=createInterface({input:process.stdin,output:process.stdout});
  try{check(await rl.question('Type CLOSE MADDONO INTERNAL PAID TEST to continue: ')==='CLOSE MADDONO INTERNAL PAID TEST','Cancelled');}
  finally{rl.close();}
  check(describe(PAID_SERVICE).metadata?.uid===prior.serviceUid,'Paid service changed');
  gcloud(['run','services','update',PAID_SERVICE,...region,'--invoker-iam-check'],'Close paid test ingress');
  const closed=describe(PAID_SERVICE);
  check(closed.metadata?.uid===prior.serviceUid,'Paid service identity differs');
  validatePaidService(closed,prior.runPin,false);noGrant(runPolicy(PAID_SERVICE));
  const r=await fetch(PAID_ORIGIN+'/internal-ready',{redirect:'error',signal:AbortSignal.timeout(15000)});
  await r.body?.cancel();check([401,403].includes(r.status),'Anonymous ingress not confirmed closed');
  check(isDeepStrictEqual(before,baseline()),'Protected baseline changed');
  const tmp=join(work,'receipt-'+randomUUID()+'.tmp');
  writeFileSync(tmp,JSON.stringify({...prior,status:'CLOSED',closedAtMs:Date.now()})+'\n',{mode:0o600,flag:'wx'});
  renameSync(tmp,path);
  console.log('MADDONO INTERNAL PAID INGRESS CLOSED / CONDITIONAL GRANTS EXPIRE AT '+new Date(prior.expiresAtMs).toISOString());
  console.log('TEST LEDGER AND EVIDENCE RETAINED / PRIMARY AUTHORITY UNCHANGED');
}
async function main(){
  process.umask(0o077);
  check(process.platform!=='win32'&&process.stdin.isTTY&&process.stdout.isTTY&&(process.argv.length===2||(process.argv.length===3&&process.argv[2]==='--close')),'Interactive Cloud Shell only');
  const state=join(homedir(),'.syriac-occasion-production-v1'),st=lstatSync(state);
  check(st.isDirectory()&&!st.isSymbolicLink()&&(st.mode&0o077)===0&&st.uid===process.getuid(),'Protected receipt directory');
  if(process.argv[2]==='--close')return closeIngress(state);
  const priorPath=join(state,'first-free-retirement-v1.json'),priorStat=lstatSync(priorPath);
  check(priorStat.isFile()&&!priorStat.isSymbolicLink()&&priorStat.nlink===1&&priorStat.uid===process.getuid()&&
    (priorStat.mode&0o077)===0&&priorStat.size<32768,'Protected previous retirement receipt');
  const prior=JSON.parse(readFileSync(priorPath,'utf8'));
  check(prior.kind==='MADDONO_FIRST_FREE_RETIREMENT_V1'&&prior.phase==='RETIRED'&&prior.project===p.project,
    'Previous test retirement receipt');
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
  let stage,exposed=false;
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
    gcloud(['run','deploy',PAID_SERVICE,...region,'--source='+stage,'--service-account='+PAID_EMAIL,
      '--build-service-account=projects/'+p.project+'/serviceAccounts/syriac-occasion-builder@'+p.project+'.iam.gserviceaccount.com',
      '--revision-suffix=test-v1','--no-allow-unauthenticated','--invoker-iam-check','--ingress=all','--min-instances=0',
      '--max-instances=1','--concurrency=1','--cpu=1','--memory=512Mi','--timeout=120','--port=8080','--execution-environment=gen2',
      '--set-env-vars=PAID_TEST_APPROVED=1,PAID_TEST_CONFIG_SHA256='+c.runPin,
      '--set-secrets='+PAID_CONFIG_PATH+'='+TEST_SECRET+':1'],'Private test deployment');
    const service=describe(PAID_SERVICE);validatePaidService(service,c.runPin,false);noGrant(runPolicy(PAID_SERVICE));
    receipt.serviceUid=service.metadata.uid;save();
    const anonymous=await fetch(PAID_ORIGIN+'/internal-ready',{redirect:'error',signal:AbortSignal.timeout(15000)});
    await anonymous.body?.cancel();check([401,403].includes(anonymous.status),'Private ingress not confirmed');
    await verifyReady(c,gcloud(['auth','print-identity-token'],'Operator identity token').trim());
    check(isDeepStrictEqual(before,baseline()),'Protected baseline changed');
    // The only public app routes still require signed requests and exact
    // lease/tester/kind/receipt. No production routes are present.
    exposed=true;
    gcloud(['run','services','update',PAID_SERVICE,...region,'--no-invoker-iam-check'],'Test ingress activation');
    validatePaidService(describe(PAID_SERVICE),c.runPin,true);noGrant(runPolicy(PAID_SERVICE));
    await verifyReady(c);
    check(isDeepStrictEqual(before,baseline()),'Protected baseline changed');
    verifyProviders(binding(rolePrefix+mintRole,expiresAtMs));
    writeFileSync(join(work,'maddono-internal-paid.properties'),c.publicConfig,{flag:'wx',mode:0o600});
    receipt.status='READY';save();
    console.log('PUBLIC_CONFIG_SHA256='+c.publicConfigSha256);
    console.log('EXPIRES_AT='+new Date(expiresAtMs).toISOString());
    console.log('MADDONO V7 INTERNAL PAID HOST READY / ONLY 379 / ONE TESTER / NO PLAY PURCHASE OR PRODUCT ACTIVATION');
    console.log('Only download maddono-internal-paid.properties from the isolated receipt directory. Never export the secret.');
  }catch(e){
    if(exposed)try{gcloud(['run','services','update',PAID_SERVICE,...region,'--invoker-iam-check'],'Reclose test ingress');}
    catch{console.error('STOP: Verify test ingress is disabled in Cloud Run.');}
    throw e;
  }finally{if(stage)rmSync(stage,{recursive:true,force:true});}
}
if(process.argv[1]&&resolve(process.argv[1])===fileURLToPath(import.meta.url))
  try{await main();}catch(e){console.error('STOP: Paid test host refused ('+(/^[A-Za-z0-9 /.:;-]{1,90}$/.test(e?.message??'')?e.message:'precheck')+'). Preserve receipts; do not blindly redeploy.');process.exitCode=1;}
