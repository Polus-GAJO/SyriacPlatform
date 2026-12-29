import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {projectPolicy,privatePolicy,emptyPolicy,privateBaseline,owned,deployed,requestSession} from './occasion-production/internal-integrity-deploy-check.mjs';
import {SERVICE,ACCOUNT,ORIGIN} from '../services/occasion-commerce/internal-app-integrity-host.mjs';
const run='1'.repeat(24),hash='2'.repeat(64),uid='test-id',expires='1798600000000';
const builder='serviceAccount:syriac-occasion-builder@syriacplatform-commerce-prod.iam.gserviceaccount.com';
const runtime='syriac-occasion-runtime@syriacplatform-commerce-prod.iam.gserviceaccount.com';
const record=()=>({metadata:{name:SERVICE,uid,labels:{'integrity-run':run},annotations:{'run.googleapis.com/ingress':'all','run.googleapis.com/maxScale':'1'}},spec:{template:{metadata:{annotations:{'autoscaling.knative.dev/maxScale':'1'}},spec:{
  serviceAccountName:ACCOUNT,containerConcurrency:1,timeoutSeconds:60,containers:[{ports:[{containerPort:8080}],env:[{name:'INTERNAL_OPERATOR_SHA256',value:hash},{name:'INTERNAL_OPERATOR_EXPIRES_AT',value:expires}]}]
}}},status:{url:ORIGIN,latestReadyRevisionName:SERVICE+'-'+run,latestCreatedRevisionName:SERVICE+'-'+run,traffic:[{percent:100,revisionName:SERVICE+'-'+run}]}});
test('only exact builder project role and empty direct read-account bindings accepted',()=>{
  const p={bindings:[{role:'roles/run.builder',members:[builder]}]};projectPolicy(p);
  assert.throws(()=>projectPolicy({bindings:[]}));
  assert.throws(()=>projectPolicy({bindings:[...p.bindings,{role:'roles/owner',members:['serviceAccount:'+ACCOUNT]}]}));
  assert.throws(()=>privatePolicy({bindings:[{role:'roles/run.invoker',members:['allUsers']}]}));
  emptyPolicy({});assert.throws(()=>emptyPolicy(p));
});
test('private production baseline identity and revision, no public invoker bypass',()=>{
  const v={metadata:{name:'syriac-occasion-production',uid:'private-id',annotations:{}},spec:{template:{spec:{serviceAccountName:runtime}}},status:{latestReadyRevisionName:'x',latestCreatedRevisionName:'x'}};
  assert.equal(privateBaseline(v),'private-id x');
  v.metadata.annotations['run.googleapis.com/invoker-iam-disabled']='true';assert.throws(()=>privateBaseline(v));
});
test('new isolated service exact UID,label,revision, identity, config and ingress required',()=>{
  const v=record();assert.equal(deployed(v,run,hash,expires,'private',uid),uid);
  assert.throws(()=>deployed(v,run,hash,expires,'public',uid));
  v.metadata.annotations['run.googleapis.com/invoker-iam-disabled']='true';
  assert.equal(deployed(v,run,hash,expires,'public',uid),uid);
  assert.throws(()=>owned(v,'3'.repeat(24),uid));assert.throws(()=>owned(v,run,'other-uid'));
  for(const modify of [
    v=>v.spec.template.spec.volumes=[{}],v=>v.spec.template.spec.containers[0].env.push({name:'SECRET',valueFrom:{}}),
    v=>v.spec.template.spec.serviceAccountName=runtime,v=>v.status.latestCreatedRevisionName='other',
    v=>v.spec.template.spec.containerConcurrency=2,v=>v.spec.template.spec.containers.push({}),
    v=>v.metadata.annotations['run.googleapis.com/ingress']='internal',
    v=>v.status.traffic[0].percent=99,v=>v.status.url='https://wrong.example'
  ]){const item=record();modify(item);assert.throws(()=>deployed(item,run,hash,expires,'private',uid));}
});
test('one private issuance on exact phone origin after exact anonymous denial; no Play request',async()=>{
  const secret='a'.repeat(64),code='b'.repeat(64),now=Date.now();let n=0;
  const mock=async(url,opts)=>{
    assert.equal(url,ORIGIN+'/internal-integrity/session');assert.equal(opts.redirect,'error');assert.equal(opts.body,'{}');
    if(n++===0){assert.equal(opts.headers.Authorization,undefined);return Response.json({status:'INTERNAL_CHECK_REFUSED'},{status:403});}
    assert.equal(opts.headers.Authorization,'Bearer '+secret);
    return Response.json({status:'SESSION_READY',capability:code,expiresAt:now+60_000});
  };
  assert.deepEqual(await requestSession(secret,mock,()=>now),{capability:code,expiresAt:now+60_000});assert.equal(n,2);
  n=0;await assert.rejects(requestSession(secret,async()=>{n++;return Response.json({status:'other'},{status:403});}));assert.equal(n,1);
  n=0;await assert.rejects(requestSession(secret,async()=>++n===1?Response.json({status:'INTERNAL_CHECK_REFUSED'},{status:403}):Response.json({status:'SESSION_READY',capability:code,expiresAt:now+999999999}),()=>now));assert.equal(n,2);
});
test('source-only staging, private first, one scoped service and owned cleanup; no grant',()=>{
  const s=readFileSync(new URL('./occasion-production/run-internal-integrity-v3.sh',import.meta.url),'utf8');
  const docker=readFileSync(new URL('./occasion-production/Dockerfile.internal-integrity',import.meta.url),'utf8');
  assert.match(s,/--invoker-iam-check --no-allow-unauthenticated/);
  assert.match(s,/--max-instances=1 --max=1/);
  assert.match(s,/--no-invoker-iam-check/);
  assert.match(s,/node "\$check" owned "\$run" "\$recorded"/);
  assert.match(s,/read -r -t 900/);
  assert.match(s,/printf '%s' "\$operator" \| node "\$check" issue/);
  assert.doesNotMatch(s,/add-iam-policy-binding|keys create|print-access-token|--impersonate-service-account|--set-secrets/);
  assert.match(docker,/USER node/);assert.match(docker,/internal-app-integrity-host.mjs/);
  assert.doesNotMatch(docker,/COPY \. /);
});
