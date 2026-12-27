// App-facing TEST host only. No default private keys, test enrolment, write
// permission, D1 ID or R2 credentials. Do not deploy against production.
import {createServer} from 'node:http';
import {Readable} from 'node:stream';
import {createHash,createPrivateKey,createPublicKey} from 'node:crypto';
import {pathToFileURL} from 'node:url';
import {readFileSync} from 'node:fs';
import {createSandboxCommerceAuthority,sandboxApp,sandboxBinding} from '../../../services/occasion-commerce/sandbox-authority.mjs';
import {createExactR2Signer} from '../../../services/occasion-commerce/paid-download.mjs';
import {keyInfo} from '../../../services/occasion-commerce/installation-request.mjs';
import {runtimeAccessToken} from '../cloud-run-fixture/server.mjs';
import {textBounded} from '../runtime-d1-fixture/wire.mjs';
import {createNetworkD1Client} from './d1-client.mjs';
import {HOST,uuid,CORRECTED_CATALOG,ORIGINAL_DB,workerUrl} from './d1-wire.mjs';

const sha=v=>createHash('sha256').update(v).digest('hex');
const IAM='https://iamcredentials.googleapis.com/v1/projects/-/serviceAccounts/syriac-commerce-verifier@syriacplatform-commerce-test.iam.gserviceaccount.com:generateAccessToken';
const ROOT='https://androidpublisher.googleapis.com/androidpublisher/v3/applications/'+sandboxApp+'/purchases/';
const token=v=>typeof v==='string'&&/^[\x21-\x7e]{1,4096}$/.test(v)&&!['.','..'].includes(v);
const exact=(v,ks)=>v!==null&&typeof v==='object'&&!Array.isArray(v)&&Object.keys(v).length===ks.length&&ks.every(k=>Object.hasOwn(v,k));
const check=v=>{if(!v)throw Error('Network fixture configuration refused');};
const paths=new Set(['/v1/purchase/challenge','/v1/purchase/reconcile','/v1/download/challenge','/v1/download/grant','/v1/fixture/readiness']);

/** Per-process admission, not a monetary cap. Combined with a durable D1
 * batch budget and single-write reservation. No IP/header can buy more budget.
 * The lease covers the whole request including reads and provider calls. */
export function createFixtureAdmission({now=Date.now,minuteLimit=30,totalLimit=240,concurrency=2}={}){
  let recent=[],total=0,inFlight=0,last=0;
  return async function admit(){
    const t=now();
    if(!Number.isSafeInteger(t)||t<last)return false;
    last=t;recent=recent.filter(v=>v>t-60000);
    if(recent.length>=minuteLimit||total>=totalLimit||inFlight>=concurrency)return false;
    recent.push(t);total++;inFlight++;
    let done=false;return ()=>{if(!done){done=true;inFlight--;}};
  };
}
export function createScopedTokenSupplier({fetchImpl=globalThis.fetch,getRuntimeToken=()=>runtimeAccessToken(fetchImpl)}={}){
  return async()=>{
    const access=await getRuntimeToken();
    check(token(access));
    const r=await fetchImpl(IAM,{method:'POST',redirect:'error',signal:AbortSignal.timeout(15000),
      headers:{Authorization:'Bearer '+access,'Content-Type':'application/json',Accept:'application/json'},
      body:JSON.stringify({scope:['https://www.googleapis.com/auth/androidpublisher'],lifetime:'600s'})});
    if(r.status!==200){try{await r.body?.cancel();}catch{}throw Error('Scoped credential refused');}
    const v=JSON.parse(await textBounded(r.body,8192));
    check(token(v?.accessToken));return v.accessToken;
  };
}
export function restrictPlayFetch({fetchImpl=globalThis.fetch,ackUntil=0,now=Date.now}={}){
  return async(url,opts)=>{
    check(typeof url==='string'&&url.startsWith(ROOT)&&opts?.redirect==='error');
    const read=ROOT+'productsv2/tokens/',write=ROOT+'products/'+sandboxBinding.productId+'/tokens/';
    let encoded;
    if(opts.method==='GET'&&url.startsWith(read))encoded=url.slice(read.length);
    else if(opts.method==='POST'&&now()<ackUntil&&opts.body==='{}'&&url.startsWith(write)&&url.endsWith(':acknowledge'))
      encoded=url.slice(write.length,-':acknowledge'.length);
    else throw Error('Play route refused');
    const decoded=decodeURIComponent(encoded);
    check(token(decoded)&&!decoded.startsWith('GPA.')&&encodeURIComponent(decoded)===encoded);
    return fetchImpl(url,opts);
  };
}
export function readPublicConfig(assets){
  const raw=assets.config.toString('utf8'),cfg=JSON.parse(raw);
  check(exact(cfg,['authorityHost','r2Host','bucket','publisherKeyId','publisherSpki','decisionKeyId','decisionSpki','catalogSha256'])&&
    cfg.authorityHost===HOST&&cfg.bucket==='syriacplatform-sandbox'&&
    /^[a-f0-9]{32}\.r2\.cloudflarestorage\.com$/.test(cfg.r2Host)&&
    /^[a-f0-9]{64}$/.test(cfg.catalogSha256)&&sha(assets.catalog)===cfg.catalogSha256&&
    /^(?:[a-f0-9]{2}){8,80}$/.test(assets.signature)&&raw===JSON.stringify(cfg));
  keyInfo(cfg.decisionSpki);keyInfo(cfg.publisherSpki);
  return cfg;
}
async function probePaidArchive(cfg,payload,r2,fetchImpl,now){
  const cat=JSON.parse(payload),e=cat.entries?.[1];
  check(e?.revision?.occasionId===sandboxBinding.occasionId&&e.artifact?.downloadSizeBytes>=22&&e.artifact.downloadSizeBytes<=65536&&
    /^sha256:[a-f0-9]{64}$/.test(e.artifact.archiveSha256));
  const target={channel:'SANDBOX',catalogSequence:'1',revision:{...e.revision,occasionId:String(e.revision.occasionId)},
    entitlementId:e.entitlementId,releaseNumber:String(e.releaseNumber),archiveSha256:e.artifact.archiveSha256};
  const url=createExactR2Signer(r2)(target,Math.floor(now()/1000));
  const r=await fetchImpl(url,{method:'GET',redirect:'error',signal:AbortSignal.timeout(15000)});
  if(r.status!==200){try{await r.body?.cancel();}catch{}throw Error('R2_HTTP_'+r.status);}
  let size=0;const hash=createHash('sha256'),reader=r.body.getReader();
  try{
    for(;;){const {done,value}=await reader.read();if(done)break;size+=value.length;check(size<=e.artifact.downloadSizeBytes);hash.update(value);}
    if(size!==e.artifact.downloadSizeBytes||'sha256:'+hash.digest('hex')!==e.artifact.archiveSha256)throw Error('R2_DIGEST_MISMATCH');
  }finally{try{await reader.cancel();}catch{}reader.releaseLock();}
}
// Public diagnostic result only: never print an exception, signed URL, provider
// response body or private key. Same exact GET and digest check as at startup.
export async function inspectRetainedNetworkR2({assets,secret,fetchImpl=globalThis.fetch,now=Date.now}){
  let cfg,r2;
  try{
    cfg=readPublicConfig(assets);
    check(exact(secret,['decisionPem','sourceKey','r2AccessKeyId','r2SecretAccessKey'])&&
      /^[a-f0-9]{64}$/.test(secret.sourceKey));
    const key=createPrivateKey(secret.decisionPem);
    check(createPublicKey(key).export({format:'der',type:'spki'}).toString('hex')===cfg.decisionSpki);
    r2={accountId:cfg.r2Host.split('.')[0],bucket:cfg.bucket,accessKeyId:secret.r2AccessKeyId,secretAccessKey:secret.r2SecretAccessKey};
    createExactR2Signer(r2);
  }catch{return 'R2_CONFIG_REFUSED';}
  try{
    await probePaidArchive(cfg,assets.catalog,r2,fetchImpl,now);
    return 'R2_HTTP_200_DIGEST_VERIFIED';
  }catch(err){
    // Only fixed, reviewed diagnostic labels are allowed outside this probe.
    const safe=err instanceof Error&&err.message;
    if(['R2_HTTP_400','R2_HTTP_401','R2_HTTP_403','R2_HTTP_404','R2_HTTP_429','R2_HTTP_500','R2_HTTP_502','R2_HTTP_503','R2_HTTP_504','R2_DIGEST_MISMATCH'].includes(safe))return safe;
    return 'R2_READ_OR_INTEGRITY_REFUSED';
  }
}
export async function initializeNetworkFixture({assets,secret,targetDb,installationSpki,ackUntil=0,generation=1,
    fetchImpl=globalThis.fetch,now=Date.now,db=null,getAccessToken=null,onStage=()=>{}}){
  onStage('CONFIG_VALIDATION');
  check(uuid(targetDb)&&Number.isSafeInteger(ackUntil)&&ackUntil>=0&&ackUntil<=now()+86400000);
  keyInfo(installationSpki);
  const cfg=readPublicConfig(assets);
  workerUrl(generation);
  check(generation!==2||(targetDb!==ORIGINAL_DB&&cfg.catalogSha256===CORRECTED_CATALOG));
  check(exact(secret,['decisionPem','sourceKey','r2AccessKeyId','r2SecretAccessKey'])&&/^[a-f0-9]{64}$/.test(secret.sourceKey));
  const privateKey=createPrivateKey(secret.decisionPem),decisionSpki=createPublicKey(privateKey).export({format:'der',type:'spki'}).toString('hex');
  check(decisionSpki===cfg.decisionSpki);
  const r2={accountId:cfg.r2Host.split('.')[0],bucket:cfg.bucket,accessKeyId:secret.r2AccessKeyId,secretAccessKey:secret.r2SecretAccessKey};
  // Verify the exact synthetic R2 archive before using the durable D1 budget.
  // No Play operation and no entitlement on startup.
  onStage('R2_READ_PROBE');
  const r2Result=await inspectRetainedNetworkR2({assets,secret,fetchImpl,now});
  onStage(r2Result);
  check(r2Result==='R2_HTTP_200_DIGEST_VERIFIED');
  const localAdmit=createFixtureAdmission({now});
  onStage('D1_AUTHORITY_INITIALIZATION');
  // The pinned authority validates catalog and installation before any Play I/O.
  let starting=true;
  const handler=await createSandboxCommerceAuthority({authorityHost:HOST,db:db??createNetworkD1Client({targetDb,generation,fetchImpl,now,onStage:value=>{if(starting)onStage(value);}}),
    catalog:{payload:assets.catalog,payloadSha256:cfg.catalogSha256,publisherSpki:cfg.publisherSpki,
      publisherKeyId:cfg.publisherKeyId,signature:Buffer.from(assets.signature,'hex')},
    approvedInstallationSpki:installationSpki,keyId:cfg.decisionKeyId,privateKey,sourceKey:Buffer.from(secret.sourceKey,'hex'),r2,
    getAccessToken:getAccessToken??createScopedTokenSupplier({fetchImpl}),
    fetchImpl:restrictPlayFetch({fetchImpl,ackUntil,now}),acknowledgementEnabled:ackUntil>now(),
    now:()=>Math.floor(now()/1000),admit:async(req,kind)=>{
      if(kind==='fixtureReadiness'&&now()>=ackUntil)return false;
      return localAdmit(req,kind);
    }});
  starting=false;
  onStage('D1_AUTHORITY_READY');
  return handler;
}
export function createNetworkHttpServer(handler,generation=1){
  workerUrl(generation);
  const respond=(res,status,value)=>{if(!res.destroyed&&!res.headersSent){res.writeHead(status,{'Content-Type':'application/json; charset=utf-8',
    'Cache-Control':'no-store, private','X-Content-Type-Options':'nosniff'});res.end(JSON.stringify(value));}};
  return createServer({maxHeaderSize:8192,headersTimeout:10000,requestTimeout:15000,keepAliveTimeout:5000},async(req,res)=>{
    try{
      if(req.headers.host!==HOST||req.headers.origin||req.headers['content-encoding']||req.headers['transfer-encoding']){
        req.resume();return respond(res,400,{status:'REQUEST_REFUSED'});
      }
      if(req.method==='GET'&&req.url==='/health'){req.resume();return respond(res,200,{status:'NETWORK_FIXTURE_READY',testOnly:true,...(generation===2?{generation:2,catalogSha256:CORRECTED_CATALOG}:{})});}
      if(req.method!=='POST'||!paths.has(req.url)||!/^application\/json(?:\s*;\s*charset=utf-8)?$/i.test(req.headers['content-type']??'')||
        !/^[0-9]{1,4}$/.test(req.headers['content-length']??'')||Number(req.headers['content-length'])<1||Number(req.headers['content-length'])>8192){
        req.resume();return respond(res,400,{status:'REQUEST_REFUSED'});
      }
      // Reject multiple header representations; no forwarding/user host or
      // proxy headers participate in authorization.
      const raw=req.rawHeaders.filter((_,i)=>i%2===0).map(v=>v.toLowerCase());
      if(['host','content-type','content-length'].some(k=>raw.filter(v=>v===k).length!==1)){
        req.resume();return respond(res,400,{status:'REQUEST_REFUSED'});
      }
      const request=new Request('https://'+HOST+req.url,{method:'POST',duplex:'half',body:Readable.toWeb(req),
        headers:{'Content-Type':req.headers['content-type'],'Content-Length':req.headers['content-length']}});
      const reply=await handler(request);
      const body=await textBounded(reply.body,8192);
      if(!res.destroyed&&!res.headersSent){res.writeHead(reply.status,{'Content-Type':'application/json; charset=utf-8',
        'Cache-Control':'no-store, private','X-Content-Type-Options':'nosniff'});res.end(body);}
    }catch{return respond(res,503,{status:'INDETERMINATE'});}
  });
}
if(process.argv[1]&&import.meta.url===pathToFileURL(process.argv[1]).href){
  let stage='ASSET_AND_SECRET_READ';
  try{
    const dir=new URL('./public-assets/',import.meta.url);
    const assets={config:readFileSync(new URL('config.json',dir)),catalog:readFileSync(new URL('catalog.json',dir)),
      signature:readFileSync(new URL('catalog-signature.hex',dir),'utf8')};
    const secret=JSON.parse(readFileSync('/run/secrets/network-fixture/config.json','utf8'));
    const generation=process.env.NETWORK_FIXTURE_GENERATION===undefined?1:process.env.NETWORK_FIXTURE_GENERATION==='2'?2:0;
    const handler=await initializeNetworkFixture({assets,secret,generation,targetDb:process.env.NETWORK_TARGET_DB,
      installationSpki:process.env.NETWORK_INSTALLATION_SPKI,ackUntil:Number(process.env.NETWORK_ACK_UNTIL??0),
      onStage:value=>{stage=value;console.log('NETWORK STARTUP '+value);}});
    stage='HTTP_LISTEN';
    const server=createNetworkHttpServer(handler,generation);
    server.once('error',()=>{console.error('NETWORK FIXTURE STARTUP REFUSED AT HTTP_LISTEN');process.exitCode=1;});
    server.listen(Number(process.env.PORT??8080),'0.0.0.0');
  }catch{console.error('NETWORK FIXTURE STARTUP REFUSED AT '+stage);process.exitCode=1;}
}
