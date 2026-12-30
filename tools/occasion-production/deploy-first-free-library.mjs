// Cloud Shell operator step: exact first-free V4 host, no parent credentials
// in the build or runtime, no Play requests, no D1/Worker gate change.
import {spawnSync} from 'node:child_process';
import {readFileSync,writeFileSync,mkdirSync,mkdtempSync,copyFileSync,rmSync,existsSync,lstatSync} from 'node:fs';
import {homedir,tmpdir} from 'node:os';
import {join,resolve,dirname,relative} from 'node:path';
import {fileURLToPath} from 'node:url';
import {createInterface} from 'node:readline/promises';
import {production as p,firstFreeRuntime as f} from './deployment-identity.mjs';
import {verifyProject,verifyPrivate,noFreeGrant,accountSubject} from './prepare-free-library-identity.mjs';
import {readVerifiedRuntimeConfig,secretName} from './runtime-config.mjs';
import {prepareLibraryCatalog} from './prepare-library-catalog.mjs';
import {readFirstEnvelope,digest} from './publication-envelope.mjs';
import {publication} from './staged-wire.mjs';
import {exactFreeTarget,capabilitySecret,capabilityPath,revision,readyPath} from './first-free-library-host.mjs';
import {buildFirstFreeCapabilities,readFirstFreeCapabilities,FREE_ARCHIVE_SHA} from '../../services/occasion-commerce/first-free-capabilities.mjs';
import {exact,boundedText} from './held-wire.mjs';
const check=(ok,m='Precheck')=>{if(!ok)throw Error(m);},member='serviceAccount:'+f.email;
const region=['--region='+p.region],builder='syriac-occasion-builder@'+p.project+'.iam.gserviceaccount.com';
const root=resolve(fileURLToPath(new URL('../..',import.meta.url)));
function gcloud(args,stage,input){
  const r=spawnSync('gcloud',[...args,'--project='+p.project,'--quiet'],{input,encoding:'utf8',maxBuffer:4*1024*1024,timeout:15*60*1000});
  check(!r.error&&r.status===0,stage);return r.stdout;
}
const json=(args,stage)=>JSON.parse(gcloud([...args,'--format=json'],stage));
const describe=name=>json(['run','services','describe',name,...region],'Service read');
const iam=name=>json(['run','services','get-iam-policy',name,...region],'Service policy read');
const projectIam=()=>json(['projects','get-iam-policy',p.project],'Project policy read');
const secretIam=name=>json(['secrets','get-iam-policy',name],'Secret policy read');
const names=()=>json(['run','services','list',...region],'Services list').map(v=>v.metadata?.name);
const secrets=()=>json(['secrets','list'],'Secrets list').map(v=>v.name?.split('/').at(-1));
const noPublic=v=>check(Array.isArray(v?.bindings??[])&&(v.bindings??[]).every(r=>Array.isArray(r.members)&&r.members.every(m=>!['allUsers','allAuthenticatedUsers'].includes(m))),'Unexpected public IAM binding');
function identity(state){
  const file=join(state,'first-free-library-identity','identity.json'),s=lstatSync(file);
  check(s.isFile()&&!s.isSymbolicLink()&&s.nlink===1&&(s.mode&0o077)===0&&s.uid===process.getuid()&&s.size<4096,'Identity receipt file');
  const v=JSON.parse(readFileSync(file,'utf8'));
  check(exact(v,['project','email','subject','tester'])&&v.project===p.project&&v.email===f.email&&v.subject===f.subject&&
    typeof v.tester==='string'&&/^sha256:[a-f0-9]{64}$/.test(v.tester),'Identity receipt');
  return v;
}
function baseline(state){
  verifyProject(json(['projects','describe',p.project],'Project read'));
  const v=identity(state),account=json(['iam','service-accounts','describe',f.email],'Free service identity');
  check(accountSubject(account)===f.subject&&account.displayName==='Maddono first free library','Free service identity');
  check(json(['iam','service-accounts','keys','list','--iam-account='+f.email,'--managed-by=user'],'Free account keys').length===0,'Unexpected service key');
  check((json(['iam','service-accounts','get-iam-policy',f.email],'Free account policy').bindings??[]).length===0,'Free account policy changed');
  const project=projectIam(),secret=secretIam(secretName),authority=secretIam(p.secret);
  for(const pol of [project,secret,authority])noFreeGrant(pol);
  const privateRuntime=verifyPrivate(describe(p.service),iam(p.service));
  const plan=JSON.parse(readFileSync(join(state,'first-free-library-identity','plan.json'),'utf8'));
  check(JSON.stringify(plan.privateRuntime)===JSON.stringify(privateRuntime)&&plan.tester===v.tester,'Original private host changed');
  const catalog='syriac-occasion-library-catalog',metadata=describe(catalog);noPublic(iam(catalog));
  check(metadata.status?.latestReadyRevisionName===catalog+'-metadata-v1'&&metadata.metadata?.annotations?.['run.googleapis.com/invoker-iam-disabled']==='true','Catalog service changed');
  return {tester:v.tester,privateRuntime,project:project.etag,secret:secret.etag,authority:authority.etag};
}
export function validateFreeService(v,{tester,expiresAtMs,publicAccess=false}){
  const t=v?.spec?.template,c=t?.spec?.containers?.[0],env=c?.env??[],mount=c?.volumeMounts??[],vol=t?.spec?.volumes??[];
  check(v?.metadata?.name===f.service&&t?.spec?.serviceAccountName===f.email&&t.spec.containers.length===1&&
    env.length===2&&env.some(e=>e.name==='FREE_TESTER_FINGERPRINT'&&e.value===tester)&&env.some(e=>e.name==='FREE_EXPIRES_AT_MS'&&e.value===String(expiresAtMs))&&
    mount.length===1&&mount[0].mountPath===dirname(capabilityPath)&&vol.length===1&&vol[0].name===mount[0].name&&
    vol[0].secret?.secretName===capabilitySecret&&vol[0].secret.items?.length===1&&vol[0].secret.items[0].key==='1'&&vol[0].secret.items[0].path==='capabilities'&&
    Number(t.spec.timeoutSeconds)===120&&Number(t.spec.containerConcurrency)===4&&t.metadata?.annotations?.['autoscaling.knative.dev/maxScale']==='1'&&
    v.status?.latestReadyRevisionName===revision&&v.status.latestCreatedRevisionName===revision&&
    v.status.traffic?.length===1&&v.status.traffic[0].revisionName===revision&&v.status.traffic[0].percent===100&&
    (v.metadata?.annotations?.['run.googleapis.com/invoker-iam-disabled']==='true')===publicAccess&&
    (v.status.url===f.origin||new RegExp('^https://'+f.service+'-[a-z0-9]+-ew\\.a\\.run\\.app$').test(v.status.url??'')),'Free service configuration');
}
export function validateCapabilityPolicy(v){
  const rows=v?.bindings??[];
  check(Array.isArray(rows)&&rows.length===1&&rows[0].role==='roles/secretmanager.secretAccessor'&&
    Array.isArray(rows[0].members)&&rows[0].members.length===1&&rows[0].members[0]===member&&!rows[0].condition,'Capability secret binding');
}
export async function verifyReady({expiresAtMs,gate='FREE_BRIDGE_CLOSED',token,fetchImpl=globalThis.fetch}){
  const headers=token?{Authorization:'Bearer '+token}:{};
  const response=await fetchImpl(f.origin+readyPath,{headers,redirect:'error',signal:AbortSignal.timeout(120000)});
  check(response.status===200,'Free readiness HTTP '+response.status);
  const v=JSON.parse(await boundedText(response.body,2048));
  check(exact(v,['status','expiresAtMs','archiveSha256','versionCode'])&&v.status===gate&&v.expiresAtMs===expiresAtMs&&
    v.archiveSha256===FREE_ARCHIVE_SHA&&v.versionCode===4,'Free readiness state');
  for(const path of ['/v1/purchase/challenge','/v1/download/grant','/v1/restore/submit','/v1/checkout-ready/challenge']){
    const r=await fetchImpl(f.origin+path,{method:'POST',headers:{...headers,'Content-Type':'application/json'},body:'{}',redirect:'error',signal:AbortSignal.timeout(15000)});
    await r.body?.cancel();check(r.status===404,'Unexpected business route');
  }
  // A well-formed method/route remains closed; empty input cannot create a
  // challenge and the independent Worker gate is still closed.
  if(gate==='FREE_BRIDGE_CLOSED'){
    const r=await fetchImpl(f.origin+'/v1/installation/challenge',{method:'POST',headers:{...headers,'Content-Type':'application/json'},body:'{}',redirect:'error',signal:AbortSignal.timeout(15000)});
    await r.body?.cancel();check(r.status===429,'Closed installation route differs');
  }
  return v;
}
// Build minimal static dependency closure; no docs, receipts, tokens, private
// config or credential material enters Cloud Build.
export function stageSource(repo,stage){
  const seen=new Set();
  function add(path){
    if(seen.has(path))return;
    check(/^(tools\/occasion-production|services\/occasion-commerce)\/[a-z0-9-]+\.(mjs|json)$/.test(path),'Unexpected source dependency');
    seen.add(path);
    const src=join(repo,path),st=lstatSync(src);check(st.isFile()&&!st.isSymbolicLink(),'Source file refused');
    mkdirSync(dirname(join(stage,path)),{recursive:true});copyFileSync(src,join(stage,path));
    if(path.endsWith('.mjs')){
      const text=readFileSync(src,'utf8');
      for(const m of text.matchAll(/\bfrom\s+['"](\.{1,2}\/[^'"]+)['"]/g))
        add(relative(repo,resolve(dirname(src),m[1])).replaceAll('\\','/'));
    }
  }
  add('tools/occasion-production/first-free-library-host.mjs');
  add('services/occasion-commerce/production-publisher-pin.json');
  writeFileSync(join(stage,'Dockerfile'),"FROM node:24-bookworm-slim\nWORKDIR /app\nCOPY services/occasion-commerce/ ./services/occasion-commerce/\nCOPY tools/occasion-production/ ./tools/occasion-production/\nCOPY catalog-envelope.json ./catalog-envelope.json\nRUN chmod -R a=rX /app\nUSER node\nENV PORT=8080\nEXPOSE 8080\nCMD [\"node\",\"tools/occasion-production/first-free-library-host.mjs\"]\n",{flag:'wx'});
  return [...seen];
}
async function main(){
  check(process.platform!=='win32'&&process.argv.length===3&&process.stdin.isTTY,'Interactive Cloud Shell required');
  const expiry=process.argv[2],expiresAtMs=Date.parse(expiry);
  check(Number.isSafeInteger(expiresAtMs)&&new Date(expiresAtMs).toISOString()===expiry&&expiresAtMs-Date.now()>=15*60000&&expiresAtMs-Date.now()<=86400000,'Bridge expiry refused');
  process.umask(0o077);
  const state=join(homedir(),'.syriac-occasion-production-v1'),st=lstatSync(state);
  check(st.isDirectory()&&!st.isSymbolicLink()&&(st.mode&0o077)===0&&st.uid===process.getuid(),'Production receipt directory');
  const receipt=join(state,'first-free-host-v1.json'),lock=join(state,'first-free-host-v1.lock');
  const before=baseline(state),{tester}=before;
  check(!existsSync(receipt)&&!existsSync(lock)&&!names().includes(f.service)&&!secrets().includes(capabilitySecret),'Existing free host or capability receipt');
  console.log('FIRST FREE V4 HOST / ONE TESTER / EXACT 370 / GATE STILL CLOSED');
  console.log('Create one time-limited GET-signatures secret and grant only that secret to the dedicated account. Deploy one bounded Cloud Run service. No original credential grant, Play decode, paid path or gate change. Cloud build/usage may incur charges.');
  const rl=createInterface({input:process.stdin,output:process.stdout});
  try{check(await rl.question('Type DEPLOY HELD MADDONO FREE HOST to continue: ')==='DEPLOY HELD MADDONO FREE HOST','Cancelled');}finally{rl.close();}
  check(JSON.stringify(baseline(state))===JSON.stringify(before)&&!names().includes(f.service)&&!secrets().includes(capabilitySecret),'Baseline changed');
  mkdirSync(lock,{mode:0o700});let stage,exposed=false;
  try{
    console.log('FREE HOST: VERIFYING EXACT CATALOG AND PREPARING 370 CAPABILITIES');
    const config=readVerifiedRuntimeConfig(join(state,'runtime-config-v1.sha256'));
    const envelopeBytes=await prepareLibraryCatalog({config,catalogPublicationApproved:true});
    const {review}=readFirstEnvelope(envelopeBytes,publication.payloadSha,publication.envelopeSha);
    const target=exactFreeTarget(review);
    const capabilities=buildFirstFreeCapabilities({r2:config.r2,target,expiresAtMs});
    readFirstFreeCapabilities(capabilities,target);
    stage=mkdtempSync(join(tmpdir(),'maddono-free-host-'));
    stageSource(root,stage);writeFileSync(join(stage,'catalog-envelope.json'),envelopeBytes,{mode:0o600,flag:'wx'});
    writeFileSync(receipt,JSON.stringify({status:'DEPLOYING',tester,expiresAtMs,subject:f.subject,capabilitySha256:digest(capabilities)})+'\n',{flag:'wx',mode:0o600});
    console.log('FREE HOST: INSTALLING ONLY EXACT GET SIGNATURES');
    gcloud(['secrets','create',capabilitySecret,'--replication-policy=user-managed','--locations='+p.region,'--labels=environment=production,purpose=occasion-free-test','--data-file=-'],'Capability secret creation',capabilities);
    const versions=json(['secrets','versions','list',capabilitySecret],'Capability versions');
    check(versions.length===1&&versions[0].name?.endsWith('/secrets/'+capabilitySecret+'/versions/1')&&versions[0].state==='ENABLED','Capability secret version');
    check(digest(JSON.stringify(JSON.parse(gcloud(['secrets','versions','access','1','--secret='+capabilitySecret],'Capability readback'))))===digest(capabilities),'Capability readback differs');
    gcloud(['secrets','add-iam-policy-binding',capabilitySecret,'--member='+member,'--role=roles/secretmanager.secretAccessor','--condition=None'],'Capability secret grant');
    validateCapabilityPolicy(secretIam(capabilitySecret));
    check(JSON.stringify(baseline(state))===JSON.stringify(before),'Original host or IAM changed');
    console.log('FREE HOST: DEPLOYING PRIVATE V4 VERIFICATION AND DOWNLOAD SERVICE');
    gcloud(['run','deploy',f.service,...region,'--source='+stage,'--service-account='+f.email,
      '--build-service-account=projects/'+p.project+'/serviceAccounts/'+builder,'--revision-suffix=free-v1',
      '--no-allow-unauthenticated','--invoker-iam-check','--ingress=all','--min-instances=0','--max-instances=1',
      '--cpu=1','--memory=512Mi','--concurrency=4','--timeout=120','--port=8080','--execution-environment=gen2',
      '--set-env-vars=FREE_TESTER_FINGERPRINT='+tester+',FREE_EXPIRES_AT_MS='+expiresAtMs,'--set-secrets='+capabilityPath+'='+capabilitySecret+':1'],'Free host deployment');
    validateFreeService(describe(f.service),{tester,expiresAtMs});noPublic(iam(f.service));
    const anonymous=await fetch(f.origin+readyPath,{redirect:'error',signal:AbortSignal.timeout(30000)});await anonymous.body?.cancel();
    check([401,403].includes(anonymous.status),'Private ingress not confirmed');
    const token=gcloud(['auth','print-identity-token'],'Operator identity token').trim();check(/^[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+$/.test(token),'Operator identity token');
    await verifyReady({expiresAtMs,token});
    check(JSON.stringify(baseline(state))===JSON.stringify(before),'Original host or IAM changed');
    console.log('FREE HOST: EXPLICIT APP ROUTES ONLY / PRIMARY GATE CLOSED');
    exposed=true;
    gcloud(['run','services','update',f.service,...region,'--no-invoker-iam-check'],'Free app ingress');
    validateFreeService(describe(f.service),{tester,expiresAtMs,publicAccess:true});noPublic(iam(f.service));
    await verifyReady({expiresAtMs});
    validateCapabilityPolicy(secretIam(capabilitySecret));
    check(JSON.stringify(baseline(state))===JSON.stringify(before),'Original host or IAM changed');
    writeFileSync(receipt,JSON.stringify({status:'READY',tester,expiresAtMs,subject:f.subject,capabilitySha256:digest(capabilities)})+'\n',{mode:0o600});
    console.log('FREE_HOST_URL='+f.origin);
    console.log('FREE_HOST_EXPIRES_AT='+expiry);
    console.log('MADDONO V4 FREE HOST VERIFIED / EXACT 370 READBACK / PRIMARY GATE CLOSED / NO PLAY DECODE OR COMMERCE');
  }catch(e){
    if(exposed){try{gcloud(['run','services','update',f.service,...region,'--invoker-iam-check'],'Reclose free ingress');console.error('Free public ingress re-disabled.');}
      catch{console.error('STOP: Verify free ingress is disabled in Cloud Run.');}}
    throw e;
  }finally{if(stage)rmSync(stage,{recursive:true,force:true});}
}
if(process.argv[1]&&resolve(process.argv[1])===fileURLToPath(import.meta.url))
  try{await main();}catch(e){console.error('STOP: Free host refused ('+(/^[A-Za-z0-9 /.:;-]{1,90}$/.test(e?.message??'')?e.message:'precheck')+'). Preserve receipts; do not blindly redeploy.');process.exitCode=1;}
