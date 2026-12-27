import test from 'node:test';
import assert from 'node:assert/strict';
import {once} from 'node:events';
import {request} from 'node:http';
import {BASELINE,SERVICE,DB} from './checkout-window.mjs';
import {assertTraffic,assertRuntimeRouting,baselineKey,revised,QUIET,MIGRATION,RUNTIME_REV,REVIEWED_CERTIFICATES,TARGET} from './restore-deploy-guard.mjs';
import {readRestorePhaseConfig} from './restore-phase-server.mjs';
import {createRestorePhaseHttpServer,validateReviewedCertificateSet} from './restore-runtime-host.mjs';
import {HOST} from './d1-wire.mjs';

const image='europe-west1-docker.pkg.dev/syriacplatform-commerce-test/cloud-run-source-deploy/'+SERVICE+'@sha256:'+'a'.repeat(64);
const key='a'.repeat(182);
const sa='syriac-commerce-runtime@syriacplatform-commerce-test.iam.gserviceaccount.com';
function rev(phase){
  const name={BASELINE,QUIESCE:QUIET,MIGRATION,RUNTIME:RUNTIME_REV}[phase];
  const inputs=phase==='BASELINE'?{NETWORK_TARGET_DB:DB,NETWORK_INSTALLATION_SPKI:key,NETWORK_ACK_UNTIL:'0',NETWORK_FIXTURE_GENERATION:'2'}:
    phase==='QUIESCE'?{RESTORE_TEST_PHASE:phase}:phase==='RUNTIME'?{RESTORE_TEST_PHASE:phase,RESTORE_TARGET_DB:TARGET,RESTORE_REVIEWED_CERTIFICATE_SET:JSON.stringify(REVIEWED_CERTIFICATES)}:{RESTORE_TEST_PHASE:phase,RESTORE_TARGET_DB:TARGET,RESTORE_ORIGINAL_SPKI:key,
      RESTORE_LEGACY_QUIESCED:'OPERATOR_VERIFIED_OLD_PRIMARY_QUIESCED'};
  const c={image,ports:[{containerPort:8080}],env:Object.entries(inputs).map(([name,value])=>({name,value}))};
  const r={metadata:{name,labels:{'serving.knative.dev/service':SERVICE},annotations:{'autoscaling.knative.dev/maxScale':'1'}},spec:{
    serviceAccountName:sa,timeoutSeconds:240,containerConcurrency:2,containers:[c]},status:{imageDigest:image,conditions:[{type:'Ready',status:'True'}]}};
  if(phase!=='QUIESCE'){
    c.volumeMounts=[{name:'s',mountPath:'/run/secrets/network-fixture'}];
    r.spec.volumes=[{name:'s',secret:{secretName:'syriac-network-library-fixture-v1',items:[{key:'2',path:'config.json'}]}}];
  }
  return r;
}
test('deployment guard admits only a secret-free quiet revision then same immutable image, known target and retained key/secret',()=>{
  assert.equal(baselineKey(rev('BASELINE')),key);
  assert.equal(revised(rev('QUIESCE'),'QUIESCE'),image);
  assert.equal(revised(rev('MIGRATION'),'MIGRATION',key,image),image);
  assert.throws(()=>revised(rev('MIGRATION'),'MIGRATION','b'.repeat(182),image));
  assert.throws(()=>revised(rev('MIGRATION'),'MIGRATION',key,image.replace(/a{64}$/,'b'.repeat(64))));
  for(const edit of [
    r=>r.spec.serviceAccountName='wrong',
    r=>r.metadata.annotations['autoscaling.knative.dev/maxScale']='2',
    r=>r.spec.containers[0].env.push({name:'NETWORK_ACK_UNTIL',value:'1'}),
    r=>r.spec.volumes[0].secret.items[0].key='3',
    r=>r.spec.containers[0].env.find(v=>v.name==='RESTORE_TARGET_DB').value=DB,
    r=>r.spec.containers[0].command=['node','server.mjs'],
    r=>r.status.conditions[0].status='False'
  ]){const r=rev('MIGRATION');edit(r);assert.throws(()=>revised(r,'MIGRATION',key,image));}
  const quiet=rev('QUIESCE');quiet.spec.volumes=rev('MIGRATION').spec.volumes;
  assert.throws(()=>revised(quiet,'QUIESCE'));
});
test('observed baseline duplicate secret volume accepted only for same reference with one exact mount',()=>{
  function duplicate(){
    const r=rev('BASELINE');
    r.spec.volumes[0].name='syriac-network-library-fixture-v1-rez-fil';
    const second=structuredClone(r.spec.volumes[0]);second.name='syriac-network-library-fixture-v1-mix-lac';
    r.spec.volumes.push(second);
    r.spec.containers[0].volumeMounts[0].name=second.name;
    return r;
  }
  assert.equal(baselineKey(duplicate()),key);
  for(const edit of [
    r=>r.spec.volumes[0].secret.items[0].key='1',
    r=>r.spec.volumes[0].secret.secretName='another-secret',
    r=>r.spec.volumes[0].secret.items[0].path='different.json',
    r=>r.spec.volumes[0].name=r.spec.volumes[1].name,
    r=>r.spec.volumes[0].secret.optional=true,
    r=>r.metadata.annotations['run.googleapis.com/secrets']='unexpected:projects/another/secrets/key',
    r=>r.spec.containers[0].volumeMounts.push({name:r.spec.volumes[0].name,mountPath:'/another'}),
    r=>r.spec.containers[0].volumeMounts[0].name='absent'
  ]){const r=duplicate();edit(r);assert.throws(()=>baselineKey(r));}
  const quiet=rev('QUIESCE');quiet.spec.volumes=duplicate().spec.volumes;
  assert.throws(()=>revised(quiet,'QUIESCE'),/QUIESCENT_VOLUME_REMAINS/);
});
test('operator checks both desired and observed traffic, refuses tags, latest and split routing',()=>{
  function svc(){return {metadata:{name:SERVICE},spec:{traffic:[{revisionName:QUIET,percent:100}]},status:{traffic:[{revisionName:QUIET,percent:100}]}};}
  assert.doesNotThrow(()=>assertTraffic(svc(),QUIET));
  for(const edit of [
    s=>s.spec.traffic[0].latestRevision=true,
    s=>s.status.traffic.push({revisionName:BASELINE,percent:0,tag:'old'}),
    s=>s.spec.traffic[0].revisionName=BASELINE,
    s=>s.status.traffic[0].percent=99
  ]){const s=svc();edit(s);assert.throws(()=>assertTraffic(s,QUIET));}
});
test('quiescent process has no target, no keys, no provider handler and every commerce request refused',async()=>{
  assert.deepEqual(readRestorePhaseConfig({RESTORE_TEST_PHASE:'QUIESCE'}),{phase:'QUIESCE',options:{}});
  for(const extra of [{NETWORK_ACK_UNTIL:'1'},{RESTORE_TARGET_DB:TARGET},{RESTORE_ORIGINAL_SPKI:key},
    {RESTORE_LEGACY_QUIESCED:'OPERATOR_VERIFIED_OLD_PRIMARY_QUIESCED'},{RESTORE_REVIEWED_CERTIFICATE_SET:'[]'}]){
    assert.throws(()=>readRestorePhaseConfig({RESTORE_TEST_PHASE:'QUIESCE',...extra}));
  }
  let called=0;
  const server=createRestorePhaseHttpServer(async()=>{called++;throw Error('Never');},'QUIESCE');
  server.listen(0,'127.0.0.1');await once(server,'listening');
  const call=(method,path)=>new Promise((resolve,reject)=>{
    const r=request({host:'127.0.0.1',port:server.address().port,path,method,
      headers:{Host:HOST,...(method==='POST'?{'Content-Type':'application/json','Content-Length':2}:{})}},response=>{
      let body='';response.on('data',v=>body+=v);response.on('end',()=>resolve({code:response.statusCode,body:JSON.parse(body)}));
    });r.on('error',reject);r.end(method==='POST'?'{}':undefined);
  });
  try{
    assert.deepEqual(await call('GET','/health'),{code:200,body:{status:'RESTORE_TEST_QUIESCENT',testOnly:true,noCheckout:true}});
    for(const path of ['/v1/purchase/challenge','/v1/purchase/reconcile','/v1/download/challenge','/v1/download/grant','/v1/restore/challenge','/v1/restore/submit','/v1/migration/challenge','/v1/migration/submit','/v1/diagnostic/integrity','/v1/fixture/readiness']){
      assert.equal((await call('POST',path)).code,400);
    }
    assert.equal(called,0);
  }finally{await new Promise(r=>server.close(r));}
});


test('runtime accepts exact independently reviewed native certificate set and original image, no migration or checkout variables',()=>{
  assert.deepEqual(validateReviewedCertificateSet(REVIEWED_CERTIFICATES),REVIEWED_CERTIFICATES);
  assert.equal(revised(rev('RUNTIME'),'RUNTIME',undefined,image),image);
  assert.deepEqual(readRestorePhaseConfig(Object.fromEntries(rev('RUNTIME').spec.containers[0].env.map(x=>[x.name,x.value]))),
    {phase:'RUNTIME',options:{targetDb:TARGET,reviewedCertificateSet:REVIEWED_CERTIFICATES}});
  for(const certs of [[],REVIEWED_CERTIFICATES.slice(1),[...REVIEWED_CERTIFICATES].reverse(),
    [...REVIEWED_CERTIFICATES,'f'.repeat(64)],[REVIEWED_CERTIFICATES[0],REVIEWED_CERTIFICATES[0],REVIEWED_CERTIFICATES[2]]]){
    const r=rev('RUNTIME');r.spec.containers[0].env.find(x=>x.name==='RESTORE_REVIEWED_CERTIFICATE_SET').value=JSON.stringify(certs);
    assert.throws(()=>revised(r,'RUNTIME',undefined,image),/RUNTIME_CERTIFICATES/);
  }
  for(const name of ['RESTORE_ORIGINAL_SPKI','RESTORE_LEGACY_QUIESCED','NETWORK_ACK_UNTIL']){
    const r=rev('RUNTIME');r.spec.containers[0].env.push({name,value:'0'});
    assert.throws(()=>revised(r,'RUNTIME',undefined,image));
  }
  assert.throws(()=>revised(rev('RUNTIME'),'RUNTIME',undefined,image.replace(/a{64}$/,'b'.repeat(64))));
  const s={metadata:{name:SERVICE},spec:{traffic:[{revisionName:RUNTIME_REV,percent:100}]},status:{traffic:[{revisionName:RUNTIME_REV,percent:100}]}};
  assert.doesNotThrow(()=>assertTraffic(s,RUNTIME_REV));
  assert.throws(()=>assertTraffic(s,MIGRATION));
});

test('resume explicit known Ready runtime revision despite older service latestReady, never stale or unknown service state',()=>{
  function svc(){return {metadata:{name:SERVICE,generation:8},spec:{template:{metadata:{name:RUNTIME_REV}},
    traffic:[{revisionName:QUIET,percent:100}]},status:{observedGeneration:8,
    conditions:[{type:'Ready',status:'True'}],latestCreatedRevisionName:RUNTIME_REV,latestReadyRevisionName:MIGRATION,
    traffic:[{revisionName:QUIET,percent:100}]}};}
  assert.doesNotThrow(()=>assertRuntimeRouting(svc(),QUIET));
  const active=svc();active.spec.traffic[0].revisionName=RUNTIME_REV;active.status.traffic[0].revisionName=RUNTIME_REV;
  active.status.latestReadyRevisionName=RUNTIME_REV;
  assert.doesNotThrow(()=>assertRuntimeRouting(active,RUNTIME_REV));
  for(const edit of [
    s=>s.status.latestReadyRevisionName='unknown',
    s=>s.status.latestCreatedRevisionName=MIGRATION,
    s=>s.spec.template.metadata.name=MIGRATION,
    s=>s.status.observedGeneration=7,
    s=>s.status.conditions[0].status='Unknown',
    s=>s.status.traffic[0].percent=99,
    s=>s.spec.traffic.push({revisionName:RUNTIME_REV,percent:0,tag:'direct'}),
    s=>s.spec.traffic[0].latestRevision=true
  ]){const s=svc();edit(s);assert.throws(()=>assertRuntimeRouting(s,QUIET));}
});
