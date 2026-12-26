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
import {HOST,uuid} from './d1-wire.mjs';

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
function readPublicConfig(assets){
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
  if(r.status!==200){try{await r.body?.cancel();}catch{}throw Error('Synthetic archive refused');}
  let size=0;const hash=createHash('sha256'),reader=r.body.getReader();
  try{
    for(;;){const {done,value}=await reader.read();if(done)break;size+=value.length;check(size<=e.artifact.downloadSizeBytes);hash.update(value);}
    check(size===e.artifact.downloadSizeBytes&&'sha256:'+hash.digest('hex')===e.artifact.archiveSha256);
  }finally{try{await reader.cancel();}catch{}reader.releaseLock();}
}
export async function initializeNetworkFixture({assets,secret,targetDb,installationSpki,ackUntil=0,
    fetchImpl=globalThis.fetch,now=Date.now,db=null,getAccessToken=null}){
  check(uuid(targetDb)&&Number.isSafeInteger(ackUntil)&&ackUntil>=0&&ackUntil<=now()+86400000);
  keyInfo(installationSpki);
  const cfg=readPublicConfig(assets);
  check(exact(secret,['decisionPem','sourceKey','r2AccessKeyId','r2SecretAccessKey'])&&/^[a-f0-9]{64}$/.test(secret.sourceKey));
  const privateKey=createPrivateKey(secret.decisionPem),decisionSpki=createPublicKey(privateKey).export({format:'der',type:'spki'}).toString('hex');
  check(decisionSpki===cfg.decisionSpki);
  const r2={accountId:cfg.r2Host.split('.')[0],bucket:cfg.bucket,accessKeyId:secret.r2AccessKeyId,secretAccessKey:secret.r2SecretAccessKey};
  const localAdmit=createFixtureAdmission({now});
  // The pinned authority validates catalog and installation before any Play I/O.
  const handler=await createSandboxCommerceAuthority({authorityHost:HOST,db:db??createNetworkD1Client({targetDb,fetchImpl,now}),
    catalog:{payload:assets.catalog,payloadSha256:cfg.catalogSha256,publisherSpki:cfg.publisherSpki,
      publisherKeyId:cfg.publisherKeyId,signature:Buffer.from(assets.signature,'hex')},
    approvedInstallationSpki:installationSpki,keyId:cfg.decisionKeyId,privateKey,sourceKey:Buffer.from(secret.sourceKey,'hex'),r2,
    getAccessToken:getAccessToken??createScopedTokenSupplier({fetchImpl}),
    fetchImpl:restrictPlayFetch({fetchImpl,ackUntil,now}),acknowledgementEnabled:ackUntil>now(),
    now:()=>Math.floor(now()/1000),admit:async(req,kind)=>{
      if(kind==='fixtureReadiness'&&now()>=ackUntil)return false;
      return localAdmit(req,kind);
    }});
  // Prove that the exact paid synthetic object actually exists before host
  // becomes ready. Read-only GET, no URL/body logged. No Play call on startup.
  await probePaidArchive(cfg,assets.catalog,r2,fetchImpl,now);
  return handler;
}
export function createNetworkHttpServer(handler){
  const respond=(res,status,value)=>{if(!res.destroyed&&!res.headersSent){res.writeHead(status,{'Content-Type':'application/json; charset=utf-8',
    'Cache-Control':'no-store, private','X-Content-Type-Options':'nosniff'});res.end(JSON.stringify(value));}};
  return createServer({maxHeaderSize:8192,headersTimeout:10000,requestTimeout:15000,keepAliveTimeout:5000},async(req,res)=>{
    try{
      if(req.headers.host!==HOST||req.headers.origin||req.headers['content-encoding']||req.headers['transfer-encoding']){
        req.resume();return respond(res,400,{status:'REQUEST_REFUSED'});
      }
      if(req.method==='GET'&&req.url==='/health'){req.resume();return respond(res,200,{status:'NETWORK_FIXTURE_READY',testOnly:true});}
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
  try{
    const dir=new URL('./public-assets/',import.meta.url);
    const assets={config:readFileSync(new URL('config.json',dir)),catalog:readFileSync(new URL('catalog.json',dir)),
      signature:readFileSync(new URL('catalog-signature.hex',dir),'utf8')};
    const secret=JSON.parse(readFileSync('/run/secrets/network-fixture/config.json','utf8'));
    const handler=await initializeNetworkFixture({assets,secret,targetDb:process.env.NETWORK_TARGET_DB,
      installationSpki:process.env.NETWORK_INSTALLATION_SPKI,ackUntil:Number(process.env.NETWORK_ACK_UNTIL??0)});
    createNetworkHttpServer(handler).listen(Number(process.env.PORT??8080),'0.0.0.0');
  }catch{console.error('NETWORK FIXTURE STARTUP REFUSED');process.exitCode=1;}
}
