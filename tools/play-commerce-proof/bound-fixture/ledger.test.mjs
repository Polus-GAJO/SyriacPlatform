import test from 'node:test';
import assert from 'node:assert/strict';
import {DatabaseSync} from 'node:sqlite';
import {generateKeyPairSync,sign} from 'node:crypto';
import {once} from 'node:events';
import {applyBoundCommand,createBoundLedgerWorker} from './ledger-worker.mjs';
import {canonicalCommand,audience,ENDPOINT,SUBJECT,DB_ID} from './ledger-wire.mjs';
import {installation,signatureBytes,sha256} from './protocol.mjs';
import {createBoundFixtureServer} from './service.mjs';
import {RUNTIME_EMAIL} from '../runtime-d1-fixture/wire.mjs';

const start=1798000000000, fp='a'.repeat(64), nonce='b'.repeat(64), source='c'.repeat(64);
const api=(op,fields={})=>({version:1,op,fingerprint:fp,nonce,source:'',state:'',at:start,...fields});
const obs=(state,fields={})=>api('OBSERVE',{source,state,...fields});
function harness(t){
  const sql=new DatabaseSync(':memory:');
  sql.exec("CREATE TABLE runtime_d1_fixture_observation(state TEXT); INSERT INTO runtime_d1_fixture_observation VALUES('ACKNOWLEDGED_TEST')");
  let failure=false,writes=0;
  const db={prepare:s=>({bind:(...p)=>({s,p})}),batch:async stmts=>{
    writes++;sql.exec('BEGIN IMMEDIATE');
    try{const out=stmts.map(({s,p},i)=>{if(failure&&i===4)throw Error('injected');
      const results=sql.prepare(s).all(...p);return {success:true,results,meta:{changes:sql.prepare('SELECT changes() AS n').get().n}};});
      sql.exec('COMMIT');return out;
    }catch(e){sql.exec('ROLLBACK');throw e;}
  }};
  t.after(()=>sql.close());
  return {sql,db,writes:()=>writes,fail:()=>{failure=true},call:(c,now=start)=>applyBoundCommand(db,c,now)};
}
test('one installation, single-use challenge and fresh matched source observation',async t=>{
  const h=harness(t);
  assert.equal((await h.call(api('ISSUE'))).status,'CHALLENGE_ISSUED');
  assert.equal((await h.call(api('ISSUE',{fingerprint:'d'.repeat(64)}))).status,'CHALLENGE_REFUSED');
  assert.equal((await h.call(api('CONSUME',{nonce:'d'.repeat(64)}))).status,'CHALLENGE_REFUSED');
  assert.equal((await h.call(api('CONSUME'))).status,'CHALLENGE_CONSUMED');
  assert.equal((await h.call(api('CONSUME'))).status,'CHALLENGE_REFUSED');
  assert.equal((await h.call(api('ISSUE',{nonce:'d'.repeat(64),at:start+1}),start+1)).status,'CHALLENGE_REFUSED');
  assert.equal((await h.call(obs('PURCHASED_UNACKNOWLEDGED'))).status,'BOUND_TEST_OBSERVATION_RECORDED');
  assert.equal((await h.call(obs('PURCHASED_UNACKNOWLEDGED'))).evidenceCount,1);
  const n='d'.repeat(64);
  await h.call(api('ISSUE',{nonce:n,at:start+1}),start+1);
  assert.equal((await h.call(api('ISSUE'),start+1)).status,'CHALLENGE_REFUSED');
  await h.call(api('CONSUME',{nonce:n}),start+1);
  assert.equal((await h.call(obs('PURCHASED_ACKNOWLEDGED',{nonce:n,at:start+1}),start+1)).observedState,'PURCHASED_ACKNOWLEDGED');
  assert.equal(h.sql.prepare('SELECT evidence_count FROM bound_fixture_observation').get().evidence_count,2);
  assert.equal(h.sql.prepare('SELECT state FROM runtime_d1_fixture_observation').get().state,'ACKNOWLEDGED_TEST');
});
test('acknowledged without prior binding, pending, timeout and different source refused; cancellation terminal',async t=>{
  const h=harness(t);
  let index=0;
  async function trial(state,extra={}){
    const n=(++index).toString(16).padStart(64,'0'),at=start+index;
    assert.equal((await h.call(api('ISSUE',{nonce:n,at}),at)).status,'CHALLENGE_ISSUED');
    assert.equal((await h.call(api('CONSUME',{nonce:n,at}),at)).status,'CHALLENGE_CONSUMED');
    return h.call(obs(state,{nonce:n,at,...extra}),at);
  }
  assert.equal((await trial('PURCHASED_ACKNOWLEDGED')).status,'OBSERVATION_REFUSED');
  assert.equal((await trial('PENDING')).status,'PENDING');
  assert.equal(h.sql.prepare('SELECT count(*) AS n FROM bound_fixture_observation').get().n,0);
  assert.equal((await trial('PURCHASED_UNACKNOWLEDGED')).status,'BOUND_TEST_OBSERVATION_RECORDED');
  assert.equal((await trial('PURCHASED_ACKNOWLEDGED',{source:'e'.repeat(64)})).status,'OBSERVATION_REFUSED');
  assert.equal((await trial('CANCELLED')).observedState,'CANCELLED');
  assert.equal((await trial('PURCHASED_UNACKNOWLEDGED')).status,'OBSERVATION_REFUSED');
  const n='f'.repeat(64);await h.call(api('ISSUE',{nonce:n,at:start+100}),start+100);
  assert.equal((await h.call(api('CONSUME',{nonce:n}),start+300101)).status,'CHALLENGE_REFUSED');
});
test('atomic failure does not leave a half-written binding',async t=>{
  const h=harness(t);h.fail();
  await assert.rejects(h.call(api('ISSUE')));
  assert.equal(h.sql.prepare("SELECT count(*) AS n FROM sqlite_master WHERE name='bound_fixture_installation'").get().n,0);
});
const {privateKey,publicKey}=generateKeyPairSync('rsa',{modulusLength:2048});
const jwk={...publicKey.export({format:'jwk'}),kid:'test',alg:'RS256',use:'sig'};
const enc=v=>Buffer.from(JSON.stringify(v)).toString('base64url');
function jwt(aud,now,claims={}){
  const data=enc({alg:'RS256',kid:'test',typ:'JWT'})+'.'+enc({iss:'https://accounts.google.com',aud,sub:SUBJECT,azp:SUBJECT,
    email:RUNTIME_EMAIL,email_verified:true,iat:Math.floor(now/1000),exp:Math.floor(now/1000)+3600,...claims});
  return data+'.'+sign('sha256',Buffer.from(data),privateKey).toString('base64url');
}
test('new Worker requires pinned runtime JWT bound to exact command bytes before any D1 write',async t=>{
  const h=harness(t);
  const worker=createBoundLedgerWorker({now:()=>start,fetchImpl:async()=>Response.json({keys:[jwk]})});
  const env={RUNTIME_SUBJECT:SUBJECT,TARGET_DB:DB_ID,BOUND_DB:h.db};
  const raw=canonicalCommand(api('ISSUE')),aud=await audience(raw);
  const post=(body,token)=>worker.fetch(new Request(ENDPOINT,{method:'POST',body,headers:{'Content-Type':'application/json',...(token?{Authorization:'Bearer '+token}:{})}}),env);
  assert.equal((await post(raw)).status,401);
  assert.equal((await post(raw,jwt(aud,start,{sub:'9999'}))).status,401);
  assert.equal((await post(canonicalCommand(api('ISSUE',{nonce:'e'.repeat(64)})),jwt(aud,start))).status,401);
  assert.equal(h.writes(),0);
  assert.equal((await (await post(raw,jwt(aud,start))).json()).status,'CHALLENGE_ISSUED');
});

test('HTTP paired device proof -> keyless runtime -> authoritative matched provider -> D1 (no acknowledgement or rights)',async t=>{
  const h=harness(t), now=Date.now(), pair='9'.repeat(64);
  const worker=createBoundLedgerWorker({now:()=>now,fetchImpl:async()=>Response.json({keys:[jwk]})});
  const env={RUNTIME_SUBJECT:SUBJECT,TARGET_DB:DB_ID,BOUND_DB:h.db};
  const key=generateKeyPairSync('ec',{namedCurve:'prime256v1'}),spki=key.publicKey.export({format:'der',type:'spki'}).toString('hex');
  const p=installation(spki),token='synthetic-device-purchase';let playReads=0;
  const s=createBoundFixtureServer({pairingHash:sha256(pair),pairingExpires:now+3600000,now:()=>now,fetchImpl:async(url,opts)=>{
    if(url.includes('/default/email'))return new Response(RUNTIME_EMAIL,{headers:{'Metadata-Flavor':'Google'}});
    if(url.includes('/default/token'))return new Response(JSON.stringify({access_token:'runtime-access',expires_in:600,token_type:'Bearer'}),{headers:{'Metadata-Flavor':'Google'}});
    if(url.endsWith(':generateAccessToken'))return Response.json({accessToken:'scoped'});
    if(url.includes('/productsv2/tokens/')){
      playReads++;assert.equal(opts.method,'GET');
      return Response.json({testPurchaseContext:{fopType:'TEST'},obfuscatedExternalAccountId:p.correlation,
        purchaseStateContext:{purchaseState:'PURCHASED'},purchaseCompletionTime:'2026-12-23T00:00:00Z',
        acknowledgementState:'ACKNOWLEDGEMENT_STATE_PENDING',
        productLineItem:[{productId:'fixture_bound_occasion_370',productOfferDetails:{purchaseOptionId:'fixture-bound-buy',quantity:1,
          refundableQuantity:1,consumptionState:'CONSUMPTION_STATE_YET_TO_BE_CONSUMED'}}]});}
    if(url.includes('/default/identity?'))return new Response(jwt(new URL(url).searchParams.get('audience'),now),{headers:{'Metadata-Flavor':'Google'}});
    if(url===ENDPOINT){assert.ok(!opts.body.includes(token));assert.ok(!opts.body.includes(pair));return worker.fetch(new Request(url,opts),env);}
    throw Error('unexpected');
  }});
  s.listen(0,'127.0.0.1');await once(s,'listening');t.after(()=>new Promise(resolve=>{s.close(resolve);s.closeAllConnections();}));
  const root='http://127.0.0.1:'+s.address().port;
  const post=async(path,body)=>{const r=await fetch(root+path,{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(body)});return {http:r.status,...await r.json()};};
  assert.equal((await post('/challenge',{pairingCode:'8'.repeat(64),spki})).http,401);assert.equal(h.writes(),0);
  const chal=await post('/challenge',{pairingCode:pair,spki});assert.equal(chal.correlation,p.correlation);
  const request={pairingCode:pair,spki,operation:'CLAIM',nonce:chal.nonce,token,signature:sign('sha256',
    signatureBytes({operation:'CLAIM',nonce:chal.nonce,fingerprint:p.fingerprint,token}),key.privateKey).toString('hex')};
  assert.equal((await post('/verify',{...request,token:'altered'})).status,'INVALID_INSTALLATION_PROOF');assert.equal(playReads,0);
  const verified=await post('/verify',request);assert.equal(verified.status,'BOUND_TEST_OBSERVATION_RECORDED');
  assert.equal(verified.observedState,'PURCHASED_UNACKNOWLEDGED');assert.equal(verified.grantsRealEntitlement,false);
  assert.equal(verified.permitsAcknowledgement,false);assert.equal(verified.permitsOccasionDownload,false);
  assert.equal((await post('/verify',request)).status,'CHALLENGE_REFUSED');assert.equal(playReads,1);
});

test('full paired fixture: durable receipt before Play write, signed bound grant, single private object download, terminal cancellation',async t=>{
  const {createTestAuthority,licenseBytes,downloadBytes}=await import('./license.mjs');
  const {CONTENT,CONTENT_BYTES,OBJECT}=await import('./artifact.mjs');
  const {sourceOf}=await import('./protocol.mjs');
  const {verify}=await import('node:crypto');
  const h=harness(t);let now=Date.now(),state='PURCHASED_UNACKNOWLEDGED',acks=0;
  const pair='9'.repeat(64),token='full-synthetic-test-token';
  const key=generateKeyPairSync('ec',{namedCurve:'prime256v1'}),spki=key.publicKey.export({format:'der',type:'spki'}).toString('hex');
  const p=installation(spki),auth=generateKeyPairSync('ec',{namedCurve:'prime256v1'});
  const authSpki=auth.publicKey.export({format:'der',type:'spki'}).toString('hex');
  const authority=createTestAuthority(auth.privateKey.export({format:'pem',type:'pkcs8'}),authSpki);
  const worker=createBoundLedgerWorker({now:()=>now,fetchImpl:async()=>Response.json({keys:[jwk]})});
  const env={RUNTIME_SUBJECT:SUBJECT,TARGET_DB:DB_ID,BOUND_DB:h.db,BOUND_R2:{get:async object=>{
    assert.equal(object,OBJECT);return {size:CONTENT_BYTES,text:async()=>CONTENT};
  }}};
  const s=createBoundFixtureServer({pairingHash:sha256(pair),pairingExpires:now+3600000,now:()=>now,
    authority,ackEnabled:true,
    provider:{read:async(t,c)=>{assert.equal(t,token);assert.equal(c,p.correlation);return {http:200,state};},
      acknowledge:async t=>{assert.equal(t,token);const receipt=h.sql.prepare('SELECT * FROM bound_fixture_receipt').get();
        assert.equal(receipt.state,'PURCHASED_UNACKNOWLEDGED');assert.equal(receipt.outbox,'ATTEMPTED');
        assert.equal(receipt.attempts,1);assert.equal(receipt.source,sourceOf(token));acks++;
        state='PURCHASED_ACKNOWLEDGED';return 204;}},
    fetchImpl:async(url,opts)=>{
      if(url.includes('/default/identity?'))return new Response(jwt(new URL(url).searchParams.get('audience'),now),{headers:{'Metadata-Flavor':'Google'}});
      if(url===ENDPOINT){assert.ok(!opts.body.includes(token));assert.ok(!opts.body.includes(pair));return worker.fetch(new Request(url,opts),env);}
      throw Error('unexpected');
    }});
  s.listen(0,'127.0.0.1');await once(s,'listening');t.after(()=>new Promise(resolve=>{s.close(resolve);s.closeAllConnections();}));
  const root='http://127.0.0.1:'+s.address().port;
  const post=async(path,body)=>{const r=await fetch(root+path,{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(body)});return {http:r.status,...await r.json()};};
  const challenge=async()=>{now+=10;const v=await post('/challenge',{pairingCode:pair,spki});assert.equal(v.status,'CHALLENGE_ISSUED');assert.equal(v.checkoutReady,true);return v.nonce;};
  const req=(nonce,operation='CLAIM')=>({pairingCode:pair,spki,operation,nonce,token,signature:sign('sha256',
    signatureBytes({operation,nonce,fingerprint:p.fingerprint,token}),key.privateKey).toString('hex')});
  state='PENDING';let nonce=await challenge();
  assert.equal((await post('/verify',req(nonce))).status,'TEST_PAYMENT_PENDING');assert.equal(acks,0);
  state='PURCHASED_UNACKNOWLEDGED';nonce=await challenge();
  const right=await post('/verify',req(nonce));
  assert.equal(right.status,'BOUND_TEST_RIGHT_READY');assert.equal(right.acknowledgementConfirmed,true);assert.equal(acks,1);
  const grant=right.license.split('\n').at(-1);
  assert.equal(right.license,licenseBytes({fingerprint:p.fingerprint,nonce,grant,sequence:1,state:'OWNED_TEST'}).toString('ascii'));
  assert.ok(verify('sha256',Buffer.from(right.license),auth.publicKey,Buffer.from(right.signature,'hex')));
  assert.equal(right.grantsRealEntitlement,false);assert.equal(right.permitsOccasionDownload,false);
  const download={pairingCode:pair,spki,grant,signature:sign('sha256',downloadBytes({fingerprint:p.fingerprint,grant}),key.privateKey).toString('hex')};
  assert.equal((await post('/download',{...download,grant:'8'.repeat(64)})).status,'INVALID_INSTALLATION_PROOF');
  assert.equal((await post('/download',download)).content,CONTENT);
  assert.equal((await post('/download',download)).status,'DOWNLOAD_REFUSED');
  nonce=await challenge();const restored=await post('/verify',req(nonce,'RECHECK'));assert.equal(restored.status,'BOUND_TEST_RIGHT_READY');assert.equal(acks,1);
  state='CANCELLED';nonce=await challenge();const denied=await post('/verify',req(nonce,'RECHECK'));
  assert.equal(denied.status,'TEST_PURCHASE_CANCELLED');
  assert.equal(denied.license,licenseBytes({fingerprint:p.fingerprint,nonce,grant:'0'.repeat(64),sequence:2,state:'DENIED_TEST'}).toString('ascii'));
  assert.ok(verify('sha256',Buffer.from(denied.license),auth.publicKey,Buffer.from(denied.signature,'hex')));
  state='PURCHASED_ACKNOWLEDGED';nonce=await challenge();assert.equal((await post('/verify',req(nonce,'RECHECK'))).status,'FULFILLMENT_REFUSED');assert.equal(acks,1);
  assert.equal(h.sql.prepare('SELECT state FROM runtime_d1_fixture_observation').get().state,'ACKNOWLEDGED_TEST');
});
