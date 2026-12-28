// Update only the existing production Worker. Gate, R2 and test resources
// remain unchanged. Record intent before deploy; never blindly redeploy.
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
const check=(v,m)=>{if(!v)throw Error(m);};
const receipt=phase=>({kind:'OCCASION_PRODUCTION_CLOSED_BRIDGE_V1',databaseId:p.databaseId,worker:p.worker,authoritySha256:p.authoritySha256,phase});
export function closedConfig(){
  const cfg=wranglerConfig();cfg.main='closed-worker.mjs';cfg.vars.PRODUCTION_PHASE=rpcPhase;return cfg;
}
export async function deployClosedBridge({cloud,held,ledger,api,query,anonymous,load,save,ask,deploy,log=console.log}){
  check(matches(cloud,exactReceipt)&&matches(held,stateValue('READY'))&&matches(ledger,receiptValue('READY')),'Production receipts refused.');
  const inspect=async phase=>{
    check(await verifyHeldResources(api,phase),'Production bridge missing.');
    await verifyClosedSchema(query);
    check(await anonymous(p.workerUrl)===401,'Held probe anonymous refusal missing.');
    if(phase===rpcPhase){
      check(await anonymous(closedUrl)===401&&await anonymous(rpcUrl)===401,'Closed or RPC anonymous refusal missing.');
    }else check(await anonymous(closedUrl)===400&&await anonymous(rpcUrl)===400,'Unexpected existing bridge routes.');
  };
  const prior=load();
  if(prior){
    check(['DEPLOYING','READY'].includes(prior.phase)&&matches(prior,receipt(prior.phase)),'Closed bridge receipt differs.');
    // If deployment was interrupted, verify the expected new live binding and
    // routes; if still old or different, stop for review rather than redeploy.
    await inspect(rpcPhase);
  }else{
    await inspect(p.phase);
    log('Update only the existing production Worker. D1 gate remains disabled; no R2 write, Play write or real entitlement. Cloud usage may incur charges.');
    check(await ask('Type DEPLOY CLOSED PRODUCTION BRIDGE to continue: ')==='DEPLOY CLOSED PRODUCTION BRIDGE','Cancelled.');
    await inspect(p.phase);
    save(receipt('DEPLOYING'));
    await deploy(closedConfig());
    await inspect(rpcPhase);
  }
  if(prior?.phase!=='READY')save(receipt('READY'));
  log('PRODUCTION CLOSED BRIDGE READY / GATE CLOSED / ANONYMOUS HTTP 401 / NO COMMERCE TABLES');
}
async function main(){
  check(process.argv.length===2,'No arguments accepted.');
  const root=process.platform==='win32'?process.env.LOCALAPPDATA:join(homedir(),'.local','state');
  check(root,'Local state unavailable.');
  const folder=join(root,'SyriacPlatform','OccasionProduction-v1'),lock=join(folder,'closed-bridge.lock');
  const read=name=>JSON.parse(readFileSync(join(folder,name),'utf8')),file=join(folder,'closed-bridge.json');
  mkdirSync(lock);
  let work,rl;
  try{
    const cloud=read('cloudflare.json'),held=read('held-bridge.json'),ledger=read('closed-ledger.json');
    work=mkdtempSync(join(tmpdir(),'syriac-closed-bridge-'));rl=createInterface({input:process.stdin,output:process.stdout});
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
    await deployClosedBridge({cloud,held,ledger,api,query,load:()=>existsSync(file)?read('closed-bridge.json'):null,
      save:v=>{const temp=file+'.tmp';writeFileSync(temp,JSON.stringify(v,null,2)+'\n',{flag:'wx',mode:0o600});renameSync(temp,file);},
      ask:q=>rl.question(q),anonymous:async url=>{
        const r=await fetch(url,{method:'POST',headers:{'Content-Type':'application/json'},body:'{}',redirect:'error',signal:AbortSignal.timeout(15000)});
        await r.body?.cancel();return r.status;
      },deploy:cfg=>{
        for(const name of ['deployment-identity.mjs','held-wire.mjs','held-google-identity.mjs','held-worker.mjs','closed-wire.mjs','closed-worker.mjs',
          'rpc-worker.mjs','rpc-contract.mjs','rpc-vocabulary.mjs'])
          copyFileSync(join(dirname(fileURLToPath(import.meta.url)),name),join(work,name));
        writeFileSync(join(work,'wrangler.json'),JSON.stringify(cfg,null,2));
        check(run(['deploy','--config=wrangler.json']).includes(p.workerUrl.replace('/probe','')),'Worker deployment URL refused.');
      }});
    console.log('OLD HELD PROBE RETAINED / NO D1 WRITE / NO R2 WRITE / NO PLAY WRITE');
  }finally{rl?.close();if(work)rmSync(work,{recursive:true,force:true});rmdirSync(lock);}
}
if(process.argv[1]&&resolve(process.argv[1])===fileURLToPath(import.meta.url))
  main().catch(e=>{console.error('STOP: '+(e instanceof SyntaxError?'Invalid receipt or provider response.':e.message));process.exitCode=1;});
