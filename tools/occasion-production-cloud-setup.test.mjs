import test from 'node:test';
import assert from 'node:assert/strict';
import {spawnSync} from 'node:child_process';
import {prepareCloudflare,accountId,dbName,bucket} from './prepare-occasion-production-cloudflare.mjs';
import {generateAuthority,publicAuthority,checkAuthorityVersions,checkAuthorityMetadata} from './occasion-production/authority-identity.mjs';
const id='c1201111-1234-4321-aabc-123456789123';
function mock(){
  const dbs=[
    {name:'syriacplatform-commerce-network-fixture',uuid:'7db63f0e-98dc-4bdb-8182-13f99dc377ac'},
    {name:'syriacplatform-commerce-network-fixture-v2',id:'445d1ac4-8d31-4160-96bc-540cf79015b6'},
    {name:'syriacplatform-commerce-network-restore-fixture',uuid:'155c7abb-b471-4a74-b1e9-5d9b80135c07'}];
  const buckets=['syriacplatform-sandbox'];
  const writes=[];
  let receipt=null,failBucket=false,answer='CREATE PRODUCTION CF';
  const args={log:()=>{},ask:async()=>answer,load:()=>receipt,save:r=>receipt=r,run:argv=>{
    const k=argv.slice(0,3).join(' ');
    if(k==='d1 list --json')return JSON.stringify(dbs);
    if(k==='r2 bucket list')return buckets.map(b=>'name: '+b+'\n').join('\n');
    if(k==='d1 create '+dbName){
      assert.deepEqual(argv,['d1','create',dbName,'--location','weur','--update-config=false']);
      writes.push(k);dbs.push({name:dbName,uuid:id});return '';
    }
    if(k==='r2 bucket create'){
      assert.deepEqual(argv,['r2','bucket','create',bucket,'--location','weur']);
      if(failBucket)throw Error('simulated R2 failure');
      writes.push(k);buckets.push(bucket);return '';
    }
    throw Error('Unexpected command: '+argv.join(' '));
  }};
  return {args,dbs,buckets,writes,get state(){return receipt;},set state(v){receipt=v;},
    cancel(){answer='NO';},fail(v){failBucket=v;}};
}
test('new storage only; repeat verifies without writes',async()=>{
  const m=mock();
  const s=await prepareCloudflare(m.args);
  assert.equal(s.databaseId,id);assert.equal(s.accountId,accountId);assert.equal(s.phase,'RESOURCES_CREATED');
  assert.equal(m.dbs.length,4);assert.deepEqual(m.buckets,['syriacplatform-sandbox',bucket]);assert.equal(m.writes.length,2);
  assert.deepEqual(await prepareCloudflare(m.args),s);assert.equal(m.writes.length,2);
});
test('wrong account, collisions or declined confirmation never write',async()=>{
  for(const change of [m=>m.dbs.pop(),m=>m.buckets.pop(),m=>m.dbs.push({name:dbName,id}),m=>m.buckets.push(bucket),m=>m.cancel()]){
    const m=mock();change(m);await assert.rejects(prepareCloudflare(m.args));assert.equal(m.writes.length,0);
  }
});
test('a verified recorded D1 can resume after bucket creation fails without creating another D1',async()=>{
  const m=mock();m.fail(true);await assert.rejects(prepareCloudflare(m.args));
  assert.equal(m.state.phase,'D1_CREATED');assert.equal(m.writes.length,1);
  m.fail(false);assert.equal((await prepareCloudflare(m.args)).phase,'RESOURCES_CREATED');assert.equal(m.writes.length,2);
});
test('recorded identity drift and unrecorded bucket refuse writes',async()=>{
  const m=mock();await prepareCloudflare(m.args);
  m.dbs.at(-1).uuid='55555555-1234-4321-aabc-123456789123';
  await assert.rejects(prepareCloudflare(m.args));assert.equal(m.writes.length,2);
  const n=mock();n.fail(true);await assert.rejects(prepareCloudflare(n.args));n.buckets.push(bucket);
  await assert.rejects(prepareCloudflare(n.args));assert.equal(n.writes.length,1);
});
test('authority is fresh, distinct, valid P256 and exposes only public pin',()=>{
  const a=generateAuthority(),b=generateAuthority();
  const pub=publicAuthority(a);
  assert.notEqual(pub.spkiHex,publicAuthority(b).spkiHex);
  assert.notEqual(a.sourceKeyHex,b.sourceKeyHex);
  assert.deepEqual(Object.keys(pub).sort(),['keyId','spkiHex','spkiSha256']);
  assert.match(pub.spkiSha256,/^[a-f0-9]{64}$/);
  assert.throws(()=>publicAuthority({...a,sourceKeyHex:'0'.repeat(64)}));
  assert.throws(()=>publicAuthority({...a,keyId:'wrong'}));
  assert.throws(()=>publicAuthority({...a,privateKey:'wrong'}));
});
test('Google shell script parses, identity helper pipe emits only public data',()=>{
  const r=spawnSync('bash',['-n','tools/occasion-production/prepare-google.sh']);
  assert.equal(r.status,0);
  const p=spawnSync(process.execPath,['tools/occasion-production/authority-identity.mjs','public'],{input:JSON.stringify(generateAuthority()),encoding:'utf8'});
  assert.equal(p.status,0);assert.match(p.stdout,/^PRODUCTION_AUTHORITY_SPKI_HEX=[0-9a-f]+\nPRODUCTION_AUTHORITY_SPKI_SHA256=[0-9a-f]{64}\n$/);
});

import {mkdtempSync,writeFileSync,readFileSync,rmSync,chmodSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {join,resolve} from 'node:path';
const mockGoogle=String.raw`#!/usr/bin/env node
const fs=require('node:fs');
const f=process.env.MOCK_STATE;
const s=fs.existsSync(f)?JSON.parse(fs.readFileSync(f,'utf8')):{project:false,linked:false,apis:[],accounts:[],secret:null,writes:[]};
const a=process.argv.slice(2), out=x=>console.log(x);
const project='syriacplatform-commerce-prod',num='879756913301',secret='syriac-occasion-production-authority-v1';
const write=()=>{s.writes.push(a);fs.writeFileSync(f,JSON.stringify(s));};
const target=a.includes('--project='+project);
if(a[0]==='projects'&&a[1]==='describe'){
 if(a[2]==='syriacplatform-commerce-test')out('686953482788');
 else if(a[2]===project&&s.project)out(JSON.stringify({projectId:project,name:'SyriacPlatform Commerce Prod',projectNumber:num,lifecycleState:'ACTIVE',labels:{environment:'production',purpose:'occasions'}}));
 else process.exit(1);
}else if(a[0]==='projects'&&a[1]==='list'){if(s.project)out(project);}
else if(a[0]==='projects'&&a[1]==='create'&&a[2]===project&&!s.project){s.project=true;write();}
else if(a[0]==='billing'&&a[1]==='projects'&&a[2]==='describe'){
 if(a[3]==='syriacplatform-commerce-test'||(a[3]===project&&s.linked))out(JSON.stringify({billingEnabled:true,billingAccountName:'billingAccounts/ABCDEF-123456-ABCDEF'}));
 else if(a[3]===project)out(JSON.stringify({billingEnabled:false,billingAccountName:''}));
 else process.exit(1);
}else if(a[0]==='billing'&&a[1]==='projects'&&a[2]==='link'&&a[3]===project){s.linked=true;write();}
else if(target&&a[0]==='services'&&a[1]==='enable'){s.apis=a.slice(2).filter(x=>x.endsWith('.googleapis.com'));write();}
else if(target&&a[0]==='services'&&a[1]==='list')out(s.apis.join('\n'));
else if(target&&a[0]==='iam'&&a[1]==='service-accounts'){
 if(a[2]==='list')out(s.accounts.join('\n'));
 else if(a[2]==='create'){s.accounts.push(a[3]+'@'+project+'.iam.gserviceaccount.com');write();}
 else if(a[2]==='describe'&&s.accounts.includes(a[3]))out(a.includes('--format=value(email)')?a[3]:(['106981370180677340134','115632079206333635337','107253850214374860027','111050060540464393672'][s.accounts.indexOf(a[3])]));
 else process.exit(1);
}else if(target&&a[0]==='secrets'){
 if(a[1]==='list'){if(s.secret)out(secret);}
 else if(a[1]==='create'&&a[2]===secret&&!s.secret){s.secret=fs.readFileSync(0,'utf8');write();}
 else if(a[1]==='describe'&&a[2]===secret&&s.secret)out(JSON.stringify({name:'projects/'+num+'/secrets/'+secret,replication:{userManaged:{replicas:[{location:'europe-west1'}]}}}));
 else if(a[1]==='versions'&&a[2]==='list'&&s.secret)out(JSON.stringify(s.versions||[{name:'projects/'+num+'/secrets/'+secret+'/versions/1',state:'ENABLED'}]));
 else if(a[1]==='versions'&&a[2]==='access'&&a[3]==='1'&&s.secret)out(s.secret);
 else process.exit(1);
}else{console.error('unexpected mock command',a);process.exit(1);}
`;
test('Google provisioning against simulated CLI, separate resources and public-only output',()=>{
  const tmp=mkdtempSync(join(tmpdir(),'syriac-production-google-mock-'));
  try{
    const cli=join(tmp,'gcloud'),mockState=join(tmp,'cloud.json');
    writeFileSync(cli,mockGoogle);chmodSync(cli,0o700);
    const run=(input,...args)=>spawnSync('bash',[resolve('tools/occasion-production/prepare-google.sh'),...args],{input,encoding:'utf8',env:{...process.env,HOME:tmp,PATH:tmp+':'+process.env.PATH,MOCK_STATE:mockState}});
    const refused=run('NO\n');assert.notEqual(refused.status,0);
    const ok=run('CREATE PRODUCTION GOOGLE\n');assert.equal(ok.status,0,ok.stdout+'\n'+ok.stderr);
    const state=JSON.parse(readFileSync(mockState,'utf8'));
    assert.equal(state.writes.length,8);
    assert.equal(state.accounts.length,4);
    assert.match(ok.stdout,/PRODUCTION GOOGLE RESOURCES READY/);
    assert.ok(!ok.stdout.includes('PRIVATE KEY-----')&&!ok.stdout.includes(JSON.parse(state.secret).sourceKeyHex));
    const again=run('CREATE PRODUCTION GOOGLE\n');assert.equal(again.status,0,again.stdout+'\n'+again.stderr);
    const final=JSON.parse(readFileSync(mockState,'utf8'));
    assert.equal(final.secret,state.secret);
    assert.equal(final.writes.length,state.writes.length);
    assert.equal(final.accounts.length,4);
    assert.equal(final.writes.filter(a=>a[0]==='secrets'&&a[1]==='create').length,1);
    assert.ok(final.writes.every(a=>!a.includes('syriacplatform-commerce-test')&&!a.includes('--project=syriacplatform-commerce-test')));
    // The original guard stopped after creation but before the public pin.
    const pin=join(tmp,'.syriac-occasion-production-v1','authority-spki');
    const expectedPin=readFileSync(pin,'utf8');
    rmSync(pin);
    const oldMode=run('CREATE PRODUCTION GOOGLE\n');
    assert.notEqual(oldMode.status,0);
    assert.match(oldMode.stderr,/Unrecorded authority secret exists/);
    const recovered=run('VERIFY EXISTING AUTHORITY\n','recover-authority');
    assert.equal(recovered.status,0,recovered.stdout+'\n'+recovered.stderr);
    assert.match(recovered.stdout,/EXISTING AUTHORITY RECOVERED \/ READ ONLY CLOUD \/ NO NEW KEY/);
    assert.equal(readFileSync(pin,'utf8'),expectedPin);
    assert.ok(!recovered.stdout.includes(JSON.parse(state.secret).sourceKeyHex));
    assert.deepEqual(JSON.parse(readFileSync(mockState,'utf8')),final);
    // A second or disabled version is not accepted, even during recovery.
    rmSync(pin);
    writeFileSync(mockState,JSON.stringify({...final,versions:[{name:'projects/879756913301/secrets/syriac-occasion-production-authority-v1/versions/1',state:'DISABLED'}]}));
    const bad=run('VERIFY EXISTING AUTHORITY\n','recover-authority');
    assert.notEqual(bad.status,0);
    assert.equal(JSON.parse(readFileSync(mockState,'utf8')).writes.length,final.writes.length);
  }finally{rmSync(tmp,{recursive:true,force:true});}
});

test('authority version inventory and location require exact identity',()=>{
  const number='879756913301',name='projects/'+number+'/secrets/syriac-occasion-production-authority-v1';
  const v={name:name+'/versions/1',state:'ENABLED'};
  checkAuthorityVersions([v],number);
  for(const vs of [[],[v,v],[{...v,state:'DISABLED'}],[{...v,name:name+'/versions/2'}],[{...v,name:v.name.replace(number,'100000')}],[{...v,destroyTime:'2026-12-28T11:00:00Z'}]])
    assert.throws(()=>checkAuthorityVersions(vs,number));
  const metadata={name,replication:{userManaged:{replicas:[{location:'europe-west1'}]}}};
  checkAuthorityMetadata(metadata,number);
  assert.throws(()=>checkAuthorityMetadata({...metadata,replication:{automatic:{}}},number));
  assert.throws(()=>checkAuthorityMetadata({...metadata,name:name.replace(number,'100000')},number));
  assert.throws(()=>checkAuthorityMetadata({...metadata,expireTime:'2026-12-29T00:00:00Z'},number));
});
