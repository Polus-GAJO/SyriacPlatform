import test from 'node:test';
import assert from 'node:assert/strict';
import {generateKeyPairSync,createHash,sign} from 'node:crypto';
import {createRestoreIntegrityDiagnostic,diagnosticFrame} from './restore-integrity-diagnostic.mjs';
import {createMigrationHttpBoundary} from './restore-migration-host.mjs';
import {HOST} from './d1-wire.mjs';
const APP='org.syriacplatform.sandbox.commerce',NOW=1798376000000;
const cert=Buffer.alloc(32,0xa5),cert2=Buffer.alloc(32,0xb2);
const key=generateKeyPairSync('ec',{namedCurve:'prime256v1'});
const publicKeySpki=key.publicKey.export({format:'der',type:'spki'}).toString('hex');
function setup(){
  const requestNonce='c'.repeat(64),timestampMillis=String(NOW);
  const frame=diagnosticFrame(publicKeySpki,requestNonce,timestampMillis);
  const hash=createHash('sha256').update(frame).digest('hex');
  const body={publicKeySpki,requestNonce,timestampMillis,
    signature:sign('sha256',frame,key.privateKey).toString('hex'),integrityToken:'opaque-diagnostic'};
  const payload={requestDetails:{requestPackageName:APP,requestHash:hash,timestampMillis},
    appIntegrity:{appRecognitionVerdict:'PLAY_RECOGNIZED',packageName:APP,versionCode:'4',
      certificateSha256Digest:[cert2.toString('base64url'),cert.toString('base64url')]},
    accountDetails:{appLicensingVerdict:'LICENSED'},deviceIntegrity:{deviceRecognitionVerdict:['MEETS_DEVICE_INTEGRITY']}};
  let calls=0;
  const run=createRestoreIntegrityDiagnostic({originalInstallationSpki:publicKeySpki,now:()=>NOW,getRuntimeToken:async()=>'runtime',
    fetchImpl:async(url,opts)=>{
      calls++;
      if(url.includes('iamcredentials.googleapis.com')){
        assert.deepEqual(JSON.parse(opts.body),{scope:['https://www.googleapis.com/auth/playintegrity'],lifetime:'600s'});
        return Response.json({accessToken:'diagnostic-access'});
      }
      assert.equal(url,'https://playintegrity.googleapis.com/v1/'+APP+':decodeIntegrityToken');
      assert.deepEqual(JSON.parse(opts.body),{integrity_token:'opaque-diagnostic'});
      return Response.json({tokenPayloadExternal:payload});
    }});
  return {body,payload,run,calls:()=>calls};
}
test('original key diagnostic returns only the actual sorted public cert set, no grant',async()=>{
  const f=setup(),r=await f.run(f.body);
  assert.deepEqual(r,{status:'V4_INTEGRITY_DIAGNOSTIC_ONLY',certificateSha256Hex:[cert.toString('hex'),cert2.toString('hex')],grantsEntitlement:false});
  assert.equal(await f.run(f.body),null);assert.equal(f.calls(),2);
});
test('diagnostic rejects forged request, stale request, wrong decoded frame/version/license/device and duplicate cert',async()=>{
  for(const alter of [f=>f.body.signature='00'.repeat(8),f=>f.body.timestampMillis=String(NOW-121000),
    f=>f.payload.requestDetails.requestHash='a'.repeat(64),f=>f.payload.appIntegrity.versionCode='3',
    f=>f.payload.accountDetails.appLicensingVerdict='UNLICENSED',f=>f.payload.deviceIntegrity.deviceRecognitionVerdict=[],
    f=>f.payload.appIntegrity.certificateSha256Digest=[cert.toString('base64url'),cert.toString('base64url')]]){
    const f=setup();alter(f);assert.equal(await f.run(f.body),null);
  }
});
test('diagnostic route separate; never contacts seed gate and refuses absent diagnostic',async()=>{
  const f=setup();const gate={issue:()=>assert.fail('migration issue'),submit:()=>assert.fail('migration submit')};
  const request=()=>new Request('https://'+HOST+'/v1/diagnostic/integrity',{method:'POST',
    headers:{'Content-Type':'application/json'},body:JSON.stringify(f.body)});
  const handler=createMigrationHttpBoundary({gate,admit:async()=>()=>{},diagnostic:f.run});
  assert.equal((await handler(request())).status,200);
  assert.equal((await createMigrationHttpBoundary({gate,admit:async()=>()=>{}})(request())).status,404);
});
