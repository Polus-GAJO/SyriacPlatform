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

test('restore routes disabled by default; separate bounded admission and signed-only reply',async()=>{
  const {handler:off,events}=setup();
  for(const path of ['/v1/restore/challenge','/v1/restore/submit'])
    assert.equal((await off(request(path))).status,404);
  assert.deepEqual(events,[]);
  let allow=true;let result={status:'RESTORE_TEST_ASSOCIATED',secret:'never return'};
  const base={issue:async()=>null,submit:async()=>{throw Error('Wrong gate');}};
  const restore={issue:async b=>{events.push(['issue',b]);return challenge;},
    submit:async b=>{events.push(['submit',b]);return result;}};
  const handler=createCommerceHttpBoundary({authorityHost:host,purchaseGate:base,downloadGate:base,restoreGate:restore,
    admit:async(_,k)=>{events.push(['admit',k]);return allow?()=>events.push(['release']):null;}});
  const issued=await handler(request('/v1/restore/challenge','{"tokenHash":"test"}'));
  assert.deepEqual(await issued.json(),challenge);
  assert.deepEqual(events.splice(0),[['admit','restoreIssue'],['issue',{tokenHash:'test'}],['release']]);
  const large={integrityToken:'\\'.repeat(32768),token:'"'.repeat(4096)};
  const body=JSON.stringify(large);
  assert(body.length>8192&&body.length<81920);
  const r=await handler(request('/v1/restore/submit',body));
  assert.deepEqual(await r.json(),{status:'NO_DECISION',signedDecision:null});
  assert.deepEqual(events.splice(0),[['admit','restoreSubmit'],['submit',large],['release']]);
  const signedDecision={keyId:'authority',payload:'ab',signature:'ef'.repeat(8)};
  result={status:'CONFIRMED_OWNED',signedDecision,token:'redacted'};
  assert.deepEqual(await (await handler(request('/v1/restore/submit'))).json(),{status:'SIGNED_DECISION',signedDecision});
  events.splice(0);
  for(const [path,body] of [['/v1/restore/submit',JSON.stringify({x:'a'.repeat(81920)})],
    ['/v1/restore/submit','{"token":1,"\\u0074oken":2}'],['/v1/restore/challenge',JSON.stringify(large)],
    ['/v1/purchase/reconcile',JSON.stringify(large)],['/v1/download/grant',JSON.stringify(large)]])
    assert.equal((await handler(request(path,body))).status,400);
  assert(!events.some(e=>['issue','submit'].includes(e[0])));
  events.splice(0);allow=false;
  assert.equal((await handler(request('/v1/restore/submit',body))).status,429);
  assert.deepEqual(events,[['admit','restoreSubmit']]);
});

test('installation admission routes off by default; exact admission response has no entitlement',async()=>{
  const {handler:off,events}=setup();
  for(const path of ['/v1/installation/challenge','/v1/installation/admit'])
    assert.equal((await off(request(path))).status,404);
  assert.deepEqual(events,[]);
  let allowed=true,result={status:'INSTALLATION_ADMITTED',expiresAt:1900};
  const base={issue:async()=>null,submit:async()=>{throw Error('Wrong gate');}};
  const installationGate={issue:async b=>{events.push(['issue',b]);return challenge;},
    submit:async b=>{events.push(['submit',b]);return result;}};
  const handler=createCommerceHttpBoundary({authorityHost:host,purchaseGate:base,downloadGate:base,installationGate,
    admit:async(_,k)=>{events.push(['admit',k]);return allowed?()=>events.push(['release']):null;}});
  assert.deepEqual(await (await handler(request('/v1/installation/challenge'))).json(),challenge);
  assert.deepEqual(events.splice(0),[['admit','installationIssue'],['issue',{}],['release']]);
  const large={integrityToken:'a'.repeat(32768)};
  assert.deepEqual(await (await handler(request('/v1/installation/admit',JSON.stringify(large)))).json(),result);
  assert.deepEqual(events.splice(0),[['admit','installationSubmit'],['submit',large],['release']]);
  result={...result,signedDecision:null};
  assert.equal((await handler(request('/v1/installation/admit'))).status,403);
  events.splice(0);
  for(const [path,body] of [['/v1/installation/admit',JSON.stringify({x:'a'.repeat(81920)})],
    ['/v1/installation/challenge',JSON.stringify(large)],['/v1/installation/admit','{"x":1,"x":2}']])
    assert.equal((await handler(request(path,body))).status,400);
  allowed=false;
  assert.equal((await handler(request('/v1/installation/admit'))).status,429);
  assert(!events.some(e=>e[0]==='issue'||e[0]==='submit'));
});
