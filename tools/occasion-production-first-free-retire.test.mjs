import test from 'node:test';
import assert from 'node:assert/strict';
import {retireFirstFree,checkOriginalReceipts,checkTemporarySecret,expiry} from './occasion-production/retire-first-free-library.mjs';
import {production as p,firstFreeRuntime as f} from './occasion-production/deployment-identity.mjs';
import {capabilitySecret} from './occasion-production/first-free-library-host.mjs';

const tester='sha256:'+'a'.repeat(64);
const host={status:'READY',tester,expiresAtMs:expiry,subject:f.subject,capabilitySha256:'b'.repeat(64)};
const identity={project:p.project,email:f.email,subject:f.subject,tester};
const plan={project:p.project,service:f.service,email:f.email,tester,privateRuntime:['private-uid','private-rev']};
const initial={host:{uid:'free-uid',revision:'free-revision'},secret:{etag:'etag1',created:'date'},protected:{privateRuntime:plan.privateRuntime,catalog:['catalog','metadata-v1'],subject:f.subject}};
function fixture(){
  let state=structuredClone(initial),receipt=null;
  const calls=[],logs=[];
  const args={host,identity,plan,inspect:async()=>structuredClone(state),load:()=>structuredClone(receipt),
    save:v=>{receipt=structuredClone(v);calls.push(v.phase);},ask:async()=> 'RETIRE MADDONO FIRST FREE TEST',
    deleteHost:async pin=>{assert.deepEqual(pin,state.host);calls.push('host');state.host=null;},
    deleteSecret:async pin=>{assert.equal(state.host,null);assert.deepEqual(pin,state.secret);calls.push('secret');state.secret=null;},log:m=>logs.push(m)};
  return {args,calls,logs,state,receipt:()=>receipt};
}
test('retirement deletes only the original host followed by exact secret, with intent first, then read-only rerun',async()=>{
  const x=fixture();
  await retireFirstFree(x.args);
  assert.deepEqual(x.calls,['RETIRING','host','secret','RETIRED']);
  assert.deepEqual(x.state.protected,initial.protected);
  assert.equal(x.receipt().phase,'RETIRED');
  await retireFirstFree({...x.args,ask:()=>{throw Error('unexpected confirmation');}});
  assert.deepEqual(x.calls,['RETIRING','host','secret','RETIRED']);
});
test('wrong receipt, changed expiry, cancellation and unrecorded absent resource refuse all writes',async()=>{
  for(const patch of [{host:{...host,expiresAtMs:expiry+1}},{identity:{...identity,subject:'other'}},{plan:{...plan,tester:'other'}},{ask:async()=> 'no'}]){
    const x=fixture();await assert.rejects(()=>retireFirstFree({...x.args,...patch}));assert.deepEqual(x.calls,[]);
  }
  const x=fixture();x.state.host=null;await assert.rejects(()=>retireFirstFree(x.args));assert.deepEqual(x.calls,[]);
});
test('failed host deletion never reaches secret deletion, then guarded resume',async()=>{
  const x=fixture();
  await assert.rejects(()=>retireFirstFree({...x.args,deleteHost:async()=>{throw Error('provider');}}));
  assert.deepEqual(x.calls,['RETIRING']);assert(x.state.secret);
  await retireFirstFree(x.args);assert.deepEqual(x.calls,['RETIRING','host','secret','RETIRED']);
});
test('interrupted secret deletion preserves receipt, resumes without deleting host again',async()=>{
  const x=fixture();
  await assert.rejects(()=>retireFirstFree({...x.args,deleteSecret:async()=>{throw Error('provider');}}));
  assert.deepEqual(x.calls,['RETIRING','host']);
  await retireFirstFree(x.args);assert.deepEqual(x.calls,['RETIRING','host','secret','RETIRED']);
});
test('changed service UID, changed secret eTag or protected inventory refuses deletion',async()=>{
  for(const change of [s=>s.host.uid='new',s=>s.secret.etag='new',s=>s.protected.subject='new']){
    const x=fixture();
    await assert.rejects(()=>retireFirstFree({...x.args,ask:async()=>{change(x.state);return 'RETIRE MADDONO FIRST FREE TEST';}}));
    assert.deepEqual(x.calls,[]);
  }
});
test('deletion readback failure refuses deleting secret; retired target cannot reappear',async()=>{
  const x=fixture();
  await assert.rejects(()=>retireFirstFree({...x.args,deleteHost:async()=>{}}));assert.deepEqual(x.calls,['RETIRING']);
  await retireFirstFree(x.args);x.state.host=structuredClone(initial.host);x.state.secret=structuredClone(initial.secret);
  await assert.rejects(()=>retireFirstFree(x.args));
});
test('secret pin accepts only expected labeled single-version regional secret with only dedicated accessor',()=>{
  const v={name:'projects/'+p.projectNumber+'/secrets/'+capabilitySecret,labels:{environment:'production',purpose:'occasion-free-test'},
    etag:'secret-etag',createTime:'2026-12-30T08:00:00Z',replication:{userManaged:{replicas:[{location:p.region}]}}};
  const versions=[{name:v.name+'/versions/1',state:'ENABLED'}];
  const binding={role:'roles/secretmanager.secretAccessor',members:['serviceAccount:'+f.email]};
  assert.deepEqual(checkTemporarySecret(v,versions,{bindings:[binding]}),{etag:v.etag,created:v.createTime});
  assert.throws(()=>checkTemporarySecret({...v,name:'projects/'+p.projectNumber+'/secrets/'+p.secret},versions,{bindings:[binding]}));
  assert.throws(()=>checkTemporarySecret(v,[...versions,{name:v.name+'/versions/2',state:'ENABLED'}],{bindings:[binding]}));
  assert.throws(()=>checkTemporarySecret(v,versions,{bindings:[{...binding,members:[...binding.members,'allUsers']}]}));
  checkOriginalReceipts(host,identity,plan);
});
