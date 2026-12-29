// Separate, operator-confirmed, expiring IAM grant; never calls Play or mints a service-account token.
import {execFileSync} from 'node:child_process';
import {createInterface} from 'node:readline/promises';
import {mkdirSync,lstatSync,readFileSync,writeFileSync,existsSync} from 'node:fs';
import {homedir} from 'node:os';
import {join} from 'node:path';
import {pathToFileURL} from 'node:url';
import {PROJECT,PROJECT_ID,ACCOUNT,SUBJECT,testMintPermission} from './integrity-diagnostic-core.mjs';

export const PERMISSION='iam.serviceAccounts.getAccessToken';
export const ROLE_ID='maddonoHeldIntegrityTokenMintV2';
export const ROLE_NAME='projects/'+PROJECT_ID+'/roles/'+ROLE_ID;
export const ROLE=Object.freeze({title:'Held Maddono Integrity token mint V2',
  description:'Single permission for expiring operator-only Integrity diagnostic access.',
  includedPermissions:Object.freeze([PERMISSION]),stage:'GA'});
export const ACCESS_MS=90*60_000;
const IAM='https://iam.googleapis.com/v1/';
const SERVICE=IAM+'projects/'+PROJECT_ID+'/serviceAccounts/'+SUBJECT;
const ROLE_URL=IAM+ROLE_NAME;
const receiptRoot=join(homedir(),'.syriac-occasion-integrity-v2-access');
const receiptPath=join(receiptRoot,'grant-plan.json');
const record=v=>v!==null&&typeof v==='object'&&!Array.isArray(v);
const exact=(v,keys)=>record(v)&&Object.keys(v).sort().join(',')===keys.slice().sort().join(',');
const refuse=()=>{throw Error('Held access contract refused.');};
const require=(ok)=>{if(!ok)refuse();};

export function userMember(email){
  require(typeof email==='string'&&email.length<=254&&/^[A-Za-z0-9._+%-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}$/.test(email)&&
    !email.toLowerCase().endsWith('.gserviceaccount.com'));
  return 'user:'+email;
}
export function makePlan(email,now=Date.now()){
  require(Number.isSafeInteger(now)&&now>0);
  return {project:PROJECT_ID,subject:SUBJECT,role:ROLE_NAME,member:userMember(email),
    issuedAt:new Date(now).toISOString(),expiresAt:new Date(now+ACCESS_MS).toISOString()};
}
export function bindingFor(p){
  require(exact(p,['project','subject','role','member','issuedAt','expiresAt'])&&
    p.project===PROJECT_ID&&p.subject===SUBJECT&&p.role===ROLE_NAME&&typeof p.member==='string'&&
    p.member===userMember(p.member.slice(5)));
  const issued=Date.parse(p.issuedAt),expiry=Date.parse(p.expiresAt);
  require(Number.isFinite(issued)&&expiry-issued===ACCESS_MS&&
    new Date(issued).toISOString()===p.issuedAt&&new Date(expiry).toISOString()===p.expiresAt);
  return {role:ROLE_NAME,members:[p.member],condition:{
    title:'maddono_integrity_v2_temporary',description:'Expires automatically; diagnostic only.',
    expression:'request.time < timestamp("'+p.expiresAt+'")'}};
}
export function checkedPolicy(p){
  require(record(p)&&Object.keys(p).every(k=>['version','etag','bindings','auditConfigs'].includes(k))&&
    typeof p.etag==='string'&&p.etag.length>0&&p.etag.length<1024&&
    (p.version===undefined||[0,1,3].includes(p.version))&&
    (p.auditConfigs===undefined||(Array.isArray(p.auditConfigs)&&p.auditConfigs.length===0))&&
    (p.bindings===undefined||Array.isArray(p.bindings)));
  return p;
}
export function emptyPolicy(p){return (checkedPolicy(p).bindings??[]).length===0;}
export function exactBinding(p,b){
  checkedPolicy(p);
  const actual=p.bindings?.[0];
  return p.version===3&&p.bindings?.length===1&&exact(actual,['role','members','condition'])&&
    actual.role===b.role&&Array.isArray(actual.members)&&actual.members.length===1&&actual.members[0]===b.members[0]&&
    exact(actual.condition,['title','description','expression'])&&
    Object.keys(b.condition).every(k=>actual.condition[k]===b.condition[k]);
}
export function validateRole(r){
  require(record(r)&&r.name===ROLE_NAME&&r.title===ROLE.title&&r.description===ROLE.description&&
    r.stage===ROLE.stage&&r.deleted!==true&&Array.isArray(r.includedPermissions)&&
    r.includedPermissions.length===1&&r.includedPermissions[0]===PERMISSION);
}
export function validateSupport(values){
  require(Array.isArray(values)&&values.length===1&&values[0]?.name===PERMISSION&&
    !values[0].onlyInPredefinedRoles&&!values[0].apiDisabled&&
    (values[0].customRolesSupportLevel===undefined||values[0].customRolesSupportLevel==='SUPPORTED'));
}
export async function call(token,url,method,body,fetchImpl=fetch,allowMissing=false){
  require(typeof token==='string'&&/^[!-~]{20,8192}$/.test(token));
  const res=await fetchImpl(url,{method,redirect:'error',signal:AbortSignal.timeout(30_000),
    headers:{authorization:'Bearer '+token,'content-type':'application/json'},
    ...(body===undefined?{}:{body:JSON.stringify(body)})});
  if(allowMissing&&res.status===404){await res.body?.cancel();return null;}
  if(res.status!==200){await res.body?.cancel();throw Error('Provider HTTP '+res.status);}
  const reader=res.body.getReader(),parts=[];let length=0;
  try{for(;;){const {done,value}=await reader.read();if(done)break;length+=value.byteLength;
    if(length>131072){await reader.cancel();refuse();}parts.push(value);}
    return JSON.parse(Buffer.concat(parts).toString('utf8'));
  }finally{reader.releaseLock();}
}
export const policyGet=(token,fetchImpl=fetch)=>call(token,SERVICE+':getIamPolicy','POST',
  {options:{requestedPolicyVersion:3}},fetchImpl);
export const roleGet=(token,fetchImpl=fetch)=>call(token,ROLE_URL,'GET',undefined,fetchImpl,true);
export const roleCreate=(token,fetchImpl=fetch)=>call(token,IAM+'projects/'+PROJECT_ID+'/roles','POST',
  {roleId:ROLE_ID,role:ROLE},fetchImpl);
export function policySet(token,prior,binding,remove=false,fetchImpl=fetch){
  // Fail closed if the SA isn't precisely its original empty state or our own single binding.
  require(remove?exactBinding(prior,binding):emptyPolicy(prior));
  return call(token,SERVICE+':setIamPolicy','POST',
    {policy:{version:3,etag:prior.etag,bindings:remove?[]:[binding]}},fetchImpl);
}
const gcloud=(...args)=>{
  try{return execFileSync('gcloud',[...args,'--project='+PROJECT_ID,'--quiet','--verbosity=error'],{
    encoding:'utf8',timeout:60000,maxBuffer:1024*1024,stdio:['ignore','pipe','pipe']}).trim();}
  catch{throw Error('gcloud read refused.');}
};
function identity(){
  const p=JSON.parse(gcloud('projects','describe',PROJECT_ID,'--format=json'));
  require(p.projectId===PROJECT_ID&&String(p.projectNumber)===PROJECT&&p.lifecycleState==='ACTIVE');
  const a=JSON.parse(gcloud('iam','service-accounts','describe',ACCOUNT,'--format=json'));
  require(a.email===ACCOUNT&&String(a.uniqueId)===SUBJECT&&a.disabled!==true);
  const enabled=JSON.parse(gcloud('services','list','--enabled','--format=json'));
  require(Array.isArray(enabled)&&['playintegrity.googleapis.com','iamcredentials.googleapis.com'].every(n=>enabled.some(v=>v?.config?.name===n)));
  const config=JSON.parse(gcloud('config','list','--format=json'));
  const active=gcloud('auth','list','--filter=status:ACTIVE','--format=value(account)');
  userMember(active);
  require(config.core?.account===active&&
    !config.auth?.impersonate_service_account&&!config.auth?.access_token_file&&!config.auth?.credential_file_override&&
    !config.auth?.disable_credentials&&
    !process.env.CLOUDSDK_AUTH_IMPERSONATE_SERVICE_ACCOUNT&&!process.env.CLOUDSDK_AUTH_ACCESS_TOKEN&&
    !process.env.CLOUDSDK_AUTH_ACCESS_TOKEN_FILE&&!process.env.CLOUDSDK_AUTH_CREDENTIAL_FILE_OVERRIDE);
  return active;
}
const tokenFor=email=>gcloud('auth','print-access-token','--account='+email);
async function confirm(phrase){
  require(process.stdin.isTTY&&process.stdout.isTTY);
  const rl=createInterface({input:process.stdin,output:process.stdout});
  try{if(await rl.question('Type '+phrase+' to continue: ')!==phrase)throw Error('Cancelled.');}finally{rl.close();}
}
function checkedDir(){
  const s=lstatSync(receiptRoot);
  require(s.isDirectory()&&!s.isSymbolicLink()&&(s.mode&0o077)===0&&s.uid===process.getuid());
}
function save(name,data){checkedDir();writeFileSync(join(receiptRoot,name),JSON.stringify(data,null,2)+'\n',{flag:'wx',mode:0o600});}
function loadPlan(){
  checkedDir();const s=lstatSync(receiptPath);
  require(s.isFile()&&!s.isSymbolicLink()&&s.nlink===1&&(s.mode&0o077)===0&&s.uid===process.getuid()&&s.size<4096);
  const p=JSON.parse(readFileSync(receiptPath,'utf8'));bindingFor(p);return p;
}
async function main(){
  process.umask(0o077);
  require(process.platform!=='win32'&&typeof process.getuid==='function'&&process.argv.length===3);
  const mode=process.argv[2];require(['grant','revoke'].includes(mode));
  const email=identity(), token=tokenFor(email);
  if(mode==='grant'){
    require(!existsSync(receiptRoot));
    require(!(await testMintPermission(token)));
    const before=await policyGet(token);require(emptyPolicy(before));
    require(await roleGet(token)===null);
    validateSupport(JSON.parse(gcloud('iam','list-testable-permissions',
      '//iam.googleapis.com/projects/'+PROJECT_ID+'/serviceAccounts/'+SUBJECT,
      '--filter=name='+PERMISSION,'--format=json')));
    console.log('HELD INTEGRITY TEMPORARY ACCESS PRECHECK / NO EFFECTIVE MINT PERMISSION / EMPTY DIRECT POLICY / NEW SINGLE-PERMISSION ROLE');
    console.log('Operator (verify locally, do not share): '+email);
    console.log('Target: '+ACCOUNT+' / single permission '+PERMISSION+' / 90 minutes maximum.');
    console.log('Creates one custom role definition in the project, grants only on this service account. No project-level binding, no keys, no Play or gate change. Explicit removal after test; role definition remains for review.');
    await confirm('GRANT TEMPORARY MADDONO INTEGRITY TOKEN MINT');
    require(identity()===email);
    const fresh=tokenFor(email), again=await policyGet(fresh);
    require(emptyPolicy(again)&&again.etag===before.etag&&await roleGet(fresh)===null&&!(await testMintPermission(fresh)));
    const plan=makePlan(email), binding=bindingFor(plan);
    mkdirSync(receiptRoot,{mode:0o700});save('grant-plan.json',plan);
    console.log('GRANT PLAN PRESERVED / EXPIRES_AT='+plan.expiresAt);
    validateRole(await roleCreate(fresh));
    validateRole(await roleGet(fresh));save('role-created.json',{role:ROLE_NAME});
    console.log('SINGLE-PERMISSION ROLE CREATED AND VERIFIED');
    const last=await policyGet(fresh);require(emptyPolicy(last)&&last.etag===before.etag&&Date.now()<Date.parse(plan.expiresAt));
    require(exactBinding(await policySet(fresh,last,binding),binding));
    require(exactBinding(await policyGet(fresh),binding));
    save('binding-verified.json',{expiresAt:plan.expiresAt,role:ROLE_NAME});
    console.log('HELD INTEGRITY TEMPORARY ACCESS GRANTED / EXACT CONDITIONAL SINGLE-ACCOUNT BINDING VERIFIED');
    console.log('EXPIRES_AT='+plan.expiresAt+' / NO SERVICE ACCOUNT TOKEN MINT / NO PLAY ACCESS / NO PRODUCTION GATE CHANGE');
    return;
  }
  const plan=loadPlan(), binding=bindingFor(plan);
  require(plan.member===userMember(email));validateRole(await roleGet(token));
  const before=await policyGet(token);
  if(emptyPolicy(before)){console.log('HELD INTEGRITY TEMPORARY BINDING ABSENT / NO IAM CHANGE');return;}
  require(exactBinding(before,binding));
  console.log('Remove only the exact recorded conditional binding from the dedicated read service account. Custom role definition retained, no other policy changes.');
  await confirm('REVOKE TEMPORARY MADDONO INTEGRITY TOKEN MINT');
  require(identity()===email);
  const fresh=tokenFor(email), again=await policyGet(fresh);
  require(again.etag===before.etag&&exactBinding(again,binding));
  require(emptyPolicy(await policySet(fresh,again,binding,true)));
  require(emptyPolicy(await policyGet(fresh)));
  save('binding-removed.json',{role:ROLE_NAME,removedAt:new Date().toISOString()});
  console.log('HELD INTEGRITY TEMPORARY BINDING REMOVED / EMPTY DIRECT POLICY VERIFIED / ROLE DEFINITION RETAINED / NO PLAY ACCESS');
}
if(process.argv[1]&&pathToFileURL(process.argv[1]).href===import.meta.url){
  main().catch(e=>{
    const msg=['Cancelled.','gcloud read refused.'].includes(e?.message)||/^Provider HTTP [1-5][0-9]{2}$/.test(e?.message??'')?e.message:'Held access contract refused.';
    console.error('STOP: '+msg+' Preserve local receipt and existing resources; do not retry blindly.');
    process.exitCode=1;
  });
}
