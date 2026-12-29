import {test} from 'node:test';
import assert from 'node:assert/strict';
import {PROJECT_ID,SUBJECT} from './occasion-production/integrity-diagnostic-core.mjs';
import {PERMISSION,ROLE_ID,ROLE_NAME,ROLE,ACCESS_MS,userMember,makePlan,bindingFor,emptyPolicy,
  exactBinding,validateRole,validateSupport,policyGet,policySet,roleGet,roleCreate} from './occasion-production/held-integrity-temporary-access.mjs';
const email='operator@example.com', now=Date.parse('2026-12-29T17:00:00Z');
const plan=makePlan(email,now),b=bindingFor(plan),empty={etag:'test-etag'},bound={version:3,etag:'new-etag',bindings:[b]};
const auth='synthetic-operator-access-token';
test('single permission, exact user/account scope and 90-minute expiry',()=>{
  assert.deepEqual(ROLE.includedPermissions,[PERMISSION]);
  assert.equal(Date.parse(plan.expiresAt)-Date.parse(plan.issuedAt),ACCESS_MS);
  assert.equal(b.condition.expression,'request.time < timestamp("2026-12-29T18:30:00.000Z")');
  assert.deepEqual(b.members,['user:'+email]);assert.equal(b.role,ROLE_NAME);
  for(const bad of ['allUsers','group:a@example.com','service@example.iam.gserviceaccount.com','x y@example.com'])assert.throws(()=>userMember(bad));
  for(const p of [{...plan,subject:'other'},{...plan,role:'roles/owner'},{...plan,expiresAt:'2026-12-30T18:30:00.000Z'},
    {...plan,member:'group:operator@example.com'},{...plan,extra:true}])assert.throws(()=>bindingFor(p));
});
test('reject nonempty, missing etag, modified or additional policy/bindings',()=>{
  assert(emptyPolicy(empty));assert(exactBinding(bound,b));
  assert(!emptyPolicy(bound));assert(!exactBinding({version:1,etag:'x',bindings:[b]},b));
  assert(!exactBinding({...bound,bindings:[b,b]},b));
  assert(!exactBinding({...bound,bindings:[{...b,members:[...b.members,'user:other@example.com']}]},b));
  assert(!exactBinding({...bound,bindings:[{...b,condition:{...b.condition,expression:'true'}}]},b));
  for(const p of [{bindings:[]},{etag:'x',auditConfigs:[{}]},{etag:'x',unexpected:true}])assert.throws(()=>emptyPolicy(p));
});
test('exact new single-permission role and custom-role support',()=>{
  assert.doesNotThrow(()=>validateRole({name:ROLE_NAME,...ROLE}));
  for(const r of [{name:ROLE_NAME,...ROLE,includedPermissions:[PERMISSION,'iam.serviceAccounts.signBlob']},
    {name:'roles/owner',...ROLE},{name:ROLE_NAME,...ROLE,deleted:true}])assert.throws(()=>validateRole(r));
  for(const v of [[{name:PERMISSION}],[{name:PERMISSION,customRolesSupportLevel:'SUPPORTED'}]])assert.doesNotThrow(()=>validateSupport(v));
  for(const v of [[],[{name:PERMISSION,customRolesSupportLevel:'TESTING'}],[{name:PERMISSION,apiDisabled:true}],[{name:PERMISSION,onlyInPredefinedRoles:true}]])assert.throws(()=>validateSupport(v));
});
test('exact REST read / create definition / conditional grant / exact removal, never project policy',async()=>{
  const calls=[];const mock=async(url,opts)=>{calls.push([url,opts]);return new Response(JSON.stringify(empty),{status:200});};
  await policyGet(auth,mock);await roleGet(auth,mock);await roleCreate(auth,mock);
  await policySet(auth,empty,b,false,mock);await policySet(auth,bound,b,true,mock);
  const service='https://iam.googleapis.com/v1/projects/'+PROJECT_ID+'/serviceAccounts/'+SUBJECT;
  assert.deepEqual(calls.map(c=>[c[0],c[1].method]),[
    [service+':getIamPolicy','POST'],['https://iam.googleapis.com/v1/'+ROLE_NAME,'GET'],
    ['https://iam.googleapis.com/v1/projects/'+PROJECT_ID+'/roles','POST'],
    [service+':setIamPolicy','POST'],[service+':setIamPolicy','POST']]);
  assert.deepEqual(JSON.parse(calls[0][1].body),{options:{requestedPolicyVersion:3}});
  assert.deepEqual(JSON.parse(calls[2][1].body),{roleId:ROLE_ID,role:ROLE});
  assert.deepEqual(JSON.parse(calls[3][1].body),{policy:{version:3,etag:empty.etag,bindings:[b]}});
  assert.deepEqual(JSON.parse(calls[4][1].body),{policy:{version:3,etag:bound.etag,bindings:[]}});
  assert(calls.every(([,o])=>o.redirect==='error'));
  assert.throws(()=>policySet(auth,bound,b,false,mock));assert.throws(()=>policySet(auth,empty,b,true,mock));
  assert.equal(calls.length,5);
});
test('only absent role 404 accepted; refusals sanitized',async()=>{
  assert.equal(await roleGet(auth,async()=>new Response('private provider message',{status:404})),null);
  await assert.rejects(roleGet(auth,async()=>new Response('private provider message',{status:403})),/^Error: Provider HTTP 403$/);
  await assert.rejects(policySet(auth,empty,b,false,async()=>new Response('private provider message',{status:409})),/^Error: Provider HTTP 409$/);
});
