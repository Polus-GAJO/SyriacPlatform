// Synthetic cross-language vectors. No private key, provider access, R2 read
// or real entitlement. Kotlin verification is separately run by Gradle.
import {readFileSync} from 'node:fs';
import {createHash,createPublicKey,verify} from 'node:crypto';
import assert from 'node:assert/strict';
import test from 'node:test';
import * as wire from '../services/occasion-commerce/internal-test-purchase-authority.mjs';
import {internalTestCheckoutCorrelation} from '../services/occasion-commerce/google-play-read.mjs';
import {targetParts} from '../services/occasion-commerce/paid-download.mjs';

const source=readFileSync(new URL('../platform/shared/src/androidHostTest/kotlin/org/syriacplatform/content/library/InternalTestOccasionProtocolTest.kt',import.meta.url),'utf8');
const fixture=k=>{
  const match=new RegExp('private const val '+k+' = """([^\\n]+)"""').exec(source);
  assert(match,k);return match[1];
};
const sha=x=>createHash('sha256').update(x).digest('hex');
const fp='sha256:'+'a'.repeat(64),nonce='c'.repeat(64),challenge='d'.repeat(64),sourceId='e'.repeat(64);
const tokenHash=sha('synthetic-token'),zero='0'.repeat(64);
const issued=1798690000000,lease=issued+600000;
const target={channel:'PRODUCTION',catalogSequence:'1',revision:{
  packageId:'org.syriacplatform.occasion379',occasionId:'379',contentVersion:'sha256:'+'b'.repeat(64)},
  entitlementId:'occasion-379',releaseNumber:'1',
  archiveSha256:'sha256:193d3a20b0682e60268aabacb799f5cabfc4206bcc85c613ade2542ec5f7bd9b'};
const spki=Buffer.from(fixture('KEY_SPKI'),'hex');
const pub=createPublicKey({key:spki,format:'der',type:'spki'});
const ownedPayload=wire.internalTestReceiptPayload(fp,sourceId,1,'TEST_OWNED',nonce,issued,lease);
function check(proof,payload,input){
  assert.deepEqual(Object.keys(proof).sort(),['keyId','payload','signature']);
  assert.equal(proof.keyId,wire.INTERNAL_TEST_RECEIPT_KEY_ID);
  assert.equal(proof.payload,payload.toString('hex'));
  const signature=Buffer.from(proof.signature,'hex');
  assert(verify('sha256',input(payload),pub,signature));
  assert(!verify('sha256',Buffer.concat([Buffer.from('OTHER\n'),payload]),pub,signature));
}

test('native Kotlin vector hashes match current six request wire inputs and checkout correlation',()=>{
  assert.equal(internalTestCheckoutCorrelation(fp),fixture('CORRELATION'));
  assert.equal(sha(wire.internalTestPurchaseIssueInput(fp,'RECHECK',nonce,tokenHash)),fixture('PURCHASE_ISSUE_SHA'));
  assert.equal(sha(wire.internalTestPurchaseRequestInput(fp,'RECHECK',nonce,tokenHash,challenge)),fixture('PURCHASE_REQUEST_SHA'));
  for(const [operation,hash,prefix] of [['CHECKOUT_READY',zero,'CHECKOUT'],['DOWNLOAD',tokenHash,'DOWNLOAD']]){
    assert.equal(sha(wire.internalTestDeliveryIssueInput(fp,operation,target,nonce,hash)),fixture(prefix+'_ISSUE_SHA'));
    assert.equal(sha(wire.internalTestDeliveryRequestInput(fp,operation,target,nonce,hash,challenge)),fixture(prefix+'_REQUEST_SHA'));
  }
});

test('native Kotlin signed synthetic owned and denied vectors have exact test-only receipt payloads',()=>{
  assert.equal('sha256:'+sha(spki),fixture('KEY_PIN'));
  check(JSON.parse(fixture('OWNED')),ownedPayload,wire.internalTestReceiptSignatureInput);
  check(JSON.parse(fixture('DENIED')),wire.internalTestReceiptPayload(fp,sourceId,2,'TEST_DENIED',nonce,issued,lease),
    wire.internalTestReceiptSignatureInput);
});

test('native Kotlin synthetic readiness and capability vectors have exact bound payloads',()=>{
  const common=[...ownedPayload.toString('ascii').split('\n').slice(0,10),...targetParts(target)];
  const ready=JSON.parse(fixture('READY')),grant=JSON.parse(fixture('GRANT'));
  assert.equal(ready.status,'TEST_CHECKOUT_READY');
  check(ready.testReady,Buffer.from([...common,nonce,String(issued),String(issued+30000)].join('\n')),
    wire.internalTestCheckoutReadySignatureInput);
  assert.equal(grant.status,'TEST_DOWNLOAD_GRANTED');
  assert.deepEqual(grant.testGrant.target,target);
  assert.equal(grant.testGrant.expiresAtMs,issued+120000);
  check(grant.testGrant.proof,Buffer.from([...common,sourceId,'1',nonce,sha(grant.testGrant.url),
    String(issued),String(issued+120000)].join('\n')),wire.internalTestDownloadGrantSignatureInput);
});
