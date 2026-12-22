import test from 'node:test';
import assert from 'node:assert/strict';
import {DatabaseSync} from 'node:sqlite';
import {generateKeyPairSync,sign} from 'node:crypto';
import {once} from 'node:events';
import {createRuntimeWorker} from './worker.mjs';
import {SCOPE,RUNTIME_EMAIL,boundAudience,canonicalProof,noRights} from './wire.mjs';
import {sendRuntimeObservation} from './send.mjs';
import {createFixtureServer} from '../cloud-run-fixture/server.mjs';
const endpoint='https://syriac-commerce-runtime-proof.fixture-test.workers.dev/observe';
const subject='123456789012345678901';
const targetDb='00000000-0000-0000-0000-000000000003';
const stamp=1798000000000, rawToken='test-opaque-purchase-token/123';
const {privateKey,publicKey}=generateKeyPairSync('rsa',{modulusLength:2048});
const kid='test-key',jwk={...publicKey.export({format:'jwk'}),kid,alg:'RS256',use:'sig'};
const enc=x=>Buffer.from(JSON.stringify(x)).toString('base64url');
function jwt(aud, overrides={}, header={}, signer=privateKey,now=stamp) {
  const iat=Math.floor(now/1000);
  const data=enc({alg:'RS256',typ:'JWT',kid,...header})+'.'+enc({
    iss:'https://accounts.google.com',aud,sub:subject,azp:subject,email:RUNTIME_EMAIL,email_verified:true,iat,exp:iat+3600,...overrides});
  return data+'.'+sign('sha256',Buffer.from(data),signer).toString('base64url');
}
const proof=(overrides={})=>canonicalProof({version:1,scope:SCOPE,source:'a'.repeat(64),state:'ACKNOWLEDGED_TEST',observedAt:stamp,nonce:'b'.repeat(64),...overrides});
function harness(t,{jwks={keys:[jwk]},now=stamp}={}) {
  const sql=new DatabaseSync(':memory:');
  sql.exec("CREATE TABLE operator_d1_evidence(id INTEGER PRIMARY KEY, state TEXT); INSERT INTO operator_d1_evidence VALUES(1,'ACCEPTED_UNCHANGED')");
  let writes=0,keyReads=0,fail=false;
  const db={prepare:s=>({bind:(...p)=>({s,p})}),batch:async statements=>{
    writes++;sql.exec('BEGIN IMMEDIATE');
    try {
      const r=statements.map(({s,p},i)=>{if(fail&&i===4)throw new Error('injected');return {success:true,results:sql.prepare(s).all(...p)};});
      sql.exec('COMMIT');return r;
    }catch(e){sql.exec('ROLLBACK');throw e;}
  }};
  const worker=createRuntimeWorker({now:()=>now,fetchImpl:async (url,opts)=>{
    assert.equal(url,'https://www.googleapis.com/oauth2/v3/certs');assert.equal(opts.redirect,'error');
    keyReads++;return Response.json(jwks);
  }});
  const env={RUNTIME_SUBJECT:subject,TARGET_DB:targetDb,RUNTIME_PROOF_DB:db};
  t.after(()=>sql.close());
  const post=async(raw=proof(),overrides={},options={})=>{
    const token=jwt(await boundAudience(endpoint,raw),overrides,options.header,options.signer);
    const r=await worker.fetch(new Request(endpoint,{method:'POST',body:raw,headers:{'Content-Type':'application/json',Authorization:'Bearer '+token,...options.headers}}),env);
    const v=await r.json();
    for(const [k,x] of Object.entries(noRights))assert.equal(v[k],x);
    assert.equal(sql.prepare('SELECT state FROM operator_d1_evidence').get().state,'ACCEPTED_UNCHANGED');
    return {http:r.status,...v};
  };
  return {sql,post,worker,env,writes:()=>writes,keyReads:()=>keyReads,fail:()=>{fail=true;}};
}
test('actual RSA body binding and D1 transactional record, idempotent replay',async t=>{
  const h=harness(t);
  const a=await h.post();
  assert.equal(a.status,'RUNTIME_TEST_EVIDENCE_RECORDED');assert.equal(a.evidenceCount,1);
  assert.equal((await h.post()).evidenceCount,1);
  assert.equal(h.sql.prepare('SELECT state FROM runtime_d1_fixture_observation').get().state,'ACKNOWLEDGED_TEST');
});
test('wrong subject/issuer/audience/time/key and altered body never write D1',async t=>{
  const h=harness(t), sec=stamp/1000;
  for(const overrides of [{sub:'99999999999999999999'},{azp:'0'},{iss:'https://evil.example'},
    {aud:endpoint},{iat:sec-301},{iat:sec+31},{exp:sec},{email_verified:false},{email:'other@example.com'}])
    assert.equal((await h.post(proof(),overrides)).http,401);
  const other=generateKeyPairSync('rsa',{modulusLength:2048}).privateKey;
  assert.equal((await h.post(proof(),{}, {signer:other})).http,401);
  assert.equal((await h.post(proof(),{}, {header:{jku:'https://evil.example'}})).http,401);
  const token=jwt(await boundAudience(endpoint,proof()));
  const r=await h.worker.fetch(new Request(endpoint,{method:'POST',headers:{'Content-Type':'application/json',Authorization:'Bearer '+token},
    body:proof({source:'c'.repeat(64)})}),h.env);
  assert.equal(r.status,401);assert.equal(h.writes(),0);
});
test('anonymous, malformed, noncanonical or stale proof never reaches Google keys or D1',async t=>{
  const h=harness(t);
  const anonymous=await h.worker.fetch(new Request(endpoint,{method:'POST',headers:{'Content-Type':'application/json'},body:proof()}),h.env);
  assert.equal(anonymous.status,401);
  for(const raw of [proof()+' ',proof({observedAt:stamp-300001}),proof({observedAt:stamp+30001}),'{"rawToken":"danger"}'])
    assert.equal((await h.post(raw)).http,400);
  assert.equal(h.keyReads(),0);assert.equal(h.writes(),0);
});
test('source conflict and terminal cancellation do not modify original operator record',async t=>{
  const h=harness(t);await h.post();
  assert.equal((await h.post(proof({source:'c'.repeat(64),observedAt:stamp+1}))).http,409);
  const cancel=await h.post(proof({state:'CANCELLED_TEST',observedAt:stamp-1}));
  assert.equal(cancel.observedState,'CANCELLED_TEST');assert.equal(cancel.evidenceCount,2);
  assert.equal((await h.post(proof({observedAt:stamp+2}))).http,409);
  assert.equal(h.sql.prepare('SELECT evidence_count FROM runtime_d1_fixture_observation').get().evidence_count,2);
});
test('atomic D1 failure no new table or accepted row',async t=>{
  const h=harness(t);h.fail();assert.equal((await h.post()).http,503);
  assert.equal(h.sql.prepare("SELECT count(*) AS n FROM sqlite_master WHERE name='runtime_d1_fixture_observation'").get().n,0);
});
test('metadata audience binds exact redacted body; uncertain or unacknowledged never sends',async t=>{
  const h=harness(t);
  const receipt={authentication:'SCOPED_TOKEN_OBTAINED',iamHttpStatus:200,playHttpStatus:200,classification:'API_OBSERVED_PURCHASED_ALREADY_ACKNOWLEDGED'};
  let sends=0;
  const args={endpoint,purchaseToken:rawToken,receipt,now:()=>stamp,metadataIdentity:async aud=>jwt(aud),
    fetchImpl:async(url,opts)=>{sends++;assert.equal(url,endpoint);assert.ok(!opts.body.includes(rawToken));
      return h.worker.fetch(new Request(url,opts),h.env);}};
  assert.equal((await sendRuntimeObservation(args)).status,'RUNTIME_TEST_EVIDENCE_RECORDED');
  for(const classification of ['PENDING','API_OBSERVED_PURCHASED_UNACKNOWLEDGED','REJECTED_NOT_TEST_CARD'])
    assert.equal((await sendRuntimeObservation({...args,receipt:{...receipt,classification}})).status,'NO_ELIGIBLE_TEST_OBSERVATION');
  assert.equal(sends,1);
});
test('HTTP Cloud Run -> scoped Google purchase read -> signed Worker -> atomic D1',async t=>{
  const now=Date.now(), h=harness(t,{now});
  const meta='http://metadata.google.internal/computeMetadata/v1/instance/service-accounts/default/';
  const calls=[];
  const server=createFixtureServer({bridgeEndpoint:endpoint,fetchImpl:async(url,opts)=>{
    calls.push([url,opts.method]);
    if(url===meta+'email')return new Response(RUNTIME_EMAIL,{headers:{'Metadata-Flavor':'Google'}});
    if(url===meta+'token')return Response.json({access_token:'runtime-access',expires_in:600,token_type:'Bearer'},{headers:{'Metadata-Flavor':'Google'}});
    if(url.includes(':generateAccessToken'))return Response.json({accessToken:'scoped-access'});
    if(url.includes('/purchases/productsv2/tokens/'))return Response.json({
      testPurchaseContext:{fopType:'TEST'},purchaseStateContext:{purchaseState:'PURCHASED'},
      purchaseCompletionTime:'2026-12-22T12:00:00Z',acknowledgementState:'ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED',
      productLineItem:[{productId:'fixture_occasion_370',productOfferDetails:{purchaseOptionId:'fixture-buy',quantity:1,
      refundableQuantity:1,consumptionState:'CONSUMPTION_STATE_YET_TO_BE_CONSUMED'}}],
    });
    if(url.startsWith(meta+'identity?audience='))return new Response(jwt(new URL(url).searchParams.get('audience'),{},{},privateKey,now),{headers:{'Metadata-Flavor':'Google'}});
    if(url===endpoint){assert.ok(!opts.body.includes(rawToken));return h.worker.fetch(new Request(url,opts),h.env);}
    throw Error('unexpected');
  }});
  server.listen(0,'127.0.0.1');await once(server,'listening');
  t.after(()=>new Promise(resolve=>{server.close(resolve);server.closeAllConnections();}));
  const response=await fetch('http://127.0.0.1:'+server.address().port+'/verify-and-record',{
    method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({purchaseToken:rawToken})});
  const body=await response.json();
  assert.equal(response.status,200);assert.equal(body.status,'RUNTIME_TEST_EVIDENCE_RECORDED');
  assert.equal(body.playHttpStatus,200);assert.equal(body.observedState,'ACKNOWLEDGED_TEST');assert.equal(body.evidenceCount,1);
  assert.equal(calls.length,6);assert.equal(calls[3][1],'GET');assert.equal(h.sql.prepare('SELECT evidence_count FROM runtime_d1_fixture_observation').get().evidence_count,1);
});
