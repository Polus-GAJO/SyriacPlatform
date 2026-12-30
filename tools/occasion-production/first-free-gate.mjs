// Windows operator: open only the already restricted, verified free Worker
// gate for V4 / 370. Close separately even after lease expiry. No other SQL.
import {spawnSync} from 'node:child_process';
import {existsSync,mkdirSync,mkdtempSync,readFileSync,writeFileSync,rmSync,rmdirSync} from 'node:fs';
import {homedir,tmpdir} from 'node:os';
import {join,resolve} from 'node:path';
import {fileURLToPath} from 'node:url';
import {createInterface} from 'node:readline/promises';
import {production as p,firstFreeRuntime as f,identityRead,identityMatches} from './deployment-identity.mjs';
import {gateTable} from './rpc-worker.mjs';
import {rpcPhase} from './rpc-contract.mjs';
import {closedGateRow} from './closed-wire.mjs';
import {gateRead} from './prepare-closed-ledger.mjs';
import {verifyHeldCommerceSchema} from './held-commerce-schema.mjs';
import {acceptedPreflight} from './prepare-held-commerce-ledger.mjs';
import {matches,verifyHeldResources,makeApi} from './deploy-held-bridge.mjs';
import {receipt as bridgeReceipt,makeFreeSchemaQuery} from './deploy-first-free-bridge.mjs';
import {verifyReady} from './deploy-first-free-library.mjs';
const check=(v,m='Gate refused')=>{if(!v)throw Error(m);};
const conditions=Object.entries(closedGateRow).filter(([k])=>k!=='enabled').map(([k,v])=>k+'='+(typeof v==='number'?v:"'"+v+"'")).join(' AND ');
export const gateChange=(open)=>'UPDATE '+gateTable+' SET enabled='+(open?1:0)+' WHERE '+conditions+' AND enabled='+(open?0:1);
export function makeGateMutation(token,fetchImpl=globalThis.fetch){
  check(typeof token==='string'&&token.length>=20&&token.length<=8192&&!/[\s\x00-\x1f]/.test(token),'Wrangler token refused');
  return async open=>{
    check(typeof open==='boolean','Gate operation refused');
    const r=await fetchImpl('https://api.cloudflare.com/client/v4/accounts/'+p.accountId+'/d1/database/'+p.databaseId+'/query',
      {method:'POST',headers:{Authorization:'Bearer '+token,Accept:'application/json','Content-Type':'application/json'},
        body:JSON.stringify({sql:gateChange(open)}),redirect:'error',signal:AbortSignal.timeout(30000)});
    check(r.ok,'Gate HTTP '+r.status);const v=await r.json();
    check(v.success===true&&v.result?.length===1&&v.result[0].success===true&&v.result[0].meta?.changes===1,'Gate exact update not confirmed');
  };
}
export async function changeFreeGate({open,bridge,api,query,change,ready,ask,load,save,now=Date.now,log=console.log}){
  check(typeof open==='boolean'&&bridge?.phase==='READY'&&/^sha256:[a-f0-9]{64}$/.test(bridge.tester)&&
    Number.isSafeInteger(bridge.expires)&&matches(bridge,bridgeReceipt(bridge.tester,bridge.expires,'READY')),'Restricted bridge receipt refused');
  const expected={kind:'FIRST_FREE_GATE_V1',tester:bridge.tester,expires:bridge.expires,subject:f.subject};
  const vars={FREE_TESTER_FINGERPRINT:bridge.tester,FREE_EXPIRES_AT_MS:String(bridge.expires)};
  async function state(){
    check(identityMatches(await query(identityRead)),'Primary identity differs');
    const rows=await query(gateRead);
    check(rows.length===1&&[0,1].includes(rows[0].enabled)&&matches(rows[0],{...closedGateRow,enabled:rows[0].enabled}),'Gate row differs');
    return rows[0].enabled;
  }
  // Reclosure never depends on the host, the lease or empty challenge tables.
  // The exact primary identity/row is still required.
  if(!open){
    const current=await state();
    if(current===0){log('MADDONO FREE GATE CLOSED / READ ONLY');return;}
    check(await ask('Type CLOSE MADDONO FREE GATE to continue: ')==='CLOSE MADDONO FREE GATE','Cancelled');
    check(await state()===1,'Gate changed');await change(false);check(await state()===0,'Gate close readback refused');
    save({...expected,phase:'CLOSED'});log('MADDONO FREE GATE CLOSED / NO PAID OR ARCHIVE CHANGE');return;
  }
  check(bridge.expires-now()>=10*60000&&bridge.expires-now()<=86400000,'Free test window too short');
  check(!load(),'Prior gate operation exists');
  async function precheck(){
    check(await verifyHeldResources(api,rpcPhase,vars),'Restricted Worker missing');
    const v=await verifyHeldCommerceSchema(query);
    check(v.ddlCount===23&&v.schemaSha256===acceptedPreflight.schemaSha256&&!v.gateEnabled&&v.nonceCount===0&&v.commerceRows===0,'Closed schema differs');
    await ready({expiresAtMs:bridge.expires,gate:'FREE_BRIDGE_CLOSED'});
    check(await state()===0,'Gate changed');
  }
  await precheck();
  log('FREE V4 HOST VERIFIED / ONE DEVICE / EXACT 370 / PURCHASES REFUSED');
  log('Enable only the restricted primary gate until the existing service lease expires. Close this gate after the phone download; existing staged probe will refuse while it is open.');
  check(await ask('Type OPEN MADDONO FIRST FREE TEST to continue: ')==='OPEN MADDONO FIRST FREE TEST','Cancelled');
  await precheck();check(!load(),'Concurrent gate operation');
  save({...expected,phase:'OPENING'});
  try{
    await change(true);check(await state()===1,'Gate open readback refused');
    await new Promise(r=>setTimeout(r,1200));
    await ready({expiresAtMs:bridge.expires,gate:'FREE_BRIDGE_OPEN'});
    save({...expected,phase:'OPEN'});
    log('MADDONO V4 FIRST FREE TEST OPEN / OCCASION 370 ONLY / ONE TESTER / NO PAID PATH');
  }catch(e){
    // A readback must prove the gate open before an exact safety reclosure.
    try{if(await state()===1){await change(false);check(await state()===0,'Gate close readback refused');log('FREE GATE RE-CLOSED AFTER FAILED VERIFICATION');}}catch{log('STOP: Verify and close the primary gate before retrying.');}
    throw e;
  }
}
async function main(){
  check(process.argv.length===3&&['open','close'].includes(process.argv[2]),'Expected open or close');
  const open=process.argv[2]==='open',root=process.platform==='win32'?process.env.LOCALAPPDATA:join(homedir(),'.local','state');
  check(root,'Local state unavailable');
  const folder=join(root,'SyriacPlatform','OccasionProduction-v1'),lock=join(folder,'first-free-gate.lock'),file=join(folder,'first-free-gate.json');
  const bridge=JSON.parse(readFileSync(join(folder,'first-free-bridge.json'),'utf8'));
  if(open)for(const name of ['bridge.lock','closed-ledger.lock','closed-bridge.lock','first-publication.lock','staged-bridge.lock','held-commerce-schema.lock','first-free-bridge.lock','first-free-gate.json.tmp'])
    check(!existsSync(join(folder,name)),'Other production operation or receipt present');
  mkdirSync(lock);let rl,work;
  try{
    work=mkdtempSync(join(tmpdir(),'maddono-free-gate-'));rl=createInterface({input:process.stdin,output:process.stdout});
    const argv=['--yes','wrangler@4.177.0','auth','token','--json'],win=process.platform==='win32';
    const r=spawnSync(win?'cmd.exe':'npx',win?['/d','/s','/c','npx.cmd '+argv.join(' ')]:argv,
      {cwd:work,encoding:'utf8',env:{...process.env,CLOUDFLARE_ACCOUNT_ID:p.accountId},maxBuffer:2*1024*1024});
    check(!r.error&&r.status===0,'Wrangler authentication refused');const auth=JSON.parse(r.stdout);
    check(['api_token','oauth'].includes(auth?.type),'Wrangler bearer refused');
    await changeFreeGate({open,bridge,api:makeApi(auth.token),query:makeFreeSchemaQuery(auth.token),change:makeGateMutation(auth.token),ready:verifyReady,
      ask:q=>rl.question(q),load:()=>existsSync(file)?JSON.parse(readFileSync(file,'utf8')):null,
      save:v=>writeFileSync(file,JSON.stringify(v,null,2)+'\n',{mode:0o600})});
  }finally{rl?.close();if(work)rmSync(work,{recursive:true,force:true});rmdirSync(lock);}
}
if(process.argv[1]&&resolve(process.argv[1])===fileURLToPath(import.meta.url))
  try{await main();}catch(e){console.error('STOP: First free gate refused ('+(/^[A-Za-z0-9 /.:;-]{1,90}$/.test(e?.message??'')?e.message:'precheck')+'). Preserve receipts.');process.exitCode=1;}
