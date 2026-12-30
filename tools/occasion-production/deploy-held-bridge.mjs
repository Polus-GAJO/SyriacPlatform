// Operator-side only. The existing Wrangler login is used locally for exact
// account reads and one new sentinel/Worker. No token is printed or persisted.
import {spawnSync} from 'node:child_process';
import {existsSync,mkdirSync,mkdtempSync,readFileSync,renameSync,rmSync,writeFileSync,copyFileSync} from 'node:fs';
import {homedir,tmpdir} from 'node:os';
import {dirname,join,resolve} from 'node:path';
import {fileURLToPath} from 'node:url';
import {createInterface} from 'node:readline/promises';
import {production as p,identityTable,identityCreate,identityRead,identityMatches} from './deployment-identity.mjs';
const requireOk=(v,msg)=>{if(!v)throw Error(msg);};
export const exactReceipt={kind:'OCCASION_PRODUCTION_CLOUD_V1',accountId:p.accountId,dbName:p.databaseName,databaseId:p.databaseId,bucket:p.bucket,phase:'RESOURCES_CREATED'};
export const stateValue=phase=>({kind:'OCCASION_PRODUCTION_HELD_BRIDGE_V1',databaseId:p.databaseId,worker:p.worker,
  bucket:p.bucket,authoritySha256:p.authoritySha256,phase});
export const matches=(v,w)=>v&&Object.keys(v).length===Object.keys(w).length&&Object.entries(w).every(([k,x])=>v[k]===x);
const old={'syriacplatform-commerce-network-fixture-v2':'445d1ac4-8d31-4160-96bc-540cf79015b6',
  'syriacplatform-commerce-network-restore-fixture':'155c7abb-b471-4a74-b1e9-5d9b80135c07'};
const sqlInventory="SELECT name,type FROM sqlite_schema WHERE name NOT LIKE 'sqlite_%' AND name <> '_cf_KV' ORDER BY name";
const d1='/d1/database/'+p.databaseId+'/query';
const r2='/r2/buckets/'+p.bucket;
const settingsPath='/workers/scripts/'+p.worker+'/settings';
export function wranglerConfig(){
  return {name:p.worker,main:'held-worker.mjs',compatibility_date:'2026-12-28',workers_dev:true,
    preview_urls:false,observability:{enabled:false},
    vars:{TARGET_DB:p.databaseId,RUNTIME_SUBJECT:p.runtimeSubject,AUTHORITY_SHA256:p.authoritySha256,PRODUCTION_PHASE:p.phase},
    d1_databases:[{binding:'PRODUCTION_DB',database_name:p.databaseName,database_id:p.databaseId}],
    r2_buckets:[{binding:'PRODUCTION_ARCHIVES',bucket_name:p.bucket}]};
}
// Shared read-only checks; schema checks belong to each phase.
export async function verifyHeldResources(api,phase=p.phase,extraVars={}){
    for(const [name,id] of Object.entries({...old,[p.databaseName]:p.databaseId})){
      const db=await api('/d1/database/'+id);
      const ids=[db?.uuid,db?.id,db?.database_id].filter(x=>x!=null);
      requireOk(ids.length>0&&ids.every(x=>x===id)&&db.name===name,'D1 account or identity differs.');
    }
    const managed=await api(r2+'/domains/managed'),custom=await api(r2+'/domains/custom');
    requireOk(managed?.enabled===false&&Array.isArray(custom?.domains)&&custom.domains.length===0,'R2 public access not confirmed disabled.');
    const workers=await api('/workers/scripts');
    requireOk(Array.isArray(workers)&&workers.every(w=>typeof w.id==='string')&&
      ['syriac-commerce-network-ledger-v2','syriac-commerce-network-restore-ledger'].every(name=>workers.some(w=>w.id===name)),
      'Known Worker inventory not confirmed.');
    requireOk(workers.filter(w=>w.id===p.worker).length<=1,'Ambiguous Worker identity.');
    const hasWorker=workers.some(w=>w.id===p.worker);
    if(hasWorker){
      const settings=await api(settingsPath),bindings=settings?.bindings;
      requireOk(Array.isArray(bindings)&&bindings.length===6+Object.keys(extraVars).length,'Held Worker binding count differs.');
      const byName=name=>{const rows=bindings.filter(b=>b.name===name);return rows.length===1?rows[0]:null;};
      const db=byName('PRODUCTION_DB'),r2Binding=byName('PRODUCTION_ARCHIVES');
      const ids=[db?.database_id,db?.id].filter(x=>x!=null);
      requireOk(db?.type==='d1'&&ids.length&&ids.every(x=>x===p.databaseId)&&
        r2Binding?.type==='r2_bucket'&&r2Binding.bucket_name===p.bucket,'Held Worker storage binding differs.');
      for(const [name,text] of Object.entries({...wranglerConfig().vars,PRODUCTION_PHASE:phase,...extraVars})){
        const v=byName(name);requireOk(v?.type==='plain_text'&&v.text===text,'Held Worker variable differs.');
      }
    }
    return hasWorker;
}
export async function provisionHeldBridge({receipt,api,load,save,ask,deploy,anonymous,log=console.log}){
  requireOk(matches(receipt,exactReceipt),'Wrong or missing production Cloudflare receipt.');
  async function query(sql){
    const result=await api(d1,{sql});
    requireOk(Array.isArray(result)&&result.length===1&&result[0].success===true&&Array.isArray(result[0].results),'D1 result refused.');
    return result[0].results;
  }
  async function inspect(){
    const hasWorker=await verifyHeldResources(api);
    const schema=await query(sqlInventory);
    const empty=schema.length===0;
    if(!empty)requireOk(schema.length===1&&schema[0].name===identityTable&&schema[0].type==='table'&&
      identityMatches(await query(identityRead)),'Production D1 is not empty or the held identity differs.');
    return {empty,hasWorker};
  }
  const verifyAnonymous=async()=>requireOk(await anonymous()===401,'Worker did not reject anonymous probe; wait for review.');
  let seen=await inspect(),state=load();
  if(state){
    requireOk(['PINNED','READY'].includes(state.phase)&&matches(state,stateValue(state.phase))&&!seen.empty,'Held bridge receipt differs.');
    if(state.phase==='READY'){
      requireOk(seen.hasWorker,'Recorded Worker missing.');
      await verifyAnonymous();log('PRODUCTION HELD BRIDGE VERIFIED / NO CLOUD WRITE');return state;
    }
    requireOk(!seen.hasWorker,'Unexpected existing Worker; preserve it for review.');
  }else requireOk(seen.empty&&!seen.hasWorker,'Unrecorded production schema or Worker exists. Stop; do not adopt.');
  log('PRODUCTION D1 IDENTITY AND R2 PRIVATE ACCESS VERIFIED / TEST RESOURCES UNCHANGED');
  log('Create a single held D1 identity table and one new Worker. No archive upload or commerce SQL. Cloud usage may incur charges.');
  requireOk(await ask('Type DEPLOY HELD PRODUCTION BRIDGE to continue: ')==='DEPLOY HELD PRODUCTION BRIDGE','Cancelled.');
  const again=await inspect();
  requireOk(seen.empty===again.empty&&seen.hasWorker===again.hasWorker,'Inventory changed.');
  if(!state){
    await query(identityCreate);
    requireOk(identityMatches(await query(identityRead)),'New sentinel not confirmed.');
    state=stateValue('PINNED');save(state);
  }
  await deploy(wranglerConfig());
  seen=await inspect();
  requireOk(!seen.empty&&seen.hasWorker,'Held Worker deployment not confirmed.');
  await verifyAnonymous();
  state=stateValue('READY');save(state);
  log('PRODUCTION HELD BRIDGE READY / R2 PRIVATE / ANONYMOUS HTTP 401 / NO COMMERCE');
  return state;
}
// Strictly fixed API hostname, account and endpoint paths; do not propagate
// provider bodies or the authentication token in errors.
export function makeApi(token,fetchImpl=globalThis.fetch){
  requireOk(typeof token==='string'&&token.length>=20&&token.length<=8192&&!/[\s\x00-\x1f]/.test(token),'Wrangler authentication refused.');
  return async(path,body)=>{
    const permitted=new Set([...Object.values(old),p.databaseId].map(x=>'/d1/database/'+x));
    permitted.add(r2+'/domains/managed');permitted.add(r2+'/domains/custom');permitted.add('/workers/scripts');permitted.add(settingsPath);
    requireOk(body===undefined?permitted.has(path):path===d1&&Object.keys(body).length===1&&[sqlInventory,identityRead,identityCreate].includes(body.sql),'Unexpected API operation.');
    const response=await fetchImpl('https://api.cloudflare.com/client/v4/accounts/'+p.accountId+path,
      {method:body===undefined?'GET':'POST',headers:{Authorization:'Bearer '+token,Accept:'application/json',
        ...(body===undefined?{}:{'Content-Type':'application/json'})},
        ...(body===undefined?{}:{body:JSON.stringify(body)}),redirect:'error',signal:AbortSignal.timeout(30000)});
    requireOk(response.ok,'Cloudflare '+path+' request failed (HTTP '+response.status+').');
    const value=await response.json();
    requireOk(value.success===true&&value.result!==undefined,'Cloudflare response refused: '+path);
    if(path==='/workers/scripts'&&value.result_info){
      requireOk((value.result_info.total_count??value.result.length)===value.result.length&&
        (value.result_info.total_pages??1)<=1,'Worker inventory pagination requires review.');
    }
    return value.result;
  };
}
async function main(){
  const root=process.platform==='win32'?process.env.LOCALAPPDATA:join(homedir(),'.local','state');
  requireOk(root,'Local state unavailable.');
  const folder=join(root,'SyriacPlatform','OccasionProduction-v1'),lock=join(folder,'bridge.lock');
  const receipt=JSON.parse(readFileSync(join(folder,'cloudflare.json'),'utf8'));
  requireOk(matches(receipt,exactReceipt),'Production Cloudflare receipt differs.');
  mkdirSync(lock);
  let work,rl;
  try{
    work=mkdtempSync(join(tmpdir(),'syriac-held-bridge-'));
    rl=createInterface({input:process.stdin,output:process.stdout});
    const run=args=>{
      const argv=['--yes','wrangler@4.177.0',...args];
      requireOk(argv.every(a=>/^[a-zA-Z0-9_.@:=/-]+$/.test(a)),'Unexpected CLI argument.');
      // Windows batch launch without shell:true / DEP0190. All args fixed and
      // validated, no user strings or secrets are passed through cmd.
      const win=process.platform==='win32';
      const r=spawnSync(win?'cmd.exe':'npx',win?['/d','/s','/c','npx.cmd '+argv.join(' ')]:argv,
        {cwd:work,encoding:'utf8',env:{...process.env,CLOUDFLARE_ACCOUNT_ID:p.accountId},maxBuffer:8*1024*1024});
      requireOk(!r.error&&r.status===0,'Wrangler '+args.slice(0,2).join(' ')+' failed. Preserve any resources; do not retry writes blindly.');
      return r.stdout;
    };
    let auth;
    try{auth=JSON.parse(run(['auth','token','--json']));}catch{throw Error('Could not obtain local Wrangler authentication in memory. Do not print or paste tokens.');}
    requireOk(['api_token','oauth'].includes(auth?.type),'Wrangler bearer credential required.');
    const api=makeApi(auth.token);auth=null;
    const file=join(folder,'held-bridge.json');
    await provisionHeldBridge({receipt,api,load:()=>existsSync(file)?JSON.parse(readFileSync(file,'utf8')):null,
      save:v=>{const temp=file+'.tmp';writeFileSync(temp,JSON.stringify(v,null,2)+'\n',{flag:'wx',mode:0o600});renameSync(temp,file);},
      ask:q=>rl.question(q),deploy:cfg=>{
        for(const name of ['deployment-identity.mjs','held-wire.mjs','held-google-identity.mjs','held-worker.mjs'])
          copyFileSync(join(dirname(fileURLToPath(import.meta.url)),name),join(work,name));
        writeFileSync(join(work,'wrangler.json'),JSON.stringify(cfg,null,2));
        const output=run(['deploy','--config=wrangler.json']);
        requireOk(output.includes(p.workerUrl.replace('/probe','')),'Unexpected Worker URL. Preserve deployment for review.');
      },anonymous:async()=>{
        for(let i=0;i<6;i++){
          const r=await fetch(p.workerUrl,{method:'POST',headers:{'Content-Type':'application/json'},body:'{}',redirect:'error',signal:AbortSignal.timeout(15000)});
          await r.body?.cancel();if(r.status===401)return 401;
          await new Promise(r=>setTimeout(r,3000));
        }
        return 0;
      }});
    console.log('D1_DATABASE_ID='+p.databaseId+'\nWORKER='+p.workerUrl+'\nSTOP: wait for held Cloud Run connection. No archive upload or Play write.');
  }finally{rl?.close();if(work)rmSync(work,{recursive:true,force:true});rmSync(lock,{recursive:true,force:true});}
}
if(process.argv[1]&&resolve(process.argv[1])===fileURLToPath(import.meta.url))
  main().catch(e=>{console.error('STOP: '+e.message);process.exitCode=1;});
