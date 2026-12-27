import test from 'node:test';
import assert from 'node:assert/strict';
import {createHash,generateKeyPairSync,sign,verify} from 'node:crypto';
import {DatabaseSync} from 'node:sqlite';
import {mkdtempSync,rmSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {join} from 'node:path';
import {createGooglePlayOccasionResolver} from './catalog-binding.mjs';
import {createGooglePlayPurchaseReader} from './google-play-read.mjs';
import {createOccasionLedger} from './occasion-ledger.mjs';
import {createRestoreIntegrityAdmission,restoreIntegrityRequestHash} from './play-integrity-admission.mjs';
import {createPurchaseRestoreGate,restoreRequestInput} from './purchase-restore.mjs';
import {checkoutCorrelation,scopeId} from './scope.mjs';
import {createPaidDownloadGate,downloadRequestInput} from './paid-download.mjs';
import {SQL,RESTORE_SQL} from './commerce-sql.mjs';
import {createCommerceHttpBoundary} from './http-boundary.mjs';

const APP='org.syriacplatform.sandbox.commerce',T0=1798376000;
const sha=v=>createHash('sha256').update(v).digest('hex');
const cert=Buffer.alloc(32,0xa5);
const bindings=['990012','990013'].map(id=>({occasionId:id,packageId:'fixture-'+id,
  entitlementId:'entitlement-'+id,productId:'fixture_library_'+id,purchaseOptionId:'fixture-library-buy'}));
const catalog=(available=true)=>({schemaVersion:1,channel:'SANDBOX',catalogSequence:1,entries:bindings.map(b=>({
  revision:{packageId:b.packageId,occasionId:b.occasionId,contentVersion:'sha256:'+'1'.repeat(64)},entitlementId:b.entitlementId,
  releaseNumber:1,artifact:{format:'ZIP',archiveSha256:'sha256:'+'2'.repeat(64),downloadSizeBytes:100,installedSizeBytes:200},
  androidProductId:b.productId,accessType:'PAID',availability:available?'AVAILABLE':'WITHDRAWN'}))});
const resolverFor=(acceptedCatalog=catalog())=>createGooglePlayOccasionResolver({channel:'SANDBOX',storeAppId:APP,acceptedCatalog,retainedBindings:bindings});
function installation(){
  const key=generateKeyPairSync('ec',{namedCurve:'prime256v1'});
  const spki=key.publicKey.export({type:'spki',format:'der'}).toString('hex');
  return {key,spki,fingerprint:'sha256:'+sha(Buffer.from(spki,'hex'))};
}
const selection=(device,id='990012',operation='RECHECK')=>({occasionId:id,installationKeyFingerprint:device.fingerprint,operation});
function purchaseBody(route,state) {
  return {testPurchaseContext:{fopType:'TEST'},obfuscatedExternalAccountId:route.correlation,
    purchaseStateContext:{purchaseState:state==='PENDING'?'PENDING':state==='CANCELLED'?'CANCELLED':'PURCHASED'},
    productLineItem:[{productId:route.scope.productId,productOfferDetails:{purchaseOptionId:route.purchaseOptionId,
      quantity:1,refundableQuantity:state==='REFUNDED'?0:1,consumptionState:'CONSUMPTION_STATE_YET_TO_BE_CONSUMED'}}],
    purchaseCompletionTime:'2026-12-23T10:10:00Z',acknowledgementState:
      state==='UNACK'?'ACKNOWLEDGEMENT_STATE_PENDING':'ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED'};
}
function sqliteBinding(path=':memory:'){
  const raw=new DatabaseSync(path);
  const adapter={raw,beforeBatch:null,prepare(sql){return {bind(...params){return {sql,params};}};},
    async batch(statements){
      if(adapter.beforeBatch)await adapter.beforeBatch(statements);
      raw.exec('BEGIN IMMEDIATE');
      try {
        const results=statements.map(({sql,params})=>{const s=raw.prepare(sql);
          return s.columns().length?{success:true,results:s.all(...params),meta:{changes:0}}:
            {success:true,results:[],meta:{changes:Number(s.run(...params).changes)}};});
        raw.exec('COMMIT');return results;
      }catch(e){raw.exec('ROLLBACK');throw e;}
    },close(){raw.close();}};
  return adapter;
}
const response=body=>new Response(JSON.stringify(body));
const goodStatus='RESTORE_TEST_ASSOCIATED',badStatus='RESTORE_REFUSED';
const denial={status:badStatus,signedDecision:null,grantsEntitlement:false,permitsAcknowledgement:false,permitsOccasionDownload:false};
async function setup({db=sqliteBinding(),enableRestoreOrigins=true,enableRestoreEntitlements=false,authority=generateKeyPairSync('ec',{namedCurve:'prime256v1'})}={}){
  let current=catalog(),active=resolverFor(current),time=T0,playCalls=0,integrityCalls=0,serial=0;
  const resolver={resolve:r=>active.resolve(r)},purchases=new Map(),verdicts=new Map();
  const reader=createGooglePlayPurchaseReader({resolver,sourceKey:Buffer.alloc(32,6),getAccessToken:async()=>'mock-play',
    fetchImpl:async(url,options)=>{
      playCalls++;assert.equal(options.method,'GET');
      assert.equal(options.headers.Authorization,'Bearer mock-play');
      assert(url.startsWith('https://androidpublisher.googleapis.com/androidpublisher/v3/applications/'+APP+'/purchases/productsv2/tokens/'));
      const body=purchases.get(decodeURIComponent(url.split('/').at(-1)));
      return body?response(body):new Response('{}',{status:404});
    }});
  const ledger=createOccasionLedger({db,channel:'SANDBOX',enableRestoreOrigins,enableRestoreEntitlements});
  await ledger.initialize();
  const makeIntegrity=()=>createRestoreIntegrityAdmission({channel:'SANDBOX',storeAppId:APP,certificateSha256Hex:[cert.toString('hex')],
    allowedVersionCodes:['3'],getAccessToken:async()=>'mock-integrity',now:()=>time*1000,
    fetchImpl:async(url,options)=>{
      integrityCalls++;assert.equal(options.method,'POST');assert(url.endsWith(':decodeIntegrityToken'));
      const v=verdicts.get(JSON.parse(options.body).integrity_token);
      return v?response(v):new Response('{}',{status:403});
    }});
  const makeGate=()=>createPurchaseRestoreGate({channel:'SANDBOX',db,resolver,reader,ledger,integrity:makeIntegrity(),receiptAuthority:enableRestoreEntitlements?{keyId:'restore-test-authority',privateKey:authority.privateKey}:null,now:()=>time});
  const gate=makeGate();
  // When origins are disabled, schema can be created separately for an old
  // database exercise. Absence of a verified historical origin still refuses.
  if(!enableRestoreOrigins)await db.batch([db.prepare(RESTORE_SQL.restoreOriginSchema).bind()]);
  await gate.initialize();
  const original=installation(),newDevice=installation();
  const setPurchase=(token,device=original,state='ACK',id='990012')=>
    purchases.set(token,purchaseBody(resolver.resolve(selection(device,id)),state));
  const seed=async(token,device=original,id='990012',ack=true)=>{
    setPurchase(token,device,'UNACK',id);
    const evidence=(await reader.read({...selection(device,id),token})).evidence;
    assert.equal((await ledger.record(evidence)).status,'RECEIPT_COMMITTED');
    if(ack){
      assert.equal(await ledger.reserveAcknowledgement(evidence),true);
      setPurchase(token,device,'ACK',id);
      assert.equal((await ledger.record((await reader.read({...selection(device,id),token})).evidence)).status,'RECEIPT_COMMITTED');
    }
    return evidence.sourceId;
  };
  const make=async(token,device=newDevice,id='990012',via=gate)=>{
    const req={occasionId:id,publicKeySpki:device.spki,requestNonce:sha('nonce:'+ ++serial),tokenHash:sha(token)};
    const challenge=await via.issue(req);assert(challenge);
    const scope=resolver.resolve(selection(device,id)).scope;
    const b={scope,operation:'RESTORE',challenge:challenge.challenge,requestNonce:req.requestNonce,tokenHash:req.tokenHash};
    const integrityToken='mock-attestation-'+serial;
    const verdict={tokenPayloadExternal:{requestDetails:{requestPackageName:APP,requestHash:restoreIntegrityRequestHash(b),
        timestampMillis:String(time*1000)},appIntegrity:{packageName:APP,appRecognitionVerdict:'PLAY_RECOGNIZED',
        certificateSha256Digest:[cert.toString('base64url')],versionCode:'3'},
        accountDetails:{appLicensingVerdict:'LICENSED'},deviceIntegrity:{deviceRecognitionVerdict:['MEETS_DEVICE_INTEGRITY']}}};
    verdicts.set(integrityToken,verdict);
    const {tokenHash,...rest}=req;
    return {request:{...rest,challenge:challenge.challenge,token,integrityToken,
      signature:sign('sha256',restoreRequestInput(b),device.key.privateKey).toString('hex')},verdict,binding:b};
  };
  const association=(source,device=newDevice,id='990012')=>db.raw.prepare(enableRestoreEntitlements?RESTORE_SQL.entitledBindingRead:RESTORE_SQL.restoreBindingRead).get(source,scopeId(resolver.resolve(selection(device,id)).scope));
  const sourceRow=source=>db.raw.prepare(SQL.sourceRead).get(source);
  return {db,gate,makeGate,reader,ledger,original,newDevice,seed,setPurchase,purchases,make,association,sourceRow,
    resolver,authority,currentCatalog:()=>current,now:()=>time,
    withdraw:()=>{current=catalog(false);active=resolverFor(current);},advance:n=>{time+=n;},counts:()=>({playCalls,integrityCalls})};
}
test('restore original purchase after reinstall; source and ack unchanged, second device allowed without granting actual entitlement',async()=>{
  const f=await setup();
  try {
    const source=await f.seed('same-token'),prior=f.sourceRow(source),third=installation();
    const first=await f.make('same-token'),origScope=f.resolver.resolve(selection(f.original)).scope;
    assert.equal(f.purchases.get('same-token').obfuscatedExternalAccountId,checkoutCorrelation(origScope));
    assert.notEqual(checkoutCorrelation(first.binding.scope),checkoutCorrelation(origScope));
    assert.deepEqual(await f.gate.submit(first.request),{...denial,status:goodStatus});
    assert.equal(f.association(source).state,'ACKNOWLEDGED');
    assert.equal(f.association(source).original_scope_id,scopeId(origScope));
    assert.equal(await f.ledger.readCommittedDecision(first.binding.scope),null); // intentionally no normal entitlement
    assert.deepEqual(f.sourceRow(source),prior);assert.equal(prior.ack_attempts,1);
    assert.equal((await f.gate.submit((await f.make('same-token',third)).request)).status,goodStatus);
    assert.equal((await f.gate.submit((await f.make('same-token')).request)).status,goodStatus);
    assert.equal(f.db.raw.prepare('SELECT count(*) n FROM occasion_commerce_restore_v1_bindings').get().n,2);
    assert.equal(f.db.raw.prepare('SELECT count(*) n FROM occasion_commerce_v1_sources').get().n,1);
  }finally{f.db.close();}
});
test('signature domain binds token, new installation key, challenge, nonce and product; durable replay refused across instances',async()=>{
  const f=await setup();try{
    await f.seed('same-token');
    const {request,binding}=await f.make('same-token');
    const wire=['SyriacPlatform/Occasions/GooglePlayRestoreRequest/v1','SANDBOX','GOOGLE_PLAY',APP,
      'fixture_library_990012','NON_CONSUMABLE','fixture-990012','990012','entitlement-990012',f.newDevice.fingerprint,
      'RESTORE',request.challenge,request.requestNonce,sha(request.token)].join('\n');
    assert.equal(restoreRequestInput(binding).toString(),wire);
    const before=f.counts();
    for(const changed of [{token:'wrong'},{publicKeySpki:f.original.spki},{occasionId:'990013'},{requestNonce:'e'.repeat(64)},
      {challenge:'a'.repeat(64)},{signature:'00'.repeat(8)},{sourceId:'client-selected'}])
      assert.deepEqual(await f.gate.submit({...request,...changed}),denial);
    const correctSigWrongChallenge={...request,token:'wrong',signature:sign('sha256',
      restoreRequestInput({...binding,tokenHash:sha('wrong')}),f.newDevice.key.privateKey).toString('hex')};
    assert.deepEqual(await f.gate.submit(correctSigWrongChallenge),denial);assert.deepEqual(f.counts(),before);
    const second=f.makeGate();
    const results=await Promise.all([f.gate.submit(request),second.submit(request)]);
    assert.deepEqual(results.map(v=>v.status).sort(),[badStatus,goodStatus].sort());
    assert.equal(f.counts().integrityCalls-before.integrityCalls,1);
    assert.equal(f.counts().playCalls-before.playCalls,1);
    const expired=await f.make('same-token');f.advance(120);
    assert.deepEqual(await second.submit(expired.request),denial);
  }finally{f.db.close();}
});
test('wrong integrity request, app licensing or unavailable integrity forbids lookup of copied token',async()=>{
  const f=await setup();try{
    const source=await f.seed('copied-token'),before=f.counts().playCalls;
    for(const modify of [v=>v.requestDetails.requestHash='0'.repeat(64),v=>v.accountDetails.appLicensingVerdict='UNLICENSED',
      v=>v.deviceIntegrity.deviceRecognitionVerdict=['MEETS_BASIC_INTEGRITY'],v=>v.appIntegrity.packageName='wrong.app']){
      const x=await f.make('copied-token');modify(x.verdict.tokenPayloadExternal);
      assert.deepEqual(await f.gate.submit(x.request),denial);
    }
    const x=await f.make('copied-token');
    assert.deepEqual(await f.gate.submit({...x.request,integrityToken:'unknown'}),denial);
    assert.equal(f.counts().playCalls,before);assert.equal(f.association(source),undefined);
  }finally{f.db.close();}
});
test('unbound, unacknowledged, wrong product and same original device cannot create new associations',async()=>{
  const f=await setup();try{
    const source=await f.seed('same-token');await f.seed('unack',f.original,'990012',false);
    f.setPurchase('unknown'); // provider would say ACK but no durable receipt
    const before=f.counts().playCalls;
    for(const x of [await f.make('unknown'),await f.make('unack'),await f.make('same-token',f.newDevice,'990013'),
      await f.make('same-token',f.original)])assert.deepEqual(await f.gate.submit(x.request),denial);
    assert.equal(f.counts().playCalls,before);assert.equal(f.association(source),undefined);
  }finally{f.db.close();}
});
test('fresh provider read must use the ORIGINAL correlation and matching paid scope; uncertainty does not link',async()=>{
  const f=await setup();try{
    const source=await f.seed('same-token');
    for(const modify of [b=>b.obfuscatedExternalAccountId=checkoutCorrelation(f.resolver.resolve(selection(f.newDevice)).scope),
      b=>b.productLineItem[0].productId='fixture_library_990013',b=>delete b.testPurchaseContext,
      b=>b.purchaseStateContext.purchaseState='PENDING',b=>b.acknowledgementState='ACKNOWLEDGEMENT_STATE_PENDING']){
      f.setPurchase('same-token');modify(f.purchases.get('same-token'));
      assert.deepEqual(await f.gate.submit((await f.make('same-token')).request),denial);
    }
    f.purchases.delete('same-token');
    assert.deepEqual(await f.gate.submit((await f.make('same-token')).request),denial);
    assert.equal(f.association(source),undefined);assert.equal(f.sourceRow(source).state,'ACKNOWLEDGED');
  }finally{f.db.close();}
});
test('legacy acknowledged source without opt-in origin fails closed and cannot be guessed',async()=>{
  const f=await setup({enableRestoreOrigins:false});try{
    const source=await f.seed('old-token'),before=f.counts().playCalls;
    assert.deepEqual(await f.gate.submit((await f.make('old-token')).request),denial);
    assert.equal(f.association(source),undefined);assert.equal(f.counts().playCalls,before);
    assert.equal(f.db.raw.prepare('SELECT count(*) n FROM occasion_commerce_restore_v1_origins').get().n,0);
  }finally{f.db.close();}
});
test('terminal refund propagates to all association projections, unrelated source survives; stale ACK cannot resurrect',async()=>{
  const f=await setup();try{
    const source=await f.seed('same-token'),other=await f.seed('other-token'),third=installation();
    for(const token of ['same-token','other-token'])assert.equal((await f.gate.submit((await f.make(token)).request)).status,goodStatus);
    assert.equal((await f.gate.submit((await f.make('same-token',third)).request)).status,goodStatus);
    f.setPurchase('same-token',f.original,'REFUNDED');
    assert.deepEqual(await f.gate.submit((await f.make('same-token')).request),denial);
    assert.equal(f.sourceRow(source).state,'REVOKED');assert.equal(f.association(source).state,'REVOKED');
    assert.equal(f.association(source,third).state,'REVOKED');assert.equal(f.association(other).state,'ACKNOWLEDGED');
    f.setPurchase('same-token');
    assert.deepEqual(await f.gate.submit((await f.make('same-token')).request),denial);
    assert.equal(f.sourceRow(source).state,'REVOKED');
  }finally{f.db.close();}
});
test('concurrent revocation between authoritative read and link transaction wins',async()=>{
  const f=await setup();try{
    const source=await f.seed('same-token'),request=(await f.make('same-token')).request;
    f.db.beforeBatch=async statements=>{
      if(statements[0]?.sql!==RESTORE_SQL.restoreBindingWrite)return;
      f.db.beforeBatch=null;f.setPurchase('same-token',f.original,'CANCELLED');
      const read=await f.reader.read({...selection(f.original),token:'same-token'});
      assert.equal((await f.ledger.record(read.evidence)).status,'RECEIPT_COMMITTED');
    };
    assert.deepEqual(await f.gate.submit(request),denial);
    assert.equal(f.sourceRow(source).state,'REVOKED');assert.equal(f.association(source),undefined);
  }finally{f.db.close();}
});
test('catalog withdrawal and expired proof while provider reads refuse new association',async()=>{
  for(const action of ['withdraw','expire']){
    const f=await setup();try{
      const source=await f.seed('same-token'),request=(await f.make('same-token')).request;
      f.db.beforeBatch=async statements=>{
        if(statements[0]?.sql!==RESTORE_SQL.restoreOriginRead)return;f.db.beforeBatch=null;
        if(action==='withdraw')f.withdraw();else f.advance(121);
      };
      assert.deepEqual(await f.gate.submit(request),denial);assert.equal(f.association(source),undefined);
    }finally{f.db.close();}
  }
});
test('restart persists source, link and consumed challenge; no runtime trust deployment',async()=>{
  const dir=mkdtempSync(join(tmpdir(),'restore-ledger-')),path=join(dir,'ledger.sqlite');
  let f;try{
    f=await setup({db:sqliteBinding(path)});
    const source=await f.seed('same-token'),x=await f.make('same-token');
    assert.equal((await f.gate.submit(x.request)).status,goodStatus);
    const device=f.newDevice,previous=f.sourceRow(source);f.db.close();f=null;
    f=await setup({db:sqliteBinding(path)});
    assert.deepEqual(f.sourceRow(source),previous);assert.equal(f.association(source,device).state,'ACKNOWLEDGED');
    const before=f.counts();assert.deepEqual(await f.gate.submit(x.request),denial);assert.deepEqual(f.counts(),before);
  }finally{f?.db.close();rmSync(dir,{recursive:true,force:true});}
});

test('production, wrong app, default originless ledger and unreviewed scope remain disabled',async()=>{
  const db=sqliteBinding();try{
    assert.throws(()=>createOccasionLedger({db,channel:'PRODUCTION',enableRestoreOrigins:true}));
    const ledger=createOccasionLedger({db,channel:'SANDBOX'});await ledger.initialize();
    assert.equal(db.raw.prepare("SELECT count(*) n FROM sqlite_master WHERE name='occasion_commerce_restore_v1_origins'").get().n,0);
    const resolver=resolverFor(),reader=createGooglePlayPurchaseReader({resolver,sourceKey:Buffer.alloc(32,6),
      getAccessToken:async()=>{throw Error('unexpected provider');}});
    const config={db,resolver,reader,ledger,integrity:{verify:async()=>{throw Error('unexpected integrity');},consume:()=>false}};
    assert.throws(()=>createPurchaseRestoreGate({channel:'PRODUCTION',...config}));
    await assert.rejects(createPurchaseRestoreGate({channel:'SANDBOX',...config}).initialize());
    const wrongResolver=createGooglePlayOccasionResolver({channel:'SANDBOX',storeAppId:'org.syriacplatform.commerce.fixture',
      acceptedCatalog:catalog(),retainedBindings:bindings});
    const wrong=createGooglePlayPurchaseReader({resolver:wrongResolver,sourceKey:Buffer.alloc(32,6),
      getAccessToken:async()=>{throw Error('unexpected provider');}});
    const dev=installation();
    assert.equal(wrong.locateRestoreSource({...selection(dev),token:'any'}),null);
    const gate=createPurchaseRestoreGate({channel:'SANDBOX',...config,resolver:wrongResolver});
    assert.equal(await gate.issue({occasionId:'990012',publicKeySpki:dev.spki,requestNonce:sha('nonce'),tokenHash:sha('token')}),null);
  }finally{db.close();}
});

const testR2={accountId:'a'.repeat(32),bucket:'syriacplatform-sandbox',accessKeyId:'b'.repeat(32),secretAccessKey:'c'.repeat(64)};
const decisionFor=(f,device=f.newDevice,id='990012')=>f.ledger.readCommittedDecision(f.resolver.resolve(selection(device,id)).scope);
function checkSigned(f,result,req,device,expected,seq,id='990012'){
  assert.equal(result.status,expected);assert.equal(result.testOnly,true);
  assert.equal(result.grantsEntitlement,expected==='CONFIRMED_OWNED');
  assert.equal(result.permitsAcknowledgement,false);assert.equal(result.permitsOccasionDownload,false);
  const receipt=result.signedDecision;assert.equal(receipt.keyId,'restore-test-authority');
  const scope=f.resolver.resolve(selection(device,id)).scope;
  const payload=Buffer.from(receipt.payload,'hex');
  const expectedFrame=['1','SANDBOX','GOOGLE_PLAY',APP,scope.productId,'NON_CONSUMABLE',scope.packageId,
    id,scope.entitlementId,device.fingerprint,String(seq),expected,req.requestNonce].join('\n');
  assert.equal(payload.toString(),expectedFrame);
  assert(verify('sha256',Buffer.concat([Buffer.from('SyriacPlatform/Occasions/EntitlementDecision/v1\nSANDBOX\nrestore-test-authority\n'),payload]),
    f.authority.publicKey,Buffer.from(receipt.signature,'hex')));
}
function downloadGate(f,extra={}){
  return createPaidDownloadGate({channel:'SANDBOX',db:f.db,resolver:f.resolver,currentCatalog:f.currentCatalog,
    reader:f.reader,ledger:f.ledger,r2:testR2,enableRestoredDownloads:true,now:f.now,...extra});
}
async function downloadRequest(f,gate,token,device=f.newDevice,id='990012'){
  const e=f.currentCatalog().entries.find(v=>v.revision.occasionId===id);
  const target={channel:'SANDBOX',catalogSequence:'1',revision:e.revision,entitlementId:e.entitlementId,
    releaseNumber:'1',archiveSha256:e.artifact.archiveSha256};
  const requestNonce=sha('dl-nonce:'+generateKeyPairSync('ec',{namedCurve:'prime256v1'}).publicKey.export({format:'der',type:'spki'}).toString('hex'));
  const challenge=await gate.issue({target,publicKeySpki:device.spki,requestNonce,tokenHash:sha(token)});
  assert(challenge);
  const scope=f.resolver.resolve(selection(device,id)).scope;
  return {target,publicKeySpki:device.spki,requestNonce,challenge:challenge.challenge,token,
    signature:sign('sha256',downloadRequestInput(scope,target,challenge.challenge,requestNonce,sha(token)),
      device.key.privateKey).toString('hex')};
}
test('explicit restore mode produces a signed sandbox receipt for new key and fresh nonce, not another purchase or ack',async()=>{
  const f=await setup({enableRestoreEntitlements:true});try{
    const source=await f.seed('same-token'),prior=f.sourceRow(source);
    const x=await f.make('same-token'),result=await f.gate.submit(x.request);
    checkSigned(f,result,x.request,f.newDevice,'CONFIRMED_OWNED',1);
    assert.equal((await decisionFor(f)).check,'CONFIRMED_OWNED');assert.deepEqual(f.sourceRow(source),prior);
    assert.equal(f.db.raw.prepare('SELECT count(*) n FROM occasion_commerce_v1_sources').get().n,1);
    assert.equal(f.db.raw.prepare('SELECT count(*) n FROM occasion_commerce_restore_v1_bindings').get().n,0);
    const repeat=await f.make('same-token');checkSigned(f,await f.gate.submit(repeat.request),repeat.request,f.newDevice,'CONFIRMED_OWNED',1);
    assert.deepEqual(await f.gate.submit(x.request),denial);
  }finally{f.db.close();}
});
test('unified sequence across direct and multiple restored sources; last refund denies, new valid source restores',async()=>{
  const f=await setup({enableRestoreEntitlements:true});try{
    const orig=await f.seed('restored-one'),direct=await f.seed('direct',f.newDevice),
      second=await f.seed('restored-two');
    for(const token of ['restored-one','restored-two']){
      const x=await f.make(token);checkSigned(f,await f.gate.submit(x.request),x.request,f.newDevice,'CONFIRMED_OWNED',1);
    }
    f.setPurchase('direct',f.newDevice,'REFUNDED');
    await f.ledger.record((await f.reader.read({...selection(f.newDevice),token:'direct'})).evidence);
    assert.equal(f.sourceRow(direct).state,'REVOKED');assert.equal((await decisionFor(f)).decisionSequence,1);
    f.setPurchase('restored-one',f.original,'CANCELLED');
    assert.deepEqual(await f.gate.submit((await f.make('restored-one')).request),denial);
    assert.equal(f.sourceRow(orig).state,'REVOKED');assert.equal(f.sourceRow(second).state,'ACKNOWLEDGED');
    assert.equal((await decisionFor(f)).check,'CONFIRMED_OWNED');
    f.setPurchase('restored-two',f.original,'REFUNDED');const x=await f.make('restored-two');
    checkSigned(f,await f.gate.submit(x.request),x.request,f.newDevice,'CONFIRMED_DENIED',2);
    assert.equal((await decisionFor(f)).check,'CONFIRMED_DENIED');
    const repeat=await f.make('restored-one');checkSigned(f,await f.gate.submit(repeat.request),repeat.request,f.newDevice,'CONFIRMED_DENIED',2);
    await f.seed('replacement');const re=await f.make('replacement');
    checkSigned(f,await f.gate.submit(re.request),re.request,f.newDevice,'CONFIRMED_OWNED',3);
    assert.equal((await decisionFor(f)).decisionSequence,3);
  }finally{f.db.close();}
});
test('refund projects to all installations atomically; withdrawn entry can recheck linked denial but not grant',async()=>{
  const f=await setup({enableRestoreEntitlements:true});try{
    await f.seed('same-token');const third=installation();
    for(const dev of [f.newDevice,third]){
      const x=await f.make('same-token',dev);checkSigned(f,await f.gate.submit(x.request),x.request,dev,'CONFIRMED_OWNED',1);
    }
    f.withdraw();const unknown=installation();
    assert.deepEqual(await f.gate.submit((await f.make('same-token',unknown)).request),denial);
    f.setPurchase('same-token',f.original,'CANCELLED');
    const x=await f.make('same-token');checkSigned(f,await f.gate.submit(x.request),x.request,f.newDevice,'CONFIRMED_DENIED',2);
    assert.equal((await decisionFor(f,third)).check,'CONFIRMED_DENIED');
    assert.equal((await decisionFor(f,third)).decisionSequence,2);
    assert.equal((await decisionFor(f,f.original)).decisionSequence,2);
    assert.equal(await decisionFor(f,unknown),null);
    const y=await f.make('same-token',third);checkSigned(f,await f.gate.submit(y.request),y.request,third,'CONFIRMED_DENIED',2);
    f.setPurchase('same-token');assert.deepEqual(await f.gate.submit((await f.make('same-token',third)).request),denial);
  }finally{f.db.close();}
});
test('restored download uses original provider scope and exact current target, new-key proof and existing association',async()=>{
  const f=await setup({enableRestoreEntitlements:true});try{
    const source=await f.seed('same-token'),gate=downloadGate(f);await gate.initialize();
    const unknown=installation(),before=f.counts().playCalls;
    assert.equal((await gate.submit(await downloadRequest(f,gate,'same-token',unknown))).status,'DOWNLOAD_REFUSED');
    assert.equal(f.counts().playCalls,before);
    const r=await f.make('same-token');checkSigned(f,await f.gate.submit(r.request),r.request,f.newDevice,'CONFIRMED_OWNED',1);
    const dl=await downloadRequest(f,gate,'same-token');
    assert.equal((await gate.submit({...dl,publicKeySpki:unknown.spki})).status,'DOWNLOAD_REFUSED');
    assert.equal((await gate.submit({...dl,token:'other-token'})).status,'DOWNLOAD_REFUSED');
    const g=await gate.submit(dl);assert.equal(g.status,'DOWNLOAD_GRANTED');
    assert.equal(g.grant.installationKeyFingerprint,f.newDevice.fingerprint);assert.equal(g.grant.requestNonce,dl.requestNonce);
    assert.deepEqual(g.grant.target,dl.target);assert.equal(g.grant.expiresInSeconds,120);
    const url=new URL(g.grant.url);
    assert.equal(url.hostname,'a'.repeat(32)+'.r2.cloudflarestorage.com');
    assert.equal(url.pathname,'/syriacplatform-sandbox/occasion-990012-'+'2'.repeat(64)+'.zip');
    assert.equal((await gate.submit(dl)).status,'DOWNLOAD_REFUSED');
    // Direct source download in unified mode still works using its own key.
    assert.equal((await gate.submit(await downloadRequest(f,gate,'same-token',f.original))).status,'DOWNLOAD_GRANTED');
    f.setPurchase('same-token',f.original,'REFUNDED');
    assert.equal((await gate.submit(await downloadRequest(f,gate,'same-token'))).status,'DOWNLOAD_REFUSED');
    assert.equal(f.sourceRow(source).state,'REVOKED');assert.equal((await decisionFor(f)).check,'CONFIRMED_DENIED');
    f.setPurchase('same-token');
    assert.equal((await gate.submit(await downloadRequest(f,gate,'same-token'))).status,'DOWNLOAD_REFUSED');
  }finally{f.db.close();}
});
test('download uncertainty preserves receipt and refund race refuses signing/grant',async()=>{
  const f=await setup({enableRestoreEntitlements:true});try{
    const source=await f.seed('same-token'),gate=downloadGate(f);await gate.initialize();
    const request=(await f.make('same-token')).request;
    f.db.beforeBatch=async statements=>{
      if(statements[0]?.sql!==RESTORE_SQL.entitledBindingWrite)return;
      f.db.beforeBatch=null;f.setPurchase('same-token',f.original,'CANCELLED');
      await f.ledger.record((await f.reader.read({...selection(f.original),token:'same-token'})).evidence);
    };
    assert.deepEqual(await f.gate.submit(request),denial);assert.equal(f.association(source),undefined);
    await f.seed('other');const r=await f.make('other');
    checkSigned(f,await f.gate.submit(r.request),r.request,f.newDevice,'CONFIRMED_OWNED',1);
    f.purchases.delete('other');
    assert.equal((await gate.submit(await downloadRequest(f,gate,'other'))).status,'DOWNLOAD_REFUSED');
    assert.equal((await decisionFor(f)).check,'CONFIRMED_OWNED');
    // Change authority state immediately before the final exact association read.
    f.setPurchase('other');const dl=await downloadRequest(f,gate,'other');
    f.db.beforeBatch=async statements=>{
      if(statements[0]?.sql!==RESTORE_SQL.entitledBindingRead)return;
      f.db.beforeBatch=null;f.setPurchase('other',f.original,'REFUNDED');
      await f.ledger.record((await f.reader.read({...selection(f.original),token:'other'})).evidence);
    };
    assert.equal((await gate.submit(dl)).status,'DOWNLOAD_REFUSED');
    assert.equal((await decisionFor(f)).check,'CONFIRMED_DENIED');
  }finally{f.db.close();}
});
test('mode pin prevents mixing old and new aggregate semantics, no migration or default promotion',async()=>{
  const old=await setup();try{
    await old.seed('old');assert.equal((await old.gate.submit((await old.make('old')).request)).status,goodStatus);
    const upgraded=createOccasionLedger({db:old.db,channel:'SANDBOX',enableRestoreOrigins:true,enableRestoreEntitlements:true});
    await assert.rejects(upgraded.initialize());
    assert.equal(await decisionFor(old),null);
    assert.equal(old.db.raw.prepare("SELECT count(*) n FROM sqlite_master WHERE name='occasion_commerce_restore_v1_entitled_bindings'").get().n,0);
  }finally{old.db.close();}
  const f=await setup({enableRestoreEntitlements:true});try{
    await f.seed('new');const r=await f.make('new');checkSigned(f,await f.gate.submit(r.request),r.request,f.newDevice,'CONFIRMED_OWNED',1);
    const direct=createOccasionLedger({db:f.db,channel:'SANDBOX'});
    await assert.rejects(direct.initialize());await assert.rejects(direct.readCommittedDecision(r.binding.scope));
    const e=(await f.reader.read({...selection(f.original),token:'new'})).evidence;
    assert.equal((await direct.record(e)).status,'LEDGER_REFUSED_OR_UNAVAILABLE');
    assert.equal((await decisionFor(f)).check,'CONFIRMED_OWNED');
    assert.throws(()=>downloadGate(f,{channel:'PRODUCTION'}));
    assert.throws(()=>downloadGate(f,{r2:{...testR2,bucket:'production-bucket'}}));
  }finally{f.db.close();}
});
test('receipt mode is explicit, legacy originless data and fabricated observations do not sign',async()=>{
  const f=await setup();try{
    assert.throws(()=>createPurchaseRestoreGate({channel:'SANDBOX',db:f.db,resolver:f.resolver,reader:f.reader,ledger:f.ledger,
      integrity:{verify:async()=>null,consume:()=>false},receiptAuthority:{keyId:'test',privateKey:f.authority.privateKey}}));
    assert.throws(()=>downloadGate(f));
  }finally{f.db.close();}
  const full=await setup({enableRestoreEntitlements:true});try{
    await full.seed('same-token');const r=await full.make('same-token');
    const raw=(await full.reader.read({...selection(full.original),token:'same-token'})).evidence;
    assert.equal(await full.ledger.readRestoredDecision(raw,r.binding.scope),null); // no association yet
    await assert.rejects(full.ledger.readRestoredDecision({...raw},r.binding.scope));
    assert.throws(()=>createPurchaseRestoreGate({channel:'SANDBOX',db:full.db,resolver:full.resolver,reader:full.reader,ledger:full.ledger,
      integrity:{verify:async()=>null,consume:()=>false}}));
  }finally{full.db.close();}
});
test('unified receipt sequence and links persist across restart without reusing a challenge',async()=>{
  const dir=mkdtempSync(join(tmpdir(),'restore-entitled-')),path=join(dir,'ledger.sqlite');
  let f;try{
    f=await setup({enableRestoreEntitlements:true,db:sqliteBinding(path)});
    const source=await f.seed('same-token'),x=await f.make('same-token'),original=f.original,device=f.newDevice,authority=f.authority;
    checkSigned(f,await f.gate.submit(x.request),x.request,device,'CONFIRMED_OWNED',1);
    f.db.close();f=null;
    f=await setup({enableRestoreEntitlements:true,db:sqliteBinding(path),authority});
    assert.equal((await decisionFor(f,device)).decisionSequence,1);assert.equal(f.association(source,device).state,'ACKNOWLEDGED');
    assert.deepEqual(await f.gate.submit(x.request),denial);
    f.setPurchase('same-token',original,'REFUNDED');
    const y=await f.make('same-token',device);checkSigned(f,await f.gate.submit(y.request),y.request,device,'CONFIRMED_DENIED',2);
    assert.equal(f.sourceRow(source).state,'REVOKED');
  }finally{f?.db.close();rmSync(dir,{recursive:true,force:true});}
});
test('unified mode refuses nonempty unpinned legacy database; no silent migration',async()=>{
  const db=sqliteBinding();try{
    db.raw.exec(SQL.sourcesSchema);db.raw.exec(SQL.decisionsSchema);
    db.raw.prepare("INSERT INTO occasion_commerce_v1_sources(source_id,scope_id,state) VALUES(?,?,'ACKNOWLEDGED')")
      .run('a'.repeat(64),'b'.repeat(64));
    const l=createOccasionLedger({db,channel:'SANDBOX',enableRestoreOrigins:true,enableRestoreEntitlements:true});
    await assert.rejects(l.initialize());
    assert.equal(db.raw.prepare('SELECT count(*) n FROM occasion_commerce_v1_mode').get().n,0);
    assert.equal(db.raw.prepare('SELECT count(*) n FROM occasion_commerce_v1_sources').get().n,1);
    const normal=createOccasionLedger({db,channel:'SANDBOX'});await normal.initialize();
    assert.equal(db.raw.prepare(SQL.ledgerModeRead).get().mode,'DIRECT');
  }finally{db.close();}
});
test('restored R2 grant refuses if elapsed provider verification exceeds sandbox window',async()=>{
  const f=await setup({enableRestoreEntitlements:true});try{
    await f.seed('same-token');const r=await f.make('same-token');
    checkSigned(f,await f.gate.submit(r.request),r.request,f.newDevice,'CONFIRMED_OWNED',1);
    const gate=downloadGate(f);await gate.initialize();const dl=await downloadRequest(f,gate,'same-token');
    f.db.beforeBatch=async statements=>{
      if(statements[0]?.sql!==RESTORE_SQL.entitledBindingRead)return;f.db.beforeBatch=null;f.advance(61);
    };
    assert.equal((await gate.submit(dl)).status,'DOWNLOAD_REFUSED');
    assert.equal((await decisionFor(f)).check,'CONFIRMED_OWNED');
  }finally{f.db.close();}
});

test('signed restored right through opt-in HTTPS boundary and consumed challenge',async()=>{
  const f=await setup({enableRestoreEntitlements:true});
  try {
    await f.seed('http-test-purchase');
    const disabled={issue:async()=>null,submit:async()=>{throw Error('Wrong gate');}};
    const host='restore.example.test';
    const handler=createCommerceHttpBoundary({authorityHost:host,purchaseGate:disabled,downloadGate:disabled,
      restoreGate:f.gate,admit:async()=>()=>{}});
    const post=(path,body)=>handler(new Request('https://'+host+path,{method:'POST',
      headers:{'content-type':'application/json'},body:JSON.stringify(body)}));
    const x=await f.make('http-test-purchase',f.newDevice,'990012',{issue:async b=>{
      const res=await post('/v1/restore/challenge',b);assert.equal(res.status,200);return res.json();
    }});
    const result=await post('/v1/restore/submit',x.request);
    assert.equal(result.status,200);
    const wire=await result.json();
    assert.equal(wire.status,'SIGNED_DECISION');
    assert.deepEqual(Object.keys(wire).sort(),['signedDecision','status']);
    const statement=wire.signedDecision;
    assert(verify('sha256',Buffer.concat([Buffer.from('SyriacPlatform/Occasions/EntitlementDecision/v1\nSANDBOX\n'+statement.keyId+'\n'),
      Buffer.from(statement.payload,'hex')]),f.authority.publicKey,Buffer.from(statement.signature,'hex')));
    assert.equal((await f.ledger.readCommittedDecision(x.binding.scope)).check,'CONFIRMED_OWNED');
    assert.deepEqual(await (await post('/v1/restore/submit',x.request)).json(),{status:'NO_DECISION',signedDecision:null});
  }finally{f.db.close();}
});
