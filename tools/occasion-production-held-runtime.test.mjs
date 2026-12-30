import test from 'node:test';
import assert from 'node:assert/strict';
import {generateKeyPairSync,sign,createHash} from 'node:crypto';
import {mkdtempSync,mkdirSync,readdirSync,copyFileSync,readFileSync,writeFileSync,rmSync} from 'node:fs';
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
  return {prepare,prepareCatalog,catalogHost,contents,calls,fetchImpl,key,envelope,archiveKeys,history};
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
