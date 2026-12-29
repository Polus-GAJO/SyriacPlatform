import test from 'node:test';
import assert from 'node:assert/strict';
import {createHash} from 'node:crypto';
import {createRestoreIntegrityAdmission,restoreIntegrityRequestHash,installationAdmissionInput,installationIntegrityRequestHash} from './play-integrity-admission.mjs';

const APP='org.syriacplatform.sandbox.commerce', NOW=1798376000000;
const digest=Buffer.alloc(32,255),cert=digest.toString('hex'),expectedCert=digest.toString('base64url');
const binding=()=>({scope:{channel:'SANDBOX',store:'GOOGLE_PLAY',storeAppId:APP,
  productId:'fixture_library_990012',kind:'NON_CONSUMABLE',packageId:'fixture-990012',
  occasionId:'990012',entitlementId:'fixture-entitlement',installationKeyFingerprint:'sha256:'+'1'.repeat(64)},
  operation:'RESTORE',challenge:'2'.repeat(64),requestNonce:'3'.repeat(64),tokenHash:'4'.repeat(64)});
const good=(b=binding())=>({tokenPayloadExternal:{
  requestDetails:{requestPackageName:APP,requestHash:restoreIntegrityRequestHash(b),timestampMillis:String(NOW)},
  appIntegrity:{appRecognitionVerdict:'PLAY_RECOGNIZED',packageName:APP,versionCode:'3',
    certificateSha256Digest:[expectedCert]},
  deviceIntegrity:{deviceRecognitionVerdict:['MEETS_DEVICE_INTEGRITY']},
  accountDetails:{appLicensingVerdict:'LICENSED'}
}});
const config=(fetchImpl,extra={})=>({channel:'SANDBOX',storeAppId:APP,
  certificateSha256Hex:[cert],allowedVersionCodes:['3'],getAccessToken:async()=>'synthetic.oauth',
  fetchImpl,now:()=>NOW,...extra});
const response=v=>new Response(JSON.stringify(v),{status:200});
const reader=(body,extra={})=>createRestoreIntegrityAdmission(config(async()=>response(body),extra));
const denied={status:'INTEGRITY_REFUSED',proof:null};

test('fixed restore frame binds every trusted input, without a raw purchase token',()=>{
  const b=binding(),frame=['SyriacPlatform/Occasions/GooglePlayRestoreIntegrity/v1','SANDBOX','GOOGLE_PLAY',
    APP,'fixture_library_990012','NON_CONSUMABLE','fixture-990012','990012','fixture-entitlement',
    'sha256:'+'1'.repeat(64),'RESTORE','2'.repeat(64),'3'.repeat(64),'4'.repeat(64)].join('\n');
  assert.equal(restoreIntegrityRequestHash(b),createHash('sha256').update(frame,'ascii').digest('hex'));
  for(const field of ['challenge','requestNonce','tokenHash']){
    const altered=binding();altered[field]='5'.repeat(64);
    assert.notEqual(restoreIntegrityRequestHash(altered),restoreIntegrityRequestHash(b));
  }
  for(const [field,value] of Object.entries({productId:'another',packageId:'another',occasionId:'990013',
      entitlementId:'another',installationKeyFingerprint:'sha256:'+'5'.repeat(64)})){
    const altered=binding();altered.scope[field]=value;
    assert.notEqual(restoreIntegrityRequestHash(altered),restoreIntegrityRequestHash(b));
  }
  for(const altered of [{...b,operation:'CLAIM'},{...b,scope:{...b.scope,channel:'PRODUCTION'}},
      {...b,scope:{...b.scope,storeAppId:'org.wrong.app'}},{...b,scope:{...b.scope,store:'APPLE_APP_STORE'}},
      {...b,tokenHash:'raw-token'},{...b,expectedHash:'fake'}])
    assert.throws(()=>restoreIntegrityRequestHash(altered));
});
test('exact Google-only POST, admitted proof is bound, non-transferable in-process and one-use',async()=>{
  const b=binding();let calls=0;
  const r=createRestoreIntegrityAdmission(config(async(url,options)=>{
    calls++;
    assert.equal(url,'https://playintegrity.googleapis.com/v1/'+APP+':decodeIntegrityToken');
    assert.equal(options.method,'POST');assert.equal(options.redirect,'error');
    assert.equal(options.headers.Authorization,'Bearer synthetic.oauth');
    assert.equal(options.headers['Content-Type'],'application/json');
    assert.deepEqual(JSON.parse(options.body),{integrity_token:'synthetic.integrity'});
    assert.ok(options.signal instanceof AbortSignal);
    return response(good(b));
  }));
  const {status,proof}=await r.verify(b,'synthetic.integrity');
  assert.equal(status,'RESTORE_APP_INTEGRITY_VERIFIED');assert.equal(proof.grantsEntitlement,false);
  assert.ok(Object.isFrozen(proof));assert.equal(calls,1);
  assert.equal(r.consume({...proof},b),false);
  assert.equal(reader(good()).consume(proof,b),false);
  assert.equal(r.consume(proof,{...b,challenge:'5'.repeat(64)}),false);
  assert.equal(r.consume(proof,b),true);assert.equal(r.consume(proof,b),false);
});
test('sandbox configuration requires explicit trusted app signing certificate set and allowed version',()=>{
  for(const bad of [{channel:'PRODUCTION'},{storeAppId:'org.syriacplatform.other'},
    {certificateSha256Hex:[]},{certificateSha256Hex:[cert,cert]},{certificateSha256Hex:[expectedCert]},
    {allowedVersionCodes:[]},{allowedVersionCodes:Array(1)},{allowedVersionCodes:['3','3']},{allowedVersionCodes:[3]},{allowedVersionCodes:['03']},
    {allowedVersionCodes:['9223372036854775808']},{getAccessToken:null}])
    assert.throws(()=>reader(good(),bad));
});
test('request mismatch, stale or future verdict, classic nonce and malformed timestamps rejected',async()=>{
  for(const change of [{requestPackageName:'other.app'},{requestHash:'0'.repeat(64)},{requestHash:undefined},
    {timestampMillis:String(NOW-120001)},{timestampMillis:String(NOW+15001)},
    {timestampMillis:NOW},{timestampMillis:'1e12'},{timestampMillis:'0001'},{nonce:'classic'}]){
    const v=good();Object.assign(v.tokenPayloadExternal.requestDetails,change);
    assert.deepEqual(await reader(v).verify(binding(),'synthetic'),denied);
  }
});
test('wrong version, app, cert or Google recognition refused; canonical padded digest accepted',async()=>{
  for(const change of [{appRecognitionVerdict:'UNRECOGNIZED_VERSION'},{appRecognitionVerdict:'UNEVALUATED'},
    {packageName:'other.app'},{versionCode:'4'},{versionCode:3},{certificateSha256Digest:[]},
    {certificateSha256Digest:[cert]},{certificateSha256Digest:[expectedCert,expectedCert]},
    {certificateSha256Digest:[Buffer.alloc(32,2).toString('base64url')]},
    {certificateSha256Digest:[expectedCert.slice(0,-1)+'9']}]) {
    const v=good();Object.assign(v.tokenPayloadExternal.appIntegrity,change);
    assert.deepEqual(await reader(v).verify(binding(),'synthetic'),denied);
  }
  const padded=good();padded.tokenPayloadExternal.appIntegrity.certificateSha256Digest=[expectedCert+'='];
  assert.equal((await reader(padded).verify(binding(),'synthetic')).status,'RESTORE_APP_INTEGRITY_VERIFIED');
});
test('licensed app and sufficient physical device verdict required; no claim of purchase ownership',async()=>{
  for(const v of ['UNLICENSED','UNEVALUATED',undefined]){
    const g=good();g.tokenPayloadExternal.accountDetails.appLicensingVerdict=v;
    assert.deepEqual(await reader(g).verify(binding(),'synthetic'),denied);
  }
  for(const v of [[],['MEETS_BASIC_INTEGRITY'],['MEETS_VIRTUAL_INTEGRITY'],'MEETS_DEVICE_INTEGRITY',undefined]){
    const g=good();g.tokenPayloadExternal.deviceIntegrity.deviceRecognitionVerdict=v;
    assert.deepEqual(await reader(g).verify(binding(),'synthetic'),denied);
  }
});
test('transport failures, malformed and oversized responses fail closed without secret echo',async()=>{
  for(const fetchImpl of [async()=>{throw Error('secret-token')},async()=>new Response('secret',{status:403}),
    async()=>new Response('not JSON'),async()=>new Response(' '.repeat(65537)),
    async()=>new Response(new Uint8Array([255,254,253])),async()=>response({}),async()=>response(null),
    async()=>new Response(null,{status:200})]){
    const r=createRestoreIntegrityAdmission(config(fetchImpl));
    assert.deepEqual(await r.verify(binding(),'secret-integrity-token'),denied);
  }
  let calls=0;
  const r=createRestoreIntegrityAdmission(config(async()=>{calls++;return response(good());}));
  for(const v of ['',null,'a\nb','a'.repeat(32769)])assert.deepEqual(await r.verify(binding(),v),denied);
  assert.equal(calls,0);
});
test('admission expires before later use; failed credentials and invalid scope never reach provider',async()=>{
  let time=NOW,calls=0;
  const r=createRestoreIntegrityAdmission(config(async()=>{calls++;return response(good());},{now:()=>time}));
  const {proof}=await r.verify(binding(),'synthetic');
  time+=120001;assert.equal(r.consume(proof,binding()),false);
  assert.deepEqual(await r.verify(binding(),'synthetic'),denied);
  assert.equal(calls,2);
  const bad=createRestoreIntegrityAdmission(config(async()=>{throw Error('unreachable')},{getAccessToken:async()=>null}));
  assert.deepEqual(await bad.verify(binding(),'synthetic'),denied);
});

test('production restore hash matches the Kotlin host vector and sandbox provider refuses its scope',async()=>{
  const scope={channel:'PRODUCTION',store:'GOOGLE_PLAY',storeAppId:'org.syriacplatform',productId:'occasion_379',
    kind:'NON_CONSUMABLE',packageId:'org.syriacplatform.occasion.379',occasionId:'379',entitlementId:'occasion-379',
    installationKeyFingerprint:'sha256:'+'a'.repeat(64)};
  const request={scope,operation:'RESTORE',challenge:'b'.repeat(64),requestNonce:'c'.repeat(64),tokenHash:'d'.repeat(64)};
  assert.equal(restoreIntegrityRequestHash(request),'79171ce0ed3c70a4ee6ea91c7705f75dd9d4560530f9bbf02ecb6011a382ba07');
  const sandbox=createRestoreIntegrityAdmission(config(async()=>assert.fail('Wrong environment reached provider')));
  assert.deepEqual(await sandbox.verify(request,'synthetic'),denied);
  assert.throws(()=>restoreIntegrityRequestHash({...request,scope:{...scope,channel:'SANDBOX'}}));
});

test('production installation frame matches Kotlin; distinct sandbox and restore proof domains',async()=>{
  const b={channel:'PRODUCTION',storeAppId:'org.syriacplatform',installationKeyFingerprint:'sha256:'+'a'.repeat(64),
    challenge:'b'.repeat(64),requestNonce:'c'.repeat(64)};
  assert.equal(installationIntegrityRequestHash(b),'19af0593d875aabe32eb9f0f6af70d4e21404d11e8e8954e35c1b8467a78ab71');
  assert.notEqual(createHash('sha256').update(installationAdmissionInput(b)).digest('hex'),installationIntegrityRequestHash(b));
  for(const bad of [{...b,channel:'SANDBOX'},{...b,storeAppId:APP},{...b,token:'raw'},{...b,challenge:'bad'}])
    assert.throws(()=>installationAdmissionInput(bad));
  assert.throws(()=>restoreIntegrityRequestHash(b));
  let calls=0;
  const sandbox=createRestoreIntegrityAdmission(config(async()=>{calls++;return response(good());}));
  assert.deepEqual(await sandbox.verify(b,'synthetic.integrity'),denied);
  assert.equal(calls,0);
});

test('test overrides and malformed testingDetails cannot create an admission',async()=>{
  for(const details of [{isTestingResponse:true},{},{isTestingResponse:'false'},null,{isTestingResponse:false,extra:true}]){
    const g=good();g.tokenPayloadExternal.testingDetails=details;
    assert.deepEqual(await reader(g).verify(binding(),'synthetic'),denied);
  }
  const g=good();g.tokenPayloadExternal.testingDetails={isTestingResponse:false};
  assert.equal((await reader(g).verify(binding(),'synthetic')).status,'RESTORE_APP_INTEGRITY_VERIFIED');
});
