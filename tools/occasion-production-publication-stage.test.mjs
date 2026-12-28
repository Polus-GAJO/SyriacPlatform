import test from 'node:test';
import assert from 'node:assert/strict';
import {generateKeyPairSync,sign} from 'node:crypto';
import {mkdtempSync,mkdirSync,readdirSync,copyFileSync,readFileSync,writeFileSync,rmSync} from 'node:fs';
import {join} from 'node:path';
import {tmpdir} from 'node:os';
import {fileURLToPath,pathToFileURL} from 'node:url';
import {production as p} from './occasion-production/deployment-identity.mjs';
import {digest,catalogObjectKey,readFirstEnvelope,validateFirstMapping} from './occasion-production/publication-envelope.mjs';
import {publicationRequest,publicationInventory,createPublicationStorage,verifyObject} from './occasion-production/publication-r2.mjs';
import {stageObjects,diagnoseObjects,safeStageFailure} from './occasion-production/stage-publication.mjs';
const accessKeyId='a'.repeat(32),secretAccessKey='b'.repeat(64);
const now=new Date('2026-12-28T12:00:00Z');
const a=Buffer.from('Synthetic archive 370 bytes, not real content.');
const b=Buffer.from('Synthetic archive 379 bytes, not real content.');
const e=(id,data)=>({revision:{occasionId:id,packageId:'org.syriacplatform.occasion'+id,contentVersion:'sha256:'+digest('test'+id)},
  entitlementId:'occasion-'+id,title:'Synthetic fixture '+id,displayOrder:id===370?0:1,releaseNumber:1,
  artifact:{format:'ZIP',archiveSha256:'sha256:'+digest(data),downloadSizeBytes:data.length,installedSizeBytes:100},
  compatibility:{targetSchemaVersion:'1.0',minimumCoreVersion:'1.0.0'},accessType:id===370?'FREE':'PAID',
  availability:'AVAILABLE',...(id===379?{androidProductId:'occasion_379'}:{})});
const catalog={schemaVersion:1,channel:'PRODUCTION',catalogSequence:1,entries:[e(370,a),e(379,b)]};
const payload=Buffer.from(JSON.stringify(catalog)),payloadSha=digest(payload);
const obj=(key,body)=>({key,body,sha:digest(body),size:body.length});
function localPlan(envelope=Buffer.from('synthetic envelope placeholder used for storage-only test')){
  const envelopeSha=digest(envelope);
  return {runId:'f'.repeat(32),payloadSha,envelopeSha,objects:[obj('occasion-370-'+digest(a)+'.zip',a),obj('occasion-379-'+digest(b)+'.zip',b),obj(catalogObjectKey(payloadSha,envelopeSha),envelope)]};
}
function fakeStorage({omitLength=false}={}){
  const contents=new Map(),calls=[];let fault=null;
  const xml=()=>'<ListBucketResult xmlns="http://s3.amazonaws.com/doc/2006-03-01/"><Name>'+p.bucket+'</Name><KeyCount>'+contents.size+
    '</KeyCount><IsTruncated>false</IsTruncated>'+[...contents].map(([key,data])=>'<Contents><Key>'+key+'</Key><Size>'+data.length+'</Size></Contents>').join('')+'</ListBucketResult>';
  const fetchImpl=async(url,options)=>{
    const u=new URL(url);assert.equal(u.host,p.accountId+'.r2.cloudflarestorage.com');assert.equal(options.redirect,'error');
    assert.ok(options.headers.Authorization.includes('Credential='+accessKeyId));assert(!JSON.stringify(options.headers).includes(secretAccessKey));
    const prefix='/'+p.bucket;assert.ok(u.pathname.startsWith(prefix));
    const key=u.pathname.slice(prefix.length+1);calls.push([options.method,key]);
    if(options.method==='GET'&&!key){assert.equal(u.search,'?list-type=2&max-keys=4');return new Response(xml());}
    if(options.method==='PUT'){
      assert.equal(options.headers['if-none-match'],'*');assert.ok(options.headers.Authorization.includes('if-none-match'));
      assert.equal(options.headers['content-length'],String(options.body.length));assert.equal(options.headers['x-amz-content-sha256'],digest(options.body));
      if(contents.has(key))return new Response(null,{status:412});
      contents.set(key,Buffer.from(options.body));
      if(fault===key)throw Error('Simulated response lost after create');
      return new Response(null,{status:200});
    }
    const data=contents.get(key);assert.equal(options.headers['accept-encoding'],'identity');
    return data?new Response(data,{headers:omitLength?{}:{'Content-Length':String(data.length)}}):new Response(null,{status:404});
  };
  return {contents,calls,fetchImpl,xml,fail:key=>{fault=key;},storage:createPublicationStorage({accessKeyId,secretAccessKey},{fetchImpl,now:()=>now,allowPut:true})};
}
test('fixed account and object keys, signed create-once conditional PUT, no arbitrary object or response inventory accepted',async()=>{
  const key=localPlan().objects[0].key;
  const req=publicationRequest({accessKeyId,secretAccessKey,method:'PUT',key,body:a,now});
  assert.equal(req.url,'https://'+p.accountId+'.r2.cloudflarestorage.com/'+p.bucket+'/'+key);
  assert.match(req.options.headers.Authorization,/SignedHeaders=content-length;content-type;host;if-none-match;x-amz-content-sha256;x-amz-date/);
  for(const args of [{key:'../bad'},{body:b},{method:'DELETE'},{key:key+'?x=1'}])assert.throws(()=>publicationRequest({accessKeyId,secretAccessKey,method:'PUT',key,body:a,now,...args}));
  const f=fakeStorage();assert.deepEqual(publicationInventory(f.xml()),[]);
  await f.storage.put(key,a);await f.storage.put(key,a);await verifyObject(f.storage,key,a.length,digest(a));
  for(const xml of [f.xml().replace('<IsTruncated>false','<IsTruncated>true'),f.xml().replace(key,'private/unapproved.zip'),
    f.xml().replace('<KeyCount>1','<KeyCount>2'),f.xml().replace(p.bucket,'wrong-bucket')])assert.throws(()=>publicationInventory(xml));
  const readOnly=createPublicationStorage({accessKeyId,secretAccessKey},{fetchImpl:f.fetchImpl});
  await assert.rejects(()=>readOnly.put(key,a),/Read-only/);
});
test('staging requires approval and only stages missing exact objects; lost response resumes without overwriting',async()=>{
  const plan=localPlan(),f=fakeStorage();let state=null,approval=false,checks=0;
  const args={plan,storage:f.storage,load:()=>state,save:v=>state=v,confirm:async()=>approval,preflight:async()=>{checks++;},log:()=>{}};
  await assert.rejects(()=>stageObjects(args),/cancelled/);assert.equal(f.contents.size,0);assert.equal(state,null);
  approval=true;f.fail(plan.objects[1].key);
  await assert.rejects(()=>stageObjects(args),/R2 PUT transport refused/);assert.equal(state.phase,'STAGING');assert.equal(f.contents.size,2);
  const before=f.calls.filter(x=>x[0]==='PUT').length;
  assert.deepEqual(await diagnoseObjects({...args}),{receipt:'STAGING',verified:2});
  assert.equal(f.calls.filter(x=>x[0]==='PUT').length,before);
  f.fail(null);await stageObjects(args);
  assert.equal(state.phase,'STAGED');assert.equal(f.contents.size,3);
  assert.deepEqual(f.calls.filter(x=>x[0]==='PUT').map(x=>x[1]),plan.objects.map(x=>x.key));
  await stageObjects(args);assert.equal(f.calls.filter(x=>x[0]==='PUT').length,3);
  f.contents.set(plan.objects[0].key,Buffer.alloc(a.length));await assert.rejects(()=>stageObjects(args),/digest/);
  assert(checks>=5);
  const unrecorded=fakeStorage();unrecorded.contents.set(plan.objects[0].key,a);
  await assert.rejects(()=>stageObjects({...args,storage:unrecorded.storage,load:()=>null}),/Unrecorded/);
  const outOfOrder=fakeStorage();outOfOrder.contents.set(plan.objects[1].key,b);
  await assert.rejects(()=>stageObjects({...args,storage:outOfOrder.storage,load:()=>({...state,phase:'STAGING'})}),/out-of-order/);
});
test('recorded partial upload resumes after a 200 streamed GET without Content-Length; digest remains mandatory',async()=>{
  const plan=localPlan(),f=fakeStorage({omitLength:true});let state=null;
  const args={plan,storage:f.storage,load:()=>state,save:v=>state=v,confirm:async()=>true,preflight:async()=>{},log:()=>{}};
  f.fail(plan.objects[0].key);
  await assert.rejects(()=>stageObjects(args),/transport refused/);assert.equal(state.phase,'STAGING');
  f.fail(null);
  assert.deepEqual(await diagnoseObjects(args),{receipt:'STAGING',verified:1});
  await stageObjects(args);assert.equal(state.phase,'STAGED');
  assert.deepEqual(f.calls.filter(x=>x[0]==='PUT').map(x=>x[1]),plan.objects.map(x=>x.key));
  for(const bad of [a.subarray(0,a.length-1),Buffer.concat([a,Buffer.from('x')]),Buffer.alloc(a.length)]){
    f.contents.set(plan.objects[0].key,bad);
    await assert.rejects(()=>verifyObject(f.storage,plan.objects[0].key,a.length,digest(a)),/size refused|digest refused/);
  }
  for(const [headers,code] of [[{'Content-Length':'1'},'CONTENT_LENGTH_MISMATCH'],[{'Content-Encoding':'gzip'},'CONTENT_ENCODING'],[{'Content-Range':'bytes 0-1/100'},'CONTENT_RANGE']]){
    const storage=createPublicationStorage({accessKeyId,secretAccessKey},{fetchImpl:async()=>new Response(a,{headers})});
    await assert.rejects(()=>verifyObject(storage,plan.objects[0].key,a.length,digest(a)),e=>safeStageFailure(e)==='Production object GET refused ('+code+').');
  }
});
test('read-only diagnostics report empty, partial and completed receipts and refuse unrecorded objects',async()=>{
  const plan=localPlan(),f=fakeStorage(),logs=[];let state=null;
  const args={plan,storage:f.storage,load:()=>state,preflight:async()=>{},log:v=>logs.push(v)};
  assert.deepEqual(await diagnoseObjects(args),{receipt:'ABSENT',verified:0});
  assert(logs.includes('OBJECT 370: MISSING'));
  f.contents.set(plan.objects[0].key,a);
  await assert.rejects(()=>diagnoseObjects(args),/Unrecorded/);
  assert(f.calls.every(x=>x[0]==='GET'));
});
test('diagnostic errors expose only status and allowlisted codes, never raw server body or credential',async()=>{
  const plan=localPlan(),credentials={accessKeyId,secretAccessKey};
  const storage=createPublicationStorage(credentials,{allowPut:true,fetchImpl:async()=>new Response('<Error><Code>SignatureDoesNotMatch</Code><Message>'+secretAccessKey+'</Message></Error>',{status:403})});
  await assert.rejects(()=>storage.put(plan.objects[0].key,a),e=>{
    assert.equal(safeStageFailure(e),'R2 PUT HTTP 403 (SignatureDoesNotMatch).');assert(!e.message.includes(secretAccessKey));return true;
  });
  assert.equal(safeStageFailure(Error(secretAccessKey)),'Unclassified failure at last printed step.');
});
test('first mapping and pinned signature mandatory; no synthetic signature accepted by genuine publisher verifier',()=>{
  assert.equal(validateFirstMapping(catalog),catalog);
  assert.throws(()=>validateFirstMapping({...catalog,entries:[{...catalog.entries[0],accessType:'PAID'},catalog.entries[1]]}));
  const key=generateKeyPairSync('ec',{namedCurve:'prime256v1'}),keyId='occasion-production-publisher-v1';
  const input=Buffer.concat([Buffer.from('SyriacPlatform/Occasions/RemoteCatalog/v1\nPRODUCTION\n'+keyId+'\n'),payload]);
  const signature=sign('sha256',input,key.privateKey);
  const bytes=Buffer.from(JSON.stringify({keyId,payloadHex:payload.toString('hex'),signatureHex:signature.toString('hex')})+'\n');
  assert.throws(()=>readFirstEnvelope(bytes,payloadSha),/signature verification failed/);
});
test('independent read-only audit authenticates full synthetic staged catalog and both archives; tamper refused',async t=>{
  const scratch=mkdtempSync(join(tmpdir(),'syriac-first-stage-test-'));t.after(()=>rmSync(scratch,{recursive:true,force:true}));
  const base=join(scratch,'services','occasion-commerce'),toolBase=join(scratch,'tools','occasion-production');mkdirSync(base,{recursive:true});mkdirSync(toolBase,{recursive:true});
  const serviceSource=fileURLToPath(new URL('../services/occasion-commerce/',import.meta.url)),toolSource=fileURLToPath(new URL('./occasion-production/',import.meta.url));
  for(const name of readdirSync(serviceSource)){
    if((name.endsWith('.mjs')&&!name.endsWith('.test.mjs'))||name==='production-publisher-pin.json')copyFileSync(join(serviceSource,name),join(base,name));
  }
  for(const name of ['publication-envelope.mjs','publication-r2.mjs','audit-staged-publication.mjs','r2-reader.mjs','runtime-config.mjs','deployment-identity.mjs','held-wire.mjs'])copyFileSync(join(toolSource,name),join(toolBase,name));
  // Ephemeral synthetic pin in isolated disposable copies only. No key
  // override or test switch in the actual production code.
  const publisher=generateKeyPairSync('ec',{namedCurve:'prime256v1'}),spki=publisher.publicKey.export({format:'der',type:'spki'});
  const pinFile=join(base,'production-publisher-pin.json'),pin=JSON.parse(readFileSync(pinFile,'utf8')),verifier=join(base,'production-catalog-review.mjs');
  const code=readFileSync(verifier,'utf8');assert.equal(code.split(pin.spkiSha256).length,2);
  const newPin='sha256:'+digest(spki);writeFileSync(verifier,code.replace(pin.spkiSha256,newPin));writeFileSync(pinFile,JSON.stringify({...pin,publicKeySpkiHex:spki.toString('hex'),spkiSha256:newPin}));
  const {catalogSigningInput}=await import(pathToFileURL(verifier).href),{auditPublication}=await import(pathToFileURL(join(toolBase,'audit-staged-publication.mjs')).href);
  const sig=sign('sha256',catalogSigningInput('PRODUCTION',pin.keyId,payload),publisher.privateKey);
  const bytes=Buffer.from(JSON.stringify({keyId:pin.keyId,payloadHex:payload.toString('hex'),signatureHex:sig.toString('hex')})+'\n');
  const plan=localPlan(bytes),f=fakeStorage();for(const o of plan.objects)f.contents.set(o.key,o.body);
  const config={schemaVersion:1,databaseId:p.databaseId,authoritySha256:p.authoritySha256,sourceKeyHex:'d'.repeat(64),
    r2:{accountId:p.accountId,bucket:p.bucket,accessKeyId,secretAccessKey}};
  const args={config,payloadSha,envelopeSha:plan.envelopeSha,fetchImpl:f.fetchImpl};
  const result=await auditPublication(args);assert.equal(result.archives,2);assert.equal(result.objects,3);
  assert(f.calls.every(x=>x[0]==='GET'));
  f.contents.set(plan.objects[1].key,Buffer.alloc(b.length));await assert.rejects(()=>auditPublication(args),/digest/);
});
