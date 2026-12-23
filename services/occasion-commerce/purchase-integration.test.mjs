import test from 'node:test';
import assert from 'node:assert/strict';
import {createHash,generateKeyPairSync,verify,sign} from 'node:crypto';
import {DatabaseSync} from 'node:sqlite';
import {createGooglePlayOccasionResolver} from './catalog-binding.mjs';
import {createGooglePlayPurchaseReader,isVerifiedGoogleObservation} from './google-play-read.mjs';
import {createOccasionLedger} from './occasion-ledger.mjs';
import {createOccasionDecisionIssuer} from './entitlement-decision.mjs';
import {createInstallationRequestGate,installationRequestInput} from './installation-request.mjs';

const fingerprint='sha256:'+'a'.repeat(64), other='sha256:'+'b'.repeat(64);
const binding={occasionId:370,packageId:'org.syriacplatform.occasion.370',entitlementId:'occasion-370',productId:'test_occasion_370',purchaseOptionId:'test-buy'};
const entry=(overrides={})=>({revision:{packageId:binding.packageId,occasionId:370,contentVersion:'sha256:'+'1'.repeat(64)},
  entitlementId:binding.entitlementId,androidProductId:binding.productId,availability:'AVAILABLE',accessType:'PAID',...overrides});
const cat=(entries=[entry()],channel='SANDBOX')=>({schemaVersion:1,channel,catalogSequence:1,entries});
const config=(acceptedCatalog=cat(),overrides={})=>({channel:acceptedCatalog.channel,
  storeAppId:acceptedCatalog.channel==='SANDBOX'?'org.syriacplatform.commerce.fixture':'org.syriacplatform',
  acceptedCatalog,retainedBindings:[binding],...overrides});
const selection=(fp=fingerprint,operation='CLAIM')=>({occasionId:370,installationKeyFingerprint:fp,operation});
const request=(token='opaque/local/token',fp=fingerprint,operation='CLAIM')=>({...selection(fp,operation),token});
const mockBody=(route,state='PURCHASED_UNACKNOWLEDGED')=>({...(route.scope.channel==='SANDBOX'?{testPurchaseContext:{fopType:'TEST'}}:{}),
  purchaseStateContext:{purchaseState:state==='CANCELLED'?'CANCELLED':state==='PENDING'?'PENDING':'PURCHASED'},
  obfuscatedExternalAccountId:route.correlation,
  productLineItem:[{productId:route.scope.productId,productOfferDetails:{purchaseOptionId:route.purchaseOptionId,quantity:1,
    refundableQuantity:state==='REFUNDED'?0:1,consumptionState:'CONSUMPTION_STATE_YET_TO_BE_CONSUMED'}}],
  purchaseCompletionTime:'2026-12-23T10:10:00Z',
  acknowledgementState:state==='PURCHASED_ACKNOWLEDGED'?'ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED':'ACKNOWLEDGEMENT_STATE_PENDING'});
const sourceKey=Buffer.alloc(32,8); // ephemeral local test key, never a production secret
function fixture({resolver=createGooglePlayOccasionResolver(config()),payload,fetchImpl}={}) {
  let calls=0;
  const reader=createGooglePlayPurchaseReader({resolver,sourceKey,getAccessToken:async()=> 'temporary-mock-access',
    fetchImpl:fetchImpl??(async(url,opts)=>{calls++;
      assert.equal(opts.method,'GET');assert.equal(opts.redirect,'error');assert.equal(opts.headers.Authorization,'Bearer temporary-mock-access');
      assert(url.startsWith('https://androidpublisher.googleapis.com/androidpublisher/v3/applications/'));
      assert(url.includes('/purchases/productsv2/tokens/'));
      return new Response(JSON.stringify(payload()),{status:200});})});
  return {resolver,reader,calls:()=>calls};
}
function sqliteBinding(path=':memory:') {
  const db=new DatabaseSync(path);
  return {db,prepare(sql){return {bind(...params){return {sql,params};}};},
    async batch(statements){
      db.exec('BEGIN IMMEDIATE');
      try{
        const results=statements.map(({sql,params})=>{
          const s=db.prepare(sql);
          if(s.columns().length)return {success:true,results:s.all(...params),meta:{changes:0}};
          const r=s.run(...params);return {success:true,results:[],meta:{changes:Number(r.changes)}};
        });
        db.exec('COMMIT');return results;
      }catch(e){db.exec('ROLLBACK');throw e;}
    },close(){db.close();}};
}

test('installation proof exact wire, challenge expiry, substitutions, and atomic one-time consumption',async()=>{
  const db=sqliteBinding(),resolver=createGooglePlayOccasionResolver(config());
  try {
    const key=generateKeyPairSync('ec',{namedCurve:'prime256v1'});
    const publicKeySpki=key.publicKey.export({format:'der',type:'spki'}).toString('hex');
    const fp='sha256:'+createHash('sha256').update(Buffer.from(publicKeySpki,'hex')).digest('hex');
    const token='verified-mock-token',hash=t=>createHash('sha256').update(t).digest('hex');
    const scope=resolver.resolve(selection(fp)).scope,requestNonce='c'.repeat(64);
    let calls=0,time=1000;
    const gate=createInstallationRequestGate({channel:'SANDBOX',db,resolver,now:()=>time,
      reconcile:async req=>{calls++;assert.deepEqual(req,{...request(token,fp),occasionId:'370',requestNonce});
        return {status:'MOCK_RECONCILED',signedDecision:null};}});
    await gate.initialize();
    const issue={occasionId:'370',publicKeySpki,operation:'CLAIM',requestNonce,tokenHash:hash(token)};
    const make=async()=>{
      const c=await gate.issue(issue);assert(c);
      const message=installationRequestInput(scope,'CLAIM',c.challenge,requestNonce,hash(token));
      const independent=['SyriacPlatform/Occasions/PurchaseRequest/v1','SANDBOX','GOOGLE_PLAY',
        'org.syriacplatform.commerce.fixture',binding.productId,'NON_CONSUMABLE',binding.packageId,'370',
        binding.entitlementId,fp,'CLAIM',c.challenge,requestNonce,hash(token)].join('\n');
      assert.equal(message.toString(),independent);
      return {occasionId:'370',publicKeySpki,operation:'CLAIM',requestNonce,challenge:c.challenge,
        token,signature:sign('sha256',message,key.privateKey).toString('hex')};
    };
    assert.equal(await gate.issue({...issue,productId:'substitute'}),null);
    assert.equal(await gate.issue({...issue,publicKeySpki:'ab'.repeat(91)}),null);
    const valid=await make();
    for(const changed of [{token:'other-token'},{operation:'RECHECK'},{requestNonce:'d'.repeat(64)},
      {occasionId:'379'},{signature:'00'.repeat(8)},{challenge:'a'.repeat(64)},{extra:true}]) {
      assert.equal((await gate.submit({...valid,...changed})).status,'REQUEST_REFUSED');
    }
    // A valid signature for a different token is still not the issued challenge binding.
    const changedToken='another',signedWrong={...valid,token:changedToken,signature:sign('sha256',
      installationRequestInput(scope,'CLAIM',valid.challenge,requestNonce,hash(changedToken)),key.privateKey).toString('hex')};
    assert.equal((await gate.submit(signedWrong)).status,'REQUEST_REFUSED');
    assert.equal(calls,0);
    const parallel=await Promise.all([gate.submit(valid),gate.submit(valid)]);
    assert.deepEqual(parallel.map(x=>x.status).sort(),['MOCK_RECONCILED','REQUEST_REFUSED']);
    assert.equal(calls,1);
    const expired=await make();time+=120;
    assert.equal((await gate.submit(expired)).status,'REQUEST_REFUSED');
    assert.equal(calls,1);
    const fresh=await make();
    assert.equal(db.db.prepare('SELECT count(*) n FROM occasion_commerce_v1_challenges').get().n,1);
    assert.equal((await gate.submit(fresh)).status,'MOCK_RECONCILED');
    assert.equal(calls,2);
  } finally {db.close();}
});
test('reviewed catalog identity survives revision, omission and withdrawal; no new checkout for absent entries',()=>{
  const r=createGooglePlayOccasionResolver(config()),route=r.resolve(selection());
  assert.equal(route.scope.storeAppId,'org.syriacplatform.commerce.fixture');
  assert.equal(route.scope.occasionId,'370');
  const raw=['SyriacPlatform/Occasions/GooglePlayCheckout/v1','SANDBOX','GOOGLE_PLAY',route.scope.storeAppId,
    binding.productId,'NON_CONSUMABLE',binding.packageId,'370',binding.entitlementId,fingerprint].join('\n');
  assert.equal(route.correlation,createHash('sha256').update(raw).digest('hex'));
  const newEntry=entry({revision:{...entry().revision,contentVersion:'sha256:'+'2'.repeat(64)}});
  assert.deepEqual(createGooglePlayOccasionResolver(config(cat([newEntry]))).resolve(selection()),route);
  for(const entries of [[],[entry({availability:'WITHDRAWN'})]]) {
    const retained=createGooglePlayOccasionResolver(config(cat(entries)));
    assert.equal(retained.resolve(selection()),null);
    assert.deepEqual(retained.resolve(selection(fingerprint,'RECHECK')),route);
  }
  assert.equal(r.resolve({...selection(),occasionId:379}),null);
  assert.throws(()=>r.resolve({...selection(),productId:'substitute'}));
});
test('reject remapping, duplicates, paid-to-free conversion and production fixture scope',()=>{
  for(const e of [entry({entitlementId:'other'}),entry({androidProductId:'other'}),entry({accessType:'FREE'}),
    entry({revision:{...entry().revision,occasionId:379}})])assert.throws(()=>createGooglePlayOccasionResolver(config(cat([e]))));
  assert.throws(()=>createGooglePlayOccasionResolver(config(cat([entry(),entry()]))));
  assert.throws(()=>createGooglePlayOccasionResolver(config(cat(),{retainedBindings:[binding,{...binding,occasionId:379}]})));
  assert.throws(()=>createGooglePlayOccasionResolver(config(cat([entry()],'PRODUCTION'),{storeAppId:'org.syriacplatform.commerce.fixture'})));
  const unapproved=createGooglePlayOccasionResolver(config(cat(),{retainedBindings:[]}));
  assert.equal(unapproved.resolve(selection()),null);
});
test('official-read route pin, safe token URL encoding, correlation and environment classification',async()=>{
  const resolver=createGooglePlayOccasionResolver(config());
  const route=resolver.resolve(selection());
  let seen;
  const f=fixture({resolver,fetchImpl:async(url,opts)=>{seen=url;assert.equal(opts.method,'GET');return new Response(JSON.stringify(mockBody(route)));}});
  const v=await f.reader.read(request());
  assert.equal(seen,'https://androidpublisher.googleapis.com/androidpublisher/v3/applications/org.syriacplatform.commerce.fixture/purchases/productsv2/tokens/opaque%2Flocal%2Ftoken');
  assert.equal(v.state,'PURCHASED_UNACKNOWLEDGED');
  assert(isVerifiedGoogleObservation(v.evidence));assert(!isVerifiedGoogleObservation({...v.evidence}));
  assert(!JSON.stringify(v).includes('opaque/local/token'));
  const prod=createGooglePlayOccasionResolver(config(cat([entry()],'PRODUCTION')));
  let body=mockBody(prod.resolve(selection()));
  const p=fixture({resolver:prod,payload:()=>body});
  assert.equal((await p.reader.read(request())).state,'PURCHASED_UNACKNOWLEDGED');
  body={...body,testPurchaseContext:{fopType:'TEST'}};
  assert.equal((await p.reader.read(request())).state,'ENVIRONMENT_MISMATCH');
  body={...body,testPurchaseContext:null};
  assert.equal((await p.reader.read(request())).state,'ENVIRONMENT_MISMATCH');
});
test('pending, cancellation and full refund distinguished; wrong option, scope, binding, missing quantities fail closed',async()=>{
  const res=createGooglePlayOccasionResolver(config()),route=res.resolve(selection());
  let body;const f=fixture({resolver:res,payload:()=>body});
  for(const state of ['PENDING','CANCELLED','REFUNDED','PURCHASED_ACKNOWLEDGED']) {
    body=mockBody(route,state);const r=await f.reader.read(request());
    assert.equal(r.state,state);assert.equal(!!r.evidence,state!=='PENDING');
  }
  const bad=[b=>delete b.testPurchaseContext,b=>b.obfuscatedExternalAccountId='0'.repeat(64),
    b=>b.productLineItem[0].productId='other',b=>b.productLineItem[0].productOfferDetails.purchaseOptionId='other',
    b=>b.productLineItem[0].productOfferDetails.quantity=2,b=>delete b.productLineItem[0].productOfferDetails.refundableQuantity,
    b=>b.productLineItem[0].productOfferDetails.offerId='discount',
    b=>b.productLineItem[0].productOfferDetails.consumptionState='CONSUMPTION_STATE_CONSUMED',
    b=>b.purchaseCompletionTime='2026-02-30T00:00:00Z',b=>b.acknowledgementState='UNKNOWN'];
  for(const mutate of bad){body=mockBody(route);mutate(body);assert.equal((await f.reader.read(request())).evidence,null);}
  const count=f.calls();assert.equal((await f.reader.read({...request(),productId:'other'})).state,'REJECTED_INPUT');
  assert.equal((await f.reader.read(request('GPA.123'))).state,'REJECTED_INPUT');assert.equal(f.calls(),count);
});
test('provider transport failures and invalid or oversized body do not emit evidence or secrets',async()=>{
  for(const fetchImpl of [async()=>new Response('{}',{status:401}),async()=>new Response('x'),
    async()=>new Response(' '.repeat(65537)),async()=>{throw Error('opaque/local/token private data');}]) {
    const f=fixture({fetchImpl});assert.deepEqual(await f.reader.read(request()),{state:'INDETERMINATE',evidence:null});
  }
});
test('durable verified receipts, one acknowledgement reservation, signed shared aggregate, multiple sources and terminal refunds',async()=>{
  const db=sqliteBinding();
  try {
    const ledger=createOccasionLedger({db,channel:'SANDBOX'});await ledger.initialize();
    const r=createGooglePlayOccasionResolver(config()),route=r.resolve(selection());
    let body;const f=fixture({resolver:r,payload:()=>body});
    const observe=async(state,token='first',fp=fingerprint)=>{
      body=mockBody(r.resolve(selection(fp)),state);return (await f.reader.read(request(token,fp))).evidence;
    };
    const unack=await observe('PURCHASED_UNACKNOWLEDGED');
    assert.equal((await ledger.record({...unack})).status,'LEDGER_REFUSED_OR_UNAVAILABLE');
    assert.equal(await ledger.reserveAcknowledgement(unack),false);
    assert.equal((await ledger.record(await observe('PURCHASED_ACKNOWLEDGED'))).status,'UNBOUND_ACKNOWLEDGED');
    assert.deepEqual(await ledger.record(unack),{status:'RECEIPT_COMMITTED',decision:null});
    assert.equal(await ledger.readCommittedDecision(route.scope),null);
    assert.deepEqual(await Promise.all([ledger.reserveAcknowledgement(unack),ledger.reserveAcknowledgement(unack)]),[true,false]);
    const ack=await observe('PURCHASED_ACKNOWLEDGED');
    const first=await ledger.record(ack);
    assert.equal(first.decision.check,'CONFIRMED_OWNED');assert.equal(first.decision.decisionSequence,1);
    // New coordinator over durable SQLite state, same exact shared signer.
    const reopened=createOccasionLedger({db,channel:'SANDBOX'});
    const pair=generateKeyPairSync('ec',{namedCurve:'prime256v1'});
    const issuer=createOccasionDecisionIssuer({channel:'SANDBOX',keyId:'local-authority',privateKey:pair.privateKey,
      readCommittedDecision:reopened.readCommittedDecision});
    const signed=await issuer({scope:route.scope,requestNonce:'a'.repeat(64)});
    const payload=Buffer.from(signed.payload,'hex');
    assert(payload.toString().includes('\n1\nCONFIRMED_OWNED\n'));
    assert(verify('sha256',Buffer.concat([Buffer.from('SyriacPlatform/Occasions/EntitlementDecision/v1\nSANDBOX\nlocal-authority\n'),payload]),
      pair.publicKey,Buffer.from(signed.signature,'hex')));
    assert.equal((await ledger.record(ack)).decision.decisionSequence,1);
    assert.equal((await ledger.record(unack)).status,'STALE_OBSERVATION');
    const second=await observe('PURCHASED_UNACKNOWLEDGED','second');
    await ledger.record(second);await ledger.reserveAcknowledgement(second);
    await ledger.record(await observe('PURCHASED_ACKNOWLEDGED','second'));
    const refund=await ledger.record(await observe('REFUNDED','first'));
    assert.equal(refund.decision.check,'CONFIRMED_OWNED');assert.equal(refund.decision.decisionSequence,1);
    assert.equal((await ledger.record(ack)).status,'SOURCE_REVOKED');
    assert.equal((await ledger.record(await observe('CANCELLED','second'))).decision.check,'CONFIRMED_DENIED');
    const denied=await reopened.readCommittedDecision(route.scope);
    assert.equal(denied.decisionSequence,2);
    const deniedSigned=await issuer({scope:route.scope,requestNonce:'b'.repeat(64)});
    assert(Buffer.from(deniedSigned.payload,'hex').toString().includes('\n2\nCONFIRMED_DENIED\n'));
    const third=await observe('PURCHASED_UNACKNOWLEDGED','third');
    await ledger.record(third);await ledger.reserveAcknowledgement(third);
    const restored=await ledger.record(await observe('PURCHASED_ACKNOWLEDGED','third'));
    assert.equal(restored.decision.check,'CONFIRMED_OWNED');assert.equal(restored.decision.decisionSequence,3);
    // Same opaque token with different fingerprint still maps to the same physical source.
    const conflict=await observe('PURCHASED_UNACKNOWLEDGED','third',other);
    assert.equal((await ledger.record(conflict)).status,'SOURCE_BINDING_REFUSED');
    assert.equal(await ledger.readCommittedDecision(conflict.scope),null);
    assert.equal((await createOccasionLedger({db,channel:'PRODUCTION'}).record(third)).status,'LEDGER_REFUSED_OR_UNAVAILABLE');
  }finally{db.close();}
});

test('combined reconciliation signs only fresh confirmed evidence; durable receipt precedes one external ack',async()=>{
  const {createGooglePlayPurchaseReconciler}=await import('./reconcile-purchase.mjs');
  const db=sqliteBinding();
  try{
    const ledger=createOccasionLedger({db,channel:'SANDBOX'});await ledger.initialize();
    const resolver=createGooglePlayOccasionResolver(config()),route=resolver.resolve(selection());
    let state='PURCHASED_UNACKNOWLEDGED',writes=0;
    const f=fixture({resolver,payload:()=>mockBody(route,state)});
    const pair=generateKeyPairSync('ec',{namedCurve:'prime256v1'});
    const c={reader:f.reader,ledger,channel:'SANDBOX',keyId:'authority-a',privateKey:pair.privateKey};
    const req={...request('automatic'),requestNonce:'c'.repeat(64)};
    const readOnly=createGooglePlayPurchaseReconciler(c);
    assert.equal((await readOnly(req)).status,'ACK_REQUIRED');
    assert.equal(await ledger.readCommittedDecision(route.scope),null);
    const full=createGooglePlayPurchaseReconciler({...c,acknowledge:async({scope,token})=>{
      writes++;assert.equal(token,'automatic');assert.deepEqual(scope,route.scope);
      const row=db.db.prepare('SELECT state,ack_attempts FROM occasion_commerce_v1_sources').get();
      assert.equal(row.state,'UNACKNOWLEDGED');assert.equal(row.ack_attempts,1);
      state='PURCHASED_ACKNOWLEDGED';
      throw Error('simulated lost response after provider commit');
    }});
    const ready=await full(req);assert.equal(ready.status,'CONFIRMED_OWNED');assert(ready.signedDecision);assert.equal(writes,1);
    assert.equal((await full(req)).status,'CONFIRMED_OWNED');assert.equal(writes,1);
    state='PENDING';assert.deepEqual(await full(req),{status:'PENDING',signedDecision:null});
    state='REFUNDED';assert.equal((await full(req)).status,'CONFIRMED_DENIED');
    state='PURCHASED_ACKNOWLEDGED';assert.equal((await full(req)).status,'SOURCE_REVOKED');
    // Ambiguous/no ack confirmation: no signature and no blind repetition.
    state='PURCHASED_UNACKNOWLEDGED';
    const failed=createGooglePlayPurchaseReconciler({...c,acknowledge:async()=>{writes++;return 204;}});
    const next={...req,token:'not-confirmed'};
    assert.equal((await failed(next)).status,'ACK_NOT_CONFIRMED');
    assert.equal((await failed(next)).status,'ACK_RECONCILIATION_REQUIRED');
    assert.equal(writes,2);
  }finally{db.close();}
});

test('paid download: fresh exact source, independent single-use proof, private content-addressed GET',async()=>{
  const {createPaidDownloadGate,downloadRequestInput}=await import('./paid-download.mjs');
  const db=sqliteBinding();
  try {
    const pair=generateKeyPairSync('ec',{namedCurve:'prime256v1'});
    const publicKeySpki=pair.publicKey.export({format:'der',type:'spki'}).toString('hex');
    const hash=s=>createHash('sha256').update(s).digest('hex');
    const fp='sha256:'+hash(Buffer.from(publicKeySpki,'hex'));
    const artifact={format:'ZIP',archiveSha256:'sha256:'+'3'.repeat(64),downloadSizeBytes:500,installedSizeBytes:1000};
    const paid=entry({releaseNumber:1,artifact}),initial=cat([paid]);let current=initial,time=1798010000;
    const resolver=createGooglePlayOccasionResolver(config(initial)),scope=resolver.resolve(selection(fp)).scope;
    const target={channel:'SANDBOX',catalogSequence:'1',revision:{...paid.revision,occasionId:'370'},
      entitlementId:paid.entitlementId,releaseNumber:'1',archiveSha256:artifact.archiveSha256};
    let state='PURCHASED_UNACKNOWLEDGED',afterRead=null,bodyRoute=resolver.resolve(selection(fp));
    const f=fixture({resolver,fetchImpl:async(url,opts)=>{
      assert.equal(opts.method,'GET');afterRead?.();
      return new Response(JSON.stringify(mockBody(bodyRoute,state)));
    }});
    const ledger=createOccasionLedger({db,channel:'SANDBOX'});await ledger.initialize();
    const r2={accountId:'a'.repeat(32),bucket:'unit-test-private',accessKeyId:'b'.repeat(32),secretAccessKey:'c'.repeat(64)};
    const gate=createPaidDownloadGate({channel:'SANDBOX',db,resolver,currentCatalog:()=>current,reader:f.reader,ledger,r2,now:()=>time});
    await gate.initialize();
    const token='mock-bound-token',requestNonce='d'.repeat(64);
    const issue={target,publicKeySpki,requestNonce,tokenHash:hash(token)};
    const make=async(tokenValue=token,which=target)=>{
      const c=await gate.issue({...issue,target:which,tokenHash:hash(tokenValue)});assert(c);
      const input=downloadRequestInput(scope,which,c.challenge,requestNonce,hash(tokenValue));
      assert.equal(input.toString(),['SyriacPlatform/Occasions/DownloadRequest/v1','SANDBOX','GOOGLE_PLAY',
        scope.storeAppId,scope.productId,'NON_CONSUMABLE',scope.packageId,'370',scope.entitlementId,fp,
        'SANDBOX','1',scope.packageId,'370',target.revision.contentVersion,scope.entitlementId,'1',target.archiveSha256,
        c.challenge,requestNonce,hash(tokenValue)].join('\n'));
      return {target:which,publicKeySpki,requestNonce,challenge:c.challenge,token:tokenValue,
        signature:sign('sha256',input,pair.privateKey).toString('hex')};
    };
    const refuse=async r=>assert.deepEqual(await gate.submit(r),{status:'DOWNLOAD_REFUSED',grant:null});
    const observed=async()=> (await f.reader.read(request(token,fp,'RECHECK'))).evidence;
    // No durable source or locally cached entitlement can authorize.
    state='PURCHASED_ACKNOWLEDGED';await refuse(await make());
    state='PURCHASED_UNACKNOWLEDGED';const unack=await observed();await ledger.record(unack);
    await refuse(await make());assert(await ledger.reserveAcknowledgement(unack));
    state='PURCHASED_ACKNOWLEDGED';await ledger.record(await observed());
    const valid=await make();
    for(const mutation of [{target:{...target,archiveSha256:'sha256:'+'4'.repeat(64)}},{token:'different'},
      {requestNonce:'e'.repeat(64)},{signature:'00'.repeat(8)},{extra:true}])await refuse({...valid,...mutation});
    const badPurchaseSignature=sign('sha256',installationRequestInput(scope,'RECHECK',valid.challenge,requestNonce,hash(token)),pair.privateKey).toString('hex');
    await refuse({...valid,signature:badPurchaseSignature});
    const parallel=await Promise.all([gate.submit(valid),gate.submit(valid)]);
    assert.deepEqual(parallel.map(x=>x.status).sort(),['DOWNLOAD_GRANTED','DOWNLOAD_REFUSED']);
    const grant=parallel.find(x=>x.grant).grant;
    assert.deepEqual(grant.target,target);assert.equal(grant.installationKeyFingerprint,fp);
    assert.equal(grant.requestNonce,requestNonce);assert.equal(grant.expiresInSeconds,120);
    assert.equal(Date.parse(grant.expiresAt),(time+120)*1000);
    const url=new URL(grant.url);
    assert.equal(url.hostname,r2.accountId+'.r2.cloudflarestorage.com');
    assert.equal(url.pathname,'/'+r2.bucket+'/occasion-370-'+'3'.repeat(64)+'.zip');
    assert.equal(url.searchParams.get('X-Amz-Expires'),'120');
    assert.equal(url.searchParams.get('X-Amz-Signature'),'ec71caae59ca974e08a71dc35180270f03cca87b2134abda58b7c203347a6e08');
    assert(!JSON.stringify(grant).includes(token));assert(!JSON.stringify(grant).includes(r2.secretAccessKey));
    // Exercise the same native HTTP schema through real signed gates, not
    // just the independent mock-router test. No network/network credentials.
    const {createCommerceHttpBoundary}=await import('./http-boundary.mjs');
    const {createGooglePlayPurchaseReconciler}=await import('./reconcile-purchase.mjs');
    const authority=generateKeyPairSync('ec',{namedCurve:'prime256v1'});
    const purchaseGate=createInstallationRequestGate({channel:'SANDBOX',db,resolver,
      reconcile:createGooglePlayPurchaseReconciler({reader:f.reader,ledger,channel:'SANDBOX',
        keyId:'local-http-authority',privateKey:authority.privateKey}),now:()=>time});
    await purchaseGate.initialize();
    const handler=createCommerceHttpBoundary({authorityHost:'commerce.example.test',purchaseGate,downloadGate:gate,
      admit:async()=>()=>{}});
    const post=async(path,body)=>{
      const res=await handler(new Request('https://commerce.example.test'+path,{method:'POST',
        headers:{'Content-Type':'application/json'},body:JSON.stringify(body)}));
      assert.equal(res.status,200);return res.json();
    };
    const purchase={occasionId:'370',publicKeySpki,operation:'RECHECK',requestNonce,tokenHash:hash(token)};
    const purchaseChallenge=await post('/v1/purchase/challenge',purchase);
    const purchaseMessage=installationRequestInput(scope,'RECHECK',purchaseChallenge.challenge,requestNonce,hash(token));
    const {tokenHash:unused,...purchaseBase}=purchase;
    const signedResponse=await post('/v1/purchase/reconcile',{...purchaseBase,challenge:purchaseChallenge.challenge,token,
      signature:sign('sha256',purchaseMessage,pair.privateKey).toString('hex')});
    assert.equal(signedResponse.status,'SIGNED_DECISION');
    const payload=Buffer.from(signedResponse.signedDecision.payload,'hex');
    assert(verify('sha256',Buffer.concat([Buffer.from('SyriacPlatform/Occasions/EntitlementDecision/v1\nSANDBOX\nlocal-http-authority\n'),payload]),
      authority.publicKey,Buffer.from(signedResponse.signedDecision.signature,'hex')));
    const httpChallenge=await post('/v1/download/challenge',issue);
    const httpMessage=downloadRequestInput(scope,target,httpChallenge.challenge,requestNonce,hash(token));
    const httpGrant=await post('/v1/download/grant',{target,publicKeySpki,requestNonce,challenge:httpChallenge.challenge,
      token,signature:sign('sha256',httpMessage,pair.privateKey).toString('hex')});
    assert.equal(httpGrant.status,'DOWNLOAD_GRANTED');assert.deepEqual(httpGrant.grant,grant);
    await refuse(await make('unbound-other-source'));
    const stale=await make();time+=120;await refuse(stale);
    for(const t of [{...target,catalogSequence:'2'},{...target,releaseNumber:'2'},
      {...target,revision:{...target.revision,occasionId:'379'}},{...target,archiveSha256:'sha256:'+'4'.repeat(64)},
      {...target,catalogSequence:1}])assert.equal(await gate.issue({...issue,target:t}),null);
    // Catalog changes between the proof and grant. No signing stale bytes.
    const delayed=await make();afterRead=()=>{current={...initial,catalogSequence:2};};
    await refuse(delayed);afterRead=null;current=initial;
    for(const e of [{...paid,availability:'WITHDRAWN'},{...paid,accessType:'FREE'},{...paid,androidProductId:'different'}]){
      current=cat([e]);assert.equal(await gate.issue(issue),null);
    }
    current=initial;
    state='PENDING';await refuse(await make());
    state='PURCHASED_ACKNOWLEDGED';bodyRoute=resolver.resolve(selection(other));await refuse(await make());
    bodyRoute=resolver.resolve(selection(fp));
    state='REFUNDED';await refuse(await make());
    assert.equal((await ledger.readCommittedDecision(scope)).check,'CONFIRMED_DENIED');
    state='PURCHASED_ACKNOWLEDGED';await refuse(await make()); // no resurrection from stale observation
    assert.equal(db.db.prepare('SELECT ack_attempts FROM occasion_commerce_v1_sources').get().ack_attempts,1);
  } finally {db.close();}
});
