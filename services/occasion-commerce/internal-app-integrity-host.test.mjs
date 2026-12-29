import test from 'node:test';
import assert from 'node:assert/strict';
import {createHash} from 'node:crypto';
import {once} from 'node:events';
import {createInternalIntegrityIngress,createInternalIntegrityServer,scopedRuntimeAccessToken,PROJECT,ACCOUNT} from './internal-app-integrity-host.mjs';
import {internalAppRequestHash} from './internal-app-integrity-check.mjs';
const NOW=1798376000000, SECRET='a'.repeat(64), SHA=createHash('sha256').update(SECRET).digest('hex');
const CERT='67d09e9e0fc712590f19ed7a1da629e68f5af3994d5384b8a4ae85c3c3d76fae';
const token='synthetic.token.for.testing';
function fakeMetadata({project=PROJECT,account=ACCOUNT,status=200,flavor='Google',tokenType='Bearer'}={}){
  const paths=[];
  const fetchImpl=async(url,init)=>{
    assert.equal(init.redirect,'error');assert.equal(init.headers['Metadata-Flavor'],'Google');
    const p=new URL(url);assert.equal(p.hostname,'metadata.google.internal');
    paths.push(p.pathname+p.search);
    const value=p.pathname.endsWith('numeric-project-id')?project:p.pathname.endsWith('/email')?account:
      JSON.stringify({access_token:token,token_type:tokenType,expires_in:600});
    if(p.pathname.endsWith('/token'))assert.equal(p.searchParams.get('scopes'),'https://www.googleapis.com/auth/playintegrity');
    return new Response(value,{status,headers:{'Metadata-Flavor':flavor}});
  };
  return {paths,fetchImpl};
}
test('metadata verifies project and attached account before scoped token, no IAM endpoint',async()=>{
  const m=fakeMetadata();assert.equal(await scopedRuntimeAccessToken(m.fetchImpl),token);
  assert.equal(m.paths.length,3);assert.match(m.paths[2],/\/default\/token\?scopes=/);
  for(const opts of [{project:'1'},{account:'other'},{status:403},{flavor:'unexpected'},{tokenType:'Other'}]){
    const f=fakeMetadata(opts);
    await assert.rejects(scopedRuntimeAccessToken(f.fetchImpl));
    if(!opts.tokenType)assert.ok(f.paths.length<3);
  }
});
function cfg(extra={}){return {operatorSha256:SHA,operatorExpiresAt:NOW+600000,now:()=>NOW,...extra};}
const request=(ingress,path,secret,body={})=>ingress.handle(new Request('https://example.invalid/internal-integrity/'+path,{method:'POST',headers:{'Authorization':'Bearer '+secret,'Content-Type':'application/json'},body:JSON.stringify(body)}));
test('explicit session issuance, wrong bearer denied, restart cannot accept old capability',async()=>{
  let mint=0,decode=0,challenge;
  const options=cfg({getAccessToken:async()=>{mint++;return token;},fetchImpl:async()=>{
    decode++;return Response.json({tokenPayloadExternal:{
      requestDetails:{requestPackageName:'org.syriacplatform',requestHash:internalAppRequestHash(challenge.id),timestampMillis:String(NOW)},
      appIntegrity:{packageName:'org.syriacplatform',versionCode:'3',appRecognitionVerdict:'PLAY_RECOGNIZED',certificateSha256Digest:[Buffer.from(CERT,'hex').toString('base64url')]},
      accountDetails:{appLicensingVerdict:'LICENSED'},deviceIntegrity:{deviceRecognitionVerdict:['MEETS_DEVICE_INTEGRITY']}
    }});
  }});
  const a=createInternalIntegrityIngress(options);
  assert.equal((await request(a,'session','b'.repeat(64))).status,403);
  assert.equal((await request(a,'challenge',SECRET)).status,403);
  assert.equal((await request(a,'session',SECRET,{x:1})).status,403);
  const rs=await Promise.all([request(a,'session',SECRET),request(a,'session',SECRET)]);
  assert.deepEqual(rs.map(r=>r.status).sort(),[200,403]);
  const {capability,expiresAt}=await rs.find(r=>r.status===200).json();
  assert.match(capability,/^[a-f0-9]{64}$/);assert.equal(expiresAt,NOW+600000);
  assert.notEqual(capability,SECRET);
  const b=createInternalIntegrityIngress(options);
  assert.equal((await request(b,'challenge',capability)).status,403);
  const replacement=await (await request(b,'session',SECRET)).json();
  assert.notEqual(replacement.capability,capability);
  assert.equal((await request(b,'challenge',capability)).status,403);
  assert.equal(mint,0);assert.equal(decode,0);
  const cr=await request(a,'challenge',capability);assert.equal(cr.status,200);challenge=await cr.json();
  const verify={id:challenge.id,integrityToken:'synthetic.integrity'};
  assert.equal((await request(a,'verify',SECRET,verify)).status,403);
  const results=await Promise.all([request(a,'verify',capability,verify),request(a,'verify',capability,verify)]);
  assert.deepEqual(results.map(r=>r.status).sort(),[200,403]);
  assert.deepEqual(await results.find(r=>r.status===200).json(),{status:'INTERNAL_INTEGRITY_OBSERVED',observedCertificateSha256:[CERT],productionAdmission:false,commerceEnabled:false});
  assert.equal(mint,1);assert.equal(decode,1);
});
test('absolute lease refused or expires without mint',async()=>{
  let now=NOW,mint=0;
  assert.throws(()=>createInternalIntegrityIngress(cfg({operatorExpiresAt:NOW+43200001})));
  const a=createInternalIntegrityIngress(cfg({now:()=>now,getAccessToken:async()=>{mint++;return token;}}));
  const {capability}=await (await request(a,'session',SECRET)).json();
  now=NOW+600000;
  assert.equal((await request(a,'challenge',capability)).status,403);
  assert.equal((await request(a,'session',SECRET)).status,403);assert.equal(mint,0);
});
test('actual loopback HTTP adapter denies anonymous, wrong paths and methods; explicit issuance only',async t=>{
  let mint=0;
  const ingress=createInternalIntegrityIngress(cfg({getAccessToken:async()=>{mint++;return token;}}));
  const server=createInternalIntegrityServer(ingress);
  server.listen(0,'127.0.0.1');await once(server,'listening');
  t.after(()=>{server.closeAllConnections();server.close();});
  const base='http://127.0.0.1:'+server.address().port;
  const headers={'Authorization':'Bearer '+SECRET,'Content-Type':'application/json'};
  for(const [path,init] of [['/internal-integrity/session',{method:'POST',headers:{'Content-Type':'application/json'},body:'{}'}],['/health',{method:'POST',headers,body:'{}'}],['/internal-integrity/session',{headers}],['/internal-integrity/session?x=1',{method:'POST',headers,body:'{}'}],['/internal-integrity/session',{method:'POST',headers,body:'x'.repeat(34001)}]]){
    const r=await fetch(base+path,init);assert.equal(r.status,403);assert.equal(r.headers.get('cache-control'),'no-store');assert.deepEqual(await r.json(),{status:'INTERNAL_CHECK_REFUSED'});
  }
  const r=await fetch(base+'/internal-integrity/session',{method:'POST',headers,body:'{}'});
  assert.equal(r.status,200);assert.match((await r.json()).capability,/^[a-f0-9]{64}$/);
  assert.equal(mint,0);
});
