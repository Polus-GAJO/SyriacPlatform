// Operator-only, resumable DDL migration of the exact staged production D1.
// No mode/authority pin or business rows, gate changes, cloud deploy, R2
// write, Play request, public distribution, checkout or download.
import {spawnSync} from 'node:child_process';
import {existsSync,mkdirSync,mkdtempSync,readFileSync,renameSync,rmSync,rmdirSync,openSync,writeFileSync,fsyncSync,closeSync} from 'node:fs';
import {join,resolve} from 'node:path';
import {homedir,tmpdir} from 'node:os';
import {fileURLToPath} from 'node:url';
import {createInterface} from 'node:readline/promises';
import {production as p} from './deployment-identity.mjs';
import {exactReceipt,stateValue,matches,verifyHeldResources,makeApi} from './deploy-held-bridge.mjs';
import {receiptValue,inventory} from './prepare-closed-ledger.mjs';
import {verifyStagingReceipt,stagedBridgeReceipt} from './deploy-staged-bridge.mjs';
import {rpcPhase,rpcUrl} from './rpc-contract.mjs';
import {closedUrl} from './closed-wire.mjs';
import {publication,stagedUrl} from './staged-wire.mjs';
import {heldCommerceDdl,heldCommercePrefixQueries,heldCommerceInventoryEvidence,inspectHeldCommercePrefix,rehearseHeldCommerceSchema} from './held-commerce-schema.mjs';

const check=(v,m)=>{if(!v)throw Error(m);};
export const acceptedPreflight=Object.freeze({
  catalogHistoryBytes:1395,
  catalogHistorySha256:'47069ccd5c5dbb6ae297957048857ae5ef7942209661f45f0f461e22cf3df76d',
  schemaSha256:'46793874e9391f54203c3bcb4e464d4a888085ec2f80b30f583b92e4b9d8ef90',
  ddlCount:23,tableCount:14,indexCount:9
});
const closedReceipt=Object.freeze({kind:'OCCASION_PRODUCTION_CLOSED_BRIDGE_V1',databaseId:p.databaseId,worker:p.worker,authoritySha256:p.authoritySha256,phase:'READY'});
const total=acceptedPreflight.ddlCount;
export const commerceSchemaReceipt=(phase,completed,pending)=>Object.freeze({
  kind:'OCCASION_PRODUCTION_HELD_COMMERCE_SCHEMA_V1',accountId:p.accountId,databaseId:p.databaseId,worker:p.worker,
  bucket:p.bucket,authoritySha256:p.authoritySha256,payloadSha:publication.payloadSha,envelopeSha:publication.envelopeSha,
  catalogHistorySha256:acceptedPreflight.catalogHistorySha256,catalogHistoryBytes:acceptedPreflight.catalogHistoryBytes,
  schemaSha256:acceptedPreflight.schemaSha256,ddlCount:total,phase,completed,pending
});
function receiptValid(value){
  return value&&Number.isInteger(value.completed)&&value.completed>=0&&value.completed<=total&&
    (value.phase==='READY'?value.completed===total&&value.pending===null:
      value.phase==='MIGRATING'&&(value.pending===null||(value.completed<total&&value.pending===value.completed)))&&
    matches(value,commerceSchemaReceipt(value.phase,value.completed,value.pending));
}
function prefixMatchesReceipt(prefix,receipt){
  if(receipt===null)return prefix===0;
  if(!receiptValid(receipt))return false;
  if(receipt.phase==='READY'||receipt.pending===null)return prefix===receipt.completed;
  return prefix===receipt.completed||prefix===receipt.completed+1;
}
async function reviewedContext({cloud,held,ledger,closed,staging,staged,log=console.log}){
  check(matches(cloud,exactReceipt)&&matches(held,stateValue('READY'))&&matches(ledger,receiptValue('READY'))&&
    matches(closed,closedReceipt)&&matches(staged,stagedBridgeReceipt('READY')),'Production receipts refused.');
  verifyStagingReceipt(staging);
  log('HELD SCHEMA: CHECKING ACCEPTED LOCAL PREFLIGHT');
  const local=await rehearseHeldCommerceSchema(),ddl=heldCommerceDdl();
  check(local.schemaSha256===acceptedPreflight.schemaSha256&&local.ddlCount===total&&ddl.length===total&&
    local.tableCount===acceptedPreflight.tableCount&&local.indexCount===acceptedPreflight.indexCount,
    'Local schema differs from accepted operator rehearsal.');
  return ddl;
}
async function checkLiveResources(api,anonymous){
  check(await verifyHeldResources(api,rpcPhase),'Existing staged Worker missing.');
  for(const url of [p.workerUrl,closedUrl,rpcUrl,stagedUrl])
    check(await anonymous(url)===401,'Anonymous staged/closed route refusal missing.');
}
// Diagnostic mode never receives an execute, save or ask callback. It only
// reads the schema, receipts and existing resource identities and reports a
// bounded description of a known pending object. No retry is authorized.
export async function diagnoseHeldCommerceLedger({cloud,held,ledger,closed,staging,staged,
    api,query,anonymous,load,loadTemporary=()=>null,log=console.log}){
  await reviewedContext({cloud,held,ledger,closed,staging,staged,log});
  const receipt=load(),temporary=loadTemporary();
  function receiptLine(label,value){
    if(value===null){log(label+': ABSENT');return;}
    if(!receiptValid(value)){log(label+': INVALID');return;}
    log(label+': '+value.phase+' / COMPLETED '+value.completed+'/'+total+' / PENDING '+(value.pending===null?'NONE':String(value.pending+1)));
  }
  receiptLine('LOCAL SCHEMA RECEIPT',receipt);
  receiptLine('TEMPORARY SCHEMA RECEIPT',temporary);
  check(receipt===null||receiptValid(receipt),'Held commerce schema receipt differs.');
  await checkLiveResources(api,anonymous);
  log('HELD SCHEMA DIAGNOSTIC: READING EXACT OBJECT INVENTORY');
  const evidence=heldCommerceInventoryEvidence(await query(inventory),receipt?.pending??null);
  log('REMOTE SCHEMA PREFIX: '+(evidence.prefix===null?'UNRECOGNIZED':evidence.prefix+'/'+total));
  if(evidence.pendingObject){
    const o=evidence.pendingObject;
    log('PENDING OBJECT '+o.name+': '+(!o.present?'ABSENT':o.definitionMatches?'PRESENT / EXACT DEFINITION':'PRESENT / DEFINITION DIFFERS'));
  }
  const seen=await inspectHeldCommercePrefix(query,{log});
  check(seen.prefix===evidence.prefix&&seen.schemaSha256===acceptedPreflight.schemaSha256,'Commerce schema changed during diagnosis.');
  log('CLOSED GATE VERIFIED / ZERO NONCES / EMPTY COMMERCE TABLES');
  let status='REVIEW_REQUIRED';
  if(temporary===null&&prefixMatchesReceipt(seen.prefix,receipt)){
    status=receipt?.phase==='READY'?'READY':receipt?.pending!=null?(seen.prefix===receipt.completed?'PENDING_NOT_APPLIED':'PENDING_APPLIED_AND_VERIFIED'):'EXACT_RECORDED_PREFIX';
  }
  log('RECOVERY STATUS: '+status);
  log('DIAGNOSTIC COMPLETE / NO D1 WRITE / NO RECEIPT CHANGE / DO NOT RESUME WITHOUT REVIEW');
  return Object.freeze({prefix:seen.prefix,status});
}
export async function prepareHeldCommerceLedger({cloud,held,ledger,closed,staging,staged,
    api,query,execute,anonymous,load,save,ask,log=console.log}){
  const ddl=await reviewedContext({cloud,held,ledger,closed,staging,staged,log});
  const inspect=()=>inspectHeldCommercePrefix(query,{log});
  const liveResources=()=>checkLiveResources(api,anonymous);
  let receipt=load();
  check(receipt===null||receiptValid(receipt),'Held commerce schema receipt differs.');
  log('HELD SCHEMA: CHECKING EXISTING PRODUCTION RESOURCES');
  await liveResources();
  log('HELD SCHEMA: CHECKING EXACT CLOSED SCHEMA PREFIX');
  let seen=await inspect();
  check(seen.schemaSha256===acceptedPreflight.schemaSha256&&prefixMatchesReceipt(seen.prefix,receipt),
    'Unrecorded or inconsistent commerce schema prefix; preserve it.');
  const requireFinal=summary=>{
    check(summary.prefix===total&&summary.tableCount===acceptedPreflight.tableCount&&summary.indexCount===acceptedPreflight.indexCount&&
      summary.schemaSha256===acceptedPreflight.schemaSha256&&!summary.gateEnabled&&summary.nonceCount===0&&summary.commerceRows===0,
      'Final held commerce schema refused.');
  };
  const report=summary=>{
    log('SCHEMA_SHA256='+summary.schemaSha256);
    log('PRODUCTION HELD COMMERCE SCHEMA READY / 14 EMPTY TABLES / 9 INDEXES / GATE CLOSED / ZERO NONCES');
    log('NO AUTHORITY PIN OR MODE / NO ENTITLEMENT ROWS / NO DEPLOY / NO R2 WRITE / NO PLAY ACCESS');
  };
  if(receipt?.phase==='READY'){requireFinal(seen);report(seen);return receipt;}
  log('PRODUCTION HELD COMMERCE SCHEMA PRECHECK / EXACT PREFIX '+seen.prefix+'/'+total+' / GATE CLOSED');
  log('Create only missing reviewed D1 schema objects; no mode/authority pin, data/entitlement rows or gate change. No concurrent operator changes. Cloud usage may incur charges.');
  check(await ask('Type PREPARE HELD PRODUCTION COMMERCE SCHEMA to continue: ')==='PREPARE HELD PRODUCTION COMMERCE SCHEMA','Cancelled.');
  log('HELD SCHEMA: RECHECKING AFTER CONFIRMATION');
  await liveResources();
  const again=await inspect();
  check(again.prefix===seen.prefix&&prefixMatchesReceipt(again.prefix,receipt)&&
    (receipt===null?load()===null:matches(load(),receipt)),'Schema or local receipt changed after confirmation.');
  // If a previous request returned no response but created exactly its
  // recorded pending object, accept just that verified single advance.
  if(receipt===null||receipt.pending!==null){
    receipt=commerceSchemaReceipt('MIGRATING',again.prefix,null);save(receipt);
  }
  for(let completed=receipt.completed;completed<total;completed++){
    seen=await inspect();
    check(seen.prefix===completed&&matches(load(),receipt),'Schema or migration receipt changed before DDL.');
    receipt=commerceSchemaReceipt('MIGRATING',completed,completed);save(receipt);
    check(matches(load(),receipt),'Pending schema receipt not confirmed.');
    log('HELD SCHEMA '+(completed+1)+'/'+total+' '+ddl[completed].id);
    await execute(ddl[completed].sql);
    log('HELD SCHEMA: DDL RESPONSE ACCEPTED / VERIFYING PREFIX '+(completed+1)+'/'+total);
    seen=await inspect();
    check(seen.prefix===completed+1,'New schema prefix not confirmed; preserve pending receipt.');
    receipt=commerceSchemaReceipt('MIGRATING',completed+1,null);save(receipt);
    log('VERIFIED SCHEMA PREFIX '+seen.prefix+'/'+total);
  }
  log('HELD SCHEMA: FINAL RESOURCE AND EMPTY SCHEMA CHECK');
  await liveResources();
  seen=await inspect();
  requireFinal(seen);
  receipt=commerceSchemaReceipt('READY',total,null);save(receipt);
  check(matches(load(),receipt),'Final schema receipt not confirmed.');
  report(seen);
  return receipt;
}
// Separate SELECT and DDL paths. Reject all other SQL (including the old
// gate initializer, raw UPDATE/INSERT, pin writes, and arbitrary SELECT).
export function makeHeldCommerceQuery(token,fetchImpl=globalThis.fetch,{readOnly=false}={}){
  check(typeof token==='string'&&token.length>=20&&token.length<=8192&&!/[\s\x00-\x1f]/.test(token),'Wrangler authentication refused.');
  const reads=new Set(heldCommercePrefixQueries()),writes=new Set(heldCommerceDdl().map(x=>x.sql));
  async function send(sql,ddl){
    check((!ddl||!readOnly)&&(ddl?writes:reads).has(sql),'Unexpected commerce schema SQL refused.');
    let response;try{response=await fetchImpl('https://api.cloudflare.com/client/v4/accounts/'+p.accountId+'/d1/database/'+p.databaseId+'/query',
      {method:'POST',headers:{Authorization:'Bearer '+token,Accept:'application/json','Content-Type':'application/json'},
        body:JSON.stringify({sql}),redirect:'error',signal:AbortSignal.timeout(30000)});}
    catch(e){
      const cause=e?.cause?.code??e?.code;
      const code=['ECONNRESET','ETIMEDOUT','ECONNREFUSED','ENOTFOUND','EAI_AGAIN','UND_ERR_CONNECT_TIMEOUT','UND_ERR_HEADERS_TIMEOUT','UND_ERR_BODY_TIMEOUT','UND_ERR_SOCKET'].includes(cause)?cause:'UNCLASSIFIED';
      throw Error('D1 '+(ddl?'DDL':'SELECT')+' transport refused ('+code+').');
    }
    check(response.ok,'D1 '+(ddl?'DDL':'SELECT')+' refused (HTTP '+response.status+').');
    let v;try{v=await response.json();}catch{throw Error('D1 schema JSON response refused.');}
    const codes=[...(Array.isArray(v?.errors)?v.errors:[]),...(Array.isArray(v?.result)?v.result.flatMap(r=>Array.isArray(r?.errors)?r.errors:[]):[])]
      .map(e=>e?.code).filter(n=>Number.isSafeInteger(n)&&n>=0&&n<=999999).slice(0,4);
    check(v?.success===true&&Array.isArray(v.result)&&v.result.length===1&&v.result[0]?.success===true&&Array.isArray(v.result[0].results)&&
      (!ddl||v.result[0].results.length===0),'D1 schema result refused'+(codes.length?' (API codes '+codes.join(',')+')':'')+'.');
    return v.result[0].results;
  }
  return Object.freeze({query:sql=>send(sql,false),execute:sql=>send(sql,true)});
}
async function main(){
  const diagnose=process.argv.length===3&&process.argv[2]==='--diagnose';
  check(process.argv.length===2||diagnose,'No arguments except --diagnose accepted.');
  const root=process.platform==='win32'?process.env.LOCALAPPDATA:join(homedir(),'.local','state');
  check(root,'Local state unavailable.');
  const folder=join(root,'SyriacPlatform','OccasionProduction-v1'),lock=join(folder,'held-commerce-schema.lock');
  const file=join(folder,'held-commerce-schema.json'),temporary=file+'.tmp';
  const read=name=>JSON.parse(readFileSync(join(folder,name),'utf8'));
  for(const name of ['bridge.lock','closed-ledger.lock','closed-bridge.lock','first-publication.lock','staged-bridge.lock'])
    check(!existsSync(join(folder,name)),'Other production operation lock exists.');
  if(!diagnose)check(!existsSync(temporary),'Orphan schema receipt; preserve it for review.');
  mkdirSync(lock);
  let work,rl;
  try{
    const cloud=read('cloudflare.json'),held=read('held-bridge.json'),ledger=read('closed-ledger.json'),
      closed=read('closed-bridge.json'),staging=read('first-publication-stage.json'),staged=read('staged-bridge.json');
    work=mkdtempSync(join(tmpdir(),'syriac-held-commerce-schema-'));
    const argv=['--yes','wrangler@4.177.0','auth','token','--json'],win=process.platform==='win32';
    const run=spawnSync(win?'cmd.exe':'npx',win?['/d','/s','/c','npx.cmd '+argv.join(' ')]:argv,
      {cwd:work,encoding:'utf8',env:{...process.env,CLOUDFLARE_ACCOUNT_ID:p.accountId},maxBuffer:8*1024*1024});
    check(!run.error&&run.status===0,'Wrangler credential lookup refused.');
    let auth;try{auth=JSON.parse(run.stdout);}catch{throw Error('Wrangler credential format refused.');}
    check(['api_token','oauth'].includes(auth?.type),'Wrangler bearer required.');
    const api=makeApi(auth.token),{query,execute}=makeHeldCommerceQuery(auth.token,globalThis.fetch,{readOnly:diagnose});auth=null;
    const anonymous=async url=>{
      const r=await fetch(url,{method:'POST',headers:{'Content-Type':'application/json'},body:'{}',redirect:'error',signal:AbortSignal.timeout(15000)});
      await r.body?.cancel();return r.status;
    };
    if(diagnose){
      const diagnosticRead=path=>{
        if(!existsSync(path))return null;
        try{return JSON.parse(readFileSync(path,'utf8'))??'INVALID_LOCAL_JSON';}catch{return 'INVALID_LOCAL_JSON';}
      };
      await diagnoseHeldCommerceLedger({cloud,held,ledger,closed,staging,staged,api,query,anonymous,
        load:()=>diagnosticRead(file),loadTemporary:()=>diagnosticRead(temporary)});
      return;
    }
    rl=createInterface({input:process.stdin,output:process.stdout});
    const save=value=>{
      const fd=openSync(temporary,'wx',0o600);
      try{writeFileSync(fd,JSON.stringify(value,null,2)+'\n');fsyncSync(fd);}finally{closeSync(fd);}
      renameSync(temporary,file);
    };
    await prepareHeldCommerceLedger({cloud,held,ledger,closed,staging,staged,api,query,execute,
      load:()=>{check(!existsSync(temporary),'Orphan schema receipt; preserve it for review.');return existsSync(file)?read('held-commerce-schema.json'):null;},
      save,ask:q=>rl.question(q),anonymous});
  }finally{
    rl?.close();if(work)rmSync(work,{recursive:true,force:true});rmdirSync(lock);
  }
}
// Only fixed local messages and bounded numeric/transport status are safe
// to print. Never include arbitrary exceptions or provider response bodies.
export function safeHeldSchemaFailure(e){
  const m=e?.message;
  const fixed=new Set([
    'Production receipts refused.','Completed staging receipt refused.','Staged object identities refused.',
    'Local schema differs from accepted operator rehearsal.','Existing staged Worker missing.',
    'Anonymous staged/closed route refusal missing.','Held commerce schema receipt differs.',
    'Unrecorded or inconsistent commerce schema prefix; preserve it.','Final held commerce schema refused.',
    'Cancelled.','Schema or local receipt changed after confirmation.','Schema or migration receipt changed before DDL.',
    'Pending schema receipt not confirmed.','New schema prefix not confirmed; preserve pending receipt.',
    'Final schema receipt not confirmed.','Unexpected commerce schema SQL refused.','D1 schema JSON response refused.',
    'D1 schema result refused.','Production identity, closed gate or nonce state differs.',
    'Unexpected commerce schema prefix; preserve it.','Nonempty or unexpected commerce table.',
    'Commerce schema changed during verification.','Commerce schema changed during diagnosis.',
    'Orphan schema receipt; preserve it for review.','Other production operation lock exists.',
    'Wrangler authentication refused.','Wrangler credential lookup refused.','Wrangler credential format refused.',
    'Wrangler bearer required.','No arguments except --diagnose accepted.','Local state unavailable.',
    'D1 account or identity differs.','R2 public access not confirmed disabled.','Known Worker inventory not confirmed.',
    'Ambiguous Worker identity.','Held Worker binding count differs.','Held Worker storage binding differs.',
    'Held Worker variable differs.'
  ]);
  if(fixed.has(m)||typeof m==='string'&&(/^D1 (?:DDL|SELECT) refused \(HTTP [1-5][0-9]{2}\)\.$/.test(m)||
    /^D1 schema result refused \(API codes [0-9]{1,6}(?:,[0-9]{1,6}){0,3}\)\.$/.test(m)||
    /^D1 (?:DDL|SELECT) transport refused \((?:ECONNRESET|ETIMEDOUT|ECONNREFUSED|ENOTFOUND|EAI_AGAIN|UND_ERR_CONNECT_TIMEOUT|UND_ERR_HEADERS_TIMEOUT|UND_ERR_BODY_TIMEOUT|UND_ERR_SOCKET|UNCLASSIFIED)\)\.$/.test(m)))return m;
  return 'Unclassified local or provider failure at the last printed step.';
}
if(process.argv[1]&&resolve(process.argv[1])===fileURLToPath(import.meta.url))
  main().catch(e=>{console.error('STOP: '+safeHeldSchemaFailure(e)+' Preserve receipts and existing resources; do not retry blindly.');process.exitCode=1;});
