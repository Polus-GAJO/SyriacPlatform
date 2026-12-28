// Provision only the empty production storage resources. Never deploy or upload.
import {spawnSync} from 'node:child_process';
import {existsSync,mkdirSync,mkdtempSync,readFileSync,renameSync,rmSync,writeFileSync} from 'node:fs';
import {homedir,tmpdir} from 'node:os';
import {join,resolve} from 'node:path';
import {fileURLToPath} from 'node:url';
import {createInterface} from 'node:readline/promises';
export const accountId='fd9f2e4fe4c195f9cd5d08340037b5e0';
export const dbName='syriacplatform-commerce-production';
export const bucket='syriacplatform-occasions-production';
const oldDbs={
  'syriacplatform-commerce-network-fixture':'7db63f0e-98dc-4bdb-8182-13f99dc377ac',
  'syriacplatform-commerce-network-fixture-v2':'445d1ac4-8d31-4160-96bc-540cf79015b6',
  'syriacplatform-commerce-network-restore-fixture':'155c7abb-b471-4a74-b1e9-5d9b80135c07'
};
const check=(ok,message)=>{if(!ok)throw Error(message);};
const uuid=v=>typeof v==='string'&&/^[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}$/.test(v);
function idOf(row){
  const ids=[row.uuid,row.id,row.database_id].filter(x=>x!=null);
  check(ids.length&&ids.every(x=>uuid(x)&&x===ids[0]),'Invalid D1 identity.');
  return ids[0];
}
function find(rows,name){
  const matches=rows.filter(r=>r.name===name);
  check(matches.length<=1,'Ambiguous D1 name.');
  return matches.length?idOf(matches[0]):null;
}
function names(output){
  // Wrangler 4 prints "name: <bucket>"; tolerate the JSON array format too.
  const raw=output.trim();
  if(raw.startsWith('[')){
    const list=JSON.parse(raw);
    check(Array.isArray(list)&&list.every(x=>typeof x.name==='string'),'R2 list refused.');
    return list.map(x=>x.name);
  }
  return [...raw.matchAll(/^\s*name:\s+([a-z0-9][a-z0-9-]*)(?:\s*)$/gm)].map(x=>x[1]);
}
function receipt(databaseId,phase){
  return {kind:'OCCASION_PRODUCTION_CLOUD_V1',accountId,dbName,databaseId,bucket,phase};
}
export async function prepareCloudflare({run,load,save,ask,log=console.log}){
  function inspect(){
    const rows=JSON.parse(run(['d1','list','--json']));
    check(Array.isArray(rows),'D1 list refused.');
    for(const [name,id] of Object.entries(oldDbs))
      check(find(rows,name)===id,'Known test D1 identity missing; wrong account or inaccessible resources.');
    const databaseId=find(rows,dbName);
    if(databaseId)check(!Object.values(oldDbs).includes(databaseId),'Production D1 aliases test D1.');
    const buckets=names(run(['r2','bucket','list']));
    check(buckets.includes('syriacplatform-sandbox'),'Known sandbox bucket missing; stop.');
    check(buckets.filter(x=>x===bucket).length<=1,'Ambiguous R2 bucket.');
    return {databaseId,hasBucket:buckets.includes(bucket)};
  }
  let observed=inspect();
  let state=load();
  if(state){
    check(uuid(state.databaseId)&&['D1_CREATED','RESOURCES_CREATED'].includes(state.phase)&&
      Object.keys(receipt(state.databaseId,state.phase)).every(k=>state[k]===receipt(state.databaseId,state.phase)[k])&&
      observed.databaseId===state.databaseId,'Local receipt or production D1 identity changed.');
    if(state.phase==='RESOURCES_CREATED'){
      check(observed.hasBucket,'Recorded production bucket missing.');
      log('PRODUCTION CF RESOURCES VERIFIED / NO CLOUD WRITE');
      return state;
    }
    check(!observed.hasBucket,'Unrecorded production bucket exists; do not adopt or reset.');
  }else check(!observed.databaseId&&!observed.hasBucket,'Unrecorded production resource exists; stop for identity review.');
  log('Known Cloudflare test resources verified. Only new empty D1 and private-by-default R2 will be created.');
  log('Cloud usage may incur charges. No content, Worker, credentials or Play operations.');
  check(await ask('Type CREATE PRODUCTION CF to continue: ')==='CREATE PRODUCTION CF','Cancelled.');
  // Confirm the inventory again after the confirmation.
  const fresh=inspect();
  check(fresh.databaseId===observed.databaseId&&fresh.hasBucket===observed.hasBucket,'Inventory changed; stop.');
  if(!state){
    run(['d1','create',dbName,'--location','weur','--update-config=false']);
    observed=inspect();
    check(uuid(observed.databaseId)&&!observed.hasBucket,'New D1 not confirmed; do not retry creation blindly.');
    state=receipt(observed.databaseId,'D1_CREATED');
    save(state);
    log('D1_DATABASE_ID='+state.databaseId+' / EMPTY D1 CREATED');
  }
  run(['r2','bucket','create',bucket,'--location','weur']);
  observed=inspect();
  check(observed.databaseId===state.databaseId&&observed.hasBucket,'New bucket not confirmed; do not retry creation blindly.');
  state=receipt(state.databaseId,'RESOURCES_CREATED');
  save(state);
  log('PRODUCTION CF RESOURCES READY / NO UPLOAD / NO WORKER / NO PLAY WRITE');
  return state;
}
async function main(){
  const root=process.platform==='win32'?process.env.LOCALAPPDATA:join(homedir(),'.local','state');
  check(root,'Local state folder unavailable.');
  const folder=join(root,'SyriacPlatform','OccasionProduction-v1');
  mkdirSync(folder,{recursive:true,mode:0o700});
  const file=join(folder,'cloudflare.json');
  const lock=join(folder,'cloudflare.lock');
  mkdirSync(lock); // refuse simultaneous provisioning or an interrupted run until reviewed
  let work,rl;
  try{
    work=mkdtempSync(join(tmpdir(),'syriac-prod-cf-'));
    rl=createInterface({input:process.stdin,output:process.stdout});
    const run=args=>{
      const argv=['--yes','wrangler@4.177.0',...args];
      check(argv.every(arg=>/^[a-zA-Z0-9_.@:=/-]+$/.test(arg)),'Unsafe CLI argument.');
      const windows=process.platform==='win32';
      const r=spawnSync(windows?'npx.cmd':'npx',argv,{shell:windows,cwd:work,encoding:'utf8',
        env:{...process.env,CLOUDFLARE_ACCOUNT_ID:accountId},maxBuffer:8*1024*1024});
      check(!r.error&&r.status===0,'Wrangler '+args.slice(0,2).join(' ')+' failed; inspect authenticated CLI, do not retry writes blindly.');
      return r.stdout;
    };
    const result=await prepareCloudflare({run,load:()=>existsSync(file)?JSON.parse(readFileSync(file,'utf8')):null,
      save:value=>{const temp=file+'.tmp';writeFileSync(temp,JSON.stringify(value,null,2)+'\n',{mode:0o600,flag:'wx'});renameSync(temp,file);},
      ask:q=>rl.question(q)});
    console.log('D1_DATABASE_ID='+result.databaseId);
    console.log('R2_BUCKET='+bucket);
    console.log('STATE_FILE='+file);
    console.log('STOP: no publication. Verify R2 public access settings before any upload.');
  }finally{
    rl?.close();
    if(work)rmSync(work,{recursive:true,force:true});
    rmSync(lock,{recursive:true,force:true});
  }
}
if(process.argv[1]&&resolve(process.argv[1])===fileURLToPath(import.meta.url))
  main().catch(e=>{console.error('STOP: '+e.message);process.exitCode=1;});
