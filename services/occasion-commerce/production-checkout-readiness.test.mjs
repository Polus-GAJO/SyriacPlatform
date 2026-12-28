import test from 'node:test';
import assert from 'node:assert/strict';
import {createHash} from 'node:crypto';
import {productionCheckoutReadyRequestInput,productionCheckoutReadyPayload,productionCheckoutReadyResponseInput} from './production-checkout-readiness.mjs';

test('production checkout readiness wire matches the Kotlin vector, rejects alternate scope and separates response domains',()=>{
  const scope={channel:'PRODUCTION',store:'GOOGLE_PLAY',storeAppId:'org.syriacplatform',productId:'occasion_379',
    kind:'NON_CONSUMABLE',packageId:'org.syriacplatform.occasion.379',occasionId:'379',entitlementId:'occasion-379',
    installationKeyFingerprint:'sha256:'+'a'.repeat(64)};
  const target={channel:'PRODUCTION',catalogSequence:'1',revision:{packageId:scope.packageId,occasionId:'379',
    contentVersion:'sha256:'+'b'.repeat(64)},entitlementId:scope.entitlementId,releaseNumber:'1',archiveSha256:'sha256:'+'c'.repeat(64)};
  const input=(s=scope,t=target,option='reviewed-buy')=>productionCheckoutReadyRequestInput(s,t,option,'d'.repeat(64),'e'.repeat(64));
  const hash='b579955cb92ce848f0cf097a463e3691f194cb6b3c797d62e45775f7d5adf437';
  assert.equal(createHash('sha256').update(input()).digest('hex'),hash);
  assert.throws(()=>input({...scope,storeAppId:'org.syriacplatform.sandbox.commerce'}));
  assert.throws(()=>input(scope,{...target,entitlementId:'wrong'}));
  assert.throws(()=>input(scope,target,'bad option'));
  const payload=productionCheckoutReadyPayload(input(),1798010000);
  assert.equal(payload.toString(),hash+'\n1798010000\n1798010030');
  assert.equal(productionCheckoutReadyResponseInput('occasion-production-entitlement-v1',payload).toString(),
    'SyriacPlatform/Occasions/ProductionCheckoutReadyResponse/v1\noccasion-production-entitlement-v1\n'+payload.toString());
  assert.throws(()=>productionCheckoutReadyResponseInput('sandbox',payload));
  assert.throws(()=>productionCheckoutReadyPayload(input(),253402300799));
});
