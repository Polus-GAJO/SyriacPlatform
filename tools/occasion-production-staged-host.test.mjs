import test from 'node:test';
import assert from 'node:assert/strict';
import {generateKeyPairSync,sign} from 'node:crypto';
import {DatabaseSync} from 'node:sqlite';
import {spawnSync} from 'node:child_process';
import {production as p,identityCreate} from './occasion-production/deployment-identity.mjs';
import {closedUrl,closedGateRow,closedAudience} from './occasion-production/closed-wire.mjs';
import {closedProbe} from './occasion-production/closed-host.mjs';
import {canonicalBatch,rpcPhase,rpcUrl} from './occasion-production/rpc-contract.mjs';
import {gateTable,nonceTable,rpcAudience} from './occasion-production/rpc-worker.mjs';
import {mutations,receiptValue,inventory} from './occasion-production/prepare-closed-ledger.mjs';
import {exactReceipt,stateValue,wranglerConfig} from './occasion-production/deploy-held-bridge.mjs';
import {deployStagedBridge,stagedConfig,verifyStagingReceipt} from './occasion-production/deploy-staged-bridge.mjs';
import {revision} from './occasion-production/closed-deploy-check.mjs';
import {secretName} from './occasion-production/runtime-config.mjs';

import {createStagedWorker} from './occasion-production/staged-worker.mjs';
import {stagedRevision,createStagedHost,stagedProbe,stagedHostHealth} from './occasion-production/staged-host.mjs';
import {publication,stagedArchives,stagedCatalogKey,stagedHealth,stagedUrl,canonicalStaged,stagedAudience} from './occasion-production/staged-wire.mjs';
import {stagedService,checkStagedHealth} from './occasion-production/staged-deploy-check.mjs';
const publicationFields={payloadSha:publication.payloadSha,envelopeSha:publication.envelopeSha};
const stagedRows=[...stagedArchives,{key:stagedCatalogKey,size:1200,sha:publication.envelopeSha}];
const staging={kind:'OCCASION_PRODUCTION_FIRST_STAGE_V1',accountId:p.accountId,bucket:p.bucket,databaseId:p.databaseId,...publication,objects:stagedRows,phase:'STAGED'};
const fixture=t=>{
  const sql=new DatabaseSync(':memory:');t.after(()=>sql.close());sql.exec(identityCreate);for(const s of mutations)sql.exec(s);
  const {publicKey,privateKey}=generateKeyPairSync('rsa',{modulusLength:2048});
  const jwk={...publicKey.export({format:'jwk'}),kid:'closed-test',alg:'RS256',use:'sig'};
  const now=Date.now(),b64=v=>Buffer.from(JSON.stringify(v)).toString('base64url');
  const jwt=(aud,claims={})=>{
    const data=b64({alg:'RS256',kid:jwk.kid,typ:'JWT'})+'.'+b64({iss:'https://accounts.google.com',
      aud,sub:p.runtimeSubject,azp:p.runtimeSubject,iat:Math.floor(now/1000),exp:Math.floor(now/1000)+3600,...claims});
    return data+'.'+sign('RSA-SHA256',Buffer.from(data),privateKey).toString('base64url');
  };
  let batches=0,lists=0,keys=0,inventoryRows=structuredClone(stagedRows),truncated=false;
  const prepare=(s,args=[])=>{
    const fn=()=>{const st=sql.prepare(s);return st.columns().length?{success:true,results:st.all(...args),meta:{changes:0}}:
      {success:true,results:[],meta:{changes:Number(st.run(...args).changes)}}};
    fn.bind=(...bound)=>prepare(s,bound);fn.all=async()=>fn();return fn;
  };
  const env={TARGET_DB:p.databaseId,RUNTIME_SUBJECT:p.runtimeSubject,AUTHORITY_SHA256:p.authoritySha256,PRODUCTION_PHASE:rpcPhase,
    PRODUCTION_DB:{prepare,withSession:mode=>{assert.equal(mode,'first-primary');return {prepare,async batch(ops){
      batches++;sql.exec('BEGIN IMMEDIATE');try{const result=ops.map(f=>f());sql.exec('COMMIT');return result;}catch(e){sql.exec('ROLLBACK');throw e;}
    }};}},
    PRODUCTION_ARCHIVES:{list:async v=>{assert([1,4].includes(v.limit));lists++;return {objects:inventoryRows,truncated};}}};
  const worker=createStagedWorker({now:()=>now,fetchImpl:async url=>{assert.equal(url,'https://www.googleapis.com/oauth2/v3/certs');keys++;return Response.json({keys:[jwk]});}});
  const body=canonicalStaged({...publicationFields,version:1,phase:rpcPhase,databaseId:p.databaseId,authoritySha256:p.authoritySha256,nonce:'a'.repeat(64),at:now});
  const request=(url,raw,token)=>worker.fetch(new Request(url,{method:'POST',headers:{'Content-Type':'application/json',...(token?{Authorization:'Bearer '+token}:{})},body:raw}),env);
  const transport=async(url,o)=>{
    if(url.endsWith('/email'))return new Response(p.runtimeEmail,{headers:{'Metadata-Flavor':'Google'}});
    if(url.includes('/identity?audience='))return new Response(jwt(new URL(url).searchParams.get('audience')),{headers:{'Metadata-Flavor':'Google'}});
    return worker.fetch(new Request(url,o),env);
  };
  return {sql,env,body,jwt,now,request,transport,setRows:(rows,more=false)=>{inventoryRows=rows;truncated=more;},counts:()=>({batches,lists,keys})};
};
const config={schemaVersion:1,databaseId:p.databaseId,authoritySha256:p.authoritySha256,sourceKeyHex:'c'.repeat(64),
  r2:{accountId:p.accountId,bucket:p.bucket,accessKeyId:'a'.repeat(32),secretAccessKey:'b'.repeat(64)}};
function operator(t){
  const sql=new DatabaseSync(':memory:');t.after(()=>sql.close());sql.exec(identityCreate);for(const s of mutations)sql.exec(s);
  let phase=rpcPhase,staged=false,state=null,writes=0,answer='DEPLOY STAGED PRODUCTION BRIDGE',wrong=false;
  const args={cloud:exactReceipt,held:stateValue('READY'),ledger:receiptValue('READY'),closed:{kind:'OCCASION_PRODUCTION_CLOSED_BRIDGE_V1',databaseId:p.databaseId,worker:p.worker,authoritySha256:p.authoritySha256,phase:'READY'},staging,load:()=>state,save:v=>state=v,ask:async()=>answer,log:()=>{},
    query:async s=>{assert.match(s,/^SELECT /);return sql.prepare(s).all();},
    anonymous:async url=>url===stagedUrl&&!staged?400:401,
    deploy:async cfg=>{assert.deepEqual(cfg,stagedConfig());staged=true;writes++;},
    api:async path=>{
      if(path.endsWith('/domains/managed'))return {enabled:false};
      if(path.endsWith('/domains/custom'))return {domains:[]};
      if(path==='/workers/scripts')return ['syriac-commerce-network-ledger-v2','syriac-commerce-network-restore-ledger',p.worker].map(id=>({id}));
      if(path.endsWith('/settings'))return {bindings:[
        {name:'PRODUCTION_DB',type:'d1',database_id:wrong?'other':p.databaseId},{name:'PRODUCTION_ARCHIVES',type:'r2_bucket',bucket_name:p.bucket},
        ...Object.entries({...wranglerConfig().vars,PRODUCTION_PHASE:phase}).map(([name,text])=>({name,type:'plain_text',text}))]};
      const id=path.split('/').at(-1),name=({
        '445d1ac4-8d31-4160-96bc-540cf79015b6':'syriacplatform-commerce-network-fixture-v2','155c7abb-b471-4a74-b1e9-5d9b80135c07':'syriacplatform-commerce-network-restore-fixture',[p.databaseId]:p.databaseName})[id];
      return {uuid:id,name};
    }};
  return {args,sql,stats:()=>({state,writes}),wrong:()=>{wrong=true;},cancel:()=>{answer='NO';}};
}

test('staged probe authenticates exact publication, preserves old routes and refuses open gate or unexpected inventory',async t=>{
  const f=fixture(t),token=f.jwt(await stagedAudience(f.body));
  assert.equal((await f.request(stagedUrl,f.body)).status,401);
  assert.deepEqual(f.counts(),{batches:0,lists:0,keys:0});
  assert.equal((await f.request(stagedUrl,f.body,f.jwt(await stagedAudience(f.body),{sub:'wrong'}))).status,401);
  assert.equal((await f.request(stagedUrl,f.body,f.jwt(await closedAudience(f.body)))).status,401);
  assert.equal((await f.request(stagedUrl,f.body+' ',token)).status,400);
  assert.equal((await f.request(stagedUrl,f.body.replace(publication.payloadSha,'0'.repeat(64)),token)).status,400);
  assert.equal(await stagedProbe({fetchImpl:f.transport,now:()=>f.now}),stagedHealth);
  await assert.rejects(()=>closedProbe({fetchImpl:f.transport,now:()=>f.now}));
  for(const [rows,truncated] of [[stagedRows.slice(1),false],[stagedRows,true],[[...stagedRows,{key:'extra',size:1}],false],[[{...stagedRows[0],size:1},...stagedRows.slice(1)],false]]){
    f.setRows(rows,truncated);assert.equal((await f.request(stagedUrl,f.body,token)).status,503);
  }
  f.setRows(stagedRows);f.sql.exec('UPDATE '+gateTable+' SET enabled=1');
  assert.equal((await f.request(stagedUrl,f.body,token)).status,503);
  f.sql.exec('UPDATE '+gateTable+' SET enabled=0');
  const raw=canonicalBatch({version:1,phase:rpcPhase,databaseId:p.databaseId,authoritySha256:p.authoritySha256,nonce:'c'.repeat(64),at:f.now,
    ops:[{id:'ledgerModeRead',args:[]}]});
  assert.equal((await f.request(rpcUrl,raw,f.jwt(await rpcAudience(raw)))).status,503);
  assert.equal(f.sql.prepare('SELECT count(*) AS n FROM '+nonceTable).get().n,0);
  assert.deepEqual({...f.sql.prepare('SELECT * FROM '+gateTable).get()},closedGateRow);
});
test('private readiness needs both exact probes and the successful full archive audit, not just object inventory',async t=>{
  let probes=0,reads=0,fail='';
  const srv=createStagedHost({config,probe:async()=>{probes++;return fail==='probe'?{}:stagedHealth;},audit:async v=>{
    assert.deepEqual(v,{config,...publicationFields});reads++;
    if(fail==='audit')throw Error('secret read error');
    return {...publicationFields,objects:3,archives:fail==='count'?1:2};
  }});
  await new Promise(r=>srv.listen(0,'127.0.0.1',r));t.after(()=>new Promise(r=>srv.close(r)));
  const base='http://127.0.0.1:'+srv.address().port;
  assert.deepEqual(await(await fetch(base+'/health')).json(),stagedHostHealth);
  assert.equal(probes,2);assert.equal(reads,1);
  for(const path of ['/v1/catalog','/v1/download','/v1/purchase/challenge','/health?x=1'])assert.equal((await fetch(base+path)).status,403);
  for(const f of ['audit','count','probe']){fail=f;const r=await fetch(base+'/health');assert.equal(r.status,503);assert.deepEqual(await r.json(),{status:'PRODUCTION_STAGED_NOT_READY'});}
  assert.throws(()=>createStagedHost({config:{...config,databaseId:'wrong'}}));
});
test('staged Worker deploy validates exact recorded stage, refuses unexpected state, changes only Worker and is idempotent',async t=>{
  verifyStagingReceipt(staging);
  for(const wrong of [{...staging,phase:'STAGING'},{...staging,runId:'wrong'},{...staging,objects:[...stagedRows].reverse()},{...staging,objects:[{...stagedRows[0],sha:'wrong'},...stagedRows.slice(1)]}])assert.throws(()=>verifyStagingReceipt(wrong));
  const f=operator(t);await deployStagedBridge(f.args);assert.equal(f.stats().writes,1);assert.equal(f.stats().state.phase,'READY');
  await deployStagedBridge(f.args);assert.equal(f.stats().writes,1);
  for(const change of [m=>m.sql.exec('UPDATE '+gateTable+' SET enabled=1'),m=>m.wrong(),m=>m.cancel(),m=>{m.args.staging=null;}]){const m=operator(t);change(m);await assert.rejects(()=>deployStagedBridge(m.args));assert.equal(m.stats().writes,0);}
});
test('staged deployment guard requires exact revision timeout, concurrency, traffic and existing mounts',()=>{
  const service={metadata:{name:p.service},spec:{template:{spec:{timeoutSeconds:900,containerConcurrency:1,serviceAccountName:p.runtimeEmail,containers:[{env:[{name:'PRODUCTION_PHASE',value:rpcPhase}],volumeMounts:[
    {name:'auth',mountPath:'/run/secrets/occasion-authority'},{name:'runtime',mountPath:'/run/secrets/occasion-runtime'}]}],volumes:[
    {name:'auth',secret:{secretName:p.secret,items:[{key:'1',path:'config.json'}]}},{name:'runtime',secret:{secretName,items:[{key:'1',path:'config.json'}]}}]}}},status:{latestReadyRevisionName:stagedRevision,latestCreatedRevisionName:stagedRevision,traffic:[{revisionName:stagedRevision,percent:100}],url:'https://'+p.service+'-'+p.projectNumber+'.'+p.region+'.run.app'}};

  assert.equal(stagedService(service),service.status.url);
  checkStagedHealth(stagedHostHealth);
  assert.throws(()=>checkStagedHealth({...stagedHostHealth,fullArchiveReadback:false}));
  const wrong=structuredClone(service);wrong.spec.template.spec.volumes[1].secret.items[0].key='latest';assert.throws(()=>stagedService(wrong));
  const timing=structuredClone(service);timing.spec.template.spec.timeoutSeconds=60;assert.throws(()=>stagedService(timing));
  const traffic=structuredClone(service);traffic.status.traffic[0].percent=99;assert.throws(()=>stagedService(traffic));
  assert.equal(spawnSync('bash',['-n','tools/occasion-production/deploy-staged-google.sh']).status,0);
});

import {mkdtempSync,mkdirSync,writeFileSync,readFileSync,rmSync,chmodSync} from 'node:fs';
import {join,resolve} from 'node:path';
import {tmpdir} from 'node:os';
import {publicPinText} from './occasion-production/deployment-identity.mjs';
test('Cloud Shell staged operator flow makes only the private revision deployment and verifies rerun without mutation',()=>{
  const tmp=mkdtempSync(join(tmpdir(),'syriac-staged-flow-'));
  try{
    const state=join(tmp,'.syriac-occasion-production-v1'),mock=join(tmp,'mock.json');mkdirSync(state);
    const url='https://'+p.service+'-'+p.projectNumber+'.'+p.region+'.run.app',old=revision;
    const authority={name:'auth',secret:{secretName:p.secret,items:[{key:'1',path:'config.json'}]}};
    const runtime={name:'runtime',secret:{secretName,items:[{key:'1',path:'config.json'}]}};
    const service=(closed)=>({metadata:{name:p.service},spec:{template:{spec:{timeoutSeconds:closed?900:60,containerConcurrency:closed?1:2,serviceAccountName:p.runtimeEmail,containers:[{env:[{name:'PRODUCTION_PHASE',value:rpcPhase}],volumeMounts:[
      {name:'auth',mountPath:'/run/secrets/occasion-authority'},{name:'runtime',mountPath:'/run/secrets/occasion-runtime'}]}],volumes:[authority,runtime]}}},status:{
      latestReadyRevisionName:closed?stagedRevision:old,latestCreatedRevisionName:closed?stagedRevision:old,traffic:[{revisionName:closed?stagedRevision:old,percent:100}],url}});
    for(const [name,value] of Object.entries({'project-number':p.projectNumber,'authority-spki':publicPinText,'held-service-url':url,'runtime-config-v1.sha256':'a'.repeat(64),'closed-host-deploy-v1':old}))writeFileSync(join(state,name),value+'\n');
    const builder='serviceAccount:syriac-occasion-builder@'+p.project+'.iam.gserviceaccount.com',member='serviceAccount:'+p.runtimeEmail;
    const gcloud=`#!${process.execPath}
const fs=require('node:fs'),assert=require('node:assert/strict'),p=${JSON.stringify(p)},a=process.argv.slice(2),file=process.env.MOCK_STATE;
const s=fs.existsSync(file)?JSON.parse(fs.readFileSync(file,'utf8')):{deployed:false,writes:[]};
const out=x=>console.log(x),j=x=>out(JSON.stringify(x)),write=()=>{s.writes.push(a);fs.writeFileSync(file,JSON.stringify(s));};
const prefix=a.slice(0,3).join(' '),target=a.includes('--project='+p.project);
if(a[0]==='projects'&&a[1]==='describe'&&a[2]===p.project)out(p.projectNumber);
else if(target&&prefix==='iam service-accounts describe')out({'syriac-occasion-runtime':p.runtimeSubject,'syriac-occasion-builder':p.builderSubject,'syriac-occasion-play-read':p.playReadSubject,'syriac-occasion-play-ack':p.playAckSubject}[a[3].split('@')[0]]);
else if(target&&a[0]==='secrets'&&a[1]==='describe'&&a[2]===p.secret)j({name:'projects/'+p.projectNumber+'/secrets/'+p.secret,replication:{userManaged:{replicas:[{location:p.region}]}}});
else if(target&&prefix==='secrets versions list')j([{name:'projects/'+p.projectNumber+'/secrets/'+p.secret+'/versions/1',state:'ENABLED'}]);
else if(target&&prefix==='secrets versions access')out('MOCK_SECRET_NOT_REAL');
else if(a[0]==='projects'&&a[1]==='get-iam-policy'&&a[2]===p.project)j({bindings:[{role:'roles/run.builder',members:[${JSON.stringify(builder)}]}]});
else if(target&&a[0]==='secrets'&&a[1]==='get-iam-policy')j({bindings:true?[{role:'roles/secretmanager.secretAccessor',members:[${JSON.stringify(member)}]}]:[]});
else if(target&&prefix==='run services get-iam-policy')j({bindings:[]});
else if(target&&prefix==='run services describe')j(s.deployed?${JSON.stringify(service(true))}:${JSON.stringify(service(false))});
else if(target&&prefix==='run revisions list'){out(${JSON.stringify(old)});if(s.deployed)out(${JSON.stringify(stagedRevision)});}
else if(target&&a[0]==='run'&&a[1]==='deploy'&&a[2]===p.service){
 assert(!s.deployed);assert(a.includes('--revision-suffix=staged-v1')&&a.includes('--no-allow-unauthenticated')&&a.includes('--invoker-iam-check'));
 assert(a.includes('--set-secrets=/run/secrets/occasion-authority/config.json='+p.secret+':1,/run/secrets/occasion-runtime/config.json='+${JSON.stringify(secretName)}+':1'));
 const stage=a.find(v=>v.startsWith('--source=')).slice(9);
 assert.deepEqual(fs.readdirSync(stage).sort(),['Dockerfile','services','tools']);assert(fs.readFileSync(stage+'/Dockerfile','utf8').includes('staged-host.mjs'));
 assert.equal(require('node:child_process').spawnSync(process.execPath,['--input-type=module','-e',"await import('./tools/occasion-production/staged-host.mjs')"],{cwd:stage}).status,0);s.deployed=true;write();
}else if(a[0]==='auth'&&a[1]==='print-identity-token')out('mock.mock.mock');
else process.exit(2);
`;
    const curl=`#!${process.execPath}
const fs=require('node:fs'),a=process.argv.slice(2),url=a.at(-1);
if([${JSON.stringify(p.workerUrl)},${JSON.stringify(closedUrl)},${JSON.stringify(rpcUrl)},${JSON.stringify(stagedUrl)}].includes(url))console.log(401);
else if(url===${JSON.stringify(url+'/health')}){if(a.includes('--config')){if(!fs.readFileSync(0,'utf8').includes('Bearer mock.mock.mock'))process.exit(1);console.log(JSON.stringify(${JSON.stringify(stagedHostHealth)}));}else console.log(403);}
else if([${JSON.stringify(url+'/v1/catalog')},${JSON.stringify(url+'/v1/download')},${JSON.stringify(url+'/v1/purchase/challenge')}].includes(url)&&a.includes('--config')){if(!fs.readFileSync(0,'utf8').includes('Bearer mock.mock.mock'))process.exit(1);console.log(403);}
else process.exit(1);
`;
    const shim=`#!/bin/bash
if [[ "$1" == tools/occasion-production/authority-identity.mjs && "$2" == public ]]; then
  cat >/dev/null
  printf '%s\\n' '${publicPinText}'
elif [[ "$1" == */staged-deploy-check.mjs && "$2" == runtime-config ]]; then
  [[ -f "$3" ]] || exit 2
else
  exec "${process.execPath}" "$@"
fi
`;
    for(const [name,code] of [['gcloud',gcloud],['curl',curl],['node',shim]]){const f=join(tmp,name);writeFileSync(f,code);chmodSync(f,0o700);}
    const run=input=>spawnSync('bash',[resolve('tools/occasion-production/deploy-staged-google.sh')],{encoding:'utf8',input,env:{...process.env,HOME:tmp,PATH:tmp+':'+process.env.PATH,MOCK_STATE:mock}});
    const result=run('DEPLOY STAGED PRODUCTION HOST\n');
    assert.equal(result.status,0,result.stdout+'\n'+result.stderr);assert.match(result.stdout,/PRODUCTION STAGED HOST READY/);
    assert(!result.stdout.includes('mock.mock.mock')&&!result.stdout.includes('MOCK_SECRET'));
    const after=JSON.parse(readFileSync(mock,'utf8'));assert.equal(after.writes.length,1);
    const again=run('');assert.equal(again.status,0,again.stdout+'\n'+again.stderr);assert.deepEqual(JSON.parse(readFileSync(mock,'utf8')),after);
  }finally{rmSync(tmp,{recursive:true,force:true});}
});

import {heldCommerceDdl} from './occasion-production/held-commerce-schema.mjs';
test('existing authenticated staged probe remains healthy after empty held commerce schema preparation; RPC still closed',async t=>{
  const f=fixture(t);
  for(const {sql} of heldCommerceDdl())f.sql.exec(sql);
  assert.equal(await stagedProbe({fetchImpl:f.transport,now:()=>f.now}),stagedHealth);
  const raw=canonicalBatch({version:1,phase:rpcPhase,databaseId:p.databaseId,authoritySha256:p.authoritySha256,nonce:'d'.repeat(64),at:f.now,
    ops:[{id:'ledgerModeRead',args:[]}]});
  assert.equal((await f.request(rpcUrl,raw,f.jwt(await rpcAudience(raw)))).status,503);
  assert.equal(f.sql.prepare('SELECT count(*) AS n FROM '+nonceTable).get().n,0);
  assert.equal(f.sql.prepare('SELECT count(*) AS n FROM occasion_commerce_v1_mode').get().n,0);
  assert.equal(f.sql.prepare('SELECT count(*) AS n FROM occasion_commerce_v1_production_authority_pin').get().n,0);
  assert.deepEqual({...f.sql.prepare('SELECT * FROM '+gateTable).get()},closedGateRow);
  assert.equal(await stagedProbe({fetchImpl:f.transport,now:()=>f.now}),stagedHealth);
});
