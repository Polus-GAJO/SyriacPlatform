import test from 'node:test';
import assert from 'node:assert/strict';
import {createHash} from 'node:crypto';
import {createInternalAppIntegrityCheck,internalAppRequestHash} from './internal-app-integrity-check.mjs';
const APP='org.syriacplatform',NOW=1798376000000,SECRET='a'.repeat(64);
const CERT='67d09e9e0fc712590f19ed7a1da629e68f5af3994d5384b8a4ae85c3c3d76fae';
const cap=createHash('sha256').update(SECRET).digest('hex');
const response=v=>new Response(JSON.stringify(v),{status:200});
const valid=(id)=>({tokenPayloadExternal:{
  requestDetails:{requestPackageName:APP,requestHash:internalAppRequestHash(id),timestampMillis:String(NOW)},
  appIntegrity:{packageName:APP,versionCode:'3',appRecognitionVerdict:'PLAY_RECOGNIZED',
    certificateSha256Digest:[Buffer.from(CERT,'hex').toString('base64url')]},
  accountDetails:{appLicensingVerdict:'LICENSED'},
  deviceIntegrity:{deviceRecognitionVerdict:['MEETS_DEVICE_INTEGRITY']}
}});
function setup(extra={}){
  let c, calls=0, time=NOW;
  const route=createInternalAppIntegrityCheck({testerCapabilitySha256:cap,expiresAt:NOW+600000,
    now:()=>time,getAccessToken:async()=>'synthetic.oauth',fetchImpl:async(url,init)=>{
      calls++;assert.equal(url,'https://playintegrity.googleapis.com/v1/'+APP+':decodeIntegrityToken');
      assert.equal(init.redirect,'error');
      assert.deepEqual(JSON.parse(init.body),{integrity_token:'synthetic.integrity'});
      return response(valid(c.id));
    },...extra});
  const request=(path,input,secret=SECRET,method='POST')=>route.handle(new Request('https://unused.invalid'+path,{
    method,headers:{'Authorization':'Bearer '+secret,'Content-Type':'application/json'},
    ...(method==='POST'?{body:JSON.stringify(input)}:{})
  }));
  return {request,calls:()=>calls,advance:ms=>time+=ms,challenge:async()=>{
    const r=await request('/internal-integrity/challenge',{});assert.equal(r.status,200);
    c=await r.json();assert.equal(c.status,'CHALLENGE_READY');return c;
  },verify:()=>request('/internal-integrity/verify',{id:c.id,integrityToken:'synthetic.integrity'})};
}
test('fixed frame interoperates with real app client',()=>{
  assert.equal(internalAppRequestHash('b'.repeat(64)),createHash('sha256').update(
    'SyriacPlatform/Occasions/InternalAppIntegrity/v1\norg.syriacplatform\n3\n'+'b'.repeat(64)).digest('hex'));
});
test('one authorized direct check yields only a non-entitling observation',async()=>{
  const s=setup();await s.challenge();
  const [a,b]=await Promise.all([s.verify(),s.verify()]);
  assert.deepEqual([a.status,b.status].sort(),[200,403]);
  assert.deepEqual(await (a.status===200?a:b).json(),{
    status:'INTERNAL_INTEGRITY_OBSERVED',observedCertificateSha256:[CERT],productionAdmission:false,commerceEnabled:false
  });
  assert.equal(s.calls(),1);
  assert.equal((await s.request('/internal-integrity/challenge',{})).status,403);
});
test('wrong bearer, routes, methods, fields, challenge and expiry never reach Google',async()=>{
  const s=setup();
  for(const p of [
    s.request('/internal-integrity/challenge',{},'b'.repeat(64)),
    s.request('/health',{}),s.request('/internal-integrity/challenge?x=1',{}),
    s.request('/internal-integrity/challenge',{},SECRET,'GET'),
    s.request('/internal-integrity/challenge',{unexpected:true})
  ])assert.equal((await p).status,403);
  const c=await s.challenge();
  assert.equal((await s.request('/internal-integrity/challenge',{})).status,403);
  assert.equal((await s.request('/internal-integrity/verify',{id:'c'.repeat(64),integrityToken:'synthetic.integrity'})).status,403);
  assert.equal((await s.request('/internal-integrity/verify',{id:c.id,integrityToken:'x'.repeat(34001)})).status,403);
  s.advance(120001);assert.equal((await s.verify()).status,403);assert.equal(s.calls(),0);
});
test('mint and decode HTTP 400 are distinguished without body or credentials, no retry',async()=>{
  for(const [extra,stage,httpStatus] of [
    [{getAccessToken:async()=>{throw Error('Provider HTTP 400')}},'TOKEN_MINT',400],
    [{getAccessToken:async()=>{throw Error('secret payload')}},'TOKEN_MINT',null],
    [{fetchImpl:async()=>new Response('secret provider detail',{status:400})},'PLAY_DECODE',400]
  ]){
    const s=setup(extra);await s.challenge();const r=await s.verify();
    assert.equal(r.status,502);assert.deepEqual(await r.json(),{status:'PROVIDER_REFUSED',stage,httpStatus});
    assert.equal((await s.verify()).status,403);
  }
});
test('no test response, wrong cert, missing device, other version or mismatched hash accepted',async()=>{
  for(const change of [
    p=>p.testingDetails={isTestingResponse:true},
    p=>p.appIntegrity.certificateSha256Digest=['a'.repeat(43)],
    p=>p.deviceIntegrity.deviceRecognitionVerdict=[],
    p=>p.appIntegrity.versionCode='2',
    p=>p.requestDetails.requestHash='1'.repeat(64)
  ]){
    let c;const s=setup({fetchImpl:async()=>{const v=valid(c.id);change(v.tokenPayloadExternal);return response(v);}});
    c=await s.challenge();const r=await s.verify();assert.equal(r.status,422);
    assert.deepEqual(await r.json(),{status:'VERDICT_REFUSED'});
    assert.equal((await s.verify()).status,403);
  }
});
test('session configuration requires short lifetime, no implicit authorization',()=>{
  for(const cfg of [{},{testerCapabilitySha256:cap,expiresAt:NOW+900001,now:()=>NOW,getAccessToken:async()=>''},
    {testerCapabilitySha256:cap,expiresAt:NOW,now:()=>NOW,getAccessToken:async()=>''}])
    assert.throws(()=>createInternalAppIntegrityCheck(cfg));
});
