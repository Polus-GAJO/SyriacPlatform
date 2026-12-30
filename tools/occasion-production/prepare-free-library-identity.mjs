// First free library service identity only. No role, credential, Cloud Run,
// Play, Worker, D1, R2 or gate mutation. No installation ID in source.
import {spawnSync} from 'node:child_process';
import {existsSync,mkdirSync,readFileSync,writeFileSync,lstatSync} from 'node:fs';
import {homedir} from 'node:os';
import {join,resolve} from 'node:path';
import {fileURLToPath} from 'node:url';
import {createInterface} from 'node:readline/promises';
import {setTimeout as delay} from 'node:timers/promises';
import {production as p} from './deployment-identity.mjs';

export const accountId='syriac-occasion-free';
export const email=accountId+'@'+p.project+'.iam.gserviceaccount.com';
export const service='syriac-occasion-library-free';
const playRead='syriac-occasion-play-read@'+p.project+'.iam.gserviceaccount.com';
const member='serviceAccount:'+email;
const check=(ok,stage)=>{if(!ok)throw Error(stage);};
const fingerprint=v=>typeof v==='string'&&/^sha256:[a-f0-9]{64}$/.test(v);
const subject=v=>typeof v==='string'&&/^[0-9]{21}$/.test(v);
const bindings=v=>{
  check(v&&Array.isArray(v.bindings??[]),'IAM policy shape');
  const rows=v.bindings??[];
  check(rows.every(r=>typeof r?.role==='string'&&Array.isArray(r.members)&&r.members.every(m=>typeof m==='string')),'IAM bindings shape');
  return rows;
};
export function noFreeGrant(v){check(bindings(v).every(r=>!r.members.some(m=>[member,'allUsers','allAuthenticatedUsers'].includes(m))),'Unexpected free or public grant');}
export function accountSubject(v){
  check(v?.email===email&&v.projectId===p.project&&v.disabled!==true&&subject(v.uniqueId),'Free account identity');
  return v.uniqueId;
}
export function verifyProject(v){
  check(v?.projectId===p.project&&String(v.projectNumber)===p.projectNumber&&v.lifecycleState==='ACTIVE'&&
    v.labels?.environment==='production'&&v.labels?.purpose==='occasions','Production project identity');
}
export function verifyPrivate(v,policy){
  noFreeGrant(policy);
  check(v?.metadata?.name===p.service&&typeof v.metadata.uid==='string'&&v.metadata.uid&&
    v.metadata.annotations?.['run.googleapis.com/invoker-iam-disabled']!=='true'&&
    v.spec?.template?.spec?.serviceAccountName===p.runtimeEmail&&
    v.status?.latestReadyRevisionName&&v.status.latestReadyRevisionName===v.status.latestCreatedRevisionName,
    'Private runtime identity');
  return [v.metadata.uid,v.status.latestReadyRevisionName];
}
function gcloud(args,stage){
  const r=spawnSync('gcloud',[...args,'--project='+p.project,'--quiet'],{encoding:'utf8',maxBuffer:4*1024*1024,timeout:120000});
  if(r.error||r.status!==0){
    const e=Error(stage);
    // Only recognition of a transient visibility error, never print stderr.
    e.visibilityPending=!r.error&&/NOT_FOUND|does not exist|was not found|not found/i.test(r.stderr??'');
    throw e;
  }
  return r.stdout;
}
const json=(args,stage)=>JSON.parse(gcloud([...args,'--format=json'],stage));
function baseline(){
  verifyProject(json(['projects','describe',p.project],'Project read'));
  const run=['--region='+p.region];
  const privateRuntime=verifyPrivate(json(['run','services','describe',p.service,...run],'Private service read'),
    json(['run','services','get-iam-policy',p.service,...run],'Private policy read'));
  const proj=json(['projects','get-iam-policy',p.project],'Project policy read');noFreeGrant(proj);
  for(const name of [p.secret,'syriac-occasion-production-runtime-v1']){
    noFreeGrant(json(['secrets','get-iam-policy',name],'Private secret policy read'));
  }
  const readAccount=json(['iam','service-accounts','describe',playRead],'Play read identity');
  check(readAccount?.email===playRead&&readAccount.uniqueId===p.playReadSubject&&readAccount.disabled!==true,'Play read account differs');
  check(bindings(json(['iam','service-accounts','get-iam-policy',playRead],'Play read policy')).length===0,'Play read direct policy not empty');
  const services=json(['run','services','list',...run],'Service inventory');
  check(Array.isArray(services)&&services.every(v=>typeof v?.metadata?.name==='string')&&
    !services.some(v=>v.metadata.name===service||v.metadata.name==='syriac-occasion-integrity-internal'),'Unexpected existing free or diagnostic service');
  return {privateRuntime,projectPolicyEtag:proj.etag};
}
function inventory(){
  const accounts=json(['iam','service-accounts','list'],'Account inventory');
  check(Array.isArray(accounts)&&accounts.every(v=>typeof v?.email==='string'),'Account inventory shape');
  return accounts.filter(v=>v.email===email);
}
export async function waitForAccountRead(read,{sleep=delay}={}){
  const waits=[2000,4000,8000,16000,32000];
  for(let i=0;;i++){
    try{return read();}
    catch(e){
      if(e?.visibilityPending!==true||i===waits.length)throw e;
      console.log('Free account not visible yet; waiting for Google IAM readback only.');
      await sleep(waits[i]);
    }
  }
}
async function inspect(){
  const v=await waitForAccountRead(()=>json(['iam','service-accounts','describe',email],'Free service account read'));
  const id=accountSubject(v);
  check(v.displayName==='Maddono first free library','Free account display name');
  const found=inventory();
  check(found.length===1&&accountSubject(found[0])===id,'Free account inventory differs');
  const keys=json(['iam','service-accounts','keys','list','--iam-account='+email,'--managed-by=user'],'Free account key inventory');
  check(Array.isArray(keys)&&keys.length===0,'Unexpected user key');
  check(bindings(json(['iam','service-accounts','get-iam-policy',email],'Free account policy')).length===0,'Unexpected free account policy');
  return id;
}
function localDirectory(path){
  const s=lstatSync(path);
  check(s.isDirectory()&&!s.isSymbolicLink()&&s.uid===process.getuid()&&(s.mode&0o077)===0,'Production receipt directory');
}
function localJson(path){
  const s=lstatSync(path);
  check(s.isFile()&&!s.isSymbolicLink()&&s.nlink===1&&s.uid===process.getuid()&&(s.mode&0o077)===0&&s.size<4096,'Local receipt file');
  return JSON.parse(readFileSync(path,'utf8'));
}
function ready(id){
  console.log('FREE_RUNTIME_SUBJECT='+id);
  console.log('MADDONO FREE IDENTITY READY / NO PROJECT OR SECRET GRANT / NO USER KEY / NO GATE OR PLAY CHANGE');
}
async function verifyExisting(state){
  localDirectory(state);
  const plan=localJson(join(state,'plan.json'));
  check(plan?.project===p.project&&plan.service===service&&plan.email===email&&fingerprint(plan.tester)&&
    Array.isArray(plan.privateRuntime)&&plan.privateRuntime.length===2&&plan.privateRuntime.every(v=>typeof v==='string'&&v.length>0),'Prior identity plan refused');
  const before=baseline();
  check(JSON.stringify(before.privateRuntime)===JSON.stringify(plan.privateRuntime)&&
    (plan.projectPolicyEtag===undefined||plan.projectPolicyEtag===before.projectPolicyEtag),'Original private or project baseline changed');
  console.log('MADDONO FREE IDENTITY RECOVERY / EXISTING ACCOUNT ONLY / NO CLOUD WRITE');
  const id=await inspect();
  check(JSON.stringify(baseline())===JSON.stringify(before),'Private or project policy baseline changed');
  const receipt=join(state,'identity.json');
  const expected={project:p.project,email,subject:id,tester:plan.tester};
  if(existsSync(receipt)){
    const existing=localJson(receipt);
    check(Object.keys(existing).length===4&&Object.entries(expected).every(([k,v])=>existing[k]===v),'Existing identity receipt differs');
  }else writeFileSync(receipt,JSON.stringify(expected)+'\n',{flag:'wx',mode:0o600});
  ready(id);
}
async function main(){
  process.umask(0o077);
  check(process.platform!=='win32'&&process.argv.length===3&&(fingerprint(process.argv[2])||process.argv[2]==='--verify-existing'),'Expected tester fingerprint or verify existing');
  const tester=process.argv[2],root=join(homedir(),'.syriac-occasion-production-v1');
  localDirectory(root);
  check(readFileSync(join(root,'project-number'),'utf8').trim()===p.projectNumber,'Production bootstrap receipt');
  const state=join(root,'first-free-library-identity');
  if(tester==='--verify-existing')return verifyExisting(state);
  check(!existsSync(state),'Prior identity receipt exists; preserve it');
  const before=baseline();
  check(inventory().length===0,'Free service account already exists');
  console.log('FIRST FREE MADDONO / ONE TESTER / OCCASION 370 ONLY');
  console.log('Create only a new service account without a role or key. Existing private service and all gates remain unchanged.');
  check(process.stdin.isTTY&&process.stdout.isTTY,'Interactive confirmation required');
  const rl=createInterface({input:process.stdin,output:process.stdout});
  try{check(await rl.question('Type PREPARE MADDONO FREE LIBRARY to continue: ')==='PREPARE MADDONO FREE LIBRARY','Cancelled');}
  finally{rl.close();}
  check(JSON.stringify(baseline())===JSON.stringify(before)&&inventory().length===0,'Baseline changed');
  mkdirSync(state,{mode:0o700});
  writeFileSync(join(state,'plan.json'),JSON.stringify({project:p.project,service,email,tester,privateRuntime:before.privateRuntime,projectPolicyEtag:before.projectPolicyEtag})+'\n',{flag:'wx',mode:0o600});
  gcloud(['iam','service-accounts','create',accountId,'--display-name=Maddono first free library'],'Free account creation');
  const id=await inspect();
  check(JSON.stringify(baseline())===JSON.stringify(before),'Private or project policy baseline changed');
  writeFileSync(join(state,'identity.json'),JSON.stringify({project:p.project,email,subject:id,tester})+'\n',{flag:'wx',mode:0o600});
  ready(id);
}
if(process.argv[1]&&resolve(process.argv[1])===fileURLToPath(import.meta.url)){
  try{await main();}catch(e){
    // Never print provider bodies or paths that might contain sensitive values.
    console.error('STOP: Free identity preparation refused ('+(typeof e?.message==='string'&&/^[A-Za-z0-9 ;\/-]{1,90}$/.test(e.message)?e.message:'precheck')+'). Preserve state; report status only.');
    process.exitCode=1;
  }
}
