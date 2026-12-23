import test from 'node:test';
import assert from 'node:assert/strict';
import {createCommerceHttpBoundary} from './http-boundary.mjs';

const host='commerce.example.test',challenge={challenge:'a'.repeat(64),expiresAt:1200};
function setup(){
  const events=[];let allowed=true;
  const gate=(name)=>({async issue(body){events.push([name,'issue',body]);return challenge;},
    async submit(body){events.push([name,'submit',body]);return name==='purchase'?
      {status:'CONFIRMED_OWNED',signedDecision:{keyId:'test-key',payload:'ab',signature:'aa'.repeat(8)}}:
      {status:'DOWNLOAD_GRANTED',grant:{schemaVersion:1,target:{},installationKeyFingerprint:'sha256:'+'a'.repeat(64),
        requestNonce:'b'.repeat(64),url:'https://example.test/mock',expiresAt:'2026-12-23T12:02:00.000Z',expiresInSeconds:120}};}});
  const handler=createCommerceHttpBoundary({authorityHost:host,purchaseGate:gate('purchase'),downloadGate:gate('download'),
    admit:async(_,kind)=>{events.push(['admit',kind]);return allowed?()=>events.push(['release']):null;}});
  return {handler,events,block:()=>{allowed=false;}};
}
const request=(path,body='{}',opts={})=>new Request('https://'+host+path,{method:'POST',headers:{'Content-Type':'application/json'},
  body,...opts});
test('exact HTTPS routes, bounded no-store replies, neutral signed response and admission lifetime',async()=>{
  const {handler,events}=setup();
  for(const [path,name,op] of [['/v1/purchase/challenge','purchase','issue'],['/v1/purchase/reconcile','purchase','submit'],
    ['/v1/download/challenge','download','issue'],['/v1/download/grant','download','submit']]){
    const r=await handler(request(path,'{"requestNonce":"test"}'));
    assert.equal(r.status,200);assert.match(r.headers.get('cache-control'),/no-store/);
    const b=await r.json();
    if(op==='issue')assert.deepEqual(b,challenge);
    else if(name==='purchase')assert.equal(b.status,'SIGNED_DECISION');
    else assert.equal(b.status,'DOWNLOAD_GRANTED');
    assert.deepEqual(events.splice(0),[['admit',name+(op==='issue'?'Issue':'Submit')],[name,op,{requestNonce:'test'}],['release']]);
  }
});
test('wrong route, TLS, method, content type, rate limit, malformed/duplicate and oversized body fail before gate',async()=>{
  const {handler,events,block}=setup();
  for(const [req,status] of [
    [request('/v1/purchase/challenge?x=1'),404],
    [request('/v1/download/grant/'),404],
    [new Request('http://'+host+'/v1/purchase/challenge',{method:'POST',body:'{}'}),404],
    [new Request('https://elsewhere.test/v1/download/grant',{method:'POST',body:'{}'}),404],
    [request('/v1/purchase/challenge',undefined,{method:'GET',body:undefined}),405],
    [request('/v1/purchase/challenge','{}',{headers:{'Content-Type':'text/plain'}}),415],
    [request('/v1/purchase/challenge','{"a":1,"\\u0061":2}'),400],
    [request('/v1/purchase/challenge','{"a":'),400],
    [request('/v1/purchase/challenge','{"x":"'+'a'.repeat(8192)+'"}'),400],
    [request('/v1/purchase/challenge','{}',{headers:{'Content-Type':'application/json','Content-Length':'3'}}),400]
  ])assert.equal((await handler(req)).status,status);
  assert(!events.some(e=>e[0]==='purchase'||e[0]==='download'));
  block();assert.equal((await handler(request('/v1/download/grant'))).status,429);
  assert(!events.some(e=>e[0]==='purchase'||e[0]==='download'));
});
test('provider exceptions and unsigned/malformed signed result never emit secrets or inferred denial',async()=>{
  const gate={issue:async()=>null,submit:async()=>({status:'SECRET_PROVIDER_ERROR',signedDecision:{keyId:'a',payload:'secret',signature:'bad'}})};
  const handler=createCommerceHttpBoundary({authorityHost:host,purchaseGate:gate,downloadGate:{...gate,submit:async()=>{throw Error('secret token');}},admit:async()=>()=>{}});
  assert.deepEqual(await (await handler(request('/v1/purchase/reconcile'))).json(),{status:'NO_DECISION',signedDecision:null});
  const err=await handler(request('/v1/download/grant'));assert.equal(err.status,503);
  assert.deepEqual(await err.json(),{status:'REQUEST_REFUSED'});
});
