// Operator-only. Replace existing broad batch handler with the isolated free
// account and tester allowlist, leaving the SQL gate CLOSED. No Play, D1/R2
// mutation, permission grant or public content download during this step.
import {spawnSync} from 'node:child_process';
import {existsSync,mkdirSync,mkdtempSync,readFileSync,renameSync,rmSync,rmdirSync,writeFileSync,copyFileSync} from 'node:fs';
import {homedir,tmpdir} from 'node:os';
import {dirname,join,resolve} from 'node:path';
import {fileURLToPath} from 'node:url';
import {createInterface} from 'node:readline/promises';
import {production as p,firstFreeRuntime} from './deployment-identity.mjs';
import {exactReceipt,stateValue,matches,verifyHeldResources,makeApi,wranglerConfig} from './deploy-held-bridge.mjs';
import {receiptValue} from './prepare-closed-ledger.mjs';
import {verifyStagingReceipt,stagedBridgeReceipt} from './deploy-staged-bridge.mjs';
import {commerceSchemaReceipt,acceptedPreflight} from './prepare-held-commerce-ledger.mjs';
import {verifyHeldCommerceSchema,heldCommercePrefixQueries} from './held-commerce-schema.mjs';
import {rpcPhase,rpcUrl} from './rpc-contract.mjs';
import {closedUrl} from './closed-wire.mjs';
import {stagedUrl} from './staged-wire.mjs';
import {freeReadyUrl} from './first-free-library-worker.mjs';
import {firstFreeConfig} from './rpc-worker.mjs';
const check=(ok,message)=>{if(!ok)throw Error(message??'Free bridge check refused');};
const ttl=(24*60-5)*60*1000;
export function freeVars(tester,expires,now=Date.now()){
  const vars={FREE_TESTER_FINGERPRINT:tester,FREE_EXPIRES_AT_MS:String(expires)};
  check(firstFreeConfig(vars,now),'Free tester or expiry refused');return vars;
}
export function freeConfig(vars){
  const config=wranglerConfig();
  config.main='first-free-library-worker.mjs';config.vars={...config.vars,PRODUCTION_PHASE:rpcPhase,...vars};return config;
}
export const receipt=(tester,expires,phase)=>({kind:'MADDONO_FIRST_FREE_BRIDGE_V1',databaseId:p.databaseId,worker:p.worker,
  runtimeSubject:firstFreeRuntime.subject,tester,expires,phase});
export function verifyLocalReceipts({cloud,held,ledger,closed,staging,staged,schema}){
  check(matches(cloud,exactReceipt)&&matches(held,stateValue('READY'))&&matches(ledger,receiptValue('READY'))&&
    matches(closed,{kind:'OCCASION_PRODUCTION_CLOSED_BRIDGE_V1',databaseId:p.databaseId,worker:p.worker,authoritySha256:p.authoritySha256,phase:'READY'})&&
    matches(staged,stagedBridgeReceipt('READY'))&&matches(schema,commerceSchemaReceipt('READY',23,null)),'Production receipts refused');
  verifyStagingReceipt(staging);
}
export async function deployFreeBridge({tester,receipts,api,query,anonymous,load,save,ask,deploy,now=Date.now,log=console.log}){
  verifyLocalReceipts(receipts);
  const previous=load(),expires=previous?.expires??now()+ttl,vars=freeVars(tester,expires,now());
  if(previous)check(['DEPLOYING','READY'].includes(previous.phase)&&matches(previous,receipt(tester,expires,previous.phase)),'Prior free bridge receipt differs');
  const inspect=async isFree=>{
    check(await verifyHeldResources(api,rpcPhase,isFree?vars:{}),'Existing bridge identity refused');
    const verified=await verifyHeldCommerceSchema(query);
    check(verified.schemaSha256===acceptedPreflight.schemaSha256&&verified.ddlCount===23&&
      !verified.gateEnabled&&verified.nonceCount===0&&verified.commerceRows===0,'Closed primary schema refused');
    for(const url of [p.workerUrl,closedUrl,rpcUrl,stagedUrl])check(await anonymous(url)===401,'Existing route refusal differs');
    check(await anonymous(freeReadyUrl)===(isFree?401:400),'Free readiness route differs');
  };
  if(previous){await inspect(true);}
  else{
    log('FIRST FREE BRIDGE / VERIFIED PRODUCTION SCHEMA / GATE CLOSED');
    await inspect(false);
    log('Replace existing /batch with only six free batch shapes and the pinned dedicated account. No paid path or D1 gate change. Scope expires in just under 24 hours.');
    check(await ask('Type DEPLOY HELD MADDONO FREE BRIDGE to continue: ')==='DEPLOY HELD MADDONO FREE BRIDGE','Cancelled');
    await inspect(false);
    check(!load(),'Concurrent receipt');
    save(receipt(tester,expires,'DEPLOYING'));
    await deploy(freeConfig(vars));
    await inspect(true);
  }
  if(previous?.phase!=='READY')save(receipt(tester,expires,'READY'));
  log('FREE_BRIDGE_EXPIRES_AT='+new Date(expires).toISOString());
  log('MADDONO FREE BRIDGE READY / PINNED FREE IDENTITY AND TESTER / PRIMARY GATE CLOSED / NO D1 OR PLAY WRITE');
}
export function makeFreeSchemaQuery(token,fetchImpl=globalThis.fetch){
  check(typeof token==='string'&&token.length>=20&&token.length<=8192&&!/[\s\x00-\x1f]/.test(token),'Wrangler token refused');
  const allowed=new Set(heldCommercePrefixQueries());
  return async sql=>{
    check(allowed.has(sql),'Schema SELECT refused');
    const r=await fetchImpl('https://api.cloudflare.com/client/v4/accounts/'+p.accountId+'/d1/database/'+p.databaseId+'/query',
      {method:'POST',headers:{Authorization:'Bearer '+token,Accept:'application/json','Content-Type':'application/json'},
        body:JSON.stringify({sql}),redirect:'error',signal:AbortSignal.timeout(30000)});
    check(r.ok,'Schema SELECT HTTP '+r.status);
    const v=await r.json();
    check(v.success===true&&v.result?.length===1&&v.result[0]?.success===true&&Array.isArray(v.result[0].results),'Schema response refused');
    return v.result[0].results;
  };
}
async function main(){
  check(process.argv.length===3&&/^sha256:[a-f0-9]{64}$/.test(process.argv[2]),'Expected public tester fingerprint');
  const tester=process.argv[2],root=process.platform==='win32'?process.env.LOCALAPPDATA:join(homedir(),'.local','state');
  check(root,'Local state unavailable');
  const folder=join(root,'SyriacPlatform','OccasionProduction-v1'),lock=join(folder,'first-free-bridge.lock'),file=join(folder,'first-free-bridge.json');
  const read=name=>JSON.parse(readFileSync(join(folder,name),'utf8'));
  for(const name of ['bridge.lock','closed-ledger.lock','closed-bridge.lock','first-publication.lock','staged-bridge.lock','held-commerce-schema.lock','held-commerce-schema.json.tmp','first-free-bridge.json.tmp'])
    check(!existsSync(join(folder,name)),'Other production operation or temporary receipt present');
  mkdirSync(lock);
  let work,rl;
  try{
    work=mkdtempSync(join(tmpdir(),'maddono-first-free-bridge-'));
    rl=createInterface({input:process.stdin,output:process.stdout});
    const run=args=>{
      const argv=['--yes','wrangler@4.177.0',...args],win=process.platform==='win32';
      check(argv.every(a=>/^[a-zA-Z0-9_.@:=/-]+$/.test(a)),'CLI argument refused');
      const r=spawnSync(win?'cmd.exe':'npx',win?['/d','/s','/c','npx.cmd '+argv.join(' ')]:argv,
        {cwd:work,encoding:'utf8',env:{...process.env,CLOUDFLARE_ACCOUNT_ID:p.accountId},maxBuffer:8*1024*1024});
      check(!r.error&&r.status===0,'Wrangler operation refused');return r.stdout;
    };
    const auth=JSON.parse(run(['auth','token','--json']));
    check(['api_token','oauth'].includes(auth?.type),'Wrangler bearer refused');
    await deployFreeBridge({tester,receipts:{cloud:read('cloudflare.json'),held:read('held-bridge.json'),ledger:read('closed-ledger.json'),
      closed:read('closed-bridge.json'),staging:read('first-publication-stage.json'),staged:read('staged-bridge.json'),schema:read('held-commerce-schema.json')},
      api:makeApi(auth.token),query:makeFreeSchemaQuery(auth.token),
      anonymous:async url=>{
        const r=await fetch(url,{method:'POST',headers:{'Content-Type':'application/json'},body:'{}',redirect:'error',signal:AbortSignal.timeout(15000)});
        await r.body?.cancel();return r.status;
      },load:()=>existsSync(file)?read('first-free-bridge.json'):null,
      save:v=>{const temp=file+'.tmp';writeFileSync(temp,JSON.stringify(v,null,2)+'\n',{flag:'wx',mode:0o600});renameSync(temp,file);},
      ask:q=>rl.question(q),deploy:cfg=>{
        for(const name of ['deployment-identity.mjs','held-wire.mjs','held-google-identity.mjs','held-worker.mjs','closed-wire.mjs','closed-worker.mjs',
          'rpc-worker.mjs','rpc-contract.mjs','rpc-vocabulary.mjs','staged-wire.mjs','staged-worker.mjs','first-free-library-worker.mjs'])
          copyFileSync(join(dirname(fileURLToPath(import.meta.url)),name),join(work,name));
        writeFileSync(join(work,'wrangler.json'),JSON.stringify(cfg,null,2));
        check(run(['deploy','--config=wrangler.json']).includes(p.workerUrl.replace('/probe','')),'Worker URL refused');
      }});
  }finally{rl?.close();if(work)rmSync(work,{recursive:true,force:true});rmdirSync(lock);}
}
if(process.argv[1]&&resolve(process.argv[1])===fileURLToPath(import.meta.url))
  main().catch(e=>{const msg=typeof e?.message==='string'&&/^[A-Za-z0-9 /.:;-]{1,100}$/.test(e.message)?e.message:'precheck';
    console.error('STOP: First free bridge refused ('+msg+'). Preserve receipt; do not retry writes blindly.');process.exitCode=1;});
