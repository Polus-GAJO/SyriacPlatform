import test from 'node:test';
import assert from 'node:assert/strict';
import {once} from 'node:events';
import {createFixtureServer, RUNTIME_ACCOUNT} from './server.mjs';

const META = 'http://metadata.google.internal/computeMetadata/v1/instance/service-accounts/default/';
const IAM = 'https://iamcredentials.googleapis.com/v1/projects/-/serviceAccounts/syriac-commerce-verifier@syriacplatform-commerce-test.iam.gserviceaccount.com:generateAccessToken';
const secret = 'opaque-test/purchase+token';
const runtime = 'runtime-credential-test';
const scoped = 'scoped-credential-test';
const play = 'https://androidpublisher.googleapis.com/androidpublisher/v3/applications/org.syriacplatform.commerce.fixture/purchases/productsv2/tokens/' + encodeURIComponent(secret);
const metadata = (value, raw = false) => new Response(raw ? value : JSON.stringify(value), {headers:{'Metadata-Flavor':'Google'}});
function purchased(state = 'PURCHASED') {
  return {
    testPurchaseContext:{fopType:'TEST'}, purchaseStateContext:{purchaseState:state},
    purchaseCompletionTime:'2026-12-22T12:53:07Z',
    acknowledgementState:'ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED',
    productLineItem:[{productId:'fixture_occasion_370',productOfferDetails:{
      purchaseOptionId:'fixture-buy', quantity:1, refundableQuantity:1,
      consumptionState:'CONSUMPTION_STATE_YET_TO_BE_CONSUMED',
    }}],
  };
}
async function harness(t, override = () => undefined) {
  const calls = [];
  const server = createFixtureServer({fetchImpl: async (url, opts) => {
    calls.push({url,opts});
    const r = override(url,opts);
    if (r !== undefined) return r;
    if (url === META + 'email') return metadata(RUNTIME_ACCOUNT,true);
    if (url === META + 'token') return metadata({access_token:runtime,expires_in:600,token_type:'Bearer'});
    if (url === IAM) return Response.json({accessToken:scoped});
    if (url === play) return Response.json(purchased());
    throw new Error('unexpected ' + secret);
  }});
  server.listen(0,'127.0.0.1');
  await once(server,'listening');
  t.after(() => new Promise(resolve => {server.close(resolve);server.closeAllConnections();}));
  const base = 'http://127.0.0.1:' + server.address().port;
  const post = (body = JSON.stringify({purchaseToken:secret}), options = {}) =>
    fetch(base + '/verify',{method:'POST',headers:{'Content-Type':'application/json'},body,...options});
  return {base, calls, post};
}
async function safe(response) {
  const text = await response.text();
  for (const value of [secret,runtime,scoped]) assert.ok(!text.includes(value));
  assert.equal(response.headers.get('Cache-Control'),'no-store');
  const body = JSON.parse(text);
  assert.equal(body.grantsRealEntitlement,false);
  assert.equal(body.permitsAcknowledgement,false);
  assert.equal(body.permitsOccasionDownload,false);
  return body;
}
test('private server runtime metadata -> scoped IAM -> actual Play read contract', async t => {
  const h = await harness(t);
  const result = await safe(await h.post());
  assert.equal(result.classification,'API_OBSERVED_PURCHASED_ALREADY_ACKNOWLEDGED');
  assert.equal(result.authentication,'SCOPED_TOKEN_OBTAINED');
  assert.equal(result.iamHttpStatus,200);
  assert.equal(result.playHttpStatus,200);
  assert.deepEqual(h.calls.map(c=>[c.url,c.opts.method]), [
    [META+'email','GET'],[META+'token','GET'],[IAM,'POST'],[play,'GET'],
  ]);
  assert.equal(h.calls[0].opts.headers['Metadata-Flavor'],'Google');
  assert.equal(h.calls[1].opts.headers['Metadata-Flavor'],'Google');
  assert.equal(h.calls[2].opts.headers.Authorization,'Bearer '+runtime);
  assert.deepEqual(JSON.parse(h.calls[2].opts.body),{
    scope:['https://www.googleapis.com/auth/androidpublisher'],lifetime:'600s',
  });
  assert.equal(h.calls[3].opts.headers.Authorization,'Bearer '+scoped);
  assert.ok(h.calls.every(c=>c.opts.redirect==='error' && c.opts.signal instanceof AbortSignal));
});
test('health is credential-free and request data cannot select scope or authority', async t => {
  const h=await harness(t);
  assert.equal((await safe(await fetch(h.base+'/health'))).status,'PRIVATE_FIXTURE_READY');
  for(const body of [
    '{}','[]','null','{"purchaseToken":"x","purchaseToken":"y"}',
    '{"purchaseToken":"x","packageName":"other"}','{"purchaseToken":"x","grantsRealEntitlement":true}',
    '{"purchaseToken":".."}','{"purchaseToken":""}', '{"purchaseToken":"x\\ny"}',
    '{"purchaseToken":123}', 'bad json',
  ]) assert.equal((await h.post(body)).status,400,body);
  for(const suffix of ['/verify?token=x','/acknowledge','/download']) {
    assert.equal((await fetch(h.base+suffix,{method:'POST'})).status,404);
  }
  assert.equal((await h.post(undefined,{headers:{'Content-Type':'text/plain'}})).status,400);
  assert.equal((await h.post(undefined,{headers:{'Content-Type':'application/json',Origin:'https://example.com'}})).status,400);
  assert.equal((await h.post(JSON.stringify({purchaseToken:'x'.repeat(10000)}))).status,400);
  assert.equal(h.calls.length,0);
});
test('wrong or unavailable runtime identity never contacts IAM/Play', async t => {
  const h=await harness(t,url=>url===META+'email'?metadata('other@example.com',true):undefined);
  assert.equal((await safe(await h.post())).classification,'INDETERMINATE_TRANSPORT');
  assert.equal(h.calls.length,1);
});
test('runtime metadata response must be authentic, credential well formed and bounded', async t => {
  let n=0;
  const h=await harness(t,url=>url===META+'token'?
    [Response.json({access_token:runtime}),metadata({access_token:runtime,token_type:'Bearer',expires_in:0}),
      metadata({access_token:'x'.repeat(9000),token_type:'Bearer',expires_in:600})][n++]:undefined);
  for(let i=0;i<3;i++) assert.equal((await safe(await h.post())).classification,'INDETERMINATE_TRANSPORT');
  assert.equal(h.calls.length,6);
});
test('IAM failure prevents Play lookup and never echoes provider details', async t => {
  const h=await harness(t,url=>url===IAM?Response.json({error:runtime}, {status:403}):undefined);
  const result=await safe(await h.post());
  assert.equal(result.authentication,'NOT_OBTAINED');
  assert.equal(result.iamHttpStatus,403);
  assert.equal(result.playHttpStatus,null);
  assert.equal(h.calls.length,3);
});
test('read-only classifications from authoritative responses, including cancellation and refusal',async t=>{
  const values=[purchased('CANCELLED'),purchased('PENDING'),{...purchased(),testPurchaseContext:null},
    {...purchased(),acknowledgementState:'ACKNOWLEDGEMENT_STATE_PENDING'}];
  const h=await harness(t,url=>url===play?Response.json(values.shift()):undefined);
  for(const expected of ['CANCELLED','PENDING','REJECTED_NOT_TEST_CARD','API_OBSERVED_PURCHASED_UNACKNOWLEDGED'])
    assert.equal((await safe(await h.post())).classification,expected);
});

test('private readiness obtains scoped runtime credential without Play request or token in response', async t=>{
  const h=await harness(t);
  const result=await safe(await fetch(h.base+'/ready'));
  assert.equal(result.status,'KEYLESS_SCOPED_RUNTIME_READY');
  assert.deepEqual(h.calls.map(c=>c.url),[META+'email',META+'token',IAM]);
});
test('private readiness fails closed when IAM denies scope',async t=>{
  const h=await harness(t,url=>url===IAM?Response.json({error:runtime},{status:403}):undefined);
  const response=await fetch(h.base+'/ready');
  assert.equal(response.status,503);
  assert.equal((await safe(response)).status,'INDETERMINATE');
  assert.equal(h.calls.length,3);
});
