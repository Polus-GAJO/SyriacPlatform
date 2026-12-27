import test from 'node:test';
import assert from 'node:assert/strict';
import {createSandboxRestoreIntegrityAdmission} from './restore-integrity-google.mjs';
import {restoreIntegrityRequestHash} from '../../../services/occasion-commerce/play-integrity-admission.mjs';

const APP='org.syriacplatform.sandbox.commerce',NOW=1798376000000;
const cert=Buffer.alloc(32,0xa5);
const binding={scope:{channel:'SANDBOX',store:'GOOGLE_PLAY',storeAppId:APP,productId:'fixture_library_990012',kind:'NON_CONSUMABLE',
  packageId:'org.syriacplatform.sandbox.library.990012',occasionId:'990012',entitlementId:'sandbox-library-990012',
  installationKeyFingerprint:'sha256:'+'a'.repeat(64)},operation:'RESTORE',
  challenge:'b'.repeat(64),requestNonce:'c'.repeat(64),tokenHash:'d'.repeat(64)};
const response=body=>new Response(JSON.stringify(body));
function setup(){
  let iamStatus=200,version='4',licensing='LICENSED',certificate=cert;
  const calls=[];
  const gate=createSandboxRestoreIntegrityAdmission({certificateSha256Hex:[cert.toString('hex')],now:()=>NOW,
    getRuntimeToken:async()=>{calls.push('runtime');return 'mock-runtime-token';},
    fetchImpl:async(url,opts)=>{
      calls.push(url);
      assert.equal(opts.method,'POST');assert.equal(opts.redirect,'error');
      if(url.includes('iamcredentials.googleapis.com')){
        assert.equal(url,'https://iamcredentials.googleapis.com/v1/projects/-/serviceAccounts/syriac-commerce-verifier@syriacplatform-commerce-test.iam.gserviceaccount.com:generateAccessToken');
        assert.equal(opts.headers.Authorization,'Bearer mock-runtime-token');
        assert.deepEqual(JSON.parse(opts.body),{scope:['https://www.googleapis.com/auth/playintegrity'],lifetime:'600s'});
        return new Response(JSON.stringify({accessToken:'mock-integrity-oauth-token'}),{status:iamStatus});
      }
      assert.equal(url,'https://playintegrity.googleapis.com/v1/'+APP+':decodeIntegrityToken');
      assert.equal(opts.headers.Authorization,'Bearer mock-integrity-oauth-token');
      assert.deepEqual(JSON.parse(opts.body),{integrity_token:'opaque-test'});
      return response({tokenPayloadExternal:{
        requestDetails:{requestPackageName:APP,requestHash:restoreIntegrityRequestHash(binding),timestampMillis:String(NOW)},
        appIntegrity:{appRecognitionVerdict:'PLAY_RECOGNIZED',packageName:APP,certificateSha256Digest:[certificate.toString('base64url')],versionCode:version},
        accountDetails:{appLicensingVerdict:licensing},deviceIntegrity:{deviceRecognitionVerdict:['MEETS_DEVICE_INTEGRITY']}}});
    }});
  return {gate,calls,failIAM:()=>{iamStatus=403;},version:v=>{version=v;},license:v=>{licensing=v;},cert:v=>{certificate=v;}};
}
test('only scoped keyless test credential and exact app decode; proof single-use',async()=>{
  const f=setup();
  const r=await f.gate.verify(binding,'opaque-test');
  assert.equal(r.status,'RESTORE_APP_INTEGRITY_VERIFIED');
  assert.equal(f.calls.length,3);assert.equal(f.gate.consume(r.proof,binding),true);
  assert.equal(f.gate.consume(r.proof,binding),false);
});
test('wrong project credential, old app version, unlicensed account, wrong app signing digest refuse',async()=>{
  const f=setup();f.failIAM();
  assert.equal((await f.gate.verify(binding,'opaque-test')).status,'INTEGRITY_REFUSED');
  assert.equal(f.calls.length,2);
  for(const alter of [x=>x.version('3'),x=>x.license('UNLICENSED'),x=>x.cert(Buffer.alloc(32,0xb5))]){
    const x=setup();alter(x);
    assert.equal((await x.gate.verify(binding,'opaque-test')).status,'INTEGRITY_REFUSED');
  }
});
