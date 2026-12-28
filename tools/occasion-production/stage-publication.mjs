// Windows author-side staging. Requires exact signed catalog, fresh local
// archive verification and a separate explicit upload approval.
import {existsSync,lstatSync,readFileSync,writeFileSync,mkdirSync,realpathSync,renameSync,rmdirSync,mkdtempSync,rmSync} from 'node:fs';
import {spawnSync} from 'node:child_process';
import {resolve,join} from 'node:path';
import {fileURLToPath} from 'node:url';
import {tmpdir} from 'node:os';
import {isDeepStrictEqual} from 'node:util';
import {Writable} from 'node:stream';
import {createInterface} from 'node:readline/promises';
import {production as p} from './deployment-identity.mjs';
import {rpcPhase} from './rpc-contract.mjs';
import {exactReceipt,stateValue,matches,verifyHeldResources,makeApi} from './deploy-held-bridge.mjs';
import {makeLedgerQuery,receiptValue,verifyClosedSchema} from './prepare-closed-ledger.mjs';
import {loadCatalogReview,parseReviewArguments,catalogReviewDirectoryName} from '../prepare-occasion-catalog-draft.mjs';
import {firstCatalogPayload} from '../sign-occasion-production-catalog.mjs';
import {digest,hashHex,readFirstEnvelope,firstArchiveKey,catalogObjectKey} from './publication-envelope.mjs';
import {createPublicationStorage,verifyObject} from './publication-r2.mjs';

const check=(v,m)=>{if(!v)throw Error(m);};
function plainDir(path){
  const s=lstatSync(path);
  check(s.isDirectory()&&!s.isSymbolicLink()&&realpathSync(path).toLowerCase()===resolve(path).toLowerCase(),'Redirected directory refused.');
}
function plainFile(path,max){
  const s=lstatSync(path);check(s.isFile()&&!s.isSymbolicLink()&&s.size>0&&s.size<=max,'Local artifact refused.');
  const bytes=readFileSync(path);check(bytes.length===s.size,'Local file changed.');return bytes;
}
function localPlan(params){
  check(params.length===5&&['--inspect','--diagnose','--upload'].includes(params[0])&&hashHex(params[4]),'Use --inspect, --diagnose or --upload RUN_ID SHA370 SHA379 PAYLOAD_SHA256.');
  const opts=parseReviewArguments(['--local-verified-run',...params.slice(1,4)]);
  const {runRoot,review}=loadCatalogReview(opts);
  const verified=join(runRoot,'verified'),reviewDir=join(runRoot,catalogReviewDirectoryName(review)),signing=join(runRoot,'first-production-catalog-signing');
  for(const dir of [runRoot,verified,reviewDir,signing])plainDir(dir);
  const retained=JSON.parse(plainFile(join(reviewDir,'unsigned-publication-review.json'),2*1024*1024));
  const payload=firstCatalogPayload(retained,review);
  check(digest(payload)===params[4]&&plainFile(join(signing,'catalog.json'),2*1024*1024).equals(payload),'Local approved catalog differs.');
  const bytes=plainFile(join(signing,'signed-catalog-envelope.json'),4*1024*1024+1024);
  const signed=readFirstEnvelope(bytes,params[4]);
  check(isDeepStrictEqual(signed.review.catalog,review.catalog),'Signed catalog differs from reviewed local archives.');
  const archives=review.catalog.entries.map(e=>{
    const key=firstArchiveKey(e),body=plainFile(join(verified,key),128*1024*1024);
    check(body.length===e.artifact.downloadSizeBytes&&digest(body)===e.artifact.archiveSha256.slice(7),'Archive changed after verification.');
    return {key,body,sha:e.artifact.archiveSha256.slice(7),size:body.length};
  });
  const objects=[...archives,{key:signed.catalogKey,body:bytes,sha:signed.envelopeSha,size:bytes.length}];
  return {runRoot,runId:opts.runId,payloadSha:signed.payloadSha,envelopeSha:signed.envelopeSha,objects};
}
// The receipt binds all exact bytes and target identities, contains no key,
// title, translation, signature bytes or credentials. A signed catalog is
// not upload approval; explicit author confirmation remains mandatory.
function stageInspection({plan,storage,load,log}){
  check(/^[a-f0-9]{32}$/.test(plan?.runId??'')&&hashHex(plan.payloadSha)&&hashHex(plan.envelopeSha)&&
    Array.isArray(plan.objects)&&plan.objects.length===3&&plan.objects.every((o,i)=>Buffer.isBuffer(o.body)&&
      hashHex(o.sha)&&Number.isSafeInteger(o.size)&&o.size>0&&o.size<=128*1024*1024&&o.size===o.body.length&&digest(o.body)===o.sha&&
      (i<2?o.key==='occasion-'+[370,379][i]+'-'+o.sha+'.zip':
        o.sha===plan.envelopeSha&&o.key===catalogObjectKey(plan.payloadSha,plan.envelopeSha))), 'Staging plan refused.');
  const entries=plan.objects.map(({key,sha,size})=>({key,sha,size}));
  const state=phase=>({kind:'OCCASION_PRODUCTION_FIRST_STAGE_V1',accountId:p.accountId,bucket:p.bucket,
    databaseId:p.databaseId,runId:plan.runId,payloadSha:plan.payloadSha,envelopeSha:plan.envelopeSha,objects:entries,phase});
  const prior=load();
  check(!prior||(['STAGING','STAGED'].includes(prior.phase)&&isDeepStrictEqual(prior,state(prior.phase))),'Staging receipt differs.');
  log('LOCAL STAGING RECEIPT: '+(prior?.phase??'ABSENT'));
  async function inspect(){
    const rows=await storage.inventory();
    check(rows.length<=entries.length&&rows.every(r=>entries.slice(0,rows.length).some(e=>e.key===r.key&&e.size===r.size)),'Unknown, out-of-order or mismatched production object.');
    log('R2 EXPECTED OBJECTS FOUND: '+rows.length+'/3');
    for(const r of rows){const i=entries.findIndex(e=>e.key===r.key),e=entries[i],label=['370','379','CATALOG'][i];
      log('READBACK: '+label);await verifyObject(storage,e.key,e.size,e.sha);log('DIGEST VERIFIED: '+label);}
    return new Set(rows.map(r=>r.key));
  }
  return {entries,state,prior,inspect};
}
export async function diagnoseObjects({plan,storage,load,preflight,log=console.log}){
  const {entries,prior,inspect}=stageInspection({plan,storage,load,log});
  log('DIAGNOSTIC: CHECKING CLOSED PRODUCTION RESOURCE IDENTITIES');
  await preflight();
  log('DIAGNOSTIC: CHECKING R2 INVENTORY AND EXACT BYTES');
  const existing=await inspect();
  for(const [i,label] of ['370','379','CATALOG'].entries())log('OBJECT '+label+': '+(existing.has(entries[i].key)?'DIGEST VERIFIED':'MISSING'));
  check(prior||existing.size===0,'Unrecorded production objects; preserve for review.');
  check(prior?.phase!=='STAGED'||existing.size===entries.length,'Recorded staged object missing.');
  log('READ ONLY STAGING DIAGNOSTIC / VERIFIED OBJECTS: '+existing.size+'/3 / GATE CLOSED');
  return {receipt:prior?.phase??'ABSENT',verified:existing.size};
}
export async function stageObjects({plan,storage,load,save,confirm,preflight,log=console.log}){
  const {entries,state,prior,inspect}=stageInspection({plan,storage,load,log});
  log('STAGING: CHECKING CLOSED BASELINE');
  await preflight();
  log('STAGING: CHECKING EXISTING OBJECTS');
  let existing=await inspect();
  check(prior||existing.size===0,'Unrecorded production objects; preserve for review.');
  if(prior?.phase==='STAGED'){
    check(existing.size===entries.length,'Recorded staged object missing.');
    log('FIRST PRODUCTION OBJECTS VERIFIED / NO WRITE');return;
  }
  check(await confirm()===true,'Staging cancelled.');
  log('STAGING: RECHECKING CLOSED BASELINE AFTER CONFIRMATION');
  await preflight();
  log('STAGING: RECHECKING INVENTORY AFTER CONFIRMATION');
  existing=await inspect();
  check(prior||existing.size===0,'Production bucket changed before staging.');
  // Recheck local bytes before first write; conditionally create only missing
  // objects, catalog last. A lost PUT response is handled by later readback.
  check(plan.objects.every(o=>o.body.length===o.size&&digest(o.body)===o.sha),'Local staging bytes changed.');
  if(!prior){log('STAGING: SAVING LOCAL INTENT');save(state('STAGING'));}
  for(const [i,o] of plan.objects.entries()){
    if(!existing.has(o.key)){
      const label=['370','379','CATALOG'][i];
      log('STAGING: CONDITIONAL CREATE '+label);
      await storage.put(o.key,o.body);
      log('STAGING: READBACK '+label);
      await verifyObject(storage,o.key,o.size,o.sha);
      log('STAGING: DIGEST VERIFIED '+label);
    }
  }
  log('STAGING: FINAL FULL INVENTORY CHECK');
  check((await inspect()).size===entries.length,'Incomplete production inventory.');
  log('STAGING: FINAL CLOSED BASELINE CHECK');
  await preflight();
  log('STAGING: SAVING FINAL RECEIPT');
  save(state('STAGED'));
  log('FIRST PRODUCTION OBJECTS STAGED / FULL DIGEST READBACK / GATE CLOSED');
}
async function hidden(prompt){
  check(process.stdin.isTTY&&process.stdout.isTTY,'Interactive author terminal required.');
  process.stdout.write(prompt);
  const sink=new Writable({write(_b,_e,cb){cb();}});
  const rl=createInterface({input:process.stdin,output:sink,terminal:true,historySize:0});
  try{return await rl.question('');}finally{rl.close();process.stdout.write('\n');}
}
async function main(){
  const plan=localPlan(process.argv.slice(2));
  for(const o of plan.objects)console.log('STAGING OBJECT: '+o.key+' / bytes='+o.size);
  console.log('CATALOG_PAYLOAD_SHA256='+plan.payloadSha+'\nCATALOG_ENVELOPE_SHA256='+plan.envelopeSha);
  if(process.argv[2]==='--inspect'){console.log('SIGNED LOCAL PUBLICATION INSPECTED / NO CLOUD OR KEY ACCESS');return;}
  const diagnose=process.argv[2]==='--diagnose';
  check(process.platform==='win32'&&process.env.LOCALAPPDATA&&process.stdin.isTTY&&process.stdout.isTTY,'Use interactive Windows author terminal.');
  const folder=join(process.env.LOCALAPPDATA,'SyriacPlatform','OccasionProduction-v1'),lock=join(folder,'first-publication.lock'),file=join(folder,'first-publication-stage.json');
  const read=name=>JSON.parse(plainFile(join(folder,name),32768));
  check(matches(read('cloudflare.json'),exactReceipt)&&matches(read('held-bridge.json'),stateValue('READY'))&&
    matches(read('closed-ledger.json'),receiptValue('READY'))&&matches(read('closed-bridge.json'),{
      kind:'OCCASION_PRODUCTION_CLOSED_BRIDGE_V1',databaseId:p.databaseId,worker:p.worker,authoritySha256:p.authoritySha256,phase:'READY'}),'Production resource receipts refused.');
  mkdirSync(lock);
  let work;
  try{
    work=mkdtempSync(join(tmpdir(),'syriac-stage-publication-'));
    const authRun=spawnSync('cmd.exe',['/d','/s','/c','npx.cmd --yes wrangler@4.177.0 auth token --json'],
      {cwd:work,encoding:'utf8',env:{...process.env,CLOUDFLARE_ACCOUNT_ID:p.accountId},maxBuffer:8*1024*1024});
    check(!authRun.error&&authRun.status===0,'Wrangler authentication refused.');
    let auth;try{auth=JSON.parse(authRun.stdout);}catch{throw Error('Wrangler authentication refused.');}
    check(['oauth','api_token'].includes(auth?.type),'Wrangler bearer required.');
    const api=makeApi(auth.token),query=makeLedgerQuery(auth.token,globalThis.fetch,{readOnly:true});auth=null;
    const preflight=async()=>{
      check(await verifyHeldResources(api,rpcPhase),'Production Worker missing.');
      await verifyClosedSchema(query);
      for(const route of ['probe','closed','batch']){
        const r=await fetch(p.workerUrl.replace(/probe$/,route),{method:'POST',headers:{'Content-Type':'application/json'},body:'{}',redirect:'error',signal:AbortSignal.timeout(15000)});
        await r.body?.cancel();check(r.status===401,'Production bridge anonymous refusal missing.');
      }
    };
    await preflight();
    // Preserve an interrupted atomic receipt write: do not silently delete or
    // adopt it, and never write a new object while its state is ambiguous.
    const pending=existsSync(file+'.tmp');
    console.log('LOCAL TEMPORARY RECEIPT: '+(pending?'PRESENT / PRESERVE':'ABSENT'));
    check(diagnose||!pending,'Temporary staging receipt exists; preserve for review.');
    console.log('Use ONLY a dedicated short-lived R2 Object Read & Write token for syriacplatform-occasions-production. Do not use or rotate the runtime key.');
    console.log('These are real author archives, not test content. Staging keeps checkout and download closed; current empty-bucket readiness will intentionally refuse once objects exist.');
    const accessKeyId=await hidden('Publisher Access Key ID (32 hex): '),secretAccessKey=await hidden('Publisher Secret Access Key (64 hex): ');
    check(/^[a-f0-9]{32}$/.test(accessKeyId)&&hashHex(secretAccessKey),'Publisher credential shape refused.');
    const storage=createPublicationStorage({accessKeyId,secretAccessKey},{allowPut:!diagnose});
    const load=()=>existsSync(file)?read('first-publication-stage.json'):null;
    if(diagnose){
      await diagnoseObjects({plan,storage,preflight,load});
      if(pending)console.log('STOP: TEMPORARY RECEIPT RETAINED / REVIEW BEFORE RESUME');
      console.log('NO UPLOAD / NO DELETE / NO D1 OR PLAY WRITE');return;
    }
    await stageObjects({plan,storage,preflight,load,
      save:v=>{const temp=file+'.tmp';writeFileSync(temp,JSON.stringify(v,null,2)+'\n',{flag:'wx',mode:0o600});renameSync(temp,file);},
      confirm:async()=>{
        const rl=createInterface({input:process.stdin,output:process.stdout});
        try{return await rl.question('Type STAGE APPROVED PRODUCTION ARCHIVES to continue: ')==='STAGE APPROVED PRODUCTION ARCHIVES';}
        finally{rl.close();}
      }});
    console.log('CATALOG_PAYLOAD_SHA256='+plan.payloadSha+'\nCATALOG_ENVELOPE_SHA256='+plan.envelopeSha);
    console.log('PRIVATE R2 ONLY / NO PUBLICATION / NO D1 OR PLAY WRITE / REVOKE TEMPORARY PUBLISHER TOKEN AFTER VERIFICATION');
  }finally{if(work)rmSync(work,{recursive:true,force:true});rmdirSync(lock);}
}
// Never print provider bodies, raw exception messages, paths, keys or a
// stack trace. Only these fixed messages/status codes may reach the terminal.
export function safeStageFailure(error){
  const message=typeof error?.message==='string'?error.message:'';
  if(/^(?:Production (?:inventory GET|object (?:PUT|GET)) refused \(HTTP [1-5][0-9]{2}\)\.|R2 (?:LIST|GET|PUT) (?:transport refused(?: \([A-Z_]+\))?|HTTP [1-5][0-9]{2}(?: \([A-Za-z]+\))?)\.)$/.test(message))return message;
  if(['Staging cancelled.','Staging receipt differs.','Unknown, out-of-order or mismatched production object.',
    'Unrecorded production objects; preserve for review.','Recorded staged object missing.','Production bucket changed before staging.',
    'Object digest refused.','Object size refused.','Production bucket inventory refused.','Unknown object or size in production bucket.',
    'Production object GET refused (CONTENT_RANGE).','Production object GET refused (CONTENT_ENCODING).',
    'Production object GET refused (CONTENT_LENGTH_MISMATCH).','Production object GET refused (BODY_MISSING).',
    'Local staging bytes changed.','Incomplete production inventory.','Temporary staging receipt exists; preserve for review.',
    'Production Worker missing.','Production bridge anonymous refusal missing.','Read-only publication storage.'].includes(message))return message;
  if(['EEXIST','ENOENT','EPERM','EACCES','EBUSY','ENOSPC','EIO'].includes(error?.code))return 'LOCAL FILESYSTEM '+error.code;
  return 'Unclassified failure at last printed step.';
}
if(process.argv[1]&&resolve(process.argv[1])===fileURLToPath(import.meta.url))
  main().catch(error=>{console.error('STAGING DIAGNOSTIC: '+safeStageFailure(error));console.error('STOP: Publication staging refused. Preserve local and remote objects; do not replace keys or retry blindly.');process.exitCode=1;});
