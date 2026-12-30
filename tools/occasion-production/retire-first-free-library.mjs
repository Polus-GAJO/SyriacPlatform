// Operator-only retirement of the exact completed first-free test.
// No DB/Worker/Play/R2 calls, secret-value reads, or account deletion.
import {spawnSync} from 'node:child_process';
import {existsSync,lstatSync,mkdirSync,readFileSync,writeFileSync,renameSync,rmdirSync} from 'node:fs';
import {homedir} from 'node:os';
import {join,resolve} from 'node:path';
import {fileURLToPath} from 'node:url';
import {createInterface} from 'node:readline/promises';
import {isDeepStrictEqual} from 'node:util';
import {production as p,firstFreeRuntime as f} from './deployment-identity.mjs';
import {verifyProject,verifyPrivate,noFreeGrant,accountSubject} from './prepare-free-library-identity.mjs';
import {validateFreeService,validateCapabilityPolicy} from './deploy-first-free-library.mjs';
import {capabilitySecret} from './first-free-library-host.mjs';
import {secretName} from './runtime-config.mjs';
import {exact} from './held-wire.mjs';

const check=(condition,message)=>{if(!condition)throw Error(message);};
export const expiry=Date.parse('2026-12-31T08:52:29.992Z');
const sha=v=>typeof v==='string'&&/^[a-f0-9]{64}$/.test(v);
const id=v=>typeof v==='string'&&v.length>0&&v.length<1024;
const catalog='syriac-occasion-library-catalog';
const phrase='RETIRE MADDONO FIRST FREE TEST';
export function checkOriginalReceipts(host,identity,plan){
  check(exact(host,['status','tester','expiresAtMs','subject','capabilitySha256'])&&
    host.status==='READY'&&typeof host.tester==='string'&&/^sha256:[a-f0-9]{64}$/.test(host.tester)&&
    host.expiresAtMs===expiry&&host.subject===f.subject&&sha(host.capabilitySha256),'Original host receipt refused');
  check(exact(identity,['project','email','subject','tester'])&&identity.project===p.project&&identity.email===f.email&&
    identity.subject===f.subject&&identity.tester===host.tester,'Original identity receipt refused');
  check(plan?.project===p.project&&plan.service===f.service&&plan.email===f.email&&plan.tester===host.tester&&
    Array.isArray(plan.privateRuntime)&&plan.privateRuntime.length===2&&plan.privateRuntime.every(id),'Original identity plan refused');
}
export function checkTemporarySecret(v,versions,policy){
  check(v?.name==='projects/'+p.projectNumber+'/secrets/'+capabilitySecret&&
    v.labels?.environment==='production'&&v.labels?.purpose==='occasion-free-test'&&
    v.replication?.userManaged?.replicas?.length===1&&v.replication.userManaged.replicas[0].location===p.region&&id(v.etag),
    'Temporary secret metadata differs');
  check(Array.isArray(versions)&&versions.length===1&&versions[0].name===v.name+'/versions/1'&&
    versions[0].state==='ENABLED','Temporary secret version differs');
  validateCapabilityPolicy(policy);
  return {etag:v.etag,created:v.createTime??null};
}
const kind='MADDONO_FIRST_FREE_RETIREMENT_V1';
const archiveState=(v)=>({kind,project:p.project,service:f.service,subject:f.subject,secret:capabilitySecret,expiresAtMs:expiry,
  host:v.host,secretPin:v.secret,protected:v.protected,phase:'RETIRING'});
export async function retireFirstFree({host,identity,plan,inspect,load,save,ask,deleteHost,deleteSecret,log=console.log}){
  checkOriginalReceipts(host,identity,plan);
  let current=await inspect();
  const originalReceipt=load();let prior=originalReceipt;
  check(current&&current.protected&&['host','secret'].every(k=>current[k]===null||typeof current[k]==='object'),'Retirement inventory refused');
  if(prior){
    check(exact(prior,['kind','project','service','subject','secret','expiresAtMs','host','secretPin','protected','phase'])&&
      ['RETIRING','RETIRED'].includes(prior.phase)&&prior.kind===kind&&prior.project===p.project&&prior.service===f.service&&
      prior.subject===f.subject&&prior.secret===capabilitySecret&&prior.expiresAtMs===expiry&&
      prior.host&&id(prior.host.uid)&&prior.secretPin&&id(prior.secretPin.etag),'Retirement receipt refused');
  }else{
    check(current.host&&current.secret,'Unrecorded missing temporary resource; review required');
    prior=archiveState(current);
  }
  const compare=(c)=>{
    check(isDeepStrictEqual(c.protected,prior.protected),'Protected production resources changed');
    check(!c.host||isDeepStrictEqual(c.host,prior.host),'Temporary service identity changed');
    check(!c.secret||isDeepStrictEqual(c.secret,prior.secretPin),'Temporary secret identity changed');
    check(!c.host||c.secret,'Temporary service exists without its original secret');
    if(prior.phase==='RETIRED')check(!c.host&&!c.secret,'Retired resource appeared again');
  };
  compare(current);
  if(prior.phase==='RETIRED'){
    log('MADDONO FIRST FREE TEST RETIRED / VERIFIED READ ONLY / PROTECTED RESOURCES UNCHANGED');return;
  }
  log('FIRST FREE TEST RETIREMENT PRECHECK / EXACT TEMPORARY SERVICE AND CAPABILITY SECRET');
  log('Delete only the completed test service and its one disposable GET-signature secret. Secret deletion is irreversible. Retain the account, valid catalog, original private authority, Worker, D1/R2 data and receipts.');
  check(await ask('Type '+phrase+' to continue: ')===phrase,'Cancelled');
  current=await inspect();compare(current);
  check(isDeepStrictEqual(load(),originalReceipt),'Retirement receipt changed');
  if(!originalReceipt){
    check(current.host&&current.secret,'Temporary resources changed before confirmation');
    save(prior);
  }
  if(current.host){
    await deleteHost(prior.host);
    current=await inspect();compare(current);
    check(current.host===null,'Temporary service deletion not confirmed');
    log('TEMPORARY FREE SERVICE REMOVED');
  }
  if(current.secret){
    // Delete only after proving the service absent; ETag guards the exact
    // already-reviewed secret against concurrent replacement.
    check(current.host===null,'Temporary service still exists');
    await deleteSecret(prior.secretPin);
    current=await inspect();compare(current);
    check(current.secret===null,'Temporary secret deletion not confirmed');
    log('TEMPORARY GET CAPABILITY SECRET REMOVED');
  }
  check(current.host===null&&current.secret===null,'Retirement incomplete');
  save({...prior,phase:'RETIRED'});
  log('MADDONO FIRST FREE TEST RETIRED / PROTECTED RESOURCES UNCHANGED / ACCOUNT RETAINED / NO D1 R2 PLAY OR WORKER WRITE');
}
function secureDir(path){
  const st=lstatSync(path);
  check(st.isDirectory()&&!st.isSymbolicLink()&&(st.mode&0o077)===0&&st.uid===process.getuid(),'Protected receipt directory refused');
}
function secureJson(path){
  const st=lstatSync(path);
  check(st.isFile()&&!st.isSymbolicLink()&&st.nlink===1&&(st.mode&0o077)===0&&st.uid===process.getuid()&&st.size<32768,'Protected receipt file refused');
  return JSON.parse(readFileSync(path,'utf8'));
}
function gcloud(args,stage){
  const r=spawnSync('gcloud',[...args,'--project='+p.project,'--quiet'],{encoding:'utf8',maxBuffer:4*1024*1024,timeout:180000});
  check(!r.error&&r.status===0,stage);return r.stdout;
}
const json=(args,stage)=>JSON.parse(gcloud([...args,'--format=json'],stage));
const region=['--region='+p.region];
const describe=name=>json(['run','services','describe',name,...region],'Service metadata read');
const runPolicy=name=>json(['run','services','get-iam-policy',name,...region],'Service IAM read');
const secretPolicy=name=>json(['secrets','get-iam-policy',name],'Secret IAM read');
const noPublic=policy=>check(Array.isArray(policy?.bindings??[])&&(policy.bindings??[]).every(b=>
  Array.isArray(b.members)&&b.members.every(m=>!['allUsers','allAuthenticatedUsers'].includes(m))),'Unexpected public IAM binding');
function makeInspector(host,plan){
  return async()=>{
    verifyProject(json(['projects','describe',p.project],'Production project read'));
    const privateRuntime=verifyPrivate(describe(p.service),runPolicy(p.service));
    check(isDeepStrictEqual(privateRuntime,plan.privateRuntime),'Original private service changed');
    const meta=describe(catalog);noPublic(runPolicy(catalog));
    check(meta?.metadata?.name===catalog&&id(meta.metadata.uid)&&meta.status?.latestReadyRevisionName===catalog+'-metadata-v1'&&
      meta.status.latestCreatedRevisionName===catalog+'-metadata-v1'&&meta.metadata.annotations?.['run.googleapis.com/invoker-iam-disabled']==='true','Catalog service changed');
    const projectPolicy=json(['projects','get-iam-policy',p.project],'Project IAM read');
    const runtimePolicy=secretPolicy(secretName),authorityPolicy=secretPolicy(p.secret);
    for(const pol of [projectPolicy,runtimePolicy,authorityPolicy])noFreeGrant(pol);
    check([projectPolicy,runtimePolicy,authorityPolicy].every(pol=>id(pol.etag)),'Protected policy metadata refused');
    const account=json(['iam','service-accounts','describe',f.email],'Dedicated identity read');
    check(accountSubject(account)===f.subject&&account.displayName==='Maddono first free library','Dedicated identity changed');
    const keys=json(['iam','service-accounts','keys','list','--iam-account='+f.email,'--managed-by=user'],'Dedicated keys read');
    const policy=json(['iam','service-accounts','get-iam-policy',f.email],'Dedicated direct policy read');
    check(Array.isArray(keys)&&keys.length===0&&Array.isArray(policy?.bindings??[])&&(policy.bindings??[]).length===0,'Unexpected dedicated IAM grant or key');
    const services=json(['run','services','list',...region],'Service inventory');
    check(Array.isArray(services)&&services.every(v=>id(v?.metadata?.name)),'Service inventory refused');
    const names=services.map(v=>v.metadata.name).sort();
    check(new Set(names).size===names.length&&names.includes(p.service)&&names.includes(catalog),'Protected service absent');
    const secretList=json(['secrets','list'],'Secret inventory');
    check(Array.isArray(secretList)&&secretList.every(v=>id(v?.name)),'Secret inventory refused');
    const secrets=secretList.map(v=>v.name.split('/').at(-1)).sort();
    check(new Set(secrets).size===secrets.length&&secrets.includes(secretName)&&secrets.includes(p.secret),'Protected secret absent');
    let hostPin=null,secretPin=null;
    if(names.includes(f.service)){
      const h=describe(f.service);noPublic(runPolicy(f.service));
      validateFreeService(h,{tester:host.tester,expiresAtMs:host.expiresAtMs,publicAccess:h.metadata?.annotations?.['run.googleapis.com/invoker-iam-disabled']==='true'});
      check(id(h.metadata.uid),'Temporary service UID refused');
      hostPin={uid:h.metadata.uid,revision:h.status.latestReadyRevisionName};
    }
    if(secrets.includes(capabilitySecret)){
      const v=json(['secrets','describe',capabilitySecret],'Temporary secret metadata read');
      secretPin=checkTemporarySecret(v,json(['secrets','versions','list',capabilitySecret],'Temporary versions read'),secretPolicy(capabilitySecret));
      // Refuse any other service in this region referring to the temporary
      // secret, including as an environment reference.
      for(const name of names.filter(n=>n!==f.service)){
        const body=JSON.stringify(describe(name).spec?.template??{});
        check(!body.includes(capabilitySecret),'Other service references temporary secret');
      }
    }
    return {host:hostPin,secret:secretPin,protected:{privateRuntime,catalog:[meta.metadata.uid,meta.status.latestReadyRevisionName],
      projectPolicy:projectPolicy.etag,runtimePolicy:runtimePolicy.etag,authorityPolicy:authorityPolicy.etag,
      services:names.filter(n=>n!==f.service),secrets:secrets.filter(n=>n!==capabilitySecret),subject:f.subject}};
  };
}
async function main(){
  check(process.platform!=='win32'&&process.stdin.isTTY&&process.argv.length===2,'Interactive Cloud Shell required');
  process.umask(0o077);
  const state=join(homedir(),'.syriac-occasion-production-v1'),identityDir=join(state,'first-free-library-identity');
  secureDir(state);secureDir(identityDir);
  const host=secureJson(join(state,'first-free-host-v1.json')),identity=secureJson(join(identityDir,'identity.json')),plan=secureJson(join(identityDir,'plan.json'));
  const receipt=join(state,'first-free-retirement-v1.json'),lock=join(state,'first-free-retirement-v1.lock');
  check(!existsSync(receipt+'.tmp'),'Incomplete retirement receipt, preserve it');
  mkdirSync(lock,{mode:0o700});let rl;
  try{
    rl=createInterface({input:process.stdin,output:process.stdout});
    const inspect=makeInspector(host,plan);
    await retireFirstFree({host,identity,plan,inspect,
      load:()=>existsSync(receipt)?secureJson(receipt):null,
      save:v=>{writeFileSync(receipt+'.tmp',JSON.stringify(v,null,2)+'\n',{flag:'wx',mode:0o600});renameSync(receipt+'.tmp',receipt);},
      ask:q=>rl.question(q),
      deleteHost:async pin=>{
        // Repeat exact service verification immediately before the delete.
        const h=describe(f.service);
        validateFreeService(h,{tester:host.tester,expiresAtMs:host.expiresAtMs,publicAccess:h.metadata?.annotations?.['run.googleapis.com/invoker-iam-disabled']==='true'});
        check(h.metadata.uid===pin.uid&&h.status.latestReadyRevisionName===pin.revision,'Temporary service changed before delete');
        gcloud(['run','services','delete',f.service,...region],'Temporary service delete');
      },
      deleteSecret:async pin=>{
        const v=json(['secrets','describe',capabilitySecret],'Temporary secret metadata read');
        check(isDeepStrictEqual(checkTemporarySecret(v,json(['secrets','versions','list',capabilitySecret],'Temporary versions read'),secretPolicy(capabilitySecret)),pin),'Temporary secret changed before delete');
        gcloud(['secrets','delete',capabilitySecret,'--etag='+pin.etag],'Temporary secret delete');
      }});
  }finally{rl?.close();rmdirSync(lock);}
}
if(process.argv[1]&&resolve(process.argv[1])===fileURLToPath(import.meta.url))
  try{await main();}catch(e){console.error('STOP: First free retirement refused ('+(/^[A-Za-z0-9 /.:;-]{1,100}$/.test(e?.message??'')?e.message:'precheck')+'). Preserve all receipts; do not retry writes blindly.');process.exitCode=1;}
