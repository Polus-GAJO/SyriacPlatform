import test from 'node:test';
import assert from 'node:assert/strict';
import {generateKeyPairSync,sign,createHash} from 'node:crypto';
import {mkdtempSync,mkdirSync,readdirSync,copyFileSync,readFileSync,writeFileSync,rmSync,existsSync} from 'node:fs';
import {join} from 'node:path';
import {tmpdir} from 'node:os';
import {fileURLToPath,pathToFileURL} from 'node:url';
import {production as p,identityTable} from './occasion-production/deployment-identity.mjs';
import {gateTable,nonceTable} from './occasion-production/rpc-worker.mjs';
import {statements} from './occasion-production/rpc-vocabulary.mjs';
import {heldCommerceDdl,rehearseHeldCommerceSchema,verifyHeldCommerceSchema} from './occasion-production/held-commerce-schema.mjs';
import {rpcFixture} from './occasion-production/test-support/rpc-fixture.mjs';
import {publication,stagedArchives} from './occasion-production/staged-wire.mjs';
import {prepareHeldRuntimePreflight} from './occasion-production/held-runtime-preflight.mjs';
import {prepareLibraryCatalog} from './occasion-production/prepare-library-catalog.mjs';
import {restrictFreeLibraryDatabase} from './occasion-production/prepare-free-library-authority.mjs';
import {FIRST_LIBRARY_CERTIFICATES} from '../services/occasion-commerce/production-free-library-policy.mjs';
import {installationAdmissionInput,installationIntegrityRequestHash} from '../services/occasion-commerce/play-integrity-admission.mjs';
import {freeDownloadRequestInput} from '../services/occasion-commerce/free-download.mjs';
import {createLibraryCatalogHost} from './occasion-production/library-catalog-host.mjs';
import {CATALOG_HISTORY_PATH,CATALOG_HISTORY_TYPE} from '../services/occasion-commerce/production-catalog-delivery.mjs';
const digest=b=>createHash('sha256').update(b).digest('hex');
const install=f=>{for(const {sql} of heldCommerceDdl())f.sql.exec(sql);};
const verify=f=>verifyHeldCommerceSchema(async sql=>f.sql.prepare(sql).all());
const rowCount=(f,table)=>f.sql.prepare('SELECT count(*) AS n FROM '+table).get().n;

test('local closed-schema rehearsal covers all production DDL but no mode, authority, nonce or entitlement rows',async t=>{
  const summary=await rehearseHeldCommerceSchema();
  assert.deepEqual(summary,{databaseId:p.databaseId,ddlCount:23,tableCount:14,indexCount:9,
    schemaSha256:summary.schemaSha256,gateEnabled:false,nonceCount:0,commerceRows:0});
  assert.match(summary.schemaSha256,/^[a-f0-9]{64}$/);
  assert.deepEqual(await rehearseHeldCommerceSchema(),summary);
  assert(heldCommerceDdl().every(x=>/^CREATE (TABLE|INDEX) IF NOT EXISTS /.test(x.sql)));
  const f=rpcFixture(t,{enabled:false});
  install(f);
  assert.deepEqual(await verify(f),summary);
  // Exact independently authenticated typed client still cannot initialize
  // mode, read commerce state, or create a nonce with all new tables present.
  const q=(id,...args)=>f.client.prepare(statements[id]).bind(...args);
  await assert.rejects(()=>f.client.batch([q('productionSourcesSchema'),q('sourcesIndex'),q('decisionsSchema'),q('productionLedgerModeSchema'),
    q('productionAckSchemaCheck'),q('ledgerModeInsert','PRODUCTION_RESTORED','PRODUCTION_RESTORED'),q('ledgerModeRead')]));
  await assert.rejects(()=>f.client.batch([q('authority_schema'),q('authority_insert','a'.repeat(64)),q('authority_read')]));
  assert.equal(rowCount(f,'occasion_commerce_v1_mode'),0);
  assert.equal(rowCount(f,'occasion_commerce_v1_production_authority_pin'),0);
  assert.equal(rowCount(f,nonceTable),0);
  assert.deepEqual(await verify(f),summary);
});

test('held commerce verification refuses altered schema, authority state, identity, gate and replay rows',async t=>{
  const f=rpcFixture(t,{enabled:false});install(f);
  const cases=[
    ['CREATE TABLE unexpected(x)','DROP TABLE unexpected'],
    ['UPDATE '+gateTable+' SET enabled=1','UPDATE '+gateTable+' SET enabled=0'],
    ["UPDATE "+identityTable+" SET target_db='wrong'","UPDATE "+identityTable+" SET target_db='"+p.databaseId+"'"],
    ["INSERT INTO "+nonceTable+" VALUES('test',1,1)",'DELETE FROM '+nonceTable],
    ["INSERT INTO occasion_commerce_v1_mode VALUES(1,'PRODUCTION_RESTORED')",'DELETE FROM occasion_commerce_v1_mode'],
    ["INSERT INTO occasion_commerce_v1_production_authority_pin VALUES(1,'test')",'DELETE FROM occasion_commerce_v1_production_authority_pin'],
    ["INSERT INTO occasion_commerce_v1_sources(source_id,scope_id,state) VALUES('s','x','UNACKNOWLEDGED')",'DELETE FROM occasion_commerce_v1_sources']
  ];
  for(const [mutation,undo] of cases){f.sql.exec(mutation);await assert.rejects(()=>verify(f));f.sql.exec(undo);}
  await verify(f);
  await assert.rejects(()=>verifyHeldCommerceSchema(async sql=>{
    const result=f.sql.prepare(sql).all();
    if(sql==='SELECT count(*) AS n FROM occasion_commerce_v1_sources')f.sql.exec('UPDATE '+gateTable+' SET enabled=1');
    return result;
  }),/changed|gate/i);
});

const config={schemaVersion:1,databaseId:p.databaseId,authoritySha256:p.authoritySha256,sourceKeyHex:'c'.repeat(64),
  r2:{accountId:p.accountId,bucket:p.bucket,accessKeyId:'a'.repeat(32),secretAccessKey:'b'.repeat(64)}};
const fixtureBytes=[Buffer.from('Local-only synthetic archive for 370; no author bytes.'),Buffer.from('Local-only synthetic archive for 379; no author bytes.')];
const entries=[370,379].map((id,i)=>({revision:{occasionId:id,packageId:'org.syriacplatform.occasion'+id,contentVersion:'sha256:'+digest('local-'+id)},
  entitlementId:'occasion-'+id,title:'Synthetic '+id,displayOrder:i,releaseNumber:1,artifact:{format:'ZIP',archiveSha256:'sha256:'+digest(fixtureBytes[i]),
    downloadSizeBytes:fixtureBytes[i].length,installedSizeBytes:100},compatibility:{targetSchemaVersion:'1.0',minimumCoreVersion:'1.0.0'},
  accessType:i===0?'FREE':'PAID',availability:'AVAILABLE',...(i===1?{androidProductId:'occasion_379'}:{})}));
const keyId='occasion-production-publisher-v1';
const catalog={schemaVersion:1,channel:'PRODUCTION',catalogSequence:1,entries};
const payload=Buffer.from(JSON.stringify(catalog));
function copySource(from,to){
  mkdirSync(to,{recursive:true});
  for(const name of readdirSync(from,{withFileTypes:true})){
    if(name.isDirectory()||name.name.endsWith('.test.mjs'))continue;
    if(name.name.endsWith('.mjs')||name.name==='production-publisher-pin.json')copyFileSync(join(from,name.name),join(to,name.name));
  }
}
async function fixture(t){
  const tmp=mkdtempSync(join(tmpdir(),'syriac-held-composition-'));t.after(()=>rmSync(tmp,{recursive:true,force:true}));
  const base=join(tmp,'services','occasion-commerce'),tools=join(tmp,'tools','occasion-production');
  copySource(fileURLToPath(new URL('../services/occasion-commerce/',import.meta.url)),base);
  copySource(fileURLToPath(new URL('./occasion-production/',import.meta.url)),tools);
  // Synthetic keys and candidate pin mutations are restricted to the
  // disposable module copy. No key override exists in production APIs.
  const pair=generateKeyPairSync('ec',{namedCurve:'prime256v1'}),spki=pair.publicKey.export({format:'der',type:'spki'});
  const pinFile=join(base,'production-publisher-pin.json'),verifier=join(base,'production-catalog-review.mjs');
  const pin=JSON.parse(readFileSync(pinFile,'utf8')),code=readFileSync(verifier,'utf8'),newPin='sha256:'+digest(spki);
  assert.equal(code.split(pin.spkiSha256).length,2);
  writeFileSync(verifier,code.replace(pin.spkiSha256,newPin));
  writeFileSync(pinFile,JSON.stringify({...pin,publicKeySpkiHex:spki.toString('hex'),spkiSha256:newPin}));
  const sig=sign('sha256',Buffer.concat([Buffer.from('SyriacPlatform/Occasions/RemoteCatalog/v1\nPRODUCTION\n'+keyId+'\n'),payload]),pair.privateKey);
  const envelope=Buffer.from(JSON.stringify({keyId,payloadHex:payload.toString('hex'),signatureHex:sig.toString('hex')})+'\n');
  const key='catalog-v1-'+digest(payload)+'-'+digest(envelope)+'.json';
  const archiveKeys=entries.map(e=>'occasion-'+e.revision.occasionId+'-'+e.artifact.archiveSha256.slice(7)+'.zip');
  const stageFile=join(tools,'staged-wire.mjs');
  let staged=readFileSync(stageFile,'utf8').replace(publication.payloadSha,digest(payload)).replace(publication.envelopeSha,digest(envelope));
  for(const [i,a] of stagedArchives.entries()){
    assert.equal(staged.split(a.sha).length,2);assert.equal(staged.split(String(a.size)).length,2);
    staged=staged.replace(a.sha,entries[i].artifact.archiveSha256.slice(7)).replace(String(a.size),String(fixtureBytes[i].length));
  }
  writeFileSync(stageFile,staged);
  const contents=new Map([[key,envelope],...archiveKeys.map((k,i)=>[k,fixtureBytes[i]])]),calls=[];
  const fetchImpl=async(url,options)=>{
    const u=new URL(url),prefix='/'+p.bucket;
    assert.equal(u.host,p.accountId+'.r2.cloudflarestorage.com');assert.equal(options.method,'GET');
    assert.equal(options.redirect,'error');assert(u.pathname.startsWith(prefix));assert(!options.headers.Authorization.includes(config.r2.secretAccessKey));
    const objectKey=u.pathname.slice(prefix.length+1);calls.push(objectKey);
    if(!objectKey){
      assert.equal(u.search,'?list-type=2&max-keys=4');
      return new Response('<ListBucketResult><Name>'+p.bucket+'</Name><KeyCount>'+contents.size+'</KeyCount><IsTruncated>false</IsTruncated>'+
        [...contents].map(([k,b])=>'<Contents><Key>'+k+'</Key><Size>'+b.length+'</Size></Contents>').join('')+'</ListBucketResult>');
    }
    assert.equal(options.headers['accept-encoding'],'identity');
    const bytes=contents.get(objectKey);
    return bytes?new Response(bytes):new Response(null,{status:404});
  };
  const {prepareHeldRuntimePreflight:prepare}=await import(pathToFileURL(join(tools,'held-runtime-preflight.mjs')).href);
  // Independent SOC1 wire used to check exact output rather than trusting
  // the encoder/result itself: count and fields are unsigned 32-bit BE.
  const word=n=>{const b=Buffer.alloc(4);b.writeUInt32BE(n);return b;};
  const fields=[Buffer.from(keyId,'ascii'),payload,sig];
  const history=Buffer.concat([word(0x534f4331),word(1),...fields.flatMap(b=>[word(b.length),b])]);
  const {prepareLibraryCatalog:prepareCatalog}=await import(pathToFileURL(join(tools,'prepare-library-catalog.mjs')).href);
  const {createLibraryCatalogHost:catalogHost}=await import(pathToFileURL(join(tools,'library-catalog-host.mjs')).href);
  const {prepareFreeLibraryAuthority:prepareFree}=await import(pathToFileURL(join(tools,'prepare-free-library-authority.mjs')).href);
  const catalogDeploy=await import(pathToFileURL(join(tools,'deploy-library-catalog.mjs')).href);
  const catalogRelease=await import(pathToFileURL(join(tools,'library-catalog-release.mjs')).href);
  return {prepare,prepareCatalog,catalogHost,prepareFree,contents,calls,fetchImpl,key,envelope,archiveKeys,history,catalogDeploy,catalogRelease};
}
test('held runtime binds exact signed catalog to client wire and both private readbacks; no delivery or store approval',async t=>{
  const f=await fixture(t);
  const r=await f.prepare({config,fetchImpl:f.fetchImpl});
  assert.equal(r.status,'PRODUCTION_RUNTIME_PREFLIGHT_HELD');
  assert.equal(r.catalogSequence,1);assert.equal(r.catalogPayloadSha256,digest(payload));assert.equal(r.catalogEnvelopeSha256,digest(f.envelope));
  assert.equal(r.catalogHistorySha256,digest(f.history));assert.equal(r.catalogHistoryBytes,f.history.length);
  assert.equal(r.freeOccasionId,370);assert.equal(r.paidOccasionId,379);assert.equal(r.paidProductId,'occasion_379');
  assert.equal(r.archiveCount,2);assert.equal(r.storeAppId,'org.syriacplatform');
  for(const flag of ['purchaseOptionReviewed','playAdmissionReviewed','publicationEnabled','commerceEnabled'])assert.equal(r[flag],false);
  assert.equal(r.schemaRehearsal.commerceRows,0);assert.equal(r.schemaRehearsal.gateEnabled,false);
  assert.deepEqual(f.calls,['',f.key,...f.archiveKeys,'']);
  const text=JSON.stringify(r);
  for(const secret of [config.r2.secretAccessKey,config.r2.accessKeyId,config.sourceKeyHex,payload.toString('hex'),'Synthetic 370'])assert(!text.includes(secret));
  assert(!Object.hasOwn(r,'policy')&&!Object.hasOwn(r,'envelope'));
});
test('held runtime refuses genuine pin mismatch, wrong config, catalog tamper, archive tamper and unexpected inventory',async t=>{
  const f=await fixture(t),args={config,fetchImpl:f.fetchImpl};
  // A perfectly signed synthetic catalog cannot replace the real pins.
  await assert.rejects(()=>prepareHeldRuntimePreflight(args));
  await assert.rejects(()=>f.prepare({...args,config:{...config,databaseId:'wrong'}}));
  f.contents.set(f.key,Buffer.alloc(f.envelope.length));await assert.rejects(()=>f.prepare(args),/digest/);
  f.contents.set(f.key,f.envelope);
  f.contents.set(f.archiveKeys[1],Buffer.alloc(fixtureBytes[1].length));await assert.rejects(()=>f.prepare(args),/digest/);
  f.contents.set(f.archiveKeys[1],fixtureBytes[1]);
  f.contents.set('occasion-370-'+'a'.repeat(64)+'.zip',Buffer.from('extra'));
  await assert.rejects(()=>f.prepare(args));
  f.contents.delete('occasion-370-'+'a'.repeat(64)+'.zip');
  // Inventory changing after the full stream read must also fail.
  const late=async(url,o)=>{const response=await f.fetchImpl(url,o);
    if(url.endsWith(f.archiveKeys[1]))f.contents.delete(f.archiveKeys[0]);return response;};
  await assert.rejects(()=>f.prepare({...args,fetchImpl:late}),/inventory changed/);
});

test('actual library metadata preparation only reads the pinned signed catalog; explicit approval and genuine pins required',async t=>{
  const f=await fixture(t),args={config,fetchImpl:f.fetchImpl};
  await assert.rejects(()=>f.prepareCatalog(args),/not approved/);
  assert.deepEqual(f.calls,[]);
  await assert.rejects(()=>prepareLibraryCatalog({...args,catalogPublicationApproved:true}),/inventory/);
  f.calls.length=0;
  const bytes=await f.prepareCatalog({...args,catalogPublicationApproved:true});
  assert.deepEqual(bytes,f.envelope);
  assert.deepEqual(f.calls,['',f.key,'']);
  // No archive read, no write, no secret or access key in deployment input.
  assert(!bytes.includes(config.r2.secretAccessKey));
  f.contents.set(f.key,Buffer.alloc(f.envelope.length));
  await assert.rejects(()=>f.prepareCatalog({...args,catalogPublicationApproved:true}),/digest/);
  f.contents.set(f.key,f.envelope);
  const changed=async(url,o)=>{
    const reply=await f.fetchImpl(url,o);
    if(url.endsWith(f.key))f.contents.delete(f.archiveKeys[0]);
    return reply;
  };
  await assert.rejects(()=>f.prepareCatalog({...args,fetchImpl:changed,catalogPublicationApproved:true}),/inventory changed/);
});

test('library catalog gateway serves exact Android SOC1 history, refuses all business routes and cannot use a foreign catalog',async t=>{
  const f=await fixture(t),args={envelopeBytes:Buffer.from(f.envelope),catalogPublicationApproved:true};
  assert.throws(()=>f.catalogHost({envelopeBytes:f.envelope}),/not approved/);
  assert.throws(()=>createLibraryCatalogHost(args),/envelope bytes/);
  assert.throws(()=>f.catalogHost({...args,envelopeBytes:Buffer.alloc(f.envelope.length)}));
  const server=f.catalogHost(args);
  // The receiving gateway verified and copied the input; an operator-side
  // buffer mutation must not change what the already prepared handler serves.
  args.envelopeBytes.fill(0);
  await new Promise((resolve,reject)=>{server.once('error',reject);server.listen(0,'127.0.0.1',resolve);});
  t.after(()=>new Promise(resolve=>server.close(resolve)));
  const origin='http://127.0.0.1:'+server.address().port;
  const r=await fetch(origin+CATALOG_HISTORY_PATH,{headers:{Accept:CATALOG_HISTORY_TYPE}});
  assert.equal(r.status,200);
  assert.equal(r.headers.get('content-type'),CATALOG_HISTORY_TYPE);
  assert.equal(r.headers.get('cache-control'),'no-store');
  assert.equal(Number(r.headers.get('content-length')),f.history.length);
  assert.deepEqual(Buffer.from(await r.arrayBuffer()),f.history);
  for(const [path,options,status] of [
    [CATALOG_HISTORY_PATH+'?x=1',{},404],
    [CATALOG_HISTORY_PATH,{},406],
    [CATALOG_HISTORY_PATH,{method:'POST',body:'ignored'},405],
    [CATALOG_HISTORY_PATH,{headers:{Accept:CATALOG_HISTORY_TYPE,Range:'bytes=0-2'}},400],
    ['/v1/installation/challenge',{method:'POST'},404],
    ['/v1/free-download/challenge',{method:'POST'},404],
    ['/v1/purchase/submit',{method:'POST'},404],
    ['/occasion-370.zip',{},404],
    ['/health',{},404]
  ]){
    const refused=await fetch(origin+path,options);
    assert.equal(refused.status,status,path);
    assert.equal((await refused.arrayBuffer()).byteLength,0,path);
  }
  assert.deepEqual(f.calls,[]); // Gateway has no R2, provider or DB transport.
});

test('free-only primary facade refuses DDL, paid SQL and foreign handles before transport',async t=>{
  const f=rpcFixture(t),db=restrictFreeLibraryDatabase(f.client);
  assert.throws(()=>db.prepare(statements.free_schema),/SQL refused/);
  assert.throws(()=>db.prepare(statements.ledgerModeRead),/SQL refused/);
  await assert.rejects(()=>db.batch([f.client.prepare(statements.free_expire).bind(1)]),/batch refused/);
  assert.equal(f.batches(),0);
});

test('internal V4 free library: exact 370 readback, allowlisted device, genuine bound verdict, one-use 370 grant; 379 and commerce stay closed',async t=>{
  const f=await fixture(t),d=rpcFixture(t);install(d);
  const device=generateKeyPairSync('ec',{namedCurve:'prime256v1'}),publicKeySpki=device.publicKey.export({format:'der',type:'spki'}).toString('hex');
  const fingerprint='sha256:'+digest(Buffer.from(publicKeySpki,'hex'));
  const now=Math.floor(d.time/1000),storeAppId='org.syriacplatform';
  let providerCalls=0,budgetCalls=0,live=true,verdict;
  const args={config,fetchImpl:f.fetchImpl,db:d.client,catalogPublicationApproved:true,freeLibraryApproved:true,
    testerFingerprints:[fingerprint],authorityHost:'library.example.com',live:()=>live,now:()=>now,
    admit:async()=>{budgetCalls++;return ()=>{};},getIntegrityAccessToken:async()=>'synthetic-access-token',
    fetchIntegrity:async(url,opts)=>{
      providerCalls++;
      assert.equal(url,'https://playintegrity.googleapis.com/v1/org.syriacplatform:decodeIntegrityToken');
      assert.deepEqual(JSON.parse(opts.body),{integrity_token:'synthetic-integrity-token'});
      return Response.json({tokenPayloadExternal:verdict});
    }};
  await assert.rejects(()=>f.prepareFree({...args,testerFingerprints:[]}),/tester list/);
  await assert.rejects(()=>f.prepareFree({...args,freeLibraryApproved:false}),/approval/);
  assert.deepEqual(f.calls,[]);
  const handler=await f.prepareFree(args);
  assert.deepEqual(f.calls,['',f.key,'',f.archiveKeys[0],'']);
  assert.equal(d.batches(),0);
  const post=(path,body)=>handler(new Request('https://library.example.com'+path,{method:'POST',
    headers:{'content-type':'application/json'},body:JSON.stringify(body)}));
  for(const path of ['/v1/purchase/challenge','/v1/download/challenge','/v1/restore/challenge','/v1/checkout/readiness/challenge'])
    assert.equal((await post(path,{})).status,404);
  assert.equal(budgetCalls,0);
  const other=generateKeyPairSync('ec',{namedCurve:'prime256v1'}).publicKey.export({format:'der',type:'spki'}).toString('hex');
  assert.equal((await post('/v1/installation/challenge',{publicKeySpki:other,requestNonce:'a'.repeat(64)})).status,403);
  const target=i=>({channel:'PRODUCTION',catalogSequence:'1',revision:{...entries[i].revision,occasionId:String(entries[i].revision.occasionId)},
    entitlementId:entries[i].entitlementId,releaseNumber:'1',archiveSha256:entries[i].artifact.archiveSha256});
  const free={target:target(0),publicKeySpki,requestNonce:'b'.repeat(64)};
  assert.equal((await post('/v1/free-download/challenge',free)).status,403);
  const installReq=async(n,versionCode,testing=false)=>{
    const requestNonce=n.repeat(64),req={publicKeySpki,requestNonce};
    const response=await post('/v1/installation/challenge',req);assert.equal(response.status,200);
    const {challenge}=await response.json();
    const binding={channel:'PRODUCTION',storeAppId,installationKeyFingerprint:fingerprint,challenge,requestNonce};
    verdict={requestDetails:{requestPackageName:storeAppId,requestHash:installationIntegrityRequestHash(binding),timestampMillis:String(now*1000)},
      appIntegrity:{appRecognitionVerdict:'PLAY_RECOGNIZED',packageName:storeAppId,versionCode,
        certificateSha256Digest:FIRST_LIBRARY_CERTIFICATES.map(h=>Buffer.from(h,'hex').toString('base64url'))},
      deviceIntegrity:{deviceRecognitionVerdict:['MEETS_DEVICE_INTEGRITY']},accountDetails:{appLicensingVerdict:'LICENSED'},
      ...(testing?{testingDetails:{isTestingResponse:true}}:{})};
    const body={...req,challenge,signature:sign('sha256',installationAdmissionInput(binding),device.privateKey).toString('hex'),
      integrityToken:'synthetic-integrity-token'};
    const result=await post('/v1/installation/admit',body);
    assert.equal((await post('/v1/installation/admit',body)).status,403);
    return result;
  };
  assert.equal((await installReq('c','3')).status,403);
  assert.equal((await installReq('d','4',true)).status,403);
  const accepted=await installReq('e','4');assert.equal(accepted.status,200);
  assert.equal((await accepted.json()).status,'INSTALLATION_ADMITTED');
  assert.equal(providerCalls,3);
  assert.equal((await post('/v1/free-download/challenge',{...free,target:target(1)})).status,403);
  const challengeResponse=await post('/v1/free-download/challenge',free);assert.equal(challengeResponse.status,200);
  const {challenge}=await challengeResponse.json();
  const body={...free,challenge,signature:sign('sha256',freeDownloadRequestInput(storeAppId,free.target,fingerprint,challenge,free.requestNonce),device.privateKey).toString('hex')};
  const granted=await post('/v1/free-download/grant',body);assert.equal(granted.status,200);
  const g=await granted.json();assert.equal(g.status,'FREE_DOWNLOAD_GRANTED');
  assert.equal(g.grant.expiresInSeconds,120);assert.equal(new URL(g.grant.url).pathname,'/'+p.bucket+'/'+f.archiveKeys[0]);
  assert(!g.grant.url.includes(config.r2.secretAccessKey));
  assert.equal((await post('/v1/free-download/grant',body)).status,403);
  live=false;assert.equal((await post('/v1/free-download/challenge',{...free,requestNonce:'f'.repeat(64)})).status,429);
  live=true;d.sql.exec('UPDATE '+gateTable+' SET enabled=0');
  assert.equal((await post('/v1/free-download/challenge',{...free,requestNonce:'f'.repeat(64)})).status,403);
  assert.equal(rowCount(d,'occasion_commerce_v1_mode'),0);
  assert.equal(rowCount(d,'occasion_commerce_v1_production_authority_pin'),0);
  assert.equal(rowCount(d,'occasion_commerce_v1_sources'),0);
  assert(!f.calls.includes(f.archiveKeys[1]));
});

test('metadata-only release stages only verifier source, checks exact HTTPS bytes and never authorizes business routes',async t=>{
  const f=await fixture(t);
  // The fixture's private modules are already authenticated against its disposable publisher.
  const {validateCatalogService,catalogStageFiles}=await import('./occasion-production/deploy-library-catalog.mjs');
  const {service,account,origin,revision}=await import('./occasion-production/library-catalog-release.mjs');
  const v={metadata:{name:service,annotations:{}},spec:{template:{metadata:{annotations:{'autoscaling.knative.dev/maxScale':'1'}},spec:{
    serviceAccountName:account,containers:[{}],timeoutSeconds:30,containerConcurrency:4}}},
    status:{url:origin,latestReadyRevisionName:revision,latestCreatedRevisionName:revision,traffic:[{revisionName:revision,percent:100}]}};
  assert.equal(validateCatalogService(v),origin);
  assert.throws(()=>validateCatalogService(v,{publicAccess:true}));
  v.metadata.annotations['run.googleapis.com/invoker-iam-disabled']='true';
  assert.equal(validateCatalogService(v,{publicAccess:true}),origin);
  const invalid=()=>structuredClone(v);
  for(const change of [x=>x.spec.template.spec.serviceAccountName=p.runtimeEmail,x=>x.spec.template.spec.containers[0].env=[{name:'SECRET'}],
    x=>x.spec.template.spec.volumes=[{}],x=>x.status.traffic[0].percent=50,x=>x.status.url='https://example.org',
    x=>x.spec.template.spec.timeoutSeconds=900]){
    const x=invalid();change(x);assert.throws(()=>validateCatalogService(x,{publicAccess:true}));
  }
  assert(catalogStageFiles().every(path=>!/(runtime-config|authority-identity|rpc-worker|archive-publication|free-download|play-integrity|\.test)/.test(path)));
  for(const path of catalogStageFiles())assert(existsSync(new URL('../'+path,import.meta.url)),path);
  // Verify the exact live release response against a synthetic signature below.
  const environment={K_SERVICE:service,K_REVISION:revision,PORT:'8080'};
  assert.throws(()=>f.catalogRelease.startCatalogRelease({environment:{...environment,K_SERVICE:p.service},envelopeBytes:f.envelope}));
  const server=f.catalogRelease.startCatalogRelease({environment,envelopeBytes:f.envelope});
  await new Promise((resolve,reject)=>{server.once('error',reject);server.listen(0,'127.0.0.1',resolve);});
  t.after(()=>server.close());
  const loopback=async(url,init)=>{
    assert(url.startsWith(origin+'/'));assert.equal(init.redirect,'error');
    return fetch(url.replace(origin,'http://127.0.0.1:'+server.address().port),init);
  };
  const exact=await f.catalogDeploy.verifyCatalogResponse({envelopeBytes:f.envelope,fetchImpl:loopback});
  assert.deepEqual(exact,{bytes:f.history.length,sha256:digest(f.history)});
  const receipt={origin,revision,...exact};
  assert.deepEqual(f.catalogDeploy.catalogEnvelopeFromHistory(f.history),f.envelope);
  assert.deepEqual(await f.catalogDeploy.verifyPublishedCatalog({receipt,fetchImpl:loopback}),exact);
  await assert.rejects(()=>f.catalogDeploy.verifyPublishedCatalog({receipt:{...receipt,sha256:'0'.repeat(64)},fetchImpl:loopback}),/digest differs/);
  assert.throws(()=>f.catalogDeploy.catalogEnvelopeFromHistory(Buffer.concat([f.history,Buffer.from([0])])),/Trailing/);
  const tampered=Buffer.from(f.history);tampered[tampered.length-1]^=1;
  assert.throws(()=>f.catalogDeploy.catalogEnvelopeFromHistory(tampered),/envelope bytes refused/);

  await assert.rejects(()=>f.catalogDeploy.verifyCatalogResponse({envelopeBytes:f.envelope,fetchImpl:async(url,init)=>{
    const r=await loopback(url,init);if(url.endsWith('/history'))return new Response(Buffer.alloc(f.history.length),{headers:r.headers});return r;
  }}),/bytes changed/);
});
