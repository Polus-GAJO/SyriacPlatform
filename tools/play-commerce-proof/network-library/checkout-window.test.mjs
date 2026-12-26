import test from 'node:test';
import assert from 'node:assert/strict';
import {activeRevision,checkBaseline,checkCandidate,BASELINE,SERVICE,DB} from './checkout-window.mjs';
const name=SERVICE+'-paid-1798300000',deadline=Date.now()+1800000;
function revision(n=BASELINE){
  return {metadata:{name:n,labels:{'serving.knative.dev/service':SERVICE}},
    spec:{serviceAccountName:'syriac-commerce-runtime@syriacplatform-commerce-test.iam.gserviceaccount.com',
      timeoutSeconds:240,containerConcurrency:2,containers:[{image:'test@sha256:'+'a'.repeat(64),
        env:Object.entries({NETWORK_ACK_UNTIL:n===BASELINE?'0':String(deadline),
          NETWORK_TARGET_DB:DB,NETWORK_FIXTURE_GENERATION:'2',NETWORK_INSTALLATION_SPKI:'a'.repeat(182)}).map(([name,value])=>({name,value})),
        volumeMounts:[{name:'secret',mountPath:'/run/secrets/network-fixture'}]}],
      volumes:[{name:'secret',secret:{secretName:'syriac-network-library-fixture-v1',items:[{key:'2',path:'config.json'}]}}]},
    status:{imageDigest:'test@sha256:'+'a'.repeat(64),conditions:[{type:'Ready',status:'True'}]}};
}
function svc(n=BASELINE){return {metadata:{name:SERVICE},status:{traffic:[{revisionName:n,percent:100}]}};}
test('accept exact immutable baseline and only deadline change',()=>{
  assert.equal(activeRevision(svc()),BASELINE);
  assert.equal(activeRevision(svc(name)),name);
  assert.equal(checkBaseline(revision()).expiry,0);
  const candidate=revision(name);candidate.spec.containers[0].env.reverse();
  assert.equal(checkCandidate(revision(),candidate,name,deadline).expiry,deadline);
});
test('refuse wrong traffic, changed identity, image, secret, and expiry',()=>{
  const s=svc();s.status.traffic[0].tag='unexpected';assert.throws(()=>activeRevision(s));
  assert.throws(()=>activeRevision(svc('unexpected')));
  for(const edit of [
    r=>r.spec.containers[0].env.find(e=>e.name==='NETWORK_TARGET_DB').value='elsewhere',
    r=>r.spec.containers[0].env.find(e=>e.name==='NETWORK_INSTALLATION_SPKI').value='b'.repeat(182),
    r=>r.status.imageDigest='test@sha256:'+'b'.repeat(64),
    r=>r.spec.volumes[0].secret.items[0].key='3',
    r=>r.status.conditions[0].status='False',
    r=>r.spec.containers[0].env.find(e=>e.name==='NETWORK_ACK_UNTIL').value='0'
  ]){const r=revision(name);edit(r);assert.throws(()=>checkCandidate(revision(),r,name,deadline));}
  assert.throws(()=>checkCandidate(revision(),revision(name),name,deadline+1));
});
