import test from 'node:test';
import assert from 'node:assert/strict';
import {DatabaseSync} from 'node:sqlite';
import {createHash,generateKeyPairSync,sign,verify} from 'node:crypto';
import {once} from 'node:events';
import {request as httpRequest} from 'node:http';
import {SQL} from '../../../services/occasion-commerce/commerce-sql.mjs';
import {sandboxApp,sandboxBinding} from '../../../services/occasion-commerce/sandbox-authority.mjs';
import {checkoutCorrelation} from '../../../services/occasion-commerce/scope.mjs';
import {installationRequestInput} from '../../../services/occasion-commerce/installation-request.mjs';
import {downloadRequestInput} from '../../../services/occasion-commerce/paid-download.mjs';
import {prepareNetworkLibraryFixture} from '../prepare-network-library-fixture.mjs';
import {verifyNetworkArchive,packageContentVersion} from './archive-traceability.mjs';
import {RUNTIME_EMAIL} from '../runtime-d1-fixture/wire.mjs';
import {WORKER_URL,CORRECTED_WORKER_URL,ORIGINAL_DB,workerUrl,HOST,RUNTIME_SUBJECT,IDENTITY_SQL,identityInsert,canonicalBatch,audience} from './d1-wire.mjs';
import {createNetworkD1Client} from './d1-client.mjs';
import {createNetworkD1Worker} from './d1-worker.mjs';
import {initializeNetworkFixture,createFixtureAdmission,createNetworkHttpServer,restrictPlayFetch} from './server.mjs';

const targetDb='00000000-0000-0000-0000-000000000009',stamp=1798280000000;
const hex=v=>createHash('sha256').update(v).digest('hex'),ec=()=>generateKeyPairSync('ec',{namedCurve:'prime256v1'});
const spki=k=>k.publicKey.export({format:'der',type:'spki'}).toString('hex');
const {privateKey,publicKey}=generateKeyPairSync('rsa',{modulusLength:2048});
const kid='fixture-rsa',jwk={...publicKey.export({format:'jwk'}),kid,alg:'RS256',use:'sig'};
const enc=x=>Buffer.from(JSON.stringify(x)).toString('base64url');
function jwt(aud,extra={}){
  const iat=Math.floor(stamp/1000);
  const b=enc({alg:'RS256',typ:'JWT',kid})+'.'+enc({iss:'https://accounts.google.com',aud,sub:RUNTIME_SUBJECT,
    azp:RUNTIME_SUBJECT,email:RUNTIME_EMAIL,email_verified:true,iat,exp:iat+3600,...extra});
  return b+'.'+sign('sha256',Buffer.from(b),privateKey).toString('base64url');
}
function harness(t,generation=1){
  const endpoint=workerUrl(generation);
  const sql=new DatabaseSync(':memory:');
  sql.exec(IDENTITY_SQL.join(';')+';'+identityInsert(targetDb,RUNTIME_SUBJECT)+';');
  let batches=0,fail=false;
  const db={prepare:s=>({bind:(...p)=>({s,p})}),batch:async statements=>{
    batches++;sql.exec('BEGIN IMMEDIATE');
    try{
      const rows=statements.map(({s,p},i)=>{
        if(fail&&i===statements.length-1)throw Error('injected');
        const st=sql.prepare(s);
        if(st.columns().length)return {success:true,results:st.all(...p),meta:{changes:0}};
        const v=st.run(...p);return {success:true,results:[],meta:{changes:Number(v.changes)}};
      });
      sql.exec('COMMIT');return rows;
    }catch(e){sql.exec('ROLLBACK');throw e;}
  }};
  const worker=createNetworkD1Worker({now:()=>stamp,fetchImpl:async url=>{
    assert.equal(url,'https://www.googleapis.com/oauth2/v3/certs');return Response.json({keys:[jwk]});
  }});
  const env={NETWORK_DB:db,TARGET_DB:targetDb,RUNTIME_SUBJECT,...(generation===2?{NETWORK_FIXTURE_GENERATION:"2"}:{})};
  const post=async(raw,auth)=>worker.fetch(new Request(endpoint,{method:'POST',headers:{'Content-Type':'application/json',...(auth?{Authorization:'Bearer '+auth}:{})},body:raw}),env);
  let last;
  const calls=[];
  const fetchImpl=async(url,opts)=>{
    if(url.endsWith('/default/email'))return new Response(RUNTIME_EMAIL,{headers:{'Metadata-Flavor':'Google'}});
    if(url.includes('/default/identity?audience='))return new Response(jwt(new URL(url).searchParams.get('audience')),{headers:{'Metadata-Flavor':'Google'}});
    if(url.endsWith('/default/token'))return Response.json({access_token:'mock-runtime-access',token_type:'Bearer',expires_in:3600},{headers:{'Metadata-Flavor':'Google'}});
    if(url===endpoint){last={raw:opts.body,auth:opts.headers.Authorization.slice(7)};return post(last.raw,last.auth);}
    calls.push({url,opts});return null;
  };
  const client=createNetworkD1Client({targetDb,generation,fetchImpl,now:()=>stamp});
  t.after(()=>sql.close());
  return {sql,post,client,env,calls,fetchImpl,last:()=>last,batches:()=>batches,fail:v=>fail=v};
}
const raw=(overrides={})=>canonicalBatch({version:1,targetDb,nonce:'a'.repeat(64),at:stamp,
  statements:[{id:'pinSchema',values:[]},{id:'pinInsert',values:['b'.repeat(64)]},{id:'pinRead',values:[]}],...overrides});

test('synthetic ZIPs use the exact Android/Build Tools content fingerprint, not JSON-list hashing',()=>{
  const g=prepareNetworkLibraryFixture({authorityHost:HOST,r2AccountId:'a'.repeat(32),
    decisionKeyId:'network-test',decisionSpki:spki(ec())});
  const [free,paid]=JSON.parse(g.assets['catalog.json']).entries;
  const freeZip=Buffer.from(g.assets['free-archive.base64'].toString(),'base64');
  // Independently calculated by extracting the original ZIPs with Python
  // zipfile and hashing sorted UTF-8 paths and big-endian framed raw bytes.
  assert.equal(verifyNetworkArchive(freeZip,free),'sha256:34911d7b736e734538e09368407953a66b81ade4f159222598c96b495eae6574');
  assert.equal(verifyNetworkArchive(g.paidArchive,paid),'sha256:246d8a143c410c5b10794d60311c32cd5c6eeb493c574ff2c5665cf86785de8f');
  for(const [archive,entry,old] of [[freeZip,free,'5e18dfb0d4f0bd09847d30044f84dbe8cd906020774a3cb9a17e7fcaef5d2803'],
    [g.paidArchive,paid,'0c0c8c7d3c0c560de37c3d076fbfcbd6bf599e8a2f0269cc1f2c011cb1129804']]){
    assert.throws(()=>verifyNetworkArchive(archive,{...entry,revision:{...entry.revision,contentVersion:'sha256:'+old}}),
      /FIXTURE_CONTENT_FINGERPRINT_MISMATCH/);
  }
  const files=[['media/a.png',Buffer.from([0,255])],['content/data.json',Buffer.from('ܫܠܡܐ')]];
  assert.equal(packageContentVersion(files),packageContentVersion([['manifest.json',Buffer.from('ignored')],...files.reverse()]));
  assert.notEqual(packageContentVersion(files),packageContentVersion([['content/data.json',Buffer.from('changed')],files[1]]));
});

test('R2 repair preserves both original trust keys and rejects replacement or reused access ID',async ()=>{
  const {replaceOnlyR2}=await import('./prepare-r2-repair.mjs');
  const decision=ec(),sourceKey='d'.repeat(64);
  const old={decisionPem:decision.privateKey.export({type:'pkcs8',format:'pem'}),sourceKey,
    r2AccessKeyId:'b'.repeat(32),r2SecretAccessKey:'c'.repeat(64)};
  const next={accessKeyId:'e'.repeat(32),secretAccessKey:'f'.repeat(64)};
  const repaired=replaceOnlyR2(old,next,spki(decision),sourceKey);
  assert.equal(repaired.decisionPem,old.decisionPem);
  assert.equal(repaired.sourceKey,old.sourceKey);
  assert.equal(repaired.r2AccessKeyId,next.accessKeyId);
  assert.equal(repaired.r2SecretAccessKey,next.secretAccessKey);
  assert.equal(old.r2AccessKeyId,'b'.repeat(32));
  assert.throws(()=>replaceOnlyR2(old,next,spki(ec()),sourceKey));
  assert.throws(()=>replaceOnlyR2(old,next,spki(decision),'a'.repeat(64)));
  assert.throws(()=>replaceOnlyR2(old,{...next,accessKeyId:old.r2AccessKeyId},spki(decision),sourceKey));
  assert.throws(()=>replaceOnlyR2(old,{...next,secretAccessKey:'invalid'},spki(decision),sourceKey));
});

test('D1 RPC rejects anonymous, wrong JWT audience/subject, unknown batch, malformed parameters and replay; no SQL strings',async t=>{
  const h=harness(t),body=raw(),a=await audience(body);
  assert.equal((await h.post(body)).status,401);
  assert.equal((await h.post(body,jwt('wrong'))).status,401);
  assert.equal((await h.post(body,jwt(a,{sub:'12345678901234567890'}))).status,401);
  const invalid=JSON.stringify({...JSON.parse(body),statements:[{id:'DROP TABLE network_fixture_bridge_identity',values:[]}]});
  assert.equal((await h.post(invalid,jwt(await audience(invalid)))).status,400);
  const wrong=body.replace('b'.repeat(64),'secret-token');
  assert.equal((await h.post(wrong,jwt(await audience(wrong)))).status,400);
  assert.equal(h.batches(),0);
  assert.equal((await h.post(body,jwt(a))).status,200);
  assert.equal((await h.post(body,jwt(a))).status,503);
  assert.equal(h.sql.prepare('SELECT batch_count FROM network_fixture_bridge_identity').get().batch_count,1);
  await assert.rejects(h.client.batch([h.client.prepare('DROP TABLE occasion_commerce_v1_sources').bind()]));
  assert.equal(h.batches(),2);
});
test('corrected Worker uses a separate endpoint, audience and database; original cannot be rebound',async t=>{
  const h=harness(t,2),body=raw();
  assert.equal(await audience(body,2),CORRECTED_WORKER_URL+'?sha256='+hex(body));
  assert.equal((await h.post(body,jwt(await audience(body,1)))).status,401);
  assert.equal((await h.post(body,jwt(await audience(body,2)))).status,200);
  await h.client.batch([h.client.prepare(SQL.pinRead).bind()]);
  assert.throws(()=>createNetworkD1Client({targetDb:ORIGINAL_DB,generation:2}));
  h.env.TARGET_DB=ORIGINAL_DB;
  const old=raw({targetDb:ORIGINAL_DB});
  assert.equal((await h.post(old,jwt(await audience(old,2)))).status,400);
});

test('identity sentinel, rollback and persistent finite budget fail closed',async t=>{
  const h=harness(t),body=raw(),auth=jwt(await audience(body));
  h.sql.exec("UPDATE network_fixture_bridge_identity SET target_db='wrong'");
  assert.equal((await h.post(body,auth)).status,503);
  h.sql.prepare('UPDATE network_fixture_bridge_identity SET target_db=?').run(targetDb);
  h.fail(true);assert.equal((await h.post(body,auth)).status,503);
  assert.equal(h.sql.prepare('SELECT count(*) AS n FROM network_fixture_bridge_nonce').get().n,0);
  assert.equal(h.sql.prepare('SELECT batch_count FROM network_fixture_bridge_identity').get().batch_count,0);
  h.fail(false);assert.equal((await h.post(body,auth)).status,200);
  h.sql.exec('UPDATE network_fixture_bridge_identity SET batch_count=2048');
  const next=raw({nonce:'c'.repeat(64)});
  assert.equal((await h.post(next,jwt(await audience(next)))).status,503);
  assert.equal(h.sql.prepare('SELECT count(*) AS n FROM network_fixture_bridge_nonce').get().n,1);
});
test('full generated catalog + signed phone proof -> keyless D1 RPC -> scoped mock Play -> grant; read-only restart, refund, no token storage',async t=>{
  const h=harness(t,2),installation=ec(),decision=ec(),publicKeySpki=spki(installation);
  const g=prepareNetworkLibraryFixture({authorityHost:HOST,r2AccountId:'a'.repeat(32),decisionKeyId:'network-test',decisionSpki:spki(decision)});
  const assets={config:g.assets['config.json'],catalog:g.assets['catalog.json'],signature:g.assets['catalog-signature.hex'].toString()};
  const cat=JSON.parse(assets.catalog),e=cat.entries[1],target={channel:'SANDBOX',catalogSequence:'1',revision:{...e.revision,occasionId:String(e.revision.occasionId)},
    entitlementId:e.entitlementId,releaseNumber:'1',archiveSha256:e.artifact.archiveSha256};
  const fingerprint='sha256:'+hex(Buffer.from(publicKeySpki,'hex')),scope={channel:'SANDBOX',store:'GOOGLE_PLAY',
    storeAppId:sandboxApp,productId:sandboxBinding.productId,kind:'NON_CONSUMABLE',packageId:sandboxBinding.packageId,
    occasionId:String(sandboxBinding.occasionId),entitlementId:sandboxBinding.entitlementId,installationKeyFingerprint:fingerprint};
  const secret={decisionPem:decision.privateKey.export({format:'pem',type:'pkcs8'}),sourceKey:'d'.repeat(64),r2AccessKeyId:'b'.repeat(32),r2SecretAccessKey:'c'.repeat(64)};
  const opaque='opaque/mock/token',root='https://androidpublisher.googleapis.com/androidpublisher/v3/applications/'+sandboxApp+'/purchases/';
  let state='UNACK',posts=0,reads=0,r2reads=0,iam=0,serial=0;
  const fetchImpl=async(url,opts)=>{
    const bridged=await h.fetchImpl(url,opts);if(bridged)return bridged;
    if(url.startsWith('https://'+'a'.repeat(32)+'.r2.cloudflarestorage.com/')){
      assert.equal(new URL(url).pathname,'/syriacplatform-sandbox/'+g.paidObject);assert.equal(opts.method,'GET');r2reads++;return new Response(g.paidArchive);
    }
    if(url.startsWith('https://iamcredentials.googleapis.com/')){
      assert.equal(opts.headers.Authorization,'Bearer mock-runtime-access');
      assert.deepEqual(JSON.parse(opts.body),{scope:['https://www.googleapis.com/auth/androidpublisher'],lifetime:'600s'});
      iam++;return Response.json({accessToken:'scoped-mock-access'});
    }
    assert.equal(opts.headers.Authorization,'Bearer scoped-mock-access');
    if(opts.method==='POST'){
      assert.equal(url,root+'products/'+scope.productId+'/tokens/'+encodeURIComponent(opaque)+':acknowledge');posts++;state='ACK';
      assert.equal(h.sql.prepare('SELECT ack_attempted FROM occasion_commerce_v1_sandbox_authority_pin').get().ack_attempted,1);
      return new Response(null,{status:204});
    }
    reads++;assert.equal(url,root+'productsv2/tokens/'+encodeURIComponent(opaque));
    return Response.json({testPurchaseContext:{fopType:'TEST'},purchaseStateContext:{purchaseState:'PURCHASED'},
      obfuscatedExternalAccountId:checkoutCorrelation(scope),productLineItem:[{productId:scope.productId,productOfferDetails:{
        purchaseOptionId:sandboxBinding.purchaseOptionId,quantity:1,refundableQuantity:state==='REFUND'?0:1,
        consumptionState:'CONSUMPTION_STATE_YET_TO_BE_CONSUMED'}}],acknowledgementState:state==='UNACK'?'ACKNOWLEDGEMENT_STATE_PENDING':'ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED',purchaseCompletionTime:'2026-12-23T10:10:00Z'});
  };
  const cfg={assets,secret,targetDb,generation:2,installationSpki:publicKeySpki,fetchImpl,now:()=>stamp};
  const refusedStages=[];
  await assert.rejects(initializeNetworkFixture({...cfg,fetchImpl:async(url,opts)=>{
    assert(url.startsWith('https://'+'a'.repeat(32)+'.r2.cloudflarestorage.com/'));
    assert.equal(opts.method,'GET');
    return new Response('PRIVATE PROVIDER ERROR BODY',{status:403});
  },onStage:v=>refusedStages.push(v)}));
  assert.deepEqual(refusedStages,['CONFIG_VALIDATION','R2_READ_PROBE','R2_HTTP_403']);
  assert.equal(h.batches(),0); // No pin or D1 budget consumed on failed R2 preflight.
  let handler=await initializeNetworkFixture(cfg);
  assert.equal(posts+reads+iam,0);assert.equal(r2reads,1);
  const post=async(path,body)=>{const r=await handler(new Request('https://'+HOST+path,{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(body)}));return [r.status,await r.json()];};
  const nonce=()=> (++serial).toString(16).padStart(64,'0');
  const ready=async()=>{
    const n=nonce(),payload=Buffer.from([sandboxApp,fingerprint,hex(assets.catalog),n].join('\n'));
    const signature=sign('sha256',Buffer.concat([Buffer.from('SyriacPlatform/Occasions/FixtureReadyRequest/v1\n'),payload]),installation.privateKey).toString('hex');
    return post('/v1/fixture/readiness',{publicKeySpki,nonce:n,catalogSha256:hex(assets.catalog),signature});
  };
  assert.equal((await ready())[0],429); // disabled
  handler=await initializeNetworkFixture({...cfg,ackUntil:stamp+600000});
  assert.equal((await ready())[1].status,'FIXTURE_READY');
  async function proof(kind){
    const requestNonce=nonce(),tokenHash=hex(opaque),base=kind==='purchase'?{occasionId:scope.occasionId,operation:'CLAIM',publicKeySpki,requestNonce}:{target,publicKeySpki,requestNonce};
    const path='/v1/'+kind,[http,r]=await post(path+'/challenge',{...base,tokenHash});
    assert.equal(http,200);
    const message=kind==='purchase'?installationRequestInput(scope,'CLAIM',r.challenge,requestNonce,tokenHash):
      downloadRequestInput(scope,target,r.challenge,requestNonce,tokenHash);
    return post(path+(kind==='purchase'?'/reconcile':'/grant'),{...base,challenge:r.challenge,token:opaque,
      signature:sign('sha256',message,installation.privateKey).toString('hex')});
  }
  const [status,body]=await proof('purchase');assert.equal(status,200);assert.equal(body.status,'SIGNED_DECISION');
  const d=body.signedDecision,payload=Buffer.from(d.payload,'hex');
  assert(verify('sha256',Buffer.concat([Buffer.from('SyriacPlatform/Occasions/EntitlementDecision/v1\nSANDBOX\nnetwork-test\n'),payload]),decision.publicKey,Buffer.from(d.signature,'hex')));
  assert.equal(payload.toString().split('\n').at(-2),'CONFIRMED_OWNED');assert.equal(posts,1);
  assert.equal((await proof('download'))[1].status,'DOWNLOAD_GRANTED');
  assert.equal((await ready())[0],403);
  handler=await initializeNetworkFixture(cfg);
  assert.equal((await proof('purchase'))[1].status,'SIGNED_DECISION');assert.equal(posts,1);
  state='REFUND';assert.equal((await proof('download'))[0],403);
  const denied=(await proof('purchase'))[1].signedDecision;
  assert.equal(Buffer.from(denied.payload,'hex').toString().split('\n').at(-2),'CONFIRMED_DENIED');
  const rows=h.sql.prepare('SELECT * FROM occasion_commerce_v1_sources').all();
  assert.equal(rows.length,1);assert.equal(rows[0].state,'REVOKED');assert(!JSON.stringify(rows).includes(opaque));
  assert.equal(posts,1);assert(iam>=reads);assert.equal(r2reads,3);
});
test('bounded host admission, write-window expiration, HTTP exact host and route',async t=>{
  let n=1000;const admit=createFixtureAdmission({now:()=>n,minuteLimit:2,totalLimit:3,concurrency:1});
  const release=await admit();assert.equal(await admit(),false);release();release();
  (await admit())();assert.equal(await admit(),false);
  n+=60001;(await admit())();n+=60001;assert.equal(await admit(),false);
  const writes=restrictPlayFetch({now:()=>n,ackUntil:n,fetchImpl:()=>assert.fail('must not reach provider')});
  await assert.rejects(writes('https://androidpublisher.googleapis.com/androidpublisher/v3/applications/'+sandboxApp+'/purchases/products/'+sandboxBinding.productId+'/tokens/test:acknowledge',{method:'POST',redirect:'error',body:'{}'}));
  const server=createNetworkHttpServer(async req=>{
    assert.equal(req.url,'https://'+HOST+'/v1/fixture/readiness');assert.equal(await req.text(),'{}');
    return Response.json({status:'REFUSED'},{status:403});
  });
  server.listen(0,'127.0.0.1');await once(server,'listening');t.after(()=>server.close());
  const call=(host,path,method='GET',body='')=>new Promise((resolve,reject)=>{
    const options={host:'127.0.0.1',port:server.address().port,path,method,headers:{Host:host}};
    if(body)Object.assign(options.headers,{'Content-Type':'application/json','Content-Length':Buffer.byteLength(body)});
    const r=httpRequest(options,res=>{res.resume();res.on('end',()=>resolve(res.statusCode));});r.on('error',reject);r.end(body);
  });
  assert.equal(await call(HOST,'/health'),200);assert.equal(await call('wrong','/health'),400);
  assert.equal(await call(HOST,'/v1/fixture/readiness','POST','{}'),403);
  assert.equal(await call(HOST,'/v1/fixture/readiness?extra=1','POST','{}'),400);
});

test('legacy direct RPC permits only DIRECT mode pin and read, never restored or migration statements',()=>{
  const wrap=statements=>({version:1,targetDb,nonce:'f'.repeat(64),at:stamp,statements:statements.map(([id,values])=>({id,values}))});
  const init=[['sourcesSchema',[]],['sourcesIndex',[]],['decisionsSchema',[]],
    ['ledgerModeSchema',[]],['ledgerModeInsert',['DIRECT','DIRECT']],['ledgerModeRead',[]]];
  assert.doesNotThrow(()=>canonicalBatch(wrap(init)));
  assert.doesNotThrow(()=>canonicalBatch(wrap([['ledgerModeRead',[]]])));
  assert.throws(()=>canonicalBatch(wrap(init.map(([id,values])=>[id,id==='ledgerModeInsert'?['RESTORED','RESTORED']:values]))));
  assert.throws(()=>canonicalBatch(wrap([['restoreOriginSchema',[]]])));
  assert.throws(()=>canonicalBatch(wrap([['markerSchema',[]]])));
});
