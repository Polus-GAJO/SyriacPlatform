// Operator-only migration of the disabled RPC gate. No runtime activation.
import {DatabaseSync} from 'node:sqlite';
import {spawnSync} from 'node:child_process';
import {existsSync,mkdirSync,readFileSync,writeFileSync,renameSync,rmdirSync,mkdtempSync,rmSync} from 'node:fs';
import {join,resolve} from 'node:path';
import {homedir,tmpdir} from 'node:os';
import {fileURLToPath} from 'node:url';
import {createInterface} from 'node:readline/promises';
import {production as p,identityCreate,identityRead,identityMatches} from './deployment-identity.mjs';
import {exactReceipt,stateValue,matches,verifyHeldResources,makeApi} from './deploy-held-bridge.mjs';
import {gateTable,gateSchema,nonceTable,nonceSchema,nonceIndex} from './rpc-worker.mjs';
import {rpcPhase} from './rpc-contract.mjs';

const check=(ok,message)=>{if(!ok)throw Error(message);};
export const gateRow=Object.freeze({singleton:1,target_db:p.databaseId,runtime_subject:p.runtimeSubject,
  authority_sha256:p.authoritySha256,phase:rpcPhase,enabled:0});
// Values are compile-time constants, not operator input.
const gateInsert='INSERT INTO '+gateTable+' VALUES(1,'+
  [p.databaseId,p.runtimeSubject,p.authoritySha256,rpcPhase].map(v=>"'"+v+"'").join(',')+',0)';
export const inventory="SELECT name,type,tbl_name,sql FROM sqlite_schema WHERE name NOT LIKE 'sqlite_%' AND name <> '_cf_KV' ORDER BY name";
export const gateRead='SELECT * FROM '+gateTable,nonceRead='SELECT count(*) AS n FROM '+nonceTable;
export const mutations=Object.freeze([gateSchema,gateInsert,nonceSchema,nonceIndex]);
const queries=[inventory,identityRead,gateRead,nonceRead];
const normalize=rows=>JSON.stringify(rows.map(row=>[row.name,row.type,row.tbl_name,row.sql?.replace(/\s+/g,' ').trim()]));
// Generate exact SQLite-stored schema for every permitted prefix, including
// the AS SELECT sentinel. This local database is not used for cloud state.
function prefixes(){
  const db=new DatabaseSync(':memory:');
  try{
    db.exec(identityCreate);
    const read=()=>normalize(db.prepare(inventory).all());
    const results=[read()];
    for(const sql of mutations){db.exec(sql);results.push(read());}
    return results;
  }finally{db.close();}
}
const expected=prefixes();
export const receiptValue=phase=>({kind:'OCCASION_PRODUCTION_CLOSED_LEDGER_V1',databaseId:p.databaseId,authoritySha256:p.authoritySha256,phase});

export async function verifyClosedSchema(query){
  check(identityMatches(await query(identityRead)),'Production sentinel differs.');
  check(normalize(await query(inventory))===expected[4],'Closed schema differs.');
  const rows=await query(gateRead),n=await query(nonceRead);
  check(rows.length===1&&matches(rows[0],gateRow)&&n.length===1&&n[0].n===0,'Closed gate or nonce state differs.');
}
export async function prepareClosedLedger({receipt,heldReceipt,api,query,load,save,ask,anonymous,log=console.log}){
  check(matches(receipt,exactReceipt)&&matches(heldReceipt,stateValue('READY')),'Existing production receipts not confirmed.');
  async function inspect(){
    check(await verifyHeldResources(api),'Held production Worker missing.');
    check(await anonymous()===401,'Held Worker did not refuse anonymous access.');
    check(identityMatches(await query(identityRead)),'Production sentinel differs.');
    const shape=normalize(await query(inventory));
    const allowed=expected.map((v,i)=>v===shape?i:-1).filter(i=>i>=0);
    check(allowed.length>0,'Unexpected production schema; preserve it.');
    if(allowed.includes(0))return 0;
    const rows=await query(gateRead);
    if(allowed.includes(1)&&rows.length===0)return 1;
    check(rows.length===1&&matches(rows[0],gateRow),'RPC gate is not exactly closed.');
    const stage=allowed.filter(i=>i>=2);
    check(stage.length===1,'Schema prefix refused.');
    if(stage[0]>=3){
      const n=await query(nonceRead);check(n.length===1&&n[0].n===0,'Nonce table is not empty.');
    }
    return stage[0];
  }
  let stage=await inspect(),state=load();
  if(state){
    check(['MIGRATING','READY'].includes(state.phase)&&matches(state,receiptValue(state.phase)),'Closed ledger receipt differs.');
    if(state.phase==='READY'){
      check(stage===4,'Recorded closed schema differs.');
      log('PRODUCTION LEDGER GATE CLOSED / D1 SCHEMA VERIFIED / ZERO NONCES / NO COMMERCE TABLES');return;
    }
  }else check(stage===0,'Unrecorded partial schema; do not adopt.');
  log('Prepare only the disabled RPC gate and empty replay table. The existing Worker and private Cloud Run remain unchanged. Cloud usage may incur charges.');
  check(await ask('Type PREPARE CLOSED PRODUCTION LEDGER to continue: ')==='PREPARE CLOSED PRODUCTION LEDGER','Cancelled.');
  check(await inspect()===stage,'Schema changed before operation.');
  if(!state)save(receiptValue('MIGRATING'));
  while(stage<4){
    await query(mutations[stage]);
    check(await inspect()===stage+1,'Migration prefix not confirmed.');
    stage++;
  }
  save(receiptValue('READY'));
  log('PRODUCTION LEDGER GATE CLOSED / D1 SCHEMA VERIFIED / ZERO NONCES / NO COMMERCE TABLES');
}

export function makeLedgerQuery(token,fetchImpl=globalThis.fetch,{readOnly=false}={}){
  check(typeof token==='string'&&token.length>=20&&token.length<=8192&&!/[\s\x00-\x1f]/.test(token),'Wrangler authentication refused.');
  return async sql=>{
    check((readOnly?queries:[...queries,...mutations]).includes(sql),'Unexpected SQL refused.');
    const r=await fetchImpl('https://api.cloudflare.com/client/v4/accounts/'+p.accountId+'/d1/database/'+p.databaseId+'/query',
      {method:'POST',headers:{Authorization:'Bearer '+token,Accept:'application/json','Content-Type':'application/json'},
        body:JSON.stringify({sql}),redirect:'error',signal:AbortSignal.timeout(30000)});
    check(r.ok,'D1 query failed (HTTP '+r.status+').');
    const v=await r.json();
    check(v.success===true&&Array.isArray(v.result)&&v.result.length===1&&v.result[0]?.success===true&&Array.isArray(v.result[0].results),'D1 query result refused.');
    return v.result[0].results;
  };
}
async function main(){
  check(process.argv.length===2,'No command arguments accepted.');
  const root=process.platform==='win32'?process.env.LOCALAPPDATA:join(homedir(),'.local','state');
  check(root,'Local state unavailable.');
  const folder=join(root,'SyriacPlatform','OccasionProduction-v1'),lock=join(folder,'closed-ledger.lock');
  const read=name=>JSON.parse(readFileSync(join(folder,name),'utf8'));
  const file=join(folder,'closed-ledger.json');
  mkdirSync(lock);
  let work,rl;
  try{
    const receipt=read('cloudflare.json'),heldReceipt=read('held-bridge.json');
    check(matches(receipt,exactReceipt)&&matches(heldReceipt,stateValue('READY')),'Production receipts refused.');
    work=mkdtempSync(join(tmpdir(),'syriac-closed-ledger-'));
    const args=['--yes','wrangler@4.177.0','auth','token','--json'];
    const win=process.platform==='win32';
    const run=spawnSync(win?'cmd.exe':'npx',win?['/d','/s','/c','npx.cmd '+args.join(' ')]:args,
      {cwd:work,encoding:'utf8',env:{...process.env,CLOUDFLARE_ACCOUNT_ID:p.accountId},maxBuffer:8*1024*1024});
    check(!run.error&&run.status===0,'Wrangler authentication failed.');
    let auth;
    try{auth=JSON.parse(run.stdout);}catch{throw Error('Wrangler authentication output refused.');}
    check(['api_token','oauth'].includes(auth?.type),'Wrangler bearer credential required.');
    const api=makeApi(auth.token),query=makeLedgerQuery(auth.token);
    auth=null;
    rl=createInterface({input:process.stdin,output:process.stdout});
    await prepareClosedLedger({receipt,heldReceipt,api,query,load:()=>existsSync(file)?read('closed-ledger.json'):null,
      save:v=>{const temp=file+'.tmp';writeFileSync(temp,JSON.stringify(v,null,2)+'\n',{flag:'wx',mode:0o600});renameSync(temp,file);},
      ask:q=>rl.question(q),anonymous:async()=>{
        const r=await fetch(p.workerUrl,{method:'POST',headers:{'Content-Type':'application/json'},body:'{}',redirect:'error',signal:AbortSignal.timeout(15000)});
        await r.body?.cancel();return r.status;
      }});
    console.log('NO WORKER OR CLOUD RUN DEPLOY / NO IAM GRANT / NO R2 WRITE / NO PLAY WRITE');
  }finally{rl?.close();if(work)rmSync(work,{recursive:true,force:true});rmdirSync(lock);}
}
if(process.argv[1]&&resolve(process.argv[1])===fileURLToPath(import.meta.url))
  main().catch(e=>{console.error('STOP: '+(e instanceof SyntaxError?'Invalid local or provider response.':e.message));process.exitCode=1;});
