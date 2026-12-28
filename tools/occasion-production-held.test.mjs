import test from 'node:test';
import assert from 'node:assert/strict';
import {createHash,createPublicKey,generateKeyPairSync,sign} from 'node:crypto';
import {spawnSync} from 'node:child_process';
import {production as p,identityRow,identityCreate,identityTable,identityRead,heldHealth,publicPinText} from './occasion-production/deployment-identity.mjs';
import {canonicalProbe,audience} from './occasion-production/held-wire.mjs';
import {createHeldWorker} from './occasion-production/held-worker.mjs';
import {heldProbe} from './occasion-production/held-client.mjs';
import {createHeldHost,validateMountedAuthority} from './occasion-production/held-host.mjs';
import {generateAuthority} from './occasion-production/authority-identity.mjs';
import {provisionHeldBridge,wranglerConfig,makeApi} from './occasion-production/deploy-held-bridge.mjs';
import {policyState,validateService} from './occasion-production/held-deploy-check.mjs';

test('operator public authority pin is valid P256 and not the publisher',()=>{
  const bytes=Buffer.from(p.authoritySpkiHex,'hex'),key=createPublicKey({key:bytes,type:'spki',format:'der'});
  assert.equal(key.asymmetricKeyDetails.namedCurve,'prime256v1');
  assert.equal(createHash('sha256').update(bytes).digest('hex'),p.authoritySha256);
  assert.throws(()=>validateMountedAuthority(generateAuthority()));
  const check=spawnSync(process.execPath,['tools/occasion-production/held-deploy-check.mjs','pin'],{input:publicPinText});
  assert.equal(check.status,0);
});
const {privateKey,publicKey}=generateKeyPairSync('rsa',{modulusLength:2048});
const jwk={...publicKey.export({format:'jwk'}),kid:'production-probe-test',alg:'RS256',use:'sig'};
const time=Date.now(),seconds=Math.floor(time/1000);
const b64=x=>Buffer.from(JSON.stringify(x)).toString('base64url');
async function token(raw,claims={}){
  const input=b64({alg:'RS256',kid:jwk.kid,typ:'JWT'})+'.'+b64({iss:'https://accounts.google.com',aud:await audience(raw),
    sub:p.runtimeSubject,azp:p.runtimeSubject,email:p.runtimeEmail,email_verified:true,iat:seconds,exp:seconds+3600,...claims});
  return input+'.'+sign('RSA-SHA256',Buffer.from(input),privateKey).toString('base64url');
}
const probe=()=>canonicalProbe({version:1,phase:p.phase,databaseId:p.databaseId,authoritySha256:p.authoritySha256,nonce:'1'.repeat(64),at:time});
function environment(){
  let reads=0,lists=0,keys=0;
  const env={TARGET_DB:p.databaseId,RUNTIME_SUBJECT:p.runtimeSubject,AUTHORITY_SHA256:p.authoritySha256,PRODUCTION_PHASE:p.phase,
    PRODUCTION_DB:{prepare(sql){assert.equal(sql,identityRead);reads++;return {all:async()=>({success:true,results:[identityRow]})};}},
    PRODUCTION_ARCHIVES:{list:async args=>{assert.deepEqual(args,{limit:1});lists++;return {objects:[],truncated:false};}}};
  const worker=createHeldWorker({now:()=>time,fetchImpl:async(url)=>{keys++;assert.equal(url,'https://www.googleapis.com/oauth2/v3/certs');return Response.json({keys:[jwk]});}});
  const request=(body,jwt,path=p.workerUrl,method='POST')=>worker.fetch(new Request(path,{method,headers:{'Content-Type':'application/json',...(jwt?{Authorization:'Bearer '+jwt}:{})},...(method==='POST'?{body}:{})}),env);
  return {env,worker,request,counts:()=>[reads,lists,keys]};
}
test('held Worker authenticates body-bound production identity, fixed D1 read and empty R2 only',async()=>{
  const m=environment(),raw=probe(),jwt=await token(raw);
  const r=await m.request(raw,jwt);assert.equal(r.status,200);
  assert.deepEqual(await r.json(),{...heldHealth,nonce:'1'.repeat(64)});
  assert.deepEqual(m.counts(),[1,1,1]);
  // No remote SQL, arbitrary route, missing token or wrong claims reaches D1.
  assert.equal((await m.request(raw)).status,401);
  assert.equal((await m.request(raw,jwt,p.workerUrl.replace('probe','batch'))).status,400);
  assert.equal((await m.request(JSON.stringify({...JSON.parse(raw),sql:'DROP TABLE x'}),jwt)).status,400);
  for(const invalid of [{sub:'105590479189381455548'}, {email:'wrong@example.test'}, {aud:'https://example.test'}, {iat:seconds-301}, {exp:seconds}]){
    assert.equal((await m.request(raw,await token(raw,invalid))).status,401);
  }
  const other=canonicalProbe({...JSON.parse(raw),nonce:'2'.repeat(64)});
  assert.equal((await m.request(other,jwt)).status,401);
  assert.equal((await m.request(raw+' ',jwt)).status,400);
  assert.deepEqual(m.counts(),[1,1,1]);
});
test('held Worker refuses misbound storage, nonempty R2 and missing production phase',async()=>{
  const raw=probe(),jwt=await token(raw);
  const m=environment();m.env.TARGET_DB='445d1ac4-8d31-4160-96bc-540cf79015b6';
  assert.equal((await m.request(raw,jwt)).status,503);assert.deepEqual(m.counts(),[0,0,0]);
  const n=environment();n.env.PRODUCTION_DB={prepare:()=>({all:async()=>({success:true,results:[{...identityRow,runtime_subject:'wrong'}]})})};
  assert.equal((await n.request(raw,jwt)).status,503);
  const o=environment();o.env.PRODUCTION_ARCHIVES={list:async()=>({objects:[{key:'no disclosure'}],truncated:false})};
  const refused=await o.request(raw,jwt);assert.equal(refused.status,503);assert.deepEqual(await refused.json(),{status:'REFUSED'});
});
test('metadata client uses fixed endpoint, exact email and challenged response',async()=>{
  const m=environment();
  let requestedAudience;
  const transport=async(url,opts)=>{
    if(url.endsWith('/email'))return new Response(p.runtimeEmail,{headers:{'Metadata-Flavor':'Google'}});
    if(url.includes('/identity?audience=')){
      requestedAudience=new URL(url).searchParams.get('audience');
      // Return a valid synthetic JWT with the exact requested audience.
      const jwt=await token(probe(),{aud:requestedAudience});
      return new Response(jwt,{headers:{'Metadata-Flavor':'Google'}});
    }
    assert.equal(url,p.workerUrl);assert.equal(requestedAudience,await audience(opts.body));
    return m.worker.fetch(new Request(url,opts),m.env);
  };
  assert.equal(await heldProbe({fetchImpl:transport,now:()=>time}),heldHealth);
  await assert.rejects(heldProbe({fetchImpl:async()=>new Response('test@wrong',{headers:{'Metadata-Flavor':'Google'}}),now:()=>time}));
});
test('held Cloud Run server serves only health and refuses all commerce',async()=>{
  let calls=0;
  const srv=createHeldHost({probe:async()=>{calls++;return heldHealth;}});
  await new Promise(r=>srv.listen(0,'127.0.0.1',r));
  try{
    const root='http://127.0.0.1:'+srv.address().port;
    assert.deepEqual(await (await fetch(root+'/health')).json(),heldHealth);
    for(const url of ['/v1/purchase/challenge','/v1/catalog','/v1/download','/health?x=1']){
      assert.equal((await fetch(root+url)).status,403);
    }
    assert.equal((await fetch(root+'/health',{method:'POST'})).status,403);assert.equal(calls,1);
  }finally{await new Promise(r=>srv.close(r));}
});
function fakeCloud(){
  const receipt={kind:'OCCASION_PRODUCTION_CLOUD_V1',accountId:p.accountId,dbName:p.databaseName,databaseId:p.databaseId,bucket:p.bucket,phase:'RESOURCES_CREATED'};
  let row=false,worker=false,state=null,publicR2=false,wrong=false,answer='DEPLOY HELD PRODUCTION BRIDGE',writes=0;
  const args={receipt,load:()=>state,save:v=>state=v,ask:async()=>answer,log:()=>{},anonymous:async()=>401,deploy:async cfg=>{assert.deepEqual(cfg,wranglerConfig());writes++;worker=true;},
    api:async(path,body)=>{
      if(body){assert.equal(path,'/d1/database/'+p.databaseId+'/query');
        if(body.sql===identityCreate){assert.equal(row,false);row=true;writes++;return [{success:true,results:[]}];}
        if(body.sql===identityRead)return [{success:true,results:[identityRow]}];
        assert.match(body.sql,/^SELECT name,type FROM sqlite_schema/);return [{success:true,results:row?[{name:identityTable,type:'table'}]:[]}];
      }
      if(path.endsWith('/domains/managed'))return {enabled:publicR2};
      if(path.endsWith('/domains/custom'))return {domains:[]};
      if(path==='/workers/scripts/'+p.worker+'/settings')return {bindings:[
        {name:'PRODUCTION_DB',type:'d1',database_id:p.databaseId},{name:'PRODUCTION_ARCHIVES',type:'r2_bucket',bucket_name:p.bucket},
        ...Object.entries(wranglerConfig().vars).map(([name,text])=>({name,type:'plain_text',text}))]};
      if(path==='/workers/scripts')return ['syriac-commerce-network-ledger-v2','syriac-commerce-network-restore-ledger',...(worker?[p.worker]:[])].map(id=>({id}));
      const id=path.split('/').at(-1),name=({'445d1ac4-8d31-4160-96bc-540cf79015b6':'syriacplatform-commerce-network-fixture-v2','155c7abb-b471-4a74-b1e9-5d9b80135c07':'syriacplatform-commerce-network-restore-fixture',[p.databaseId]:p.databaseName})[id];
      assert.ok(name);return {uuid:wrong?'wrong':id,name};
    }};
  return {args,writes:()=>writes,get state(){return state;},public(){publicR2=true;},wrong(){wrong=true;},collision(){worker=true;},cancel(){answer='NO';},popWorker(){worker=false;}};
}
test('operator bridge preflight, new production sentinel only, repeated verified read, refusal cases',async()=>{
  const m=fakeCloud();await provisionHeldBridge(m.args);assert.equal(m.state.phase,'READY');assert.equal(m.writes(),2);
  await provisionHeldBridge(m.args);assert.equal(m.writes(),2);
  for(const change of [m=>m.public(),m=>m.wrong(),m=>m.collision(),m=>m.cancel(),m=>m.args.receipt.databaseId='wrong']){
    const n=fakeCloud();change(n);await assert.rejects(provisionHeldBridge(n.args));assert.equal(n.writes(),0);
  }
  m.popWorker();await assert.rejects(provisionHeldBridge(m.args));assert.equal(m.writes(),2);
});
test('Cloudflare API is fixed-account and only fixed sentinel query paths allowed',async()=>{
  let count=0;
  const api=makeApi('synthetic-operator-token-1234',async(url,opts)=>{
    count++;assert.equal(url,'https://api.cloudflare.com/client/v4/accounts/'+p.accountId+'/d1/database/'+p.databaseId);
    assert.equal(opts.method,'GET');assert.equal(opts.redirect,'error');
    return Response.json({success:true,result:{uuid:p.databaseId,name:p.databaseName}});
  });
  assert.equal((await api('/d1/database/'+p.databaseId)).uuid,p.databaseId);
  await assert.rejects(api('/d1/database/other'));
  await assert.rejects(api('/d1/database/'+p.databaseId+'/query',{sql:'DELETE FROM x'}));
  assert.equal(count,1);
});
test('Google dedicated IAM role and immutable private service guards',()=>{
  const builder='serviceAccount:syriac-occasion-builder@'+p.project+'.iam.gserviceaccount.com',runtime='serviceAccount:'+p.runtimeEmail;
  assert.equal(policyState({},'project'),'ABSENT');
  assert.equal(policyState({bindings:[{role:'roles/run.builder',members:[builder]}]},'project'),'PRESENT');
  assert.equal(policyState({bindings:[{role:'roles/secretmanager.secretAccessor',members:[runtime]}]},'secret'),'PRESENT');
  assert.throws(()=>policyState({bindings:[{role:'roles/editor',members:[runtime]}]},'project'));
  assert.throws(()=>policyState({bindings:[{role:'roles/secretmanager.secretAccessor',members:['allUsers']}]},'secret'));
  const service={metadata:{name:p.service},spec:{template:{spec:{serviceAccountName:p.runtimeEmail,containers:[{env:[{name:'PRODUCTION_PHASE',value:p.phase}],volumeMounts:[{name:'secret-vol',mountPath:'/run/secrets/occasion-authority'}]}],volumes:[{name:'secret-vol',secret:{secretName:p.secret,items:[{key:'1',path:'config.json'}]}}]}}},status:{latestReadyRevisionName:'held-1',latestCreatedRevisionName:'held-1',traffic:[{revisionName:'held-1',percent:100}],url:'https://'+p.service+'-'+p.projectNumber+'.'+p.region+'.run.app'}};
  assert.equal(validateService(service),service.status.url);
  assert.throws(()=>validateService({...service,metadata:{...service.metadata,annotations:{'run.googleapis.com/invoker-iam-disabled':'true'}}}));
  assert.throws(()=>validateService({...service,status:{...service.status,url:'https://wrong.run.app'}}));
  assert.equal(spawnSync('bash',['-n','tools/occasion-production/deploy-held-google.sh']).status,0);
});

import {mkdtempSync,mkdirSync,writeFileSync,readFileSync,rmSync,chmodSync} from 'node:fs';
import {join,resolve} from 'node:path';
import {tmpdir} from 'node:os';
test('held Google operator flow: two exact grants, private deploy, then read-only verification',()=>{
  const tmp=mkdtempSync(join(tmpdir(),'syriac-held-deploy-test-'));
  try{
    const stateFolder=join(tmp,'.syriac-occasion-production-v1'),mockState=join(tmp,'mock-state.json');
    mkdirSync(stateFolder);writeFileSync(join(stateFolder,'project-number'),p.projectNumber+'\n');writeFileSync(join(stateFolder,'authority-spki'),publicPinText+'\n');
    const builder='serviceAccount:syriac-occasion-builder@'+p.project+'.iam.gserviceaccount.com',runtime='serviceAccount:'+p.runtimeEmail;
    const url='https://'+p.service+'-'+p.projectNumber+'.'+p.region+'.run.app';
    const service={metadata:{name:p.service},spec:{template:{spec:{serviceAccountName:p.runtimeEmail,containers:[{env:[{name:'PRODUCTION_PHASE',value:p.phase}],volumeMounts:[{name:'secret-vol',mountPath:'/run/secrets/occasion-authority'}]}],volumes:[{name:'secret-vol',secret:{secretName:p.secret,items:[{key:'1',path:'config.json'}]}}]}}},status:{latestReadyRevisionName:'held-1',latestCreatedRevisionName:'held-1',traffic:[{revisionName:'held-1',percent:100}],url}};
    const gcloud=`#!${process.execPath}
const fs=require('node:fs'),assert=require('node:assert/strict');
const p=${JSON.stringify(p)},file=process.env.MOCK_STATE,a=process.argv.slice(2),out=x=>console.log(x),j=x=>out(JSON.stringify(x));
const s=fs.existsSync(file)?JSON.parse(fs.readFileSync(file,'utf8')):{builder:false,runtime:false,service:false,writes:[]};
const write=()=>{s.writes.push(a);fs.writeFileSync(file,JSON.stringify(s));};
const prefix=a.slice(0,3).join(' '),target=a.includes('--project='+p.project);
if(a[0]==='projects'&&a[1]==='describe'&&a[2]===p.project)out(p.projectNumber);
else if(target&&prefix==='iam service-accounts describe'){
 const name=a[3].split('@')[0];
 out({'syriac-occasion-runtime':p.runtimeSubject,'syriac-occasion-builder':p.builderSubject,'syriac-occasion-play-read':p.playReadSubject,'syriac-occasion-play-ack':p.playAckSubject}[name]);
}else if(target&&a[0]==='secrets'&&a[1]==='describe'&&a[2]===p.secret)j({name:'projects/'+p.projectNumber+'/secrets/'+p.secret,replication:{userManaged:{replicas:[{location:p.region}]}}});
else if(target&&prefix==='secrets versions list')j([{name:'projects/'+p.projectNumber+'/secrets/'+p.secret+'/versions/1',state:'ENABLED'}]);
else if(target&&prefix==='secrets versions access')out('MOCK_SECRET_NOT_REAL');
else if(prefix==='run services list'&&target){if(s.service)out(p.service);}
else if(prefix==='run services describe'&&target&&s.service)j(${JSON.stringify(service)});
else if(a[0]==='projects'&&a[1]==='get-iam-policy'&&a[2]===p.project)j({bindings:s.builder?[{role:'roles/run.builder',members:[${JSON.stringify(builder)}]}]:[]});
else if(target&&a[0]==='secrets'&&a[1]==='get-iam-policy')j({bindings:s.runtime?[{role:'roles/secretmanager.secretAccessor',members:[${JSON.stringify(runtime)}]}]:[]});
else if(a[0]==='projects'&&a[1]==='add-iam-policy-binding'&&a[2]===p.project){assert.ok(a.includes('--member='+${JSON.stringify(builder)})&&a.includes('--role=roles/run.builder'));assert.ok(!s.builder);s.builder=true;write();}
else if(target&&a[0]==='secrets'&&a[1]==='add-iam-policy-binding'&&a[2]===p.secret){assert.ok(a.includes('--member='+${JSON.stringify(runtime)})&&a.includes('--role=roles/secretmanager.secretAccessor'));assert.ok(!s.runtime);s.runtime=true;write();}
else if(target&&a[0]==='run'&&a[1]==='deploy'&&a[2]===p.service){
 assert.ok(s.builder&&s.runtime&&!s.service);
 assert.ok(a.includes('--no-allow-unauthenticated')&&a.includes('--invoker-iam-check')&&a.includes('--service-account='+p.runtimeEmail)&&a.includes('--max-instances=1'));
 assert.ok(a.includes('--set-secrets=/run/secrets/occasion-authority/config.json='+p.secret+':1'));
 const stage=a.find(v=>v.startsWith('--source=')).slice(9);
 assert.deepEqual(fs.readdirSync(stage).sort(),['Dockerfile','services','tools']);assert.ok(fs.readdirSync(stage+'/services/occasion-commerce').every(f=>!f.endsWith('.test.mjs')));
 s.service=true;write();
}else if(a[0]==='auth'&&a[1]==='print-identity-token')out('mock.mock.mock');
else {console.error('unexpected mock command',a);process.exit(2);}
`;
    const curl=`#!${process.execPath}
const fs=require('node:fs'),a=process.argv.slice(2),url=a.at(-1);
if(url===${JSON.stringify(p.workerUrl)})console.log(401);
else if(url===${JSON.stringify(url+'/health')}){if(a.includes('--config')){if(!fs.readFileSync(0,'utf8').includes('Bearer mock.mock.mock'))process.exit(1);console.log(JSON.stringify(${JSON.stringify(heldHealth)}));}else console.log(403);}
else if(url===${JSON.stringify(url+'/v1/purchase/challenge')}&&a.includes('--config')){if(!fs.readFileSync(0,'utf8').includes('Bearer mock.mock.mock'))process.exit(1);console.log(403);}
else process.exit(1);
`;
    // Stub only the private key readback: the real operator's key never exists
    // here. The public pin checker and all other guards run unmodified.
    const nodeShim=`#!/bin/bash
if [[ "$1" == tools/occasion-production/authority-identity.mjs && "$2" == public ]]; then
  cat >/dev/null
  printf '%s\\n' '${publicPinText}'
else
  exec "${process.execPath}" "$@"
fi
`;
    for(const [name,contents] of [['gcloud',gcloud],['curl',curl],['node',nodeShim]]){const file=join(tmp,name);writeFileSync(file,contents);chmodSync(file,0o700);}
    const run=input=>spawnSync('bash',[resolve('tools/occasion-production/deploy-held-google.sh')],{encoding:'utf8',input,env:{...process.env,HOME:tmp,PATH:tmp+':'+process.env.PATH,MOCK_STATE:mockState}});
    const first=run('DEPLOY HELD PRODUCTION HOST\n');
    assert.equal(first.status,0,first.stdout+'\n'+first.stderr);assert.match(first.stdout,/PRODUCTION HELD HOST READY/);
    const after=JSON.parse(readFileSync(mockState,'utf8'));assert.equal(after.writes.length,3);
    assert.ok(!first.stdout.includes('mock.mock.mock')&&!first.stdout.includes('MOCK_SECRET'));
    const again=run('');assert.equal(again.status,0,again.stdout+'\n'+again.stderr);
    assert.deepEqual(JSON.parse(readFileSync(mockState,'utf8')),after);
  }finally{rmSync(tmp,{recursive:true,force:true});}
});
