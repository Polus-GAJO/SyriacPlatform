import test from 'node:test';
import assert from 'node:assert/strict';
import {createHash,generateKeyPairSync,sign,verify} from 'node:crypto';
import {DatabaseSync} from 'node:sqlite';
import {createInternalTestPurchaseAuthority,INTERNAL_TEST_SQL,INTERNAL_TEST_RECEIPT_KEY_ID,
  internalTestPurchaseIssueInput,internalTestPurchaseRequestInput,internalTestReceiptSignatureInput,
  internalTestReceiptPayload} from './internal-test-purchase-authority.mjs';
import {internalTestCheckoutCorrelation} from './google-play-read.mjs';

const sha=v=>createHash('sha256').update(v).digest('hex');
const proofKey=generateKeyPairSync('ec',{namedCurve:'prime256v1'}); // ephemeral test data
const receiptKey=generateKeyPairSync('ec',{namedCurve:'prime256v1'});
const spki=proofKey.publicKey.export({format:'der',type:'spki'}).toString('hex');
const fp='sha256:'+sha(Buffer.from(spki,'hex'));
const databaseId='aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee',token='opaque/test+token';
const claimInput=(operation,nonce,tokenHash)=>internalTestPurchaseIssueInput(fp,operation,nonce,tokenHash);
const signed=(input,key=proofKey.privateKey)=>sign('sha256',input,key).toString('hex');

function durableDb(){
  const raw=new DatabaseSync(':memory:');
  let failure=null;
  const db={databaseId,prepare(sql){return {bind(...args){return {sql,args};}};},
    async batch(stmts){
      raw.exec('BEGIN IMMEDIATE');
      try{
        const rows=stmts.map(({sql,args})=>{
          if(failure===sql)throw Error('simulated DB failure');
          const st=raw.prepare(sql);
          return st.columns().length?{success:true,results:st.all(...args),meta:{changes:0}}:
            {success:true,results:[],meta:{changes:Number(st.run(...args).changes)}};
        });
        raw.exec('COMMIT');return rows;
      }catch(e){raw.exec('ROLLBACK');throw e;}
    }};
  return {raw,db,fail:sql=>{failure=sql;},close:()=>raw.close()};
}
function fixture(t,overrides={}){
  let time=1798690000000,open=true,admitted=true,reads=0,writes=0,mints=0,nonceSeq=0;
  let state='PURCHASED_UNACKNOWLEDGED',ackOutcome='ACK';
  let mutate=b=>b;
  const d=durableDb();t.after(d.close);
  const body=()=>mutate({
    testPurchaseContext:{fopType:'TEST'},regionCode:'CH',
    obfuscatedExternalAccountId:internalTestCheckoutCorrelation(fp),
    purchaseStateContext:{purchaseState:state==='PENDING'||state==='CANCELLED'?state:'PURCHASED'},
    productLineItem:[{productId:'occasion_379',productOfferDetails:{purchaseOptionId:'occasion-379-buy',
      quantity:1,refundableQuantity:state==='REFUNDED'?0:1,consumptionState:'CONSUMPTION_STATE_YET_TO_BE_CONSUMED'}}],
    purchaseCompletionTime:'2026-12-30T10:00:00Z',
    acknowledgementState:state==='PURCHASED_ACKNOWLEDGED'?'ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED':'ACKNOWLEDGEMENT_STATE_PENDING'
  });
  const options={
    approved:true,databaseId,db:d.db,installationKeyFingerprint:fp,expiresAtMs:time+1200000,
    sourceKey:Buffer.alloc(32,19),receiptAuthority:{keyId:INTERNAL_TEST_RECEIPT_KEY_ID,privateKey:receiptKey.privateKey},
    installationAdmitted:async i=>{assert.deepEqual(i,{kind:'INTERNAL_TEST_ONLY',storeAppId:'org.syriacplatform',
      installationKeyFingerprint:fp});return admitted;},
    windowOpen:async()=>open,now:()=>time,getPublisherAccessToken:async()=>{mints++;return 'mock-read';},
    fetchPublisher:async(url,o)=>{
      assert(url.startsWith('https://androidpublisher.googleapis.com/androidpublisher/v3/applications/org.syriacplatform/purchases/productsv2/tokens/'));
      assert.equal(o.method,'GET');assert.equal(o.redirect,'error');assert.equal(o.headers.Authorization,'Bearer mock-read');
      reads++;return new Response(JSON.stringify(body()));
    },
    acknowledgementApproved:true,getAcknowledgementAccessToken:async()=> 'mock-ack',
    fetchAcknowledgement:async(url,o)=>{
      assert.equal(url,'https://androidpublisher.googleapis.com/androidpublisher/v3/applications/org.syriacplatform/purchases/products/occasion_379/tokens/'+encodeURIComponent(token)+':acknowledge');
      assert.equal(o.method,'POST');assert.equal(o.redirect,'error');assert.equal(o.headers.Authorization,'Bearer mock-ack');
      assert.equal(o.body,'{}');
      // Verify durability and reservation before every possible external write.
      const row=d.raw.prepare('SELECT state,ack_attempts FROM maddono_internal_test_v1_sources').get();
      assert.equal(row.state,'UNACKNOWLEDGED');assert(row.ack_attempts>=1);
      writes++;
      if(ackOutcome==='ACK')state='PURCHASED_ACKNOWLEDGED';
      else if(ackOutcome==='ACK_LOST_RESPONSE'){state='PURCHASED_ACKNOWLEDGED';throw Error('private provider failure');}
      else if(ackOutcome==='REFUND')state='REFUNDED';
      return new Response(null,{status:ackOutcome==='NO_ACK'?500:200});
    },...overrides
  };
  async function proof(authority,{operation='CLAIM',value=token,nonce=sha(String(++nonceSeq))}={}){
    const tokenHash=sha(value),issue={publicKeySpki:spki,operation,requestNonce:nonce,tokenHash,
      signature:signed(claimInput(operation,nonce,tokenHash))};
    const c=await authority.issue(issue);assert(c);
    const input=internalTestPurchaseRequestInput(fp,operation,nonce,tokenHash,c.challenge);
    return {issue,c,request:{publicKeySpki:spki,operation,requestNonce:nonce,token:value,challenge:c.challenge,signature:signed(input)}};
  }
  function readDecision(r,nonce,expected){
    assert.equal(r.status,expected);assert(r.testDecision);
    assert.equal(r.testDecision.keyId,INTERNAL_TEST_RECEIPT_KEY_ID);
    const payload=Buffer.from(r.testDecision.payload,'hex'),sig=Buffer.from(r.testDecision.signature,'hex');
    assert(verify('sha256',internalTestReceiptSignatureInput(payload),receiptKey.publicKey,sig));
    assert(!verify('sha256',Buffer.concat([Buffer.from('SyriacPlatform/Occasions/EntitlementDecision/v1\nPRODUCTION\noccasion-production-entitlement-v1\n'),payload]),receiptKey.publicKey,sig));
    const fields=payload.toString('ascii').split('\n');
    assert.deepEqual(fields.slice(0,10),['1','INTERNAL_TEST_ONLY','org.syriacplatform','occasion_379','occasion-379-buy',
      'org.syriacplatform.occasion379','379','occasion-379','CH',fp]);
    assert.match(fields[10],/^[a-f0-9]{64}$/);assert.equal(fields[12],expected);assert.equal(fields[13],nonce);
    assert.equal(Number(fields[15]),options.expiresAtMs);
    assert.deepEqual(payload,internalTestReceiptPayload(fp,fields[10],Number(fields[11]),expected,nonce,Number(fields[14]),Number(fields[15])));
    assert.equal(JSON.stringify(r).includes(token),false);
    return {source:fields[10],sequence:Number(fields[11])};
  }
  return {d,options,proof,readDecision,create:()=>createInternalTestPurchaseAuthority(options),
    state:v=>{state=v;},ack:v=>{ackOutcome=v;},mutate:v=>{mutate=v;},advance:ms=>{time+=ms;},close:()=>{open=false;},deny:()=>{admitted=false;},
    calls:()=>({reads,writes,mints})};
}

test('real test flow commits before exact acknowledgement; fresh read produces isolated signed decision and restart recheck',async t=>{
  const f=fixture(t),authority=await f.create(),p=await f.proof(authority);
  const r=await authority.submit(p.request);
  const first=f.readDecision(r,p.request.requestNonce,'TEST_OWNED');
  assert.deepEqual(f.calls(),{reads:3,writes:1,mints:3});
  assert.equal(f.d.raw.prepare('SELECT state FROM maddono_internal_test_v1_sources').get().state,'ACKNOWLEDGED');
  assert.deepEqual(await authority.submit(p.request),{status:'REQUEST_REFUSED',testDecision:null});
  assert.equal(await authority.issue(p.issue),null);
  // A separately constructed authority reuses the exact durable pin; no
  // new checkout or second acknowledgement after a process restart.
  const restart=await f.create(),p2=await f.proof(restart,{operation:'RECHECK'});
  assert.deepEqual(f.readDecision(await restart.submit(p2.request),p2.request.requestNonce,'TEST_OWNED'),first);
  assert.deepEqual(f.calls(),{reads:4,writes:1,mints:4});
  // A refund is terminal; stale ACK must not resurrect it.
  f.state('REFUNDED');
  const p3=await f.proof(restart,{operation:'RECHECK'}),denied=f.readDecision(await restart.submit(p3.request),p3.request.requestNonce,'TEST_DENIED');
  assert.equal(denied.sequence,first.sequence+1);
  f.state('PURCHASED_ACKNOWLEDGED');
  const p4=await f.proof(restart,{operation:'RECHECK'});
  assert.deepEqual(await restart.submit(p4.request),{status:'SOURCE_REVOKED',testDecision:null});
  assert.equal(f.calls().writes,1);
  assert.equal(f.d.raw.prepare("SELECT count(*) n FROM sqlite_master WHERE name LIKE 'occasion_commerce%'").get().n,0);
});

test('signed issue, exact installation, token/operation/nonce/challenge substitutions and atomic replay refusal',async t=>{
  const f=fixture(t),a=await f.create(),p=await f.proof(a);
  assert.equal(await a.issue({...p.issue,requestNonce:sha('other')}),null);
  const alien=generateKeyPairSync('ec',{namedCurve:'prime256v1'});
  assert.equal(await a.issue({...p.issue,publicKeySpki:alien.publicKey.export({type:'spki',format:'der'}).toString('hex')}),null);
  for(const changed of [{token:'different'},{operation:'RECHECK'},{requestNonce:sha('other')},
    {challenge:sha('changed')},{signature:'00'.repeat(8)},{productId:'occasion_370'}]){
    assert.deepEqual(await a.submit({...p.request,...changed}),{status:'REQUEST_REFUSED',testDecision:null});
  }
  assert.deepEqual(f.calls(),{reads:0,writes:0,mints:0});
  // Even a valid signature using the challenge for a different token cannot
  // satisfy the message binding stored at issuance.
  const changed={...p.request,token:'other-token'};
  changed.signature=signed(internalTestPurchaseRequestInput(fp,changed.operation,changed.requestNonce,sha(changed.token),changed.challenge));
  assert.equal((await a.submit(changed)).status,'REQUEST_REFUSED');
  const results=await Promise.all([a.submit(p.request),a.submit(p.request)]);
  assert.deepEqual(results.map(x=>x.status).sort(),['REQUEST_REFUSED','TEST_OWNED']);
  assert.equal(f.calls().writes,1);
});

test('missing test marker, pending, wrong scope/region and unbound ACK never persist a positive receipt or call acknowledgement',async t=>{
  const f=fixture(t),a=await f.create();
  for(const [state,mutation,expected] of [
    ['PURCHASED_UNACKNOWLEDGED',b=>{delete b.testPurchaseContext;return b;},'ENVIRONMENT_MISMATCH'],
    ['PURCHASED_UNACKNOWLEDGED',b=>({...b,regionCode:'LB'}),'REGION_MISMATCH'],
    ['PURCHASED_UNACKNOWLEDGED',b=>({...b,obfuscatedExternalAccountId:sha('wrong')}),'CORRELATION_MISMATCH'],
    ['PENDING',b=>b,'PENDING'],
    ['PURCHASED_ACKNOWLEDGED',b=>b,'UNBOUND_ACKNOWLEDGED']
  ]){
    f.state(state);f.mutate(mutation);const p=await f.proof(a);
    assert.deepEqual(await a.submit(p.request),{status:expected,testDecision:null});
  }
  assert.equal(f.calls().writes,0);
  assert.equal(f.d.raw.prepare('SELECT count(*) n FROM maddono_internal_test_v1_sources').get().n,0);
});

test('read-only is default, records unacknowledged but never signs or acknowledges',async t=>{
  const f=fixture(t,{acknowledgementApproved:false,getAcknowledgementAccessToken:null,fetchAcknowledgement:null});
  const a=await f.create(),p=await f.proof(a);
  assert.deepEqual(await a.submit(p.request),{status:'ACK_REQUIRED',testDecision:null});
  assert.equal(f.calls().writes,0);
  assert.equal(f.d.raw.prepare('SELECT state FROM maddono_internal_test_v1_sources').get().state,'UNACKNOWLEDGED');
});

test('provider response alone never grants; cooldown, later recovery and lost ACK response',async t=>{
  const f=fixture(t),a=await f.create();f.ack('NO_ACK');
  let p=await f.proof(a);
  assert.deepEqual(await a.submit(p.request),{status:'ACK_NOT_CONFIRMED',testDecision:null});
  p=await f.proof(a,{operation:'RECHECK'});
  assert.deepEqual(await a.submit(p.request),{status:'ACK_RECONCILIATION_REQUIRED',testDecision:null});
  assert.equal(f.calls().writes,1);
  f.advance(31000);f.ack('ACK_LOST_RESPONSE');p=await f.proof(a,{operation:'RECHECK'});
  f.readDecision(await a.submit(p.request),p.request.requestNonce,'TEST_OWNED');
  assert.equal(f.calls().writes,2);
});

test('closed window, expiry, wrong DB pin and persistence failure cannot start a provider mutation',async t=>{
  const f=fixture(t),a=await f.create(),p=await f.proof(a);
  f.advance(120000); // challenge expired even though authority still leased
  assert.equal((await a.submit(p.request)).status,'REQUEST_REFUSED');
  const p2=await f.proof(a);
  f.d.fail(INTERNAL_TEST_SQL.sourceWrite);
  assert.equal((await a.submit(p2.request)).status,'REQUEST_REFUSED');
  assert.equal(f.calls().writes,0);
  f.d.fail(null);
  await assert.rejects(createInternalTestPurchaseAuthority({...f.options,sourceKey:Buffer.alloc(32,20)}),/pin mismatch/);
  await assert.rejects(createInternalTestPurchaseAuthority({...f.options,databaseId:'11111111-1111-1111-1111-111111111111'}));
  const p3=await f.proof(a);f.close();
  assert.equal((await a.submit(p3.request)).status,'REQUEST_REFUSED');
  assert.equal(await a.issue(p3.issue),null);
  assert.equal(f.calls().writes,0);
});

test('window closes while provider is reading or acknowledgement credential mint is running; no test decision escapes',async t=>{
  let f;
  f=fixture(t,{fetchPublisher:async()=>{f.deny();return new Response('{}');}});
  const a=await f.create(),p=await f.proof(a);
  const r=await a.submit(p.request);assert.equal(r.testDecision,null);assert.equal(f.calls().writes,0);
  let g;
  g=fixture(t,{getAcknowledgementAccessToken:async()=>{g.close();return 'mock-ack';}});
  const a2=await g.create(),p2=await g.proof(a2);
  assert.equal((await a2.submit(p2.request)).testDecision,null);
  assert.equal(g.calls().writes,0);
});

test('cancellation of different token never signs denial of previously owned source',async t=>{
  const f=fixture(t),a=await f.create(),p=await f.proof(a);
  f.readDecision(await a.submit(p.request),p.request.requestNonce,'TEST_OWNED');
  f.state('CANCELLED');
  const other=await f.proof(a,{value:'other-token'});
  assert.deepEqual(await a.submit(other.request),{status:'PRESERVE_PREVIOUS_TEST_DECISION',testDecision:null});
  assert.equal(f.d.raw.prepare('SELECT verdict FROM maddono_internal_test_v1_decision').get().verdict,'TEST_OWNED');
});

test('isolated HTTP surface: exact HTTPS routes, ingress budget, body limits and test-only signed result',async t=>{
  const {createInternalTestPurchaseHttpBoundary}=await import('./internal-test-purchase-http.mjs');
  const f=fixture(t),a=await f.create(),host='internal-test.example.com';
  let allowed=true,admissions=0,releases=0;
  const handler=createInternalTestPurchaseHttpBoundary({authorityHost:host,authority:a,
    admit:async()=>{admissions++;return allowed?()=>{releases++;}:null;}});
  assert.throws(()=>createInternalTestPurchaseHttpBoundary({authorityHost:host,authority:{issue:a.issue,submit:a.submit},admit:async()=>()=>{}}));
  const req=(path,body,overrides={})=>new Request('https://'+host+path,{
    method:'POST',headers:{'Content-Type':'application/json'},body:typeof body==='string'?body:JSON.stringify(body),...overrides});
  const challengePath='/internal-test/v1/purchase/challenge',submitPath='/internal-test/v1/purchase/reconcile';
  for(const path of ['/v1/purchase/reconcile','/v1/download/grant','/v1/free-download/grant','/internal-test/v1/download/challenge','/internal-test/v1/download/grant',
    '/internal-test/v1/checkout-ready/challenge','/internal-test/v1/checkout-ready/check',submitPath+'?x=1']){
    assert.equal((await handler(req(path,{}))).status,404);
  }
  assert.equal((await handler(new Request('https://wrong.example.com'+challengePath,{method:'POST',body:'{}'}))).status,404);
  assert.equal((await handler(req(challengePath,{}, {headers:{'Content-Type':'text/plain'}}))).status,415);
  assert.equal(admissions,0);
  allowed=false;assert.equal((await handler(req(challengePath,{}))).status,429);allowed=true;
  assert.equal((await handler(req(challengePath,'x'.repeat(8193)))).status,400);
  assert.equal((await handler(req(challengePath,'{"a":1,"a":2}'))).status,400);
  assert.equal(releases,2);
  assert.deepEqual(f.calls(),{reads:0,writes:0,mints:0});
  const nonce=sha('http'),tokenHash=sha(token),issue={publicKeySpki:spki,operation:'CLAIM',
    requestNonce:nonce,tokenHash,signature:signed(claimInput('CLAIM',nonce,tokenHash))};
  const c=await handler(req(challengePath,issue));assert.equal(c.status,200);
  const challenge=await c.json();
  const body={publicKeySpki:spki,operation:'CLAIM',requestNonce:nonce,challenge:challenge.challenge,token,
    signature:signed(internalTestPurchaseRequestInput(fp,'CLAIM',nonce,tokenHash,challenge.challenge))};
  const response=await handler(req(submitPath,body));assert.equal(response.status,200);
  assert.equal(response.headers.get('Cache-Control'),'no-store, private');
  const r=await response.json();f.readDecision(r,nonce,'TEST_OWNED');
  assert.equal(Object.hasOwn(r,'signedDecision'),false);
  assert.equal(releases,4);
});

// Positive archive tests use an isolated copy with a disposable publisher
// and synthetic bytes. Never change a deployed publisher/real archive pin.
async function archiveFixture(t,f){
  const {mkdtempSync,readdirSync,copyFileSync,readFileSync,writeFileSync,rmSync}=await import('node:fs');
  const {tmpdir}=await import('node:os'),{join}=await import('node:path');
  const {fileURLToPath,pathToFileURL}=await import('node:url');
  const dir=mkdtempSync(join(tmpdir(),'maddono-internal-test-'));t.after(()=>rmSync(dir,{recursive:true,force:true}));
  const source=fileURLToPath(new URL('./',import.meta.url));
  for(const name of readdirSync(source))if(name==='production-publisher-pin.json'||name.endsWith('.mjs')&&!name.endsWith('.test.mjs'))
    copyFileSync(join(source,name),join(dir,name));
  const publisher=generateKeyPairSync('ec',{namedCurve:'prime256v1'}),pub=publisher.publicKey.export({format:'der',type:'spki'});
  const pinFile=join(dir,'production-publisher-pin.json'),pin=JSON.parse(readFileSync(pinFile,'utf8'));
  function replace(file,from,to){
    const path=join(dir,file),original=readFileSync(path,'utf8');assert.equal(original.split(from).length,2);
    writeFileSync(path,original.replace(from,to));
  }
  replace('production-catalog-review.mjs',pin.spkiSha256,'sha256:'+sha(pub));
  writeFileSync(pinFile,JSON.stringify({...pin,publicKeySpkiHex:pub.toString('hex'),spkiSha256:'sha256:'+sha(pub)}));
  const data=Buffer.from('Synthetic archive bytes for test only. No author content.');
  const e={revision:{packageId:'org.syriacplatform.occasion379',occasionId:379,contentVersion:'sha256:'+sha('mock-version')},
    entitlementId:'occasion-379',title:'Synthetic 379',displayOrder:1,releaseNumber:1,
    artifact:{format:'ZIP',archiveSha256:'sha256:'+sha(data),downloadSizeBytes:data.length,installedSizeBytes:100},
    compatibility:{targetSchemaVersion:'1.0',minimumCoreVersion:'1.0.0'},accessType:'PAID',availability:'AVAILABLE',androidProductId:'occasion_379'};
  const payload=Buffer.from(JSON.stringify({schemaVersion:1,channel:'PRODUCTION',catalogSequence:1,entries:[e]}));
  const original=await import('./internal-test-archive-delivery.mjs');
  const filename='internal-test-archive-delivery.mjs',A=original.INTERNAL_TEST_ARCHIVE;
  replace(filename,A.catalogPayloadSha,sha(payload));replace(filename,A.archiveSha,sha(data));replace(filename,'bytes:'+A.bytes,'bytes:'+data.length);
  const load=name=>import(pathToFileURL(join(dir,name)).href);
  const {verifyProductionCatalogReview,catalogSigningInput}=await load('production-catalog-review.mjs');
  const review=verifyProductionCatalogReview({initialSequence:1,minimumCurrentSequence:1,envelopes:[
    {keyId:pin.keyId,payload,signature:sign('sha256',catalogSigningInput('PRODUCTION',pin.keyId,payload),publisher.privateKey)}]});
  const archive=await load(filename),auth=await load('internal-test-purchase-authority.mjs'),
    {createInternalTestPurchaseHttpBoundary}=await load('internal-test-purchase-http.mjs');
  let current=review,checks=0;
  const r2={accountId:A.accountId,bucket:A.bucket,accessKeyId:'a'.repeat(32),secretAccessKey:'b'.repeat(64)};
  const expiresAtMs=f.options.expiresAtMs;
  const raw=archive.buildInternalTestArchiveCapabilities({approved:true,review,r2,expiresAtMs,nowMs:f.options.now()});
  assert(!raw.includes(r2.secretAccessKey));
  const target=archive.exactInternalTestArchive(review).target;
  const config={approved:true,review,currentReview:()=>current,rawCapabilities:raw,expiresAtMs,now:f.options.now,
    fetchImpl:async(url,o)=>{
      checks++;assert.equal(o.method,'GET');assert.equal(o.redirect,'error');
      const parsed=new URL(url);assert.equal(parsed.hostname,A.accountId+'.r2.cloudflarestorage.com');
      assert.equal(parsed.pathname,'/'+A.bucket+'/occasion-379-'+sha(data)+'.zip');
      assert.equal(parsed.searchParams.get('X-Amz-Expires'),'120');
      return new Response(data,{headers:{'content-length':String(data.length)}});
    }};
  const delivery=await archive.prepareInternalTestArchiveDelivery(config);
  return {archive,auth,createInternalTestPurchaseHttpBoundary,config,raw,delivery,target,data,review,
    invalidate:()=>{current=null;},checks:()=>checks};
}
test('exact archive readback, private capability pin, expiry and catalog substitution',async t=>{
  const f=fixture(t),a=await archiveFixture(t,f);
  assert.equal(a.checks(),1);assert(a.delivery.isCurrent());
  const wrong={...a.target,revision:{...a.target.revision,occasionId:'370'}};
  assert.equal(a.delivery.matches(wrong),false);assert.throws(()=>a.delivery.getExactCapability(wrong));
  assert.throws(()=>a.archive.exactInternalTestArchive({catalog:a.review.catalog}));
  for(const rawCapabilities of [a.raw+' ',JSON.stringify({...JSON.parse(a.raw),target:wrong}),
    JSON.stringify({...JSON.parse(a.raw),signatures:'AAAA'})])
    await assert.rejects(a.archive.prepareInternalTestArchiveDelivery({...a.config,rawCapabilities}));
  for(const fetchImpl of [async()=>new Response('wrong'),async()=>new Response(a.data,{status:206}),
    async()=>new Response(Buffer.alloc(a.data.length)),async()=>new Response(a.data,{headers:{'content-encoding':'gzip'}})])
    await assert.rejects(a.archive.prepareInternalTestArchiveDelivery({...a.config,fetchImpl}));
  f.advance(61000);assert(a.delivery.isCurrent());
  const cap=a.delivery.getExactCapability(a.target);assert(cap.expiresAtMs-f.options.now()<=120000);
  a.invalidate();assert(!a.delivery.isCurrent());assert.throws(()=>a.delivery.getExactCapability(a.target));
});
test('checkout readiness and grant require signed requests, approved exact archive, fresh ACK and durable ownership',async t=>{
  const f=fixture(t),a=await archiveFixture(t,f),W=a.auth;
  let checkoutOpen=true,count=0;
  const opts={...f.options,delivery:a.delivery,checkoutApproved:true,checkoutWindowOpen:async()=>checkoutOpen};
  const authority=await W.createInternalTestPurchaseAuthority(opts);
  await assert.rejects(W.createInternalTestPurchaseAuthority({...opts,databaseId:'18dd4f4c-20a6-414a-ac5e-e46c6085c18d',
    db:{...opts.db,databaseId:'18dd4f4c-20a6-414a-ac5e-e46c6085c18d'}}));
  await assert.rejects(W.createInternalTestPurchaseAuthority({...opts,delivery:{...a.delivery}}));
  await assert.rejects(W.createInternalTestPurchaseAuthority({...opts,checkoutApproved:false,checkoutWindowOpen:null}),/pin mismatch/);
  const host='internal-test.example.com',handler=a.createInternalTestPurchaseHttpBoundary({authorityHost:host,authority,admit:async()=>()=>{}});
  const http=(path,body)=>handler(new Request('https://'+host+'/internal-test/v1/'+path,
    {method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(body)}));
  async function prepare(operation,value=token,target=a.target){
    const download=operation==='DOWNLOAD',tokenHash=download?sha(value):'0'.repeat(64),nonce=sha('delivery-'+ ++count),
      base={target,publicKeySpki:spki,requestNonce:nonce};
    const issue={...base,...(download?{tokenHash}:{}),signature:signed(W.internalTestDeliveryIssueInput(fp,operation,target,nonce,tokenHash))};
    const path=download?'download':'checkout-ready',res=await http(path+'/challenge',issue);
    if(res.status!==200)return null;
    const c=await res.json(),request={...base,...(download?{token:value}:{}),challenge:c.challenge,
      signature:signed(W.internalTestDeliveryRequestInput(fp,operation,target,nonce,tokenHash,c.challenge))};
    return {request,submit:body=>http(path+(download?'/grant':'/check'),body??request)};
  }
  const no=await prepare('DOWNLOAD');assert(no);assert.equal((await no.submit()).status,403);
  assert.equal(f.calls().writes,0);
  checkoutOpen=false;assert.equal(await prepare('CHECKOUT_READY'),null);checkoutOpen=true;
  let p=await prepare('CHECKOUT_READY');assert(p);
  const bad=await p.submit({...p.request,signature:'00'.repeat(8)});assert.equal(bad.status,403);
  const ready=await (await p.submit()).json();assert.equal(ready.status,'TEST_CHECKOUT_READY');
  const rp=Buffer.from(ready.testReady.payload,'hex'),rs=Buffer.from(ready.testReady.signature,'hex');
  assert(verify('sha256',W.internalTestCheckoutReadySignatureInput(rp),receiptKey.publicKey,rs));
  assert(!verify('sha256',W.internalTestReceiptSignatureInput(rp),receiptKey.publicKey,rs));
  assert.equal(rp.toString('ascii').split('\n').at(-3),p.request.requestNonce);
  assert.equal(Number(rp.toString('ascii').split('\n').at(-1))-f.options.now(),30000);
  assert.equal((await p.submit()).status,403);
  const purchase=await f.proof(authority);
  const owned=f.readDecision(await authority.submit(purchase.request),purchase.request.requestNonce,'TEST_OWNED');
  assert.equal(await prepare('CHECKOUT_READY'),null);
  p=await prepare('DOWNLOAD');assert(p);
  assert.equal((await p.submit({...p.request,token:'different'})).status,403);
  const grant=await (await p.submit()).json();assert.equal(grant.status,'TEST_DOWNLOAD_GRANTED');
  const g=grant.testGrant,bytes=Buffer.from(g.proof.payload,'hex'),sig=Buffer.from(g.proof.signature,'hex');
  assert.deepEqual(g.target,a.target);
  assert(verify('sha256',W.internalTestDownloadGrantSignatureInput(bytes),receiptKey.publicKey,sig));
  assert(!verify('sha256',W.internalTestReceiptSignatureInput(bytes),receiptKey.publicKey,sig));
  const fields=bytes.toString('ascii').split('\n');
  assert.deepEqual(fields.slice(-6),[owned.source,String(owned.sequence),p.request.requestNonce,sha(g.url),
    String(f.options.now()),String(g.expiresAtMs)]);
  assert.deepEqual({url:g.url,expiresAtMs:g.expiresAtMs},a.delivery.getExactCapability(a.target));
  assert.equal((await p.submit()).status,403);
  p=await prepare('DOWNLOAD','different-token');assert.equal((await p.submit()).status,403);
  f.state('REFUNDED');p=await prepare('DOWNLOAD');assert.equal((await p.submit()).status,403);
  f.state('PURCHASED_ACKNOWLEDGED');p=await prepare('DOWNLOAD');assert.equal((await p.submit()).status,403);
  assert.equal(f.d.raw.prepare('SELECT verdict FROM maddono_internal_test_v1_decision').get().verdict,'TEST_DENIED');
  p=await prepare('DOWNLOAD');a.invalidate();assert.equal((await p.submit()).status,403);
  assert.equal(f.calls().writes,1);
  assert.equal(await prepare('DOWNLOAD'),null);
});

test('capability lease expires, and checkout remains separately disabled even with an approved archive',async t=>{
  const f=fixture(t),a=await archiveFixture(t,f);
  const authority=await a.auth.createInternalTestPurchaseAuthority({...f.options,delivery:a.delivery});
  assert.equal(authority.checkoutEnabled,false);assert.equal(authority.deliveryEnabled,true);
  assert.equal(await authority.issueCheckout({}),null);
  const p=await f.proof(authority);
  f.readDecision(await authority.submit(p.request),p.request.requestNonce,'TEST_OWNED');
  const target=a.target,requestNonce=sha('lease-close'),tokenHash=sha(token);
  const c=await authority.issueDownload({target,publicKeySpki:spki,requestNonce,tokenHash,
    signature:signed(a.auth.internalTestDeliveryIssueInput(fp,'DOWNLOAD',target,requestNonce,tokenHash))});
  assert(c);
  f.advance(f.options.expiresAtMs-f.options.now());
  assert(!a.delivery.isCurrent());assert.throws(()=>a.delivery.getExactCapability(target));
  const request={target,publicKeySpki:spki,requestNonce,token,challenge:c.challenge,
    signature:signed(a.auth.internalTestDeliveryRequestInput(fp,'DOWNLOAD',target,requestNonce,tokenHash,c.challenge))};
  const before=f.calls();assert.equal(await authority.submitDownload(request),null);assert.deepEqual(f.calls(),before);
});
