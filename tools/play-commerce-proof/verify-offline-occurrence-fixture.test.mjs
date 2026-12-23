import {test} from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync,readdirSync} from 'node:fs';
import {createHash,createPublicKey,verify} from 'node:crypto';

const dir=new URL('../../platform/commerceOfflineSandbox/src/main/assets/commerce-offline/',import.meta.url);
const data=name=>readFileSync(new URL(name,dir));
test('offline Occasions fixture: exact sandbox catalog and synthetic free archive only',()=>{
  assert.deepEqual(readdirSync(dir).sort(),['catalog-signature.hex','catalog.json','free-archive.base64','publisher-spki.hex']);
  const payload=data('catalog.json');
  const key=createPublicKey({key:Buffer.from(data('publisher-spki.hex').toString(),'hex'),type:'spki',format:'der'});
  assert.equal(key.asymmetricKeyDetails.namedCurve,'prime256v1');
  const signature=Buffer.from(data('catalog-signature.hex').toString(),'hex');
  const message=Buffer.concat([Buffer.from('SyriacPlatform/Occasions/RemoteCatalog/v1\nSANDBOX\noffline-commerce-v1\n'),payload]);
  assert.equal(verify('sha256',message,key,signature),true);
  const altered=Buffer.from(message);altered[altered.length-2]^=1;
  assert.equal(verify('sha256',altered,key,signature),false);
  const catalog=JSON.parse(payload);
  assert.equal(catalog.channel,'SANDBOX');assert.equal(catalog.catalogSequence,1);
  assert.equal(catalog.entries.length,2);
  const [free,paid]=catalog.entries;
  assert.equal(free.revision.packageId,'org.syriacplatform.sandbox.offline.990001');
  assert.equal(free.accessType,'FREE');assert.equal(free.androidProductId,undefined);
  assert.equal(paid.revision.packageId,'org.syriacplatform.sandbox.offline.990002');
  assert.equal(paid.accessType,'PAID');assert.equal(paid.androidProductId,'offline_fixture_paid_990002');
  const archive=Buffer.from(data('free-archive.base64').toString(),'base64');
  assert.equal(archive.length,free.artifact.downloadSizeBytes);
  assert.equal('sha256:'+createHash('sha256').update(archive).digest('hex'),free.artifact.archiveSha256);
  assert.notEqual(free.artifact.archiveSha256,paid.artifact.archiveSha256);
  const eocd=archive.length-22;assert.equal(archive.readUInt32LE(eocd),0x06054b50);
  let offset=archive.readUInt32LE(eocd+16),expanded=0;
  for(let i=0;i<archive.readUInt16LE(eocd+10);i++){
    assert.equal(archive.readUInt32LE(offset),0x02014b50);
    assert.equal(archive.readUInt16LE(offset+8),0x800);
    const local=archive.readUInt32LE(offset+42);
    assert.equal(archive.readUInt32LE(local),0x04034b50);
    assert.equal(archive.readUInt16LE(local+6),0x800);
    assert.equal(archive.readUInt16LE(offset+30),0);assert.equal(archive.readUInt16LE(offset+32),0);
    expanded+=archive.readUInt32LE(offset+24);
    offset+=46+archive.readUInt16LE(offset+28);
  }
  assert.equal(offset,eocd);assert.equal(expanded,free.artifact.installedSizeBytes);
});
