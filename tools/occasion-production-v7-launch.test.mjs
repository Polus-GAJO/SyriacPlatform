import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {createHash,generateKeyPairSync} from 'node:crypto';
import {PAID_EMAIL,PAID_ORIGIN,PAID_TESTER,readPaidHostConfig,createPaidHostCredentials,createInternalPaidTestServer}
  from './occasion-production/internal-paid-test-host.mjs';
const read=p=>readFileSync(new URL('../'+p,import.meta.url),'utf8');
const sha=v=>createHash('sha256').update(v).digest('hex');

test('V7 is opt-in, uses same reader with foreground activity, public config only, no V6 changes',()=>{
  const settings=read('platform/settings.gradle.kts'),app=read('platform/androidApp/build.gradle.kts');
  const launcher=read('platform/androidApp/src/productionPaidLibraryCompile/kotlin/org/syriacplatform/OccasionReleaseContent.kt');
  const v6=read('platform/androidApp/src/productionFreeLibraryCompile/kotlin/org/syriacplatform/OccasionReleaseContent.kt');
  assert.match(settings,/paidBundleFlag == "true" &&\s*billingInternalFlag == "true"/);
  assert.match(settings,/paidTasks == listOf\("androidApp:bundleRelease"\)/);
  assert.match(settings,/paidTasks == listOf\("androidApp:compileReleaseKotlin"\)/);
  assert.match(settings,/directory.list\(\)\?\.toList\(\) == listOf\(config.name\)/);
  assert.match(settings,/digest\(bytes\)\) == paidConfigSha/);
  assert.match(settings,/expiry - now in 600000L\.\.86400000L/);
  assert.match(app,/if \(paidLibraryCompile \|\| paidLibraryBundle\) "src\/productionPaidLibraryCompile\/kotlin"\s*else if \(firstFreeLibraryCompile\)/);
  assert.match(app,/if \(paidLibraryBundle\) \{[\s\S]*?output.versionCode.set\(7\)/);
  assert.match(launcher,/openInternalPaidLibraryReader\(app, config.spki, config.pin, config.expiry\)/);
  assert.match(launcher,/WeakReference<ComponentActivity>/);
  assert.match(launcher,/reader.start\(app, commerceBinding = host\)/);
  assert.match(launcher,/OccasionLibraryPreviewContent\(reader\)/);
  assert.doesNotMatch(launcher,/firstFreeLibraryInstallationId|receiptPrivate|sourceKey|challenge\.json/);
  assert.doesNotMatch(v6,/openInternalPaidLibraryReader/);
  const nativeCheck=read('tools/occasion-production/Check-HeldRealAppV7.ps1');
  assert.match(nativeCheck,/:shared:testAndroidHostTest[\s\S]*:androidApp:compileReleaseKotlin/);
  assert.doesNotMatch(nativeCheck,/:androidApp:(?:bundle|assemble|install)|jarsigner|gcloud/);
});

test('private config only exports seven canonical public lines; refuses wrong tester, expiry, extra fields',()=>{
  const now=1798690000000,key=generateKeyPairSync('ec',{namedCurve:'prime256v1'});
  const raw={schema:1,databaseId:'aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee',tester:PAID_TESTER,expiresAtMs:now+3600000,
    sourceKeyHex:'1'.repeat(64),receiptPrivatePkcs8Hex:key.privateKey.export({format:'der',type:'pkcs8'}).toString('hex'),
    archiveCapabilities:'synthetic-not-a-deployable-pool'};
  const encode=v=>JSON.stringify(v)+'\n';
  const c=readPaidHostConfig(encode(raw),now),spki=key.publicKey.export({format:'der',type:'spki'});
  assert.equal(c.publicConfig,['schema=1','versionCode=7','host='+new URL(PAID_ORIGIN).host,'tester='+PAID_TESTER,
    'receiptSpkiHex='+spki.toString('hex'),'receiptPin=sha256:'+sha(spki),'expiresAtMs='+raw.expiresAtMs,''].join('\n'));
  assert.equal(c.publicConfigSha256,sha(c.publicConfig));assert.equal(c.runPin,sha(encode(raw)));
  assert.ok(!c.publicConfig.includes(raw.sourceKeyHex)&&!c.publicConfig.includes(raw.receiptPrivatePkcs8Hex)&&
    !c.publicConfig.includes(raw.archiveCapabilities));
  for(const v of [{...raw,tester:'sha256:'+'a'.repeat(64)},{...raw,expiresAtMs:now},
    {...raw,expiresAtMs:now+86400001},{...raw,secret:'unexpected'}])
    assert.throws(()=>readPaidHostConfig(encode(v),now));
});
test('runtime metadata identity and fixed scoped short-lived read/ack credentials only',async()=>{
  const now=1798690000000,calls=[];let active=true;
  const f=async(url,o)=>{
    calls.push({url,o});
    assert.equal(o.redirect,'error');
    if(url.endsWith('/email'))return new Response(PAID_EMAIL,{headers:{'Metadata-Flavor':'Google'}});
    if(url.endsWith('/token'))return new Response(JSON.stringify({access_token:'mock-runtime-access-token',token_type:'Bearer',expires_in:3600}),
      {headers:{'Metadata-Flavor':'Google'}});
    assert.match(url,/^https:\/\/iamcredentials\.googleapis\.com\/v1\/projects\/-\/serviceAccounts\//);
    assert.deepEqual(JSON.parse(o.body),{scope:['https://www.googleapis.com/auth/androidpublisher'],lifetime:'120s'});
    return new Response(JSON.stringify({accessToken:'mock-publisher-access-token',expireTime:new Date(now+120000).toISOString()}));};
  const c=createPaidHostCredentials({fetchImpl:f,active:()=>active,now:()=>now});
  await c.readToken();await c.ackToken();
  assert.equal(calls.length,4);
  assert.ok(decodeURIComponent(calls[2].url).endsWith('syriac-occasion-play-read@syriacplatform-commerce-prod.iam.gserviceaccount.com:generateAccessToken'));
  assert.ok(decodeURIComponent(calls[3].url).endsWith('syriac-occasion-play-ack@syriacplatform-commerce-prod.iam.gserviceaccount.com:generateAccessToken'));
  active=false;await assert.rejects(c.readToken());assert.equal(calls.length,4);
  const wrong=createPaidHostCredentials({active:()=>true,fetchImpl:async()=>new Response('other-account',{headers:{'Metadata-Flavor':'Google'}})});
  await assert.rejects(wrong.storageToken());
});
test('actual host router exposes only six isolated POST paths, not production routes',async t=>{
  let requests=0;
  const server=createInternalPaidTestServer({readiness:()=>({status:'INTERNAL_PAID_TEST_READY'}),boundary:async r=>{
    requests++;assert.equal(new URL(r.url).origin,PAID_ORIGIN);return new Response('{"status":"REQUEST_REFUSED"}',{status:403});}});
  await new Promise(resolve=>server.listen(0,'127.0.0.1',resolve));
  t.after(()=>new Promise(resolve=>server.close(resolve)));
  const base='http://127.0.0.1:'+server.address().port;
  assert.equal((await fetch(base+'/internal-ready')).status,200);
  for(const path of ['/v1/purchase/challenge','/v1/download/grant','/v1/restore/submit','/v1/free-download/grant',
    '/internal-test/v1/purchase/challenge?x=y']){
    const r=await fetch(base+path,{method:'POST',body:'{}',headers:{'Content-Type':'application/json'}});
    assert.equal(r.status,404);
  }
  assert.equal(requests,0);
  const path='/internal-test/v1/purchase/challenge';
  assert.equal((await fetch(base+path)).status,405);
  assert.equal((await fetch(base+path,{method:'POST',body:'{}'})).status,415);
  assert.equal((await fetch(base+path,{method:'POST',body:'x'.repeat(8193),headers:{'Content-Type':'application/json'}})).status,400);
  assert.equal((await fetch(base+path,{method:'POST',body:'{}',headers:{'Content-Type':'application/json'}})).status,403);
  assert.equal(requests,1);
});

test('deployment static closure and exact service configuration can be reviewed without cloud access',async t=>{
  const {stageSource,validatePaidService,TEST_SECRET,TEST_REVISION}=await import('./occasion-production/deploy-internal-paid-test.mjs');
  const {PAID_SERVICE,PAID_CONFIG_PATH}=await import('./occasion-production/internal-paid-test-host.mjs');
  const {mkdtempSync,rmSync,existsSync}=await import('node:fs');
  const {tmpdir}=await import('node:os');
  const {join,dirname}=await import('node:path');
  const {fileURLToPath}=await import('node:url');
  const stage=mkdtempSync(join(tmpdir(),'maddono-v7-source-'));
  t.after(()=>rmSync(stage,{recursive:true,force:true}));
  const files=stageSource(fileURLToPath(new URL('..',import.meta.url)),stage);
  assert.ok(files.includes('services/occasion-commerce/internal-test-ledger.mjs'));
  assert.ok(files.includes('services/occasion-commerce/production-publisher-pin.json'));
  assert.ok(files.every(name=>!/(?:\.test\.|runtime-config|deploy-internal|\.pem$)/.test(name)));
  assert.ok(existsSync(join(stage,'Dockerfile')));
  const pin='6'.repeat(64);
  const good={metadata:{name:PAID_SERVICE,annotations:{'run.googleapis.com/invoker-iam-disabled':'true'}},
    spec:{template:{metadata:{annotations:{'autoscaling.knative.dev/maxScale':'1'}},
      spec:{serviceAccountName:PAID_EMAIL,timeoutSeconds:120,containerConcurrency:1,
        containers:[{env:[{name:'PAID_TEST_APPROVED',value:'1'},{name:'PAID_TEST_CONFIG_SHA256',value:pin}],
          volumeMounts:[{name:'config',mountPath:dirname(PAID_CONFIG_PATH)}]}],
        volumes:[{name:'config',secret:{secretName:TEST_SECRET,items:[{key:'1',path:'config.json'}]}}]}}},
    status:{latestReadyRevisionName:TEST_REVISION,latestCreatedRevisionName:TEST_REVISION,
      traffic:[{revisionName:TEST_REVISION,percent:100}]}};
  validatePaidService(good,pin,true);
  assert.throws(()=>validatePaidService(good,pin,false));
  assert.throws(()=>validatePaidService(good,'7'.repeat(64),true));
  assert.throws(()=>validatePaidService({...good,status:{...good.status,latestReadyRevisionName:'other'}},pin,true));
});
