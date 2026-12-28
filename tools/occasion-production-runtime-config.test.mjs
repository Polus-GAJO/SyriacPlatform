import test from 'node:test';
import assert from 'node:assert/strict';
import {production as p} from './occasion-production/deployment-identity.mjs';
import {secretName,signedEmptyList,verifyEmptyR2,prepareRuntimeConfig,assertSecretMetadata,assertSecretVersions} from './occasion-production/runtime-config.mjs';
const access='a'.repeat(32),secret='b'.repeat(64),now=new Date('2026-12-28T13:24:05Z');
const xml='<ListBucketResult xmlns="http://s3.amazonaws.com/doc/2006-03-01/"><Name>'+p.bucket+'</Name><KeyCount>0</KeyCount><IsTruncated>false</IsTruncated></ListBucketResult>';
const mocked=(data=xml,status=200)=>async(url,options)=>{
  assert.equal(url,'https://'+p.accountId+'.r2.cloudflarestorage.com/'+p.bucket+'?list-type=2&max-keys=1');
  assert.equal(options.method,'GET');assert.equal(options.redirect,'error');
  assert.match(options.headers.Authorization,/^AWS4-HMAC-SHA256 Credential=[a-f0-9]{32}\/20261228\/auto\/s3\/aws4_request, SignedHeaders=host;x-amz-content-sha256;x-amz-date, Signature=[a-f0-9]{64}$/);
  assert(!JSON.stringify(options.headers).includes(secret));return new Response(data,{status});
};
test('R2 preparation is read-only against exact production bucket, empty response required before source key generation',async()=>{
  const signed=signedEmptyList(access,secret,now);
  assert.equal(signed.headers['x-amz-date'],'20261228T132405Z');
  assert.equal(signed.headers['x-amz-content-sha256'],'e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855');
  const first=await prepareRuntimeConfig(access,secret,{fetchImpl:mocked(),now});
  const second=await prepareRuntimeConfig(access,secret,{fetchImpl:mocked(),now});
  assert.equal(first.databaseId,p.databaseId);assert.equal(first.authoritySha256,p.authoritySha256);
  assert.equal(first.r2.bucket,p.bucket);assert.match(first.sourceKeyHex,/^[a-f0-9]{64}$/);
  assert.notEqual(first.sourceKeyHex,second.sourceKeyHex);
  for(const data of [xml.replace(p.bucket,'syriacplatform-sandbox'),xml.replace('<KeyCount>0','<KeyCount>1'),
    xml.replace('false','true'),xml.replace('</ListBucketResult>','<Contents/><\/ListBucketResult>'),xml.replace('<KeyCount>0</KeyCount>',''),'<Error/>']){
    await assert.rejects(()=>verifyEmptyR2(access,secret,{fetchImpl:mocked(data),now}));
  }
  await assert.rejects(()=>prepareRuntimeConfig(access,secret,{fetchImpl:mocked('<Error/>',403),now}));
  assert.throws(()=>signedEmptyList('wrong',secret,now));
});
test('only exact regional secret and enabled version 1 accepted; no silent rotation',()=>{
  const name='projects/'+p.projectNumber+'/secrets/'+secretName;
  const meta={name,labels:{environment:'production',purpose:'occasion-runtime'},replication:{userManaged:{replicas:[{location:p.region}]}}};
  assert.doesNotThrow(()=>assertSecretMetadata(meta));
  assert.throws(()=>assertSecretMetadata({...meta,name:name.replace(p.projectNumber,'686953482788')}));
  assert.throws(()=>assertSecretMetadata({...meta,replication:{automatic:{}}}));
  const v={name:name+'/versions/1',state:'ENABLED'};
  assert.doesNotThrow(()=>assertSecretVersions([v]));
  assert.throws(()=>assertSecretVersions([v,{...v,name:name+'/versions/2'}]));
  assert.throws(()=>assertSecretVersions([{...v,state:'DISABLED'}]));
});
