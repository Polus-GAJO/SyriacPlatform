import test from 'node:test';
import assert from 'node:assert/strict';
import {createHash} from 'node:crypto';
import {production as p} from './occasion-production/deployment-identity.mjs';
import {createProductionR2Reader} from './occasion-production/r2-reader.mjs';
import {verifyExactArchiveReadback} from '../services/occasion-commerce/production-archive-publication.mjs';
const config={schemaVersion:1,databaseId:p.databaseId,authoritySha256:p.authoritySha256,sourceKeyHex:'c'.repeat(64),
  r2:{accountId:p.accountId,bucket:p.bucket,accessKeyId:'a'.repeat(32),secretAccessKey:'b'.repeat(64)}};
const bytes=Buffer.from('synthetic archive bytes only; no author data');
const sha=createHash('sha256').update(bytes).digest('hex');
const request={accountId:p.accountId,bucket:p.bucket,objectKey:'occasion-370-'+sha+'.zip',expectedBytes:bytes.length,signal:AbortSignal.timeout(10000)};
const artifact={format:'ZIP',archiveSha256:'sha256:'+sha,downloadSizeBytes:bytes.length,installedSizeBytes:100};
test('exact private authenticated GET streams into full digest verification',async()=>{
  const read=createProductionR2Reader(config,{now:()=>new Date('2026-12-28T12:34:56Z'),fetchImpl:async(url,o)=>{
    assert.equal(url,'https://'+p.accountId+'.r2.cloudflarestorage.com/'+p.bucket+'/'+request.objectKey);
    assert.equal(o.method,'GET');assert.equal(o.redirect,'error');assert.equal(o.headers['accept-encoding'],'identity');assert.match(o.headers.Authorization,/AWS4-HMAC-SHA256 Credential=/);
    assert(!JSON.stringify(o.headers).includes(config.r2.secretAccessKey));
    return new Response(bytes,{headers:{'Content-Length':String(bytes.length)}});
  }});
  const got=await read(request);
  assert.equal(got.objectKey,request.objectKey);
  await verifyExactArchiveReadback({...got,artifact,signal:request.signal});
});
test('rejects wrong bucket, key, length, cancellation and response encodings; tampered bytes fail digest',async()=>{
  assert.throws(()=>createProductionR2Reader({...config,r2:{...config.r2,bucket:'sandbox'}}));
  let calls=0;
  const read=createProductionR2Reader(config,{fetchImpl:async()=>{calls++;return new Response(Buffer.alloc(bytes.length),{headers:{'Content-Length':String(bytes.length)}});}});
  for(const patch of [{accountId:'wrong'},{bucket:'sandbox'},{objectKey:'../bad.zip'},{objectKey:request.objectKey+'?x=1'},{expectedBytes:1},{signal:AbortSignal.abort()}])
    await assert.rejects(()=>read({...request,...patch}));
  assert.equal(calls,0);
  const got=await read(request);await assert.rejects(()=>verifyExactArchiveReadback({...got,artifact}),/digest/);
  for(const [status,headers] of [[403,{}],[206,{'Content-Range':'bytes 0-2/100'}],[200,{'Content-Encoding':'gzip'}],[200,{'Content-Length':'1'}],[200,{'Content-Length':''}]]){
    const bad=createProductionR2Reader(config,{fetchImpl:async()=>new Response(bytes,{status,headers:{'Content-Length':String(bytes.length),...headers}})});
    await assert.rejects(()=>bad(request));
  }
});

test('streamed full GET with no Content-Length still requires exact byte count and digest',async()=>{
  for(const data of [bytes,bytes.subarray(0,bytes.length-1),Buffer.concat([bytes,Buffer.from('x')]),Buffer.alloc(bytes.length)]){
    const read=createProductionR2Reader(config,{fetchImpl:async(_url,o)=>{
      assert.equal(o.headers['accept-encoding'],'identity');
      const response=new Response(data);assert.equal(response.headers.get('content-length'),null);return response;
    }});
    const got=await read(request);
    const verify=()=>verifyExactArchiveReadback({...got,artifact,signal:request.signal});
    if(data===bytes)await verify();else await assert.rejects(verify,/size refused|digest or size refused/);
  }
});
