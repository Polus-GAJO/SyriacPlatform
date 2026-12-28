import test from 'node:test';
import assert from 'node:assert/strict';
import {createHash,generateKeyPairSync,sign,verify} from 'node:crypto';
import {mkdtempSync,readdirSync,copyFileSync,readFileSync,writeFileSync,rmSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {join} from 'node:path';
import {fileURLToPath,pathToFileURL} from 'node:url';
import {DatabaseSync} from 'node:sqlite';
import {Readable} from 'node:stream';
import {rpcFixture} from '../../tools/occasion-production/test-support/rpc-fixture.mjs';

// Exercise the positive production-shaped composition under an ephemeral
// test publisher in a disposable module directory. The real pin and actual
// modules are never modified, no real publisher key or service is accessed.
// The production API has no substitute-key argument or test switch.
test('synthetic isolated publisher: full readback then paid purchase, restored binding, private grant, refund and stale review refused',async t=>{
  const scratch=mkdtempSync(join(tmpdir(),'syriac-prod-paid-'));
  t.after(()=>rmSync(scratch,{recursive:true,force:true}));
  const source=fileURLToPath(new URL('./',import.meta.url));
  for(const name of readdirSync(source)){
    if((name.endsWith('.mjs')&&!name.endsWith('.test.mjs'))||name==='production-publisher-pin.json')
      copyFileSync(join(source,name),join(scratch,name));
  }
  const publisher=generateKeyPairSync('ec',{namedCurve:'prime256v1'}),spki=publisher.publicKey.export({format:'der',type:'spki'});
  const hash=b=>'sha256:'+createHash('sha256').update(b).digest('hex');
  const pinFile=join(scratch,'production-publisher-pin.json'),pin=JSON.parse(readFileSync(pinFile,'utf8'));
  const verifierFile=join(scratch,'production-catalog-review.mjs');
  const originalVerifier=readFileSync(verifierFile,'utf8');
  assert.equal(originalVerifier.split(pin.spkiSha256).length,2);
  writeFileSync(verifierFile,originalVerifier.replace(pin.spkiSha256,hash(spki)));
  writeFileSync(pinFile,JSON.stringify({...pin,publicKeySpkiHex:spki.toString('hex'),spkiSha256:hash(spki)}));
  const load=name=>import(pathToFileURL(join(scratch,name)).href);
  const {verifyProductionCatalogReview,catalogSigningInput}=await load('production-catalog-review.mjs');
  const {prepareProductionArchivePublication,PRODUCTION_ARCHIVE_BUCKET}=await load('production-archive-publication.mjs');
  const {createProductionPaidPolicy}=await load('production-paid-policy.mjs');
  const {createProductionCommerceAuthority}=await load('production-authority.mjs');
  const {installationRequestInput}=await load('installation-request.mjs');
  const {productionCheckoutReadyRequestInput,productionCheckoutReadyResponseInput,productionCheckoutReadyPayload}=await load('production-checkout-readiness.mjs');
  const {freeDownloadRequestInput}=await load('free-download.mjs');
  const {createProductionGooglePlayPurchaseReader,createGooglePlayPurchaseReader}=await load('google-play-read.mjs');
  const {createProductionOccasionLedger,createOccasionLedger}=await load('occasion-ledger.mjs');
  const {createProductionRestoreIntegrityAdmission,restoreIntegrityRequestHash,installationAdmissionInput,installationIntegrityRequestHash}=await load('play-integrity-admission.mjs');
  const {createProductionPurchaseRestoreGate,restoreRequestInput}=await load('purchase-restore.mjs');
  const {createProductionPaidDownloadGate,createPaidDownloadGate,downloadRequestInput}=await load('paid-download.mjs');

  const app='org.syriacplatform',channel='PRODUCTION',accountId='a'.repeat(32);
  const data=Buffer.from('Synthetic TEST ONLY object archive bytes.');
  const e=(id,paid)=>({revision:{packageId:'org.syriacplatform.occasion'+id,occasionId:id,contentVersion:hash(Buffer.from('content'+id))},
    entitlementId:'occasion-'+id,title:'Synthetic test fixture '+id,displayOrder:id,releaseNumber:1,
    artifact:{format:'ZIP',archiveSha256:hash(data),downloadSizeBytes:data.length,installedSizeBytes:100},
    compatibility:{targetSchemaVersion:'1.0',minimumCoreVersion:'1.0.0'},accessType:paid?'PAID':'FREE',availability:'AVAILABLE',
    ...(paid?{androidProductId:'occasion_'+id}:{})});
  const free=e(370,false),paid=e(379,true);
  const envelope=(sequence,entries)=>{
    const payload=Buffer.from(JSON.stringify({schemaVersion:1,channel,catalogSequence:sequence,entries}));
    return {keyId:pin.keyId,payload,signature:sign('sha256',catalogSigningInput(channel,pin.keyId,payload),publisher.privateKey)};
  };
  const first=envelope(1,[free,paid]);
  let review=verifyProductionCatalogReview({initialSequence:1,minimumCurrentSequence:1,envelopes:[first]});
  let reads=0;
  const openPrivateObject=async req=>{
    reads++;assert.equal(req.accountId,accountId);assert.equal(req.bucket,PRODUCTION_ARCHIVE_BUCKET);
    assert.match(req.objectKey,/^occasion-(370|379)-[a-f0-9]{64}\.zip$/);
    return {objectKey:req.objectKey,declaredBytes:data.length,body:Readable.from([data])};
  };
  const policy=await prepareProductionArchivePublication({review,authorPublicationApproved:true,
    accountId,bucket:PRODUCTION_ARCHIVE_BUCKET,openPrivateObject});
  assert.equal(reads,2);

  const binding={occasionId:'379',packageId:paid.revision.packageId,entitlementId:paid.entitlementId,
    productId:'occasion_379',purchaseOptionId:'fixture-test-buy'};
  const makePolicy={review,publicationPolicy:policy,retainedBindings:[binding],accountId,bucket:PRODUCTION_ARCHIVE_BUCKET,
    productionCommerceApproved:true,currentReview:()=>review};
  assert.throws(()=>createProductionPaidPolicy({...makePolicy,productionCommerceApproved:false}));
  assert.throws(()=>createProductionPaidPolicy({...makePolicy,publicationPolicy:()=>true}));
  assert.throws(()=>createProductionPaidPolicy({...makePolicy,retainedBindings:[{...binding,productId:'fixture_library_990012'}]}));
  assert.throws(()=>createProductionPaidPolicy({...makePolicy,retainedBindings:[]}));
  assert.throws(()=>createProductionPaidPolicy({...makePolicy,retainedBindings:[binding,binding]}));
  const paidPolicy=createProductionPaidPolicy(makePolicy);
  assert.equal(paidPolicy.resolver.resolve({occasionId:'370',installationKeyFingerprint:hash(data),operation:'CLAIM'}),null);
  const sqlite=()=>{
    const sql=new DatabaseSync(':memory:');t.after(()=>sql.close());
    return {sql,prepare:s=>({bind:(...args)=>()=>{
      const stmt=sql.prepare(s);
      return stmt.columns().length?{success:true,results:stmt.all(...args),meta:{changes:0}}:
        {success:true,results:[],meta:{changes:Number(stmt.run(...args).changes)}};
    }}),async batch(ops){sql.exec('BEGIN IMMEDIATE');try{const r=ops.map(fn=>fn());sql.exec('COMMIT');return r;}
      catch(e){sql.exec('ROLLBACK');throw e;}}};
  };
  const db=sqlite(),ledger=createProductionOccasionLedger({db,policy:paidPolicy,now:()=>1798376000});
  await ledger.initialize();
  await assert.rejects(()=>createOccasionLedger({db,channel:'SANDBOX',enableRestoreOrigins:true,enableRestoreEntitlements:true}).initialize());
  const old=sqlite();await createOccasionLedger({db:old,channel:'SANDBOX',enableRestoreOrigins:true,enableRestoreEntitlements:true}).initialize();
  await assert.rejects(()=>createProductionOccasionLedger({db:old,policy:paidPolicy}).initialize());
  await t.test('retry schema refuses the earlier single-attempt production candidate without migration',async()=>{
    const preRetry=sqlite(),{SQL}=await load('commerce-sql.mjs');
    preRetry.sql.exec(SQL.sourcesSchema);
    preRetry.sql.exec(SQL.decisionsSchema);
    preRetry.sql.exec(SQL.productionLedgerModeSchema);
    preRetry.sql.exec("INSERT INTO occasion_commerce_v1_mode(singleton,mode) VALUES(1,'PRODUCTION_RESTORED')");
    preRetry.sql.prepare("INSERT INTO occasion_commerce_v1_sources(source_id,scope_id,state,ack_attempts) VALUES(?,?,'UNACKNOWLEDGED',1)")
      .run('a'.repeat(64),'b'.repeat(64));
    const snapshot=preRetry.sql.prepare('SELECT * FROM occasion_commerce_v1_sources').all();
    await assert.rejects(()=>createProductionOccasionLedger({db:preRetry,policy:paidPolicy}).initialize());
    assert.deepEqual(preRetry.sql.prepare('SELECT * FROM occasion_commerce_v1_sources').all(),snapshot);
    assert.equal(preRetry.sql.prepare("SELECT count(*) n FROM pragma_table_info('occasion_commerce_v1_sources') WHERE name='ack_last_attempt'").get().n,0);
  });
  const device=()=>{
    const key=generateKeyPairSync('ec',{namedCurve:'prime256v1'});
    const spki=key.publicKey.export({format:'der',type:'spki'}).toString('hex');
    return {key,spki,fingerprint:hash(Buffer.from(spki,'hex'))};
  };
  const original=device(),restored=device(),unassociated=device();
  const selection=d=>({occasionId:'379',installationKeyFingerprint:d.fingerprint,operation:'RECHECK'});
  const route=paidPolicy.resolver.resolve(selection(original)),token='synthetic-not-a-real-purchase-token';
  let state='UNACK',playReads=0,testContext=false;
  const mockPurchase=()=>({...(testContext?{testPurchaseContext:{fopType:'TEST'}}:{}),
    obfuscatedExternalAccountId:route.correlation,purchaseStateContext:{purchaseState:'PURCHASED'},
    productLineItem:[{productId:route.scope.productId,productOfferDetails:{purchaseOptionId:route.purchaseOptionId,
      quantity:1,refundableQuantity:state==='REFUND'?0:1,consumptionState:'CONSUMPTION_STATE_YET_TO_BE_CONSUMED'}}],
    purchaseCompletionTime:'2026-12-23T10:10:00Z',
    acknowledgementState:state==='UNACK'?'ACKNOWLEDGEMENT_STATE_PENDING':'ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED'});
  const readConfig={policy:paidPolicy,sourceKey:Buffer.alloc(32,5),getAccessToken:async()=>'mock-play',
    fetchImpl:async(url,options)=>{
      playReads++;assert.equal(options.method,'GET');
      assert.equal(url,'https://androidpublisher.googleapis.com/androidpublisher/v3/applications/'+app+'/purchases/productsv2/tokens/'+token);
      return new Response(JSON.stringify(mockPurchase()));
    }};
  const reader=createProductionGooglePlayPurchaseReader(readConfig);
  const generic=createGooglePlayPurchaseReader({...readConfig,resolver:paidPolicy.resolver});
  const read=()=>reader.read({...selection(original),token});
  testContext=true;assert.equal((await read()).state,'ENVIRONMENT_MISMATCH');testContext=false;
  assert.equal((await ledger.record((await generic.read({...selection(original),token})).evidence)).status,'LEDGER_REFUSED_OR_UNAVAILABLE');
  const unack=(await read()).evidence;
  assert.equal((await ledger.record(unack)).status,'RECEIPT_COMMITTED');
  assert.deepEqual(await ledger.reserveAcknowledgement(unack),{at:1798376000});assert.equal(await ledger.reserveAcknowledgement(unack),false);
  state='ACK';assert.equal((await ledger.record((await read()).evidence)).status,'RECEIPT_COMMITTED');
  const t0=1798376000,cert=Buffer.alloc(32,0xc2),authority=generateKeyPairSync('ec',{namedCurve:'prime256v1'});
  let verdict,integrityCalls=0,admit=true;
  const integrity=createProductionRestoreIntegrityAdmission({policy:paidPolicy,channel,storeAppId:app,
    certificateSha256Hex:[cert.toString('hex')],allowedVersionCodes:['17'],getAccessToken:async()=>'mock-integrity',
    now:()=>t0*1000,fetchImpl:async(url,options)=>{
      integrityCalls++;assert.equal(url,'https://playintegrity.googleapis.com/v1/'+app+':decodeIntegrityToken');
      assert.equal(options.method,'POST');return new Response(JSON.stringify(verdict));
    }});
  const config={policy:paidPolicy,db,reader,ledger,integrity,receiptAuthority:{keyId:'occasion-production-entitlement-v1',privateKey:authority.privateKey},now:()=>t0};
  assert.throws(()=>createProductionPurchaseRestoreGate({...config,reader:generic}));
  assert.throws(()=>createProductionPurchaseRestoreGate({...config,receiptAuthority:{...config.receiptAuthority,privateKey:publisher.privateKey}}));
  const gate=createProductionPurchaseRestoreGate(config);await gate.initialize();
  const r2={accountId,bucket:PRODUCTION_ARCHIVE_BUCKET,accessKeyId:'b'.repeat(32),secretAccessKey:'c'.repeat(64)};
  const downloadConfig={policy:paidPolicy,db,reader,ledger,r2,now:()=>t0,
    installationAdmitted:async a=>admit&&a.channel===channel&&a.storeAppId===app&&[original,restored,unassociated].some(d=>a.installationKeyFingerprint===d.fingerprint)};
  assert.throws(()=>createProductionPaidDownloadGate({...downloadConfig,r2:{...r2,bucket:'syriacplatform-sandbox'}}));
  assert.throws(()=>createProductionPaidDownloadGate({...downloadConfig,policy:{...paidPolicy}}));
  assert.throws(()=>createPaidDownloadGate({channel:'PRODUCTION'}));
  const download=createProductionPaidDownloadGate(downloadConfig);await download.initialize();
  let serial=0;
  const nonce=()=>hash(Buffer.from('nonce-'+ ++serial)).slice(7);
  const tokenHash=hash(Buffer.from(token)).slice(7);
  const scope=d=>paidPolicy.resolver.resolve(selection(d)).scope;
  const restore=async (d,issue=request=>gate.issue(request),at=t0)=>{
    const req={occasionId:'379',publicKeySpki:d.spki,requestNonce:nonce(),tokenHash};
    const challenge=await issue(req);assert(challenge);
    const b={scope:scope(d),operation:'RESTORE',challenge:challenge.challenge,requestNonce:req.requestNonce,tokenHash};
    verdict={tokenPayloadExternal:{requestDetails:{requestPackageName:app,requestHash:restoreIntegrityRequestHash(b),
      timestampMillis:String(at*1000)},appIntegrity:{packageName:app,appRecognitionVerdict:'PLAY_RECOGNIZED',
      certificateSha256Digest:[cert.toString('base64url')],versionCode:'17'},accountDetails:{appLicensingVerdict:'LICENSED'},
      deviceIntegrity:{deviceRecognitionVerdict:['MEETS_DEVICE_INTEGRITY']}}};
    const {tokenHash:ignored,...rest}=req;
    return {...rest,challenge:challenge.challenge,token,integrityToken:'synthetic-integrity',
      signature:sign('sha256',restoreRequestInput(b),d.key.privateKey).toString('hex')};
  };
  const target={channel,catalogSequence:'1',revision:{...paid.revision,occasionId:'379'},
    entitlementId:paid.entitlementId,releaseNumber:'1',archiveSha256:paid.artifact.archiveSha256};
  const grant=async d=>{
    const req={target,publicKeySpki:d.spki,requestNonce:nonce(),tokenHash};
    const c=await download.issue(req);assert(c);
    const {tokenHash:ignored,...rest}=req;
    return download.submit({...rest,challenge:c.challenge,token,signature:sign('sha256',
      downloadRequestInput(scope(d),target,c.challenge,req.requestNonce,tokenHash),d.key.privateKey).toString('hex')});
  };
  assert.equal((await grant(original)).status,'DOWNLOAD_GRANTED');
  const readsBefore=playReads;assert.equal((await grant(unassociated)).grant,null);assert.equal(playReads,readsBefore);
  const wrong=await restore(restored);verdict.tokenPayloadExternal.appIntegrity.packageName='org.syriacplatform.sandbox.commerce';
  assert.equal((await gate.submit(wrong)).status,'RESTORE_REFUSED');
  const proof=await restore(restored),receipt=await gate.submit(proof);
  assert.equal(receipt.status,'CONFIRMED_OWNED');assert.equal(receipt.testOnly,false);
  assert.equal(receipt.permitsAcknowledgement,false);assert.equal(receipt.permitsOccasionDownload,false);
  const signed=receipt.signedDecision;
  assert(verify('sha256',Buffer.concat([Buffer.from('SyriacPlatform/Occasions/EntitlementDecision/v1\nPRODUCTION\n'+signed.keyId+'\n'),Buffer.from(signed.payload,'hex')]),
    authority.publicKey,Buffer.from(signed.signature,'hex')));
  assert.equal((await gate.submit(proof)).status,'RESTORE_REFUSED');
  assert.equal(integrityCalls,2);
  const granted=await grant(restored);
  assert.equal(granted.status,'DOWNLOAD_GRANTED');assert.equal(granted.grant.expiresInSeconds,120);
  assert.equal(new URL(granted.grant.url).pathname,'/'+PRODUCTION_ARCHIVE_BUCKET+'/occasion-379-'+paid.artifact.archiveSha256.slice(7)+'.zip');
  assert.equal((await ledger.readCommittedDecision(scope(restored))).check,'CONFIRMED_OWNED');
  assert.equal(db.sql.prepare('SELECT count(*) n FROM occasion_commerce_v1_sources').get().n,1);
  assert.equal(db.sql.prepare('SELECT ack_attempts FROM occasion_commerce_v1_sources').get().ack_attempts,1);
  admit=false;assert.equal(await download.issue({target,publicKeySpki:restored.spki,requestNonce:nonce(),tokenHash}),null);admit=true;
  state='REFUND';assert.equal((await grant(restored)).grant,null);
  assert.equal((await ledger.readCommittedDecision(scope(restored))).check,'CONFIRMED_DENIED');
  assert.equal((await ledger.readCommittedDecision(scope(original))).check,'CONFIRMED_DENIED');
  const denied=await gate.submit(await restore(restored));assert.equal(denied.status,'CONFIRMED_DENIED');
  assert.equal((await gate.submit(await restore(unassociated))).status,'RESTORE_REFUSED');
  let host;
  await t.test('production composition: isolated pin, read-only default, fixed acknowledgement POST, recovery, both downloads and fresh restore over HTTPS',async()=>{
    const fixture=rpcFixture(t),hostDb={...fixture.client,sql:fixture.sql},databaseId=hostDb.databaseId;
    let acks=0,ackTokenReads=0,ackMode='NO_CHANGE',admissions=0,releases=0,allowBudget=true,writeWindow=false,hostNow=t0,hostIntegrityCalls=0;
    state='UNACK';
    const hostConfig={authorityApproved:true,authorityHost:'commerce.example.invalid',databaseId,db:hostDb,
      policy:paidPolicy,publicationPolicy:policy,receiptAuthority:config.receiptAuthority,sourceKey:readConfig.sourceKey,r2,
      installationAllowed:downloadConfig.installationAdmitted,
      admit:async()=>{admissions++;return allowBudget?()=>{releases++;}:null;},
      getPublisherAccessToken:readConfig.getAccessToken,fetchPublisher:readConfig.fetchImpl,
      getIntegrityAccessToken:async()=>'mock-integrity',fetchIntegrity:async(url,options)=>{hostIntegrityCalls++;assert.equal(url,'https://playintegrity.googleapis.com/v1/'+app+':decodeIntegrityToken');assert.equal(options.method,'POST');return new Response(JSON.stringify(verdict));},
      certificateSha256Hex:[cert.toString('hex')],allowedVersionCodes:['17'],now:()=>hostNow};
    const invoke=async(path,body)=>host(new Request('https://commerce.example.invalid'+path,{method:'POST',
      headers:{'Content-Type':'application/json'},body:JSON.stringify(body)}));
    const json=async(path,body)=>{const result=await invoke(path,body);assert.equal(result.status,200);return result.json();};
    const enrollment=async d=>{
      const req={publicKeySpki:d.spki,requestNonce:nonce()};
      const c=await json('/v1/installation/challenge',req);
      const binding={channel,storeAppId:app,installationKeyFingerprint:d.fingerprint,challenge:c.challenge,requestNonce:req.requestNonce};
      verdict={tokenPayloadExternal:{requestDetails:{requestPackageName:app,requestHash:installationIntegrityRequestHash(binding),
        timestampMillis:String(hostNow*1000)},appIntegrity:{packageName:app,appRecognitionVerdict:'PLAY_RECOGNIZED',
        certificateSha256Digest:[cert.toString('base64url')],versionCode:'17'},accountDetails:{appLicensingVerdict:'LICENSED'},
        deviceIntegrity:{deviceRecognitionVerdict:['MEETS_DEVICE_INTEGRITY']}}};
      return {...req,challenge:c.challenge,signature:sign('sha256',installationAdmissionInput(binding),d.key.privateKey).toString('hex'),
        integrityToken:'synthetic-installation-integrity'};
    };
    const checkout=async(operation)=>{
      const req={occasionId:'379',publicKeySpki:original.spki,requestNonce:nonce(),operation,tokenHash};
      const c=await json('/v1/purchase/challenge',req);
      const {tokenHash:ignored,...rest}=req;
      return {...rest,challenge:c.challenge,token,signature:sign('sha256',
        installationRequestInput(scope(original),operation,c.challenge,req.requestNonce,tokenHash),original.key.privateKey).toString('hex')};
    };
    const getAcknowledgementAccessToken=async()=>{
      ackTokenReads++;
      if(ackMode==='CLOSE')writeWindow=false;
      if(ackMode==='LATE')hostNow+=31;
      return 'mock-dedicated-write-token';
    };
    const fetchAcknowledgement=async(url,options)=>{
      assert.equal(url,'https://androidpublisher.googleapis.com/androidpublisher/v3/applications/'+app+
        '/purchases/products/occasion_379/tokens/'+token+':acknowledge');
      assert.equal(options.method,'POST');assert.equal(options.redirect,'error');
      assert.deepEqual(options.headers,{Authorization:'Bearer mock-dedicated-write-token','Content-Type':'application/json'});
      assert.equal(options.body,'{}');assert(options.signal instanceof AbortSignal);assert(!options.signal.aborted);
      assert.equal(state,'UNACK');assert(writeWindow);
      assert.equal(hostDb.sql.prepare('SELECT ack_last_attempt FROM occasion_commerce_v1_sources').get().ack_last_attempt,hostNow);
      acks++;
      if(ackMode==='LOST_RESPONSE'){state='ACK';throw Error('synthetic response lost after provider accepted');}
      if(ackMode==='FAIL')throw Error('synthetic transport failure before provider accepted');
      assert.equal(ackMode,'NO_CHANGE');
      return new Response(null,{status:204});
    };
    const writeConfig={acknowledgementApproved:true,getAcknowledgementAccessToken,fetchAcknowledgement,
      acknowledgementWindowOpen:async()=>writeWindow};
    await assert.rejects(()=>createProductionCommerceAuthority({...hostConfig,authorityApproved:false}));
    await assert.rejects(()=>createProductionCommerceAuthority({...hostConfig,acknowledgePurchase:async()=>{}}));
    await assert.rejects(()=>createProductionCommerceAuthority({...hostConfig,...writeConfig,acknowledgePurchase:async()=>{}}));
    await assert.rejects(()=>createProductionCommerceAuthority({...hostConfig,getAcknowledgementAccessToken}));
    await assert.rejects(()=>createProductionCommerceAuthority({...hostConfig,...writeConfig,acknowledgementApproved:false}));
    await assert.rejects(()=>createProductionCommerceAuthority({...hostConfig,acknowledgementApproved:true}));
    await assert.rejects(()=>createProductionCommerceAuthority({...hostConfig,databaseId:'a616d62b-c5c1-4c57-b6ff-1a63653997a1'}));
    host=await createProductionCommerceAuthority(hostConfig);
    const claimReq={occasionId:'379',publicKeySpki:original.spki,requestNonce:nonce(),operation:'CLAIM',tokenHash};
    assert.equal((await invoke('/v1/purchase/challenge',claimReq)).status,403);assert.equal(acks,0);
    assert.equal((await invoke('/v1/fixture/readiness',{})).status,404);
    // Extra host allowance alone never admits an installation.
    assert.equal((await invoke('/v1/purchase/challenge',{...claimReq,operation:'RECHECK'})).status,403);
    const beforeEnrollment=hostIntegrityCalls;
    const originalProof=await enrollment(original);
    assert.equal((await invoke('/v1/installation/admit',{...originalProof,publicKeySpki:restored.spki})).status,403);
    assert.equal((await invoke('/v1/installation/admit',{...originalProof,requestNonce:nonce()})).status,403);
    assert.equal(hostIntegrityCalls,beforeEnrollment);
    const parallel=await Promise.all([invoke('/v1/installation/admit',originalProof),invoke('/v1/installation/admit',originalProof)]);
    assert.deepEqual(parallel.map(x=>x.status).sort(),[200,403]);
    assert.equal(hostIntegrityCalls,beforeEnrollment+1);
    assert.deepEqual(await parallel.find(x=>x.status===200).json(),{status:'INSTALLATION_ADMITTED',expiresAt:hostNow+900});
    for(const mutate of [
      p=>{p.appIntegrity.packageName='org.syriacplatform.sandbox.commerce';},
      p=>{p.appIntegrity.certificateSha256Digest=['a'.repeat(43)];},
      p=>{p.appIntegrity.versionCode='16';},
      p=>{p.accountDetails.appLicensingVerdict='UNLICENSED';},
      p=>{p.deviceIntegrity.deviceRecognitionVerdict=[];},
      p=>{p.requestDetails.timestampMillis=String((hostNow-121)*1000);},
      p=>{p.requestDetails.requestHash='0'.repeat(64);}
    ]){
      const wrong=await enrollment(unassociated);mutate(verdict.tokenPayloadExternal);
      assert.equal((await invoke('/v1/installation/admit',wrong)).status,403);
      assert.equal((await invoke('/v1/installation/admit',wrong)).status,403);
    }
    assert.equal((await invoke('/v1/purchase/challenge',{...claimReq,operation:'RECHECK',publicKeySpki:unassociated.spki})).status,403);
    assert.equal(hostDb.sql.prepare('SELECT count(*) n FROM occasion_commerce_v1_installation_admissions').get().n,1);
    assert.equal(hostDb.sql.prepare('SELECT count(*) n FROM occasion_commerce_v1_sources').get().n,0);
    assert.equal(hostDb.sql.prepare('SELECT count(*) n FROM occasion_commerce_v1_decisions').get().n,0);
    allowBudget=false;const before=playReads;
    assert.equal((await invoke('/v1/purchase/challenge',{...claimReq,operation:'RECHECK'})).status,429);
    allowBudget=true;assert.equal(playReads,before);
    // Readiness is a separate opt-in, not a claim or ownership observation.
    const readyPath='/v1/checkout-ready/challenge',checkPath='/v1/checkout-ready/check';
    const readyReq={target,publicKeySpki:original.spki,purchaseOptionId:binding.purchaseOptionId,requestNonce:nonce()};
    assert.equal((await invoke(readyPath,readyReq)).status,404);
    assert.equal((await invoke(checkPath,{})).status,404);
    await assert.rejects(()=>createProductionCommerceAuthority({...hostConfig,checkoutReadinessApproved:true,checkoutWindowOpen:()=>true}));
    let checkoutOpen=false;
    const readyHost={...hostConfig,...writeConfig,checkoutReadinessApproved:true,
      checkoutWindowOpen:async selected=>{assert.deepEqual(selected.scope,scope(original));assert.deepEqual(selected.target,target);
        assert.equal(selected.purchaseOptionId,binding.purchaseOptionId);return checkoutOpen;}};
    host=await createProductionCommerceAuthority(readyHost);
    const proofFor=async (req={...readyReq,requestNonce:nonce()})=>{
      const c=await json(readyPath,req);
      const input=productionCheckoutReadyRequestInput(scope(original),req.target,req.purchaseOptionId,c.challenge,req.requestNonce);
      return {...req,challenge:c.challenge,signature:sign('sha256',input,original.key.privateKey).toString('hex')};
    };
    assert.equal((await invoke(readyPath,readyReq)).status,403);
    writeWindow=true;
    assert.equal((await invoke(readyPath,readyReq)).status,403);
    checkoutOpen=true;
    const readyReads=playReads,readyIntegrity=hostIntegrityCalls;
    for(const bad of [{...readyReq,purchaseOptionId:'wrong-buy'},{...readyReq,target:{...target,catalogSequence:'2'}},
      {...readyReq,target:{...target,archiveSha256:hash(Buffer.from('wrong'))}},
      {...readyReq,publicKeySpki:unassociated.spki},{...readyReq,token:'not allowed'}]){
      assert.equal((await invoke(readyPath,bad)).status,403);
    }
    const readyProof=await proofFor();
    assert.equal((await invoke(checkPath,{...readyProof,requestNonce:nonce()})).status,403);
    assert.equal((await invoke(checkPath,{...readyProof,signature:sign('sha256',Buffer.from('wrong'),original.key.privateKey).toString('hex')})).status,403);
    const race=await Promise.all([invoke(checkPath,readyProof),invoke(checkPath,readyProof)]);
    assert.deepEqual(race.map(r=>r.status).sort(),[200,403]);
    const reply=await race.find(r=>r.status===200).json();
    assert.equal(reply.status,'CHECKOUT_READY');
    const input=productionCheckoutReadyRequestInput(scope(original),target,binding.purchaseOptionId,readyProof.challenge,readyProof.requestNonce);
    const payload=Buffer.from(reply.proof.payload,'hex');
    assert.deepEqual(payload,productionCheckoutReadyPayload(input,hostNow));
    assert.equal(verify('sha256',productionCheckoutReadyResponseInput(reply.proof.keyId,payload),
      config.receiptAuthority.privateKey,
      Buffer.from(reply.proof.signature,'hex')),true);
    const closedProof=await proofFor();checkoutOpen=false;
    assert.equal((await invoke(checkPath,closedProof)).status,403);checkoutOpen=true;
    assert.equal((await invoke(checkPath,closedProof)).status,403);
    const stoppedProof=await proofFor();writeWindow=false;
    assert.equal((await invoke(checkPath,stoppedProof)).status,403);writeWindow=true;
    assert.equal((await invoke(checkPath,stoppedProof)).status,403);
    const expired=await proofFor();hostNow+=60;
    assert.equal((await invoke(checkPath,expired)).status,403);
    assert.equal(playReads,readyReads);assert.equal(hostIntegrityCalls,readyIntegrity);assert.equal(acks,0);
    assert.equal(hostDb.sql.prepare('SELECT count(*) n FROM occasion_commerce_v1_sources').get().n,0);
    assert.equal(hostDb.sql.prepare('SELECT count(*) n FROM occasion_commerce_v1_decisions').get().n,0);
    writeWindow=false;checkoutOpen=false;
    host=await createProductionCommerceAuthority(hostConfig);
    const readOnly=await checkout('RECHECK');
    assert.equal((await json('/v1/purchase/reconcile',readOnly)).status,'NO_DECISION');
    assert.equal(acks,0);
    assert.equal(hostDb.sql.prepare('SELECT ack_attempts FROM occasion_commerce_v1_sources').get().ack_attempts,0);
    host=await createProductionCommerceAuthority(readyHost);
    writeWindow=true;checkoutOpen=true;
    assert.equal((await invoke(readyPath,{...readyReq,requestNonce:nonce()})).status,403);
    writeWindow=false;checkoutOpen=false;
    // Changing stable source identity, signing key or authority host cannot
    // silently replace an existing ledger. Explicit ack approval isn't a rekey.
    await assert.rejects(()=>createProductionCommerceAuthority({...hostConfig,sourceKey:Buffer.alloc(32,7)}),/pin mismatch/);
    await assert.rejects(()=>createProductionCommerceAuthority({...hostConfig,receiptAuthority:{...config.receiptAuthority,
      privateKey:generateKeyPairSync('ec',{namedCurve:'prime256v1'}).privateKey}}),/pin mismatch/);
    await assert.rejects(()=>createProductionCommerceAuthority({...hostConfig,authorityHost:'another.example.invalid'}),/pin mismatch/);
    host=await createProductionCommerceAuthority({...hostConfig,...writeConfig});
    assert.equal((await invoke('/v1/purchase/challenge',{...claimReq,requestNonce:nonce()})).status,403);
    assert.equal((await json('/v1/purchase/reconcile',await checkout('RECHECK'))).status,'NO_DECISION');
    assert.equal(hostDb.sql.prepare('SELECT ack_attempts FROM occasion_commerce_v1_sources').get().ack_attempts,0);
    writeWindow=true;
    // Only genuine production evidence may reserve an acknowledgement.
    testContext=true;
    assert.equal((await json('/v1/purchase/reconcile',await checkout('RECHECK'))).status,'NO_DECISION');
    testContext=false;
    assert.equal(acks,0);assert.equal(ackTokenReads,0);
    const ackRow=()=>hostDb.sql.prepare('SELECT state,ack_attempts,ack_last_attempt FROM occasion_commerce_v1_sources').get();
    // Concurrent requests reserve at most one attempt. Even HTTP 204
    // without matching fresh acknowledged state cannot sign ownership.
    const purchase=await checkout('RECHECK'),other=await checkout('RECHECK');
    const firstAttempt=hostNow;
    const responses=await Promise.all([purchase,other].map(proof=>json('/v1/purchase/reconcile',proof)));
    assert(responses.every(r=>r.status==='NO_DECISION'));assert.equal(acks,1);assert.equal(ackTokenReads,1);
    assert.deepEqual({...ackRow()},{state:'UNACKNOWLEDGED',ack_attempts:1,ack_last_attempt:firstAttempt});
    assert.equal(hostDb.sql.prepare('SELECT count(*) n FROM occasion_commerce_v1_decisions').get().n,0);
    assert.equal((await json('/v1/purchase/reconcile',purchase)).status,'NO_DECISION');
    // Restart the same authority; the retry cooldown persists in D1.
    host=await createProductionCommerceAuthority({...hostConfig,...writeConfig});
    hostNow+=59;
    assert.equal((await json('/v1/purchase/reconcile',await checkout('RECHECK'))).status,'NO_DECISION');
    assert.equal(acks,1);assert.equal(ackTokenReads,1);
    hostNow++;
    ackMode='FAIL';
    assert.equal((await json('/v1/purchase/reconcile',await checkout('RECHECK'))).status,'NO_DECISION');
    assert.equal(acks,2);assert.equal(ackRow().ack_attempts,2);
    // Stop accepting acknowledgement while obtaining credentials.
    hostNow+=60;ackMode='CLOSE';
    assert.equal((await json('/v1/purchase/reconcile',await checkout('RECHECK'))).status,'NO_DECISION');
    assert.equal(acks,2);assert.equal(ackRow().ack_attempts,3);
    assert.equal(writeWindow,false);
    hostNow+=60;writeWindow=true;ackMode='LATE';
    assert.equal((await json('/v1/purchase/reconcile',await checkout('RECHECK'))).status,'NO_DECISION');
    assert.equal(acks,2);assert.equal(ackRow().ack_attempts,4);
    // A later fresh RECHECK can repair the same purchase without a new charge:
    // the provider accepts the POST, but its response never reaches the host.
    hostNow+=29;ackMode='LOST_RESPONSE';
    const recovery=await checkout('RECHECK');
    assert.equal((await json('/v1/purchase/reconcile',recovery)).status,'SIGNED_DECISION');
    assert.equal(acks,3);assert.equal(ackTokenReads,5);
    assert.deepEqual({...ackRow()},{state:'ACKNOWLEDGED',ack_attempts:5,ack_last_attempt:hostNow});
    assert.equal((await json('/v1/purchase/reconcile',recovery)).status,'NO_DECISION');
    hostNow+=60;
    assert.equal((await json('/v1/purchase/reconcile',await checkout('RECHECK'))).status,'SIGNED_DECISION');
    assert.equal(acks,3);
    writeWindow=false;
    assert.equal((await invoke('/v1/purchase/challenge',{...claimReq,requestNonce:nonce()})).status,403);
    // Fresh installation: same token, new app/device integrity and signed
    // association, then exact private paid grant. Never a duplicate ack.
    assert.equal((await invoke('/v1/restore/challenge',{occasionId:'379',publicKeySpki:restored.spki,requestNonce:nonce(),tokenHash})).status,403);
    assert.equal((await json('/v1/installation/admit',await enrollment(restored))).status,'INSTALLATION_ADMITTED');
    const rp=await restore(restored,request=>json('/v1/restore/challenge',request),hostNow);
    assert.equal((await json('/v1/restore/submit',rp)).status,'SIGNED_DECISION');
    assert.equal((await json('/v1/restore/submit',rp)).status,'NO_DECISION');
    const req={target,publicKeySpki:restored.spki,requestNonce:nonce(),tokenHash};
    const c=await json('/v1/download/challenge',req);
    const {tokenHash:ignored,...rest}=req;
    const signedGrant={...rest,challenge:c.challenge,token,signature:sign('sha256',
      downloadRequestInput(scope(restored),target,c.challenge,req.requestNonce,tokenHash),restored.key.privateKey).toString('hex')};
    assert.equal((await json('/v1/download/grant',signedGrant)).status,'DOWNLOAD_GRANTED');
    assert.equal((await invoke('/v1/download/grant',signedGrant)).status,403);
    const freeTarget={...target,revision:{...free.revision,occasionId:'370'},entitlementId:free.entitlementId,archiveSha256:free.artifact.archiveSha256};
    const freeReq={target:freeTarget,publicKeySpki:restored.spki,requestNonce:nonce()};
    const fc=await json('/v1/free-download/challenge',freeReq);
    const freeProof={...freeReq,challenge:fc.challenge,signature:sign('sha256',
      freeDownloadRequestInput(app,freeTarget,restored.fingerprint,fc.challenge,freeReq.requestNonce),restored.key.privateKey).toString('hex')};
    assert.equal((await json('/v1/free-download/grant',freeProof)).status,'FREE_DOWNLOAD_GRANTED');
    admit=false;assert.equal((await invoke('/v1/free-download/challenge',{...freeReq,requestNonce:nonce()})).status,403);admit=true;
    assert.equal(acks,3);assert.equal(hostDb.sql.prepare('SELECT count(*) n FROM occasion_commerce_v1_sources').get().n,1);
    assert.equal(admissions,releases+1); // one budget refusal, no release acquired
    state='REFUND';assert.equal((await json('/v1/purchase/reconcile',await checkout('RECHECK'))).status,'SIGNED_DECISION');
    assert.equal(acks,3);
    // Admission expiry blocks new requests only, never rewrites ownership.
    const decisionsBefore=hostDb.sql.prepare('SELECT * FROM occasion_commerce_v1_decisions ORDER BY scope_id').all();
    hostNow+=900;
    assert.equal((await invoke('/v1/free-download/challenge',{...freeReq,requestNonce:nonce()})).status,403);
    assert.deepEqual(hostDb.sql.prepare('SELECT * FROM occasion_commerce_v1_decisions ORDER BY scope_id').all(),decisionsBefore);
    assert.equal((await json('/v1/installation/admit',await enrollment(restored))).status,'INSTALLATION_ADMITTED');
    assert.equal((await invoke('/v1/free-download/challenge',{...freeReq,requestNonce:nonce()})).status,200);
    assert.equal(hostDb.sql.prepare('SELECT count(*) n FROM occasion_commerce_v1_installation_admissions').get().n,1);
    // Return to read-only composition with its existing immutable identity.
    host=await createProductionCommerceAuthority(hostConfig);
    assert.equal((await invoke('/v1/purchase/challenge',{...claimReq,requestNonce:nonce()})).status,403);
  });
    review=verifyProductionCatalogReview({initialSequence:1,minimumCurrentSequence:2,envelopes:[first,envelope(2,[free])]});
  assert.equal((await host(new Request('https://commerce.example.invalid/v1/purchase/challenge',{method:'POST',
    headers:{'Content-Type':'application/json'},body:JSON.stringify({occasionId:'379',publicKeySpki:original.spki,requestNonce:nonce(),operation:'RECHECK',tokenHash})}))).status,429);
  assert.deepEqual(review.retainedAndroidPaid,[{occasionId:379,packageId:paid.revision.packageId,entitlementId:paid.entitlementId,productId:'occasion_379'}]);
  assert.equal(await download.issue({target,publicKeySpki:restored.spki,requestNonce:nonce(),tokenHash}),null);
  assert.equal(await gate.issue({occasionId:'379',publicKeySpki:restored.spki,requestNonce:nonce(),tokenHash}),null);
});
