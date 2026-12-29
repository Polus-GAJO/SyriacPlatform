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
  return {prepare,contents,calls,fetchImpl,key,envelope,archiveKeys,history};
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
