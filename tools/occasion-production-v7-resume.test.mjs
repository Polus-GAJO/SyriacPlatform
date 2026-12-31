// Recovery contracts and full isolated startup rehearsal using synthetic data only.
import test from 'node:test';
import assert from 'node:assert/strict';
import {createHash,generateKeyPairSync,sign} from 'node:crypto';
import {mkdtempSync,rmSync,readFileSync,writeFileSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {join,dirname} from 'node:path';
import {fileURLToPath,pathToFileURL} from 'node:url';
import {stageSource,validateResumeReceipt,validateFailedFirstRevision,validatePaidService,paidTemplateMismatches,TEST_REVISION,RECOVERY_REVISION,TEST_SECRET}
  from './occasion-production/deploy-internal-paid-test.mjs';
import {PAID_SERVICE,PAID_EMAIL,PAID_TESTER,PAID_CONFIG_PATH} from './occasion-production/internal-paid-test-host.mjs';
const sha=v=>createHash('sha256').update(v).digest('hex');
const now=1798690000000,expiry=now+7200000,databaseId='aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee',pin='6'.repeat(64);
const c={databaseId,expiresAtMs:expiry,runPin:pin,receiptPin:'7'.repeat(64),publicConfigSha256:'8'.repeat(64)};
test('recovery requires exact retained configuration, identity, seed, lease and first failed private revision',()=>{
  const receipt={...c,status:'DEPLOYING',tester:PAID_TESTER,subject:'1'.repeat(21),seedGeneration:'1234',protected:{a:1}};
  validateResumeReceipt(receipt,c,now);
  for(const wrong of [{status:'READY'},{tester:'wrong'},{subject:''},{seedGeneration:'0'},{runPin:'a'.repeat(64)},
    {expiresAtMs:now-1},{databaseId:'other'},{receiptPin:'a'.repeat(64)},{publicConfigSha256:'a'.repeat(64)},
    {revision:'unknown'}])assert.throws(()=>validateResumeReceipt({...receipt,...wrong},c,now));
  assert.throws(()=>validateResumeReceipt(receipt,c,expiry-1000));
  const failed={metadata:{name:PAID_SERVICE,annotations:{}},
    spec:{template:{metadata:{annotations:{'autoscaling.knative.dev/maxScale':'1'}},spec:{
      serviceAccountName:PAID_EMAIL,timeoutSeconds:120,containerConcurrency:1,
      containers:[{env:[{name:'PAID_TEST_APPROVED',value:'1'},{name:'PAID_TEST_CONFIG_SHA256',value:pin}],
        volumeMounts:[{name:'config',mountPath:dirname(PAID_CONFIG_PATH)}]}],
      volumes:[{name:'config',secret:{secretName:TEST_SECRET,items:[{key:'1',path:'config.json'}]}}]}}},
    status:{latestCreatedRevisionName:TEST_REVISION,conditions:[{type:'Ready',status:'False',reason:'HealthCheckContainerError'}]}};
  validateFailedFirstRevision(failed,pin);
  for(const v of [{...failed,status:{...failed.status,latestReadyRevisionName:TEST_REVISION}},
    {...failed,status:{...failed.status,latestCreatedRevisionName:RECOVERY_REVISION}},
    {...failed,metadata:{...failed.metadata,annotations:{'run.googleapis.com/invoker-iam-disabled':'true'}}}])
    assert.throws(()=>validateFailedFirstRevision(v,pin));
  const ready={...failed,status:{latestCreatedRevisionName:RECOVERY_REVISION,latestReadyRevisionName:RECOVERY_REVISION,
    traffic:[{revisionName:RECOVERY_REVISION,percent:100}]}};
  validatePaidService(ready,pin,false,RECOVERY_REVISION);
  assert.throws(()=>validatePaidService(ready,pin,false));
  // Actual observed Cloud Run update retained two identical secret volumes,
  // but only one is mounted. Reuse this ready revision, never redeploy.
  const duplicate=structuredClone(ready);
  const spec=duplicate.spec.template.spec;
  spec.containers[0].volumeMounts[0].name=TEST_SECRET+'-zus-zif';
  spec.volumes[0].name=TEST_SECRET+'-jiv-kaz';
  spec.volumes.push({...structuredClone(spec.volumes[0]),name:TEST_SECRET+'-zus-zif'});
  assert.deepEqual(paidTemplateMismatches(duplicate,pin,false,RECOVERY_REVISION),[]);
  validatePaidService(duplicate,pin,false,RECOVERY_REVISION);
  assert.throws(()=>validatePaidService(duplicate,pin,false));
  for(const mutate of [
    x=>x.volumes[0].secret.secretName='other-secret',
    x=>x.volumes[0].secret.items[0].key='2',
    x=>x.volumes[0].secret.items[0].path='another.json',
    x=>x.volumes[0].name=x.volumes[1].name,
    x=>x.volumes.push(structuredClone(x.volumes[0])),
    x=>x.containers[0].volumeMounts.push({name:x.volumes[0].name,mountPath:'/other'}),
    x=>x.containers[0].env[1].value='c'.repeat(64)
  ]){
    const wrong=structuredClone(duplicate);mutate(wrong.spec.template.spec);
    assert.throws(()=>validatePaidService(wrong,pin,false,RECOVERY_REVISION));
  }
});
test('complete staged host initializes genuine isolated SQLite through simulated HTTPS providers and logs safe phase names',async t=>{
  const stage=mkdtempSync(join(tmpdir(),'paid-startup-rehearsal-'));t.after(()=>rmSync(stage,{recursive:true,force:true}));
  stageSource(fileURLToPath(new URL('..',import.meta.url)),stage);
  const tools=join(stage,'tools/occasion-production'),services=join(stage,'services/occasion-commerce');
  const replace=(p,old,value)=>{
    const text=readFileSync(p,'utf8');assert.equal(text.split(old).length,2);writeFileSync(p,text.replace(old,value));
  };
  const pub=generateKeyPairSync('ec',{namedCurve:'prime256v1'}),spki=pub.publicKey.export({format:'der',type:'spki'});
  const pinPath=join(services,'production-publisher-pin.json'),old=JSON.parse(readFileSync(pinPath,'utf8'));
  replace(join(services,'production-catalog-review.mjs'),old.spkiSha256,'sha256:'+sha(spki));
  writeFileSync(pinPath,JSON.stringify({...old,spkiSha256:'sha256:'+sha(spki),publicKeySpkiHex:spki.toString('hex')}));
  const data=Buffer.from('Synthetic archive bytes for startup test only, no author content.');
  const entries=[370,379].map((id,i)=>({revision:{packageId:'org.syriacplatform.occasion'+id,occasionId:id,contentVersion:'sha256:'+sha(String(id))},
    entitlementId:'occasion-'+id,title:'Synthetic '+id,displayOrder:i,releaseNumber:1,
    artifact:{format:'ZIP',archiveSha256:'sha256:'+(i?sha(data):sha('free bytes')),downloadSizeBytes:i?data.length:50,installedSizeBytes:100},
    compatibility:{targetSchemaVersion:'1.0',minimumCoreVersion:'1.0.0'},accessType:i?'PAID':'FREE',availability:'AVAILABLE',
    ...(i?{androidProductId:'occasion_379'}:{})}));
  const payload=Buffer.from(JSON.stringify({schemaVersion:1,channel:'PRODUCTION',catalogSequence:1,entries}));
  const keyId=old.keyId,signature=sign('sha256',Buffer.concat([Buffer.from('SyriacPlatform/Occasions/RemoteCatalog/v1\nPRODUCTION\n'+keyId+'\n'),payload]),pub.privateKey);
  const envelope=Buffer.from(JSON.stringify({keyId,payloadHex:payload.toString('hex'),signatureHex:signature.toString('hex')})+'\n');
  const archivePath=join(services,'internal-test-archive-delivery.mjs'),oldPayload='88a1a0ab46f2a6d9c66ba71eb064db76f6f933b05cefc4e79d9d53f049836b8b';
  replace(archivePath,oldPayload,sha(payload));replace(archivePath,'193d3a20b0682e60268aabacb799f5cabfc4206bcc85c613ade2542ec5f7bd9b',sha(data));
  replace(archivePath,'bytes:76775490','bytes:'+data.length);
  replace(join(tools,'staged-wire.mjs'),oldPayload,sha(payload));
  replace(join(tools,'staged-wire.mjs'),'b318353e5b4f01e0dea2c1d57bed27e8ccaf6757c8a37f7968387f0a56adda84',sha(envelope));
  const load=(base,name)=>import(pathToFileURL(join(base,name)).href);
  const {readFirstEnvelope}=await load(tools,'publication-envelope.mjs');
  const {buildInternalTestArchiveCapabilities,INTERNAL_TEST_ARCHIVE:A}=await load(services,'internal-test-archive-delivery.mjs');
  const {review}=readFirstEnvelope(envelope,sha(payload),sha(envelope));
  const archiveCapabilities=buildInternalTestArchiveCapabilities({approved:true,review,r2:{accountId:A.accountId,bucket:A.bucket,
    accessKeyId:'a'.repeat(32),secretAccessKey:'b'.repeat(64)},expiresAtMs:expiry,nowMs:now});
  const receiptKey=generateKeyPairSync('ec',{namedCurve:'prime256v1'});
  const raw=JSON.stringify({schema:1,databaseId,tester:PAID_TESTER,expiresAtMs:expiry,sourceKeyHex:'c'.repeat(64),
    receiptPrivatePkcs8Hex:receiptKey.privateKey.export({type:'pkcs8',format:'der'}).toString('hex'),archiveCapabilities})+'\n';
  const {prepareInternalPaidTestHost}=await load(tools,'internal-paid-test-host.mjs');
  const {createInternalTestLedgerSeed,TEST_LEDGER_BUCKET:B,TEST_LEDGER_OBJECT:O}=await load(services,'internal-test-ledger.mjs');
  let bytes=await createInternalTestLedgerSeed(databaseId,sha(raw)),generation=1,commits=0,reads=0,mints=0;
  const meta=()=>new Response(JSON.stringify({bucket:B,name:O,generation:String(generation),size:String(bytes.length)}));
  const headers={'Metadata-Flavor':'Google'},phases=[];
  const fetchImpl=async(url,req)=>{
    const u=new URL(url);
    if(u.hostname.endsWith('.r2.cloudflarestorage.com')){
      assert.equal(req.method,'GET');reads++;return new Response(data,{headers:{'content-length':String(data.length)}});}
    if(u.hostname==='metadata.google.internal'){
      return u.pathname.endsWith('/email')?new Response(PAID_EMAIL,{headers}):new Response(JSON.stringify({
        access_token:'mock-storage-token-long-enough',token_type:'Bearer',expires_in:3600}),{headers});}
    if(u.hostname==='iamcredentials.googleapis.com'){
      mints++;return new Response(JSON.stringify({accessToken:'mock-publisher-access-token',expireTime:new Date(now+120000).toISOString()}));}
    assert.equal(u.hostname,'storage.googleapis.com');
    if(req.method==='POST'){
      assert.equal(u.searchParams.get('ifGenerationMatch'),String(generation));commits++;generation++;bytes=Buffer.from(req.body);return meta();}
    if(u.searchParams.get('alt')==='media')return new Response(bytes);
    return meta();
  };
  const host=await prepareInternalPaidTestHost({environment:{K_SERVICE:PAID_SERVICE,PORT:'8080',PAID_TEST_APPROVED:'1',
    PAID_TEST_CONFIG_SHA256:sha(raw)},envelopeBytes:envelope,rawConfig:raw,fetchImpl,now:()=>now,progress:phase=>phases.push(phase)});
  assert.equal(host.readiness().status,'INTERNAL_PAID_TEST_READY');assert.equal(reads,1);assert.equal(mints,2);assert.equal(commits,1);
  assert.deepEqual(phases,['CONFIG','CATALOG','ARCHIVE_READBACK','RUNTIME_IDENTITY','PLAY_READ_CREDENTIAL','PLAY_ACK_CREDENTIAL','LEDGER_BOOTSTRAP','HTTP_BOUNDARY']);
  assert(!JSON.stringify(phases).includes('mock-storage-token'));
});
