// Run in the existing authenticated Cloud Shell; no service account key or IAM/Play write.
import {execFileSync} from 'node:child_process';
import {mkdirSync,lstatSync,writeFileSync,unlinkSync,openSync,closeSync,constants} from 'node:fs';
import {homedir} from 'node:os';
import {join} from 'node:path';
import {createInterface} from 'node:readline/promises';
import {PROJECT,PROJECT_ID,ACCOUNT,SUBJECT,hex,makeChallenge,parseChallenge,unwrap,observe,mint,decode,testMintPermission} from './integrity-diagnostic-core.mjs';

process.umask(0o077);
const root=join(homedir(),'.syriac-occasion-integrity-v2');
const stop=message=>{throw Error(message);};
const gcloud=(...args)=>{
  try{return execFileSync('gcloud',[...args,'--project='+PROJECT_ID,'--quiet','--verbosity=error'],{
    encoding:'utf8',timeout:30000,maxBuffer:1024*1024,stdio:['ignore','pipe','pipe']}).trim();}
  catch{stop('gcloud read refused; check existing Cloud Shell session.');}
};
function resourceCheck(){
  const p=JSON.parse(gcloud('projects','describe',PROJECT_ID,'--format=json'));
  if(p.projectId!==PROJECT_ID||String(p.projectNumber)!==PROJECT||p.lifecycleState!=='ACTIVE')stop('Project identity mismatch.');
  const a=JSON.parse(gcloud('iam','service-accounts','describe',ACCOUNT,'--format=json'));
  if(a.email!==ACCOUNT||String(a.uniqueId)!==SUBJECT||a.disabled===true)stop('Read service account identity mismatch.');
  const enabled=JSON.parse(gcloud('services','list','--enabled','--format=json'));
  if(!Array.isArray(enabled)||!['playintegrity.googleapis.com','iamcredentials.googleapis.com'].every(n=>enabled.some(v=>v?.config?.name===n)))
    stop('Required existing APIs are not enabled; no API change.');
}
async function confirm(phrase){
  if(!process.stdin.isTTY||!process.stdout.isTTY)stop('Interactive operator terminal required.');
  const rl=createInterface({input:process.stdin,output:process.stdout});
  try{if(await rl.question('Type '+phrase+' to continue: ')!==phrase)stop('Cancelled.');}finally{rl.close();}
}
function privateDir(path,create=false){
  if(create)mkdirSync(path,{mode:0o700});
  const s=lstatSync(path);
  if(!s.isDirectory()||s.isSymbolicLink()||(s.mode&0o077)!==0||s.uid!==process.getuid())stop('Private directory refused.');
}
function initRoot(){
  try{privateDir(root,true);}catch(e){if(e.code!=='EEXIST')throw e;}
  privateDir(root);
}
function readBounded(path,cap,privateOnly=false){
  const fd=openSync(path,constants.O_RDONLY|constants.O_NOFOLLOW|constants.O_NONBLOCK);
  try{
    const s=lstatSync(path);
    const {fstatSync,readSync}=fs;
    const f=fstatSync(fd);
    if(!f.isFile()||s.isSymbolicLink()||s.ino!==f.ino||s.dev!==f.dev||f.size<1||f.size>cap||
      f.uid!==process.getuid()||f.nlink!==1||(privateOnly&&(f.mode&0o077)!==0))stop('File refused.');
    const out=Buffer.alloc(f.size+1);let total=0,n;
    while(total<out.length&&(n=readSync(fd,out,total,out.length-total,null))>0)total+=n;
    if(total!==f.size)stop('File changed.');
    return out.subarray(0,total);
  }finally{closeSync(fd);}
}
import * as fs from 'node:fs';
const write=(path,data)=>writeFileSync(path,data,{flag:'wx',mode:0o600});
const access=()=>mint(gcloud('auth','print-access-token'));
async function main(){
  const [mode,id,...extra]=process.argv.slice(2);
  if(extra.length||!['preflight','diagnose-access','prepare','decode'].includes(mode)||(mode==='decode'?!hex(id):id!==undefined))stop('Use preflight, diagnose-access, prepare, or decode SESSION_ID.');
  if(process.platform==='win32'||typeof process.getuid!=='function')stop('Use existing Linux Cloud Shell.');
  if(mode==='preflight'){
    resourceCheck();
    console.log('Exact production project/API/read account verified. Test short-lived Play Integrity-only impersonation; no Play request or IAM change.');
    await confirm('CHECK HELD INTEGRITY READ ACCESS');
    await access();
    console.log('HELD INTEGRITY READ ACCESS READY / SHORT-LIVED SCOPE ONLY / NO PLAY ACCESS / NO IAM CHANGE');
    return;
  }
  if(mode==='diagnose-access'){
    resourceCheck();
    console.log('Exact production project/API/read account verified. Query only effective IAM permission on the existing read account; no impersonation or Play call.');
    await confirm('DIAGNOSE HELD INTEGRITY READ ACCESS');
    const granted=await testMintPermission(gcloud('auth','print-access-token'));
    console.log('IAM_GET_ACCESS_TOKEN_PERMISSION='+ (granted?'GRANTED':'NOT_GRANTED'));
    console.log('HELD INTEGRITY ACCESS DIAGNOSTIC COMPLETE / NO SERVICE ACCOUNT TOKEN MINT / NO IAM CHANGE / NO PLAY ACCESS');
    return;
  }
  initRoot();
  if(mode==='prepare'){
    resourceCheck();
    await confirm('PREPARE HELD INTEGRITY CHALLENGE');
    await access(); // Never retain an access token in the session.
    const c=makeChallenge(), dir=join(root,c.value.id);
    privateDir(dir,true);
    write(join(dir,'receiver-private.pem'),c.privateKey);
    write(join(dir,'challenge.json'),c.bytes);
    console.log('SESSION_ID='+c.value.id+'\nPUBLIC_CHALLENGE='+join(dir,'challenge.json'));
    console.log('EXPIRES_AT='+new Date(c.value.expiresAt).toISOString());
    console.log('Download challenge.json ONLY. Keep receiver-private.pem private in Cloud Shell. No Play request.');
    return;
  }
  const dir=join(root,id);
  privateDir(dir);
  const bytes=readBounded(join(dir,'challenge.json'),4096,true);
  if(parseChallenge(bytes).id!==id)stop('Session identity mismatch.');
  const envelope=readBounded(join(dir,'proof.json'),100000);
  const keyPath=join(dir,'receiver-private.pem');
  const privateKey=readBounded(keyPath,8192,true);
  try{
    resourceCheck();
    await confirm('DECODE HELD INTEGRITY PROOF ONCE');
    const scoped=await access();
    // Lock before decrypt/decode; a crash or refusal never silently repeats a request.
    write(join(dir,'decode-attempt.lock'),'CONSUMED_OR_PENDING\n');
    let result;
    try{
      const token=unwrap({bytes,privateKey,envelope});
      const response=await decode(token,scoped);
      result=observe(response,bytes);
      write(join(dir,'public-observation.json'),JSON.stringify(result,null,2)+'\n');
    }finally{unlinkSync(keyPath);}
    console.log(JSON.stringify(result));
    console.log('HELD INTEGRITY DIAGNOSTIC OBSERVATION ONLY / NO ADMISSION / NO PLAY WRITE / NO CLOUD RESOURCE CHANGE / GATE HELD');
  }finally{privateKey.fill(0);}
}
main().catch(e=>{
  // Do not leak provider bodies, token, keys, command output or paths through exceptions.
  const allowed=['gcloud read refused; check existing Cloud Shell session.','Project identity mismatch.','Read service account identity mismatch.',
    'Required existing APIs are not enabled; no API change.','Cancelled.','Interactive operator terminal required.'];
  const message=allowed.includes(e?.message)||/^Provider HTTP [1-5][0-9]{2}$/.test(e?.message??'')?e.message:'Diagnostic operation refused.';
  console.error('STOP: '+message+' Preserve session and report only this status; do not retry blindly.');
  process.exitCode=1;
});
