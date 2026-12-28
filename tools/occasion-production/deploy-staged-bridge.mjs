// Update only the existing production Worker to add the exact staged probe.
// Existing D1 and private R2 data and test resources remain unchanged.
import {spawnSync} from 'node:child_process';
import {existsSync,mkdirSync,mkdtempSync,readFileSync,renameSync,rmSync,rmdirSync,writeFileSync,copyFileSync} from 'node:fs';
import {homedir,tmpdir} from 'node:os';
import {dirname,join,resolve} from 'node:path';
import {fileURLToPath} from 'node:url';
import {createInterface} from 'node:readline/promises';
import {production as p} from './deployment-identity.mjs';
import {exactReceipt,stateValue,matches,verifyHeldResources,makeApi,wranglerConfig} from './deploy-held-bridge.mjs';
import {receiptValue,verifyClosedSchema,makeLedgerQuery} from './prepare-closed-ledger.mjs';
import {rpcPhase,rpcUrl} from './rpc-contract.mjs';
import {closedUrl} from './closed-wire.mjs';
import {isDeepStrictEqual} from 'node:util';
import {exact} from './held-wire.mjs';
import {publication,stagedArchives,stagedCatalogKey,stagedInventory,stagedUrl} from './staged-wire.mjs';
const check=(v,m)=>{if(!v)throw Error(m);};
const closedReceipt={kind:'OCCASION_PRODUCTION_CLOSED_BRIDGE_V1',databaseId:p.databaseId,worker:p.worker,authoritySha256:p.authoritySha256,phase:'READY'};
export const stagedBridgeReceipt=phase=>({kind:'OCCASION_PRODUCTION_STAGED_BRIDGE_V1',databaseId:p.databaseId,worker:p.worker,authoritySha256:p.authoritySha256,
  payloadSha:publication.payloadSha,envelopeSha:publication.envelopeSha,phase});
export function verifyStagingReceipt(v){
  const {objects,...header}=v??{};
  check(matches(header,{kind:'OCCASION_PRODUCTION_FIRST_STAGE_V1',accountId:p.accountId,bucket:p.bucket,databaseId:p.databaseId,...publication,phase:'STAGED'})&&stagedInventory(objects),'Completed staging receipt refused.');
  check(isDeepStrictEqual(objects.slice(0,2),stagedArchives)&&exact(objects[2],['key','sha','size'])&&objects[2].key===stagedCatalogKey&&objects[2].sha===publication.envelopeSha,'Staged object identities refused.');
}
export function stagedConfig(){
  const cfg=wranglerConfig();cfg.main='staged-worker.mjs';cfg.vars.PRODUCTION_PHASE=rpcPhase;return cfg;
}
export async function deployStagedBridge({cloud,held,ledger,closed,staging,api,query,anonymous,load,save,ask,deploy,log=console.log}){
  check(matches(cloud,exactReceipt)&&matches(held,stateValue('READY'))&&matches(ledger,receiptValue('READY'))&&matches(closed,closedReceipt),'Production receipts refused.');
  verifyStagingReceipt(staging);
  const inspect=async expected=>{
    check(await verifyHeldResources(api,rpcPhase),'Production bridge missing.');
    await verifyClosedSchema(query);
    for(const url of [p.workerUrl,closedUrl,rpcUrl])check(await anonymous(url)===401,'Existing production route refusal missing.');
    check(await anonymous(stagedUrl)===expected,'Staged route phase refused.');
  };
  const prior=load();
  if(prior){
    check(['DEPLOYING','READY'].includes(prior.phase)&&matches(prior,stagedBridgeReceipt(prior.phase)),'Staged bridge receipt differs.');
    await inspect(401);
  }else{
    await inspect(400);
    log('Update only the existing production Worker with the pinned publication inventory probe. Gate remains closed. No D1/R2/Play write; cloud usage may incur charges.');
    check(await ask('Type DEPLOY STAGED PRODUCTION BRIDGE to continue: ')==='DEPLOY STAGED PRODUCTION BRIDGE','Cancelled.');
    await inspect(400);
    save(stagedBridgeReceipt('DEPLOYING'));
    await deploy(stagedConfig());
    await inspect(401);
  }
  if(prior?.phase!=='READY')save(stagedBridgeReceipt('READY'));
  log('PRODUCTION STAGED BRIDGE READY / ANONYMOUS HTTP 401 / GATE CLOSED');
}
async function main(){
  check(process.argv.length===2,'No arguments accepted.');
  const root=process.platform==='win32'?process.env.LOCALAPPDATA:join(homedir(),'.local','state');
  check(root,'Local state unavailable.');
  const folder=join(root,'SyriacPlatform','OccasionProduction-v1'),lock=join(folder,'staged-bridge.lock');
  const read=name=>JSON.parse(readFileSync(join(folder,name),'utf8')),file=join(folder,'staged-bridge.json');
  mkdirSync(lock);
  let work,rl;
  try{
    const cloud=read('cloudflare.json'),held=read('held-bridge.json'),ledger=read('closed-ledger.json');
    work=mkdtempSync(join(tmpdir(),'syriac-staged-bridge-'));rl=createInterface({input:process.stdin,output:process.stdout});
    const run=args=>{
      const argv=['--yes','wrangler@4.177.0',...args],win=process.platform==='win32';
      check(argv.every(a=>/^[a-zA-Z0-9_.@:=/-]+$/.test(a)),'CLI argument refused.');
      const r=spawnSync(win?'cmd.exe':'npx',win?['/d','/s','/c','npx.cmd '+argv.join(' ')]:argv,
        {cwd:work,encoding:'utf8',env:{...process.env,CLOUDFLARE_ACCOUNT_ID:p.accountId},maxBuffer:8*1024*1024});
      check(!r.error&&r.status===0,'Wrangler operation failed. Preserve state for review.');
      return r.stdout;
    };
    let auth;try{auth=JSON.parse(run(['auth','token','--json']));}catch{throw Error('Wrangler credential refused.');}
    check(['api_token','oauth'].includes(auth?.type),'Wrangler bearer required.');
    const api=makeApi(auth.token),query=makeLedgerQuery(auth.token,globalThis.fetch,{readOnly:true});auth=null;
    await deployStagedBridge({cloud,held,ledger,closed:read('closed-bridge.json'),staging:read('first-publication-stage.json'),api,query,load:()=>existsSync(file)?read('staged-bridge.json'):null,
      save:v=>{const temp=file+'.tmp';writeFileSync(temp,JSON.stringify(v,null,2)+'\n',{flag:'wx',mode:0o600});renameSync(temp,file);},
      ask:q=>rl.question(q),anonymous:async url=>{
        const r=await fetch(url,{method:'POST',headers:{'Content-Type':'application/json'},body:'{}',redirect:'error',signal:AbortSignal.timeout(15000)});
        await r.body?.cancel();return r.status;
      },deploy:cfg=>{
        for(const name of ['deployment-identity.mjs','held-wire.mjs','held-google-identity.mjs','held-worker.mjs','closed-wire.mjs','closed-worker.mjs',
          'rpc-worker.mjs','rpc-contract.mjs','rpc-vocabulary.mjs','staged-wire.mjs','staged-worker.mjs'])
          copyFileSync(join(dirname(fileURLToPath(import.meta.url)),name),join(work,name));
        writeFileSync(join(work,'wrangler.json'),JSON.stringify(cfg,null,2));
        check(run(['deploy','--config=wrangler.json']).includes(p.workerUrl.replace('/probe','')),'Worker deployment URL refused.');
      }});
    console.log('OLD CLOSED ROUTES RETAINED / NO D1 WRITE / NO R2 WRITE / NO PLAY WRITE');
  }finally{rl?.close();if(work)rmSync(work,{recursive:true,force:true});rmdirSync(lock);}
}
if(process.argv[1]&&resolve(process.argv[1])===fileURLToPath(import.meta.url))
  main().catch(()=>{console.error('STOP: Private staged bridge deployment refused. Preserve receipts and existing resources; do not retry blindly.');process.exitCode=1;});
