import test from 'node:test';
import assert from 'node:assert/strict';
import {createHash,createPublicKey,generateKeyPairSync,sign,verify} from 'node:crypto';
import {crc32,inflateRawSync} from 'node:zlib';
import {prepareNetworkLibraryFixture} from '../../tools/play-commerce-proof/prepare-network-library-fixture.mjs';
import {DatabaseSync} from 'node:sqlite';
import {createSandboxCommerceAuthority,sandboxApp,sandboxBinding} from './sandbox-authority.mjs';
import {checkoutCorrelation} from './scope.mjs';
import {installationRequestInput} from './installation-request.mjs';
import {downloadRequestInput} from './paid-download.mjs';

const sha=v=>createHash('sha256').update(v).digest('hex');
const pair=()=>generateKeyPairSync('ec',{namedCurve:'prime256v1'});
const spki=k=>k.publicKey.export({format:'der',type:'spki'}).toString('hex');
const host='commerce.example.test';
function sqliteBinding(){
  const db=new DatabaseSync(':memory:');
  return {db,prepare(sql){return {bind(...params){return {sql,params};}};},
    async batch(statements){
      db.exec('BEGIN IMMEDIATE');
      try{
        const rows=statements.map(({sql,params})=>{
          const s=db.prepare(sql);
          if(s.columns().length)return {success:true,results:s.all(...params),meta:{changes:0}};
          const r=s.run(...params);return {success:true,results:[],meta:{changes:Number(r.changes)}};
        });
        db.exec('COMMIT');return rows;
      }catch(e){db.exec('ROLLBACK');throw e;}
    },close(){db.close();}};
}
function fixture(){
  const db=sqliteBinding(),installation=pair(),publisher=pair(),authority=pair();
  const approvedInstallationSpki=spki(installation),fp='sha256:'+sha(Buffer.from(approvedInstallationSpki,'hex'));
  const scope={channel:'SANDBOX',store:'GOOGLE_PLAY',storeAppId:sandboxApp,productId:sandboxBinding.productId,
    kind:'NON_CONSUMABLE',packageId:sandboxBinding.packageId,occasionId:String(sandboxBinding.occasionId),
    entitlementId:sandboxBinding.entitlementId,installationKeyFingerprint:fp};
  const entries=[990011,990012].map((id,i)=>({
    revision:{packageId:'org.syriacplatform.sandbox.library.'+id,occasionId:id,contentVersion:'sha256:'+String(i+1).repeat(64)},
    entitlementId:'sandbox-library-'+id,title:i?'Paid network test rite':'Free network test rite',
    displayOrder:id,releaseNumber:1,artifact:{format:'ZIP',archiveSha256:'sha256:'+String(i+3).repeat(64),
      downloadSizeBytes:2000,installedSizeBytes:1200},compatibility:{targetSchemaVersion:'1.0',minimumCoreVersion:'1.0.0'},
    accessType:i?'PAID':'FREE',availability:'AVAILABLE',...(i?{androidProductId:sandboxBinding.productId}:{})
  }));
  function catalogFor(cat){
    const payload=Buffer.from(JSON.stringify(cat));
    return {payload,payloadSha256:sha(payload),publisherKeyId:'test-publisher',publisherSpki:spki(publisher),
      signature:sign('sha256',Buffer.concat([Buffer.from('SyriacPlatform/Occasions/RemoteCatalog/v1\nSANDBOX\ntest-publisher\n'),payload]),
        publisher.privateKey)};
  }
  const cat={schemaVersion:1,channel:'SANDBOX',catalogSequence:1,entries};
  const target={channel:'SANDBOX',catalogSequence:'1',revision:{...entries[1].revision,occasionId:scope.occasionId},
    entitlementId:scope.entitlementId,releaseNumber:'1',archiveSha256:entries[1].artifact.archiveSha256};
  const states=new Map(),calls=[];let admit=true,production=false,ackLosesResponse=false,now=1798010000;
  const cfg={authorityHost:host,db,catalog:catalogFor(cat),approvedInstallationSpki,keyId:'test-authority',
    privateKey:authority.privateKey,sourceKey:Buffer.alloc(32,8),
    r2:{accountId:'a'.repeat(32),bucket:'syriacplatform-sandbox',accessKeyId:'b'.repeat(32),secretAccessKey:'c'.repeat(64)},
    getAccessToken:async()=> 'temporary-mock-access',now:()=>now,admit:async()=>admit?()=>{}:false,
    fetchImpl:async(url,opts)=>{
      calls.push({url,method:opts.method});
      assert.equal(opts.headers.Authorization,'Bearer temporary-mock-access');
      assert.equal(opts.redirect,'error');
      const base='https://androidpublisher.googleapis.com/androidpublisher/v3/applications/'+sandboxApp;
      assert(url.startsWith(base+'/purchases/'));
      if(opts.method==='POST'){
        assert.equal(url,base+'/purchases/products/'+sandboxBinding.productId+'/tokens/opaque%2Ftest%2Fone:acknowledge');
        assert.equal(opts.body,'{}');
        assert.equal(db.db.prepare('SELECT ack_attempted FROM occasion_commerce_v1_sandbox_authority_pin').get().ack_attempted,1);
        assert.equal(db.db.prepare('SELECT ack_attempts FROM occasion_commerce_v1_sources').get().ack_attempts,1);
        states.set('opaque/test/one','ACK');
        if(ackLosesResponse)throw Error('network response lost');
        return new Response(null,{status:204});
      }
      assert.equal(opts.method,'GET');
      const token=decodeURIComponent(url.slice((base+'/purchases/productsv2/tokens/').length));
      const state=states.get(token)??'UNACK';
      return new Response(JSON.stringify({...(production?{}:{testPurchaseContext:{fopType:'TEST'}}),
        purchaseStateContext:{purchaseState:state==='PENDING'?'PENDING':'PURCHASED'},
        obfuscatedExternalAccountId:checkoutCorrelation(scope),
        productLineItem:[{productId:scope.productId,productOfferDetails:{purchaseOptionId:sandboxBinding.purchaseOptionId,
          quantity:1,refundableQuantity:state==='REFUND'?0:1,consumptionState:'CONSUMPTION_STATE_YET_TO_BE_CONSUMED'}}],
        acknowledgementState:state==='ACK'?'ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED':'ACKNOWLEDGEMENT_STATE_PENDING',
        purchaseCompletionTime:'2026-12-23T10:10:00Z'}));
    }};
  async function post(handler,path,body){
    const r=await handler(new Request('https://'+host+path,{method:'POST',
      headers:{'Content-Type':'application/json'},body:JSON.stringify(body)}));
    assert(r.headers.get('cache-control').includes('no-store'));
    return {status:r.status,body:await r.json()};
  }
  let serial=0;
  async function proof(handler,kind,token='opaque/test/one',key=installation){
    const requestNonce=(++serial).toString(16).padStart(64,'0'),publicKeySpki=spki(key),tokenHash=sha(token);
    const base=kind==='purchase'?{occasionId:scope.occasionId,operation:'CLAIM',publicKeySpki,requestNonce}:
      {target,publicKeySpki,requestNonce};
    const root='/v1/'+kind;
    const challenge=await post(handler,root+'/challenge',{...base,tokenHash});
    if(challenge.status!==200)return challenge;
    const c=challenge.body.challenge;
    const message=kind==='purchase'?installationRequestInput(scope,'CLAIM',c,requestNonce,tokenHash):
      downloadRequestInput(scope,target,c,requestNonce,tokenHash);
    return post(handler,root+(kind==='purchase'?'/reconcile':'/grant'),{...base,challenge:c,token,
      signature:sign('sha256',message,key.privateKey).toString('hex')});
  }
  function verified(response,check){
    assert.equal(response.status,200);
    assert.equal(response.body.status,'SIGNED_DECISION');
    const v=response.body.signedDecision,payload=Buffer.from(v.payload,'hex');
    assert(verify('sha256',Buffer.concat([Buffer.from('SyriacPlatform/Occasions/EntitlementDecision/v1\nSANDBOX\ntest-authority\n'),payload]),
      authority.publicKey,Buffer.from(v.signature,'hex')));
    assert.equal(payload.toString().split('\n').at(-2),check);
  }
  async function ready(handler,mutate=x=>x,key=installation){
    const nonce=(++serial).toString(16).padStart(64,'0');
    const payload=Buffer.from([sandboxApp,fp,cfg.catalog.payloadSha256,nonce].join('\n'));
    const signature=sign('sha256',Buffer.concat([Buffer.from('SyriacPlatform/Occasions/FixtureReadyRequest/v1\n'),payload]),key.privateKey).toString('hex');
    const response=await post(handler,'/v1/fixture/readiness',mutate({publicKeySpki:spki(key),nonce,catalogSha256:cfg.catalog.payloadSha256,signature}));
    if(response.status===200){
      const proof=response.body.proof;
      assert.equal(response.body.status,'FIXTURE_READY');
      assert.equal(proof.keyId,cfg.keyId);
      assert.equal(proof.payload,payload.toString('hex'));
      assert(verify('sha256',Buffer.concat([Buffer.from('SyriacPlatform/Occasions/FixtureReadyResponse/v1\n'+cfg.keyId+'\n'),payload]),authority.publicKey,Buffer.from(proof.signature,'hex')));
    }
    return response;
  }
  return {db,cfg,cat,catalogFor,calls,states,post,proof,verified,ready,
    setAdmit:v=>admit=v,setProduction:v=>production=v,loseAck:()=>ackLosesResponse=true};
}

test('one enrolled installation: read-only, mock acknowledgement, signed decision, private grant, restart and refund',async()=>{
  const f=fixture();
  try {
    let h=await createSandboxCommerceAuthority(f.cfg);
    const token='opaque/test/one';
    assert.equal((await f.proof(h,'purchase',token,pair())).status,403);
    assert.equal((await f.proof(h,'download',token,pair())).status,403);
    assert.equal(f.calls.length,0);
    f.setAdmit(false);assert.equal((await f.proof(h,'purchase')).status,429);f.setAdmit(true);
    f.states.set(token,'PENDING');
    assert.equal((await f.proof(h,'purchase')).body.status,'NO_DECISION');
    f.states.set(token,'UNACK');
    f.setProduction(true);assert.equal((await f.proof(h,'purchase')).body.status,'NO_DECISION');f.setProduction(false);
    assert.equal((await f.proof(h,'purchase')).body.status,'NO_DECISION');
    assert.equal((await f.proof(h,'download')).status,403);
    assert.equal(f.calls.filter(x=>x.method==='POST').length,0);
    h=await createSandboxCommerceAuthority({...f.cfg,acknowledgementEnabled:true});
    // A lost acknowledgement HTTP response is not proof; actual fresh read is.
    f.loseAck();
    f.verified(await f.proof(h,'purchase'),'CONFIRMED_OWNED');
    assert.equal(f.calls.filter(x=>x.method==='POST').length,1);
    const grant=await f.proof(h,'download');
    assert.equal(grant.body.status,'DOWNLOAD_GRANTED');
    assert.match(new URL(grant.body.grant.url).pathname,/^\/syriacplatform-sandbox\/occasion-990012-4{64}\.zip$/);
    assert.equal(grant.body.grant.expiresInSeconds,120);
    assert(!JSON.stringify(grant).includes(token));
    h=await createSandboxCommerceAuthority({...f.cfg,acknowledgementEnabled:true});
    f.verified(await f.proof(h,'purchase'),'CONFIRMED_OWNED');
    assert.equal((await f.proof(h,'purchase','opaque/second/token')).body.status,'NO_DECISION');
    assert.equal(f.calls.filter(x=>x.method==='POST').length,1);
    f.states.set(token,'REFUND');
    assert.equal((await f.proof(h,'download')).status,403);
    f.verified(await f.proof(h,'purchase'),'CONFIRMED_DENIED');
  }finally{f.db.close();}
});

test('immutable trust pin and strict fixture catalogue refuse changes before provider I/O',async()=>{
  const f=fixture();
  try{
    const cfg=f.cfg;
    await assert.rejects(createSandboxCommerceAuthority({...cfg,catalog:{...cfg.catalog,payloadSha256:'0'.repeat(64)}}));
    await assert.rejects(createSandboxCommerceAuthority({...cfg,catalog:{...cfg.catalog,signature:Buffer.alloc(8)}}));
    await assert.rejects(createSandboxCommerceAuthority({...cfg,catalog:f.catalogFor({...f.cat,channel:'PRODUCTION'})}));
    await assert.rejects(createSandboxCommerceAuthority({...cfg,r2:{...cfg.r2,bucket:'production'}}));
    await assert.rejects(createSandboxCommerceAuthority({...cfg,admit:undefined}));
    await createSandboxCommerceAuthority(cfg);
    for(const changes of [{approvedInstallationSpki:spki(pair())},{sourceKey:Buffer.alloc(32,9)},
      {privateKey:pair().privateKey},{authorityHost:'another.example.test'},
      {catalog:f.catalogFor({...f.cat,entries:f.cat.entries.map((e,i)=>i?{...e,artifact:{...e.artifact,
        archiveSha256:'sha256:'+'9'.repeat(64)}}:e)})}]){
      await assert.rejects(createSandboxCommerceAuthority({...cfg,...changes}));
    }
    assert.equal(f.calls.length,0);
  }finally{f.db.close();}
});

test('checkout readiness is signed, installation/catalog/nonce bound, disabled by default and exhausted after one acknowledgement',async()=>{
  const f=fixture();
  try{
    let h=await createSandboxCommerceAuthority(f.cfg);
    assert.equal((await f.ready(h)).status,403);
    h=await createSandboxCommerceAuthority({...f.cfg,acknowledgementEnabled:true});
    assert.equal((await f.ready(h)).status,200);
    assert.equal((await f.ready(h,x=>({...x,nonce:'a'.repeat(64)}))).status,403);
    assert.equal((await f.ready(h,x=>({...x,catalogSha256:'b'.repeat(64)}))).status,403);
    assert.equal((await f.ready(h,x=>({...x,extra:true}))).status,403);
    assert.equal((await f.ready(h,x=>({...x,signature:'00'.repeat(64)}))).status,403);
    assert.equal((await f.ready(h,x=>x,pair())).status,403);
    f.setAdmit(false);assert.equal((await f.ready(h)).status,429);f.setAdmit(true);
    assert.equal(f.calls.length,0);
    f.verified(await f.proof(h,'purchase'),'CONFIRMED_OWNED');
    const calls=f.calls.length;
    assert.equal((await f.ready(h)).status,403);
    h=await createSandboxCommerceAuthority({...f.cfg,acknowledgementEnabled:true});
    assert.equal((await f.ready(h)).status,403);
    assert.equal(f.calls.length,calls);
  }finally{f.db.close();}
});

test('generated network assets authenticate; separate ZIPs match manifest, catalog, size, and object identity',async()=>{
  const f=fixture();
  try{
    const g=prepareNetworkLibraryFixture({authorityHost:host,r2AccountId:'a'.repeat(32),decisionKeyId:f.cfg.keyId,
      decisionSpki:createPublicKey(f.cfg.privateKey).export({format:'der',type:'spki'}).toString('hex')});
    assert.deepEqual(Object.keys(g.assets).sort(),['catalog-signature.hex','catalog.json','config.json','free-archive.base64']);
    const cfg=JSON.parse(g.assets['config.json']),payload=g.assets['catalog.json'],entries=JSON.parse(payload).entries;
    assert.equal(cfg.catalogSha256,sha(payload));
    const catalog={payload,payloadSha256:cfg.catalogSha256,publisherKeyId:cfg.publisherKeyId,publisherSpki:cfg.publisherSpki,
      signature:Buffer.from(g.assets['catalog-signature.hex'].toString(),'hex')};
    await createSandboxCommerceAuthority({...f.cfg,catalog});
    const archives=[Buffer.from(g.assets['free-archive.base64'].toString(),'base64'),g.paidArchive];
    for(const [i,archive] of archives.entries()){
      const entry=entries[i],files=new Map();let offset=0,expanded=0;
      while(archive.readUInt32LE(offset)===0x04034b50){
        assert.equal(archive.readUInt16LE(offset+6),0x800);
        assert.equal(archive.readUInt16LE(offset+8),8);
        assert.equal(archive.readUInt16LE(offset+28),0);
        const n=archive.readUInt16LE(offset+26),z=archive.readUInt32LE(offset+18),name=archive.subarray(offset+30,offset+30+n).toString();
        const bytes=inflateRawSync(archive.subarray(offset+30+n,offset+30+n+z));
        assert.equal(bytes.length,archive.readUInt32LE(offset+22));
        assert.equal(crc32(bytes),archive.readUInt32LE(offset+14));
        assert(!files.has(name));files.set(name,bytes);expanded+=bytes.length;offset+=30+n+z;
      }
      assert.equal(files.size,9);assert.equal(archive.readUInt32LE(offset),0x02014b50);
      assert.equal(archive.length,entry.artifact.downloadSizeBytes);
      assert.equal(expanded,entry.artifact.installedSizeBytes);
      assert.equal('sha256:'+sha(archive),entry.artifact.archiveSha256);
      const m=JSON.parse(files.get('manifest.json'));
      assert.equal(m.packageId,entry.revision.packageId);assert.equal(m.contentVersion,entry.revision.contentVersion);
      assert.equal(m.packageName,entry.title);
      assert.equal(JSON.parse(files.get('content/occasions.json')).items[0].id,entry.revision.occasionId);
    }
    assert.equal(g.paidObject,'occasion-990012-'+sha(g.paidArchive)+'.zip');
    assert.notDeepEqual(archives[0],archives[1]);
    assert.equal(f.calls.length,0);
  }finally{f.db.close();}
});
