import test from 'node:test';
import assert from 'node:assert/strict';
import { generateKeyPairSync,createHash } from 'node:crypto';
import { existsSync,mkdirSync,mkdtempSync,readFileSync,rmSync,symlinkSync,writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { backupPublisher,verifyPublicPin } from './backup-occasion-production-publisher.mjs';
const keyName='occasion-production-publisher-v1.p12',pinName='occasion-production-publisher-v1-public.json',backupName='SyriacPlatform-PrivatePublisherBackup-v1';
function fixture(t) {
  const root=mkdtempSync(join(tmpdir(),'synthetic-publisher-backup-'));
  t.after(()=>rmSync(root,{recursive:true,force:true}));
  const sourceDir=join(root,'source'),destinationParent=join(root,'destination');
  mkdirSync(sourceDir);mkdirSync(destinationParent);
  const publicKey=generateKeyPairSync('ec',{namedCurve:'prime256v1'}).publicKey;
  const spki=publicKey.export({format:'der',type:'spki'});
  const expectedDigest='sha256:'+createHash('sha256').update(spki).digest('hex');
  const pin={kind:'PRODUCTION_CONTENT_PUBLISHER_PUBLIC_PIN_CANDIDATE',channel:'PRODUCTION',
    keyId:'occasion-production-publisher-v1',algorithm:'ECDSA_P256_SHA256_DER',
    publicKeySpkiHex:spki.toString('hex'),spkiSha256:expectedDigest,productionTrustEnabled:false};
  // Dummy bytes, not a real PKCS12 store. This module copies an already
  // verified encrypted file without decrypting or proving possession again.
  const keyBytes=Buffer.from('SYNTHETIC ENCRYPTED-FILE PLACEHOLDER');
  writeFileSync(join(sourceDir,keyName),keyBytes);writeFileSync(join(sourceDir,pinName),JSON.stringify(pin));
  return {root,sourceDir,destinationParent,expectedDigest,pin,keyBytes};
}
test('exact pin and encrypted bytes copied, repeat is idempotent',t=>{
  const f=fixture(t),r=backupPublisher(f);
  assert.equal(r.pin.spkiSha256,f.expectedDigest);
  assert.deepEqual(readFileSync(join(r.folder,keyName)),f.keyBytes);
  assert.deepEqual(readFileSync(join(r.folder,pinName)),readFileSync(join(f.sourceDir,pinName)));
  assert.equal(backupPublisher(f).folder,r.folder);
});
test('existing different key never overwritten and no pin added',t=>{
  const f=fixture(t),folder=join(f.destinationParent,backupName);mkdirSync(folder);
  writeFileSync(join(folder,keyName),'DIFFERENT');
  assert.throws(()=>backupPublisher(f),/differs/);
  assert.equal(readFileSync(join(folder,keyName),'utf8'),'DIFFERENT');
  assert.ok(!existsSync(join(folder,pinName)));
});
test('wrong or substituted public pin refuses before creating backup',t=>{
  const f=fixture(t);
  assert.throws(()=>backupPublisher({...f,expectedDigest:'sha256:'+'0'.repeat(64)}),/identity/);
  assert.ok(!existsSync(join(f.destinationParent,backupName)));
  const changed={...f.pin,publicKeySpkiHex:f.pin.publicKeySpkiHex.slice(0,-2)+(f.pin.publicKeySpkiHex.endsWith('00')?'01':'00')};
  assert.throws(()=>verifyPublicPin(Buffer.from(JSON.stringify(changed)),f.expectedDigest),/digest/);
});
test('an active pin or unexpected key id is refused',t=>{
  const f=fixture(t);
  for(const changed of [{...f.pin,productionTrustEnabled:true},{...f.pin,keyId:'fixture'}]){
    assert.throws(()=>verifyPublicPin(Buffer.from(JSON.stringify(changed)),f.expectedDigest),/identity/);
  }
});
test('Git destination and redirected directory refused',t=>{
  const f=fixture(t); mkdirSync(join(f.destinationParent,'.git'));
  assert.throws(()=>backupPublisher(f),/outside Git/);
  rmSync(join(f.destinationParent,'.git'),{recursive:true});
  const link=join(f.root,'redirect');symlinkSync(f.destinationParent,link,'junction');
  assert.throws(()=>backupPublisher({...f,destinationParent:link}),/plain directory/);
});
test('matching interrupted backup can resume without changing retained key',t=>{
  const f=fixture(t),folder=join(f.destinationParent,backupName);mkdirSync(folder);
  writeFileSync(join(folder,keyName),f.keyBytes);
  const r=backupPublisher(f);
  assert.equal(r.folder,folder);
  assert.deepEqual(readFileSync(join(folder,pinName)),readFileSync(join(f.sourceDir,pinName)));
});
