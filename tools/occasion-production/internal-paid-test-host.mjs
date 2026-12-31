// Dedicated one-tester host composition. Not used by the production service,
// the old free bridge or any fixture. The only live provider write is ACK of a
// checked TEST purchase, after the separate ledger commits its reservation.
import {createServer} from 'node:http';
import {readFileSync} from 'node:fs';
import {fileURLToPath} from 'node:url';
import {resolve} from 'node:path';
import {createHash,createPrivateKey,createPublicKey} from 'node:crypto';
import {production as p} from './deployment-identity.mjs';
import {publication} from './staged-wire.mjs';
import {readFirstEnvelope} from './publication-envelope.mjs';
import {meta} from './held-client.mjs';
import {exact,boundedText} from './held-wire.mjs';
import {prepareInternalTestArchiveDelivery} from '../../services/occasion-commerce/internal-test-archive-delivery.mjs';
import {createInternalTestPurchaseAuthority,INTERNAL_TEST_RECEIPT_KEY_ID} from '../../services/occasion-commerce/internal-test-purchase-authority.mjs';
import {createInternalTestPurchaseHttpBoundary} from '../../services/occasion-commerce/internal-test-purchase-http.mjs';
import {createInternalTestSnapshotDb,createInternalTestGcsBackend} from '../../services/occasion-commerce/internal-test-ledger.mjs';

export const PAID_SERVICE='syriac-occasion-library-paid-test';
export const PAID_EMAIL='syriac-occasion-paid-test@'+p.project+'.iam.gserviceaccount.com';
export const PAID_ORIGIN='https://'+PAID_SERVICE+'-'+p.projectNumber+'.'+p.region+'.run.app';
export const PAID_TESTER='sha256:8036d66ecd68bd6a80b5ef403a59f2055fd6b3e7fefe2f8b97e7a06e58c4627c';
export const PAID_CONFIG_PATH='/run/secrets/internal-paid/config.json';
const check=v=>{if(!v)throw Error('Internal paid test host refused');};
const sha=v=>createHash('sha256').update(v).digest('hex');
const hex=(v,n)=>typeof v==='string'&&v.length===n&&/^[0-9a-f]+$/.test(v);
const tokenValid=v=>typeof v==='string'&&/^[!-~]{20,4096}$/.test(v);
const scope='https://www.googleapis.com/auth/androidpublisher';
const paths=new Set(['/internal-test/v1/purchase/challenge','/internal-test/v1/purchase/reconcile',
  '/internal-test/v1/checkout-ready/challenge','/internal-test/v1/checkout-ready/check',
  '/internal-test/v1/download/challenge','/internal-test/v1/download/grant']);
const providerEmails=Object.freeze({read:'syriac-occasion-play-read@'+p.project+'.iam.gserviceaccount.com',
  ack:'syriac-occasion-play-ack@'+p.project+'.iam.gserviceaccount.com'});

// Scope-limited access, using the attached runtime identity and individually
// approved temporary IAM grants. Never read an exported service-account key.
// https://cloud.google.com/run/docs/securing/service-identity
// https://cloud.google.com/iam/docs/reference/credentials/rest/v1/projects.serviceAccounts/generateAccessToken
export function createPaidHostCredentials({fetchImpl=globalThis.fetch,active,now=Date.now}={}){
  check(typeof fetchImpl==='function'&&typeof active==='function'&&typeof now==='function');
  let cached=null;
  async function storageToken(){
    check(active());
    if(cached!==null&&cached.until-now()>30000)return cached.token;
    check((await meta(fetchImpl,'email')).trim()===PAID_EMAIL);
    const v=JSON.parse(await meta(fetchImpl,'token'));
    check(tokenValid(v.access_token)&&v.token_type==='Bearer'&&Number.isInteger(v.expires_in)&&
      v.expires_in>=30&&v.expires_in<=3600&&active());
    cached={token:v.access_token,until:now()+v.expires_in*1000};
    return cached.token;
  }
  async function publisher(kind){
    check(Object.hasOwn(providerEmails,kind)&&active());
    const access=await storageToken();
    check(active());
    const res=await fetchImpl('https://iamcredentials.googleapis.com/v1/projects/-/serviceAccounts/'+
      encodeURIComponent(providerEmails[kind])+':generateAccessToken',
      {method:'POST',redirect:'error',signal:AbortSignal.timeout(5000),headers:{Authorization:'Bearer '+access,
        'Content-Type':'application/json'},body:JSON.stringify({scope:[scope],lifetime:'120s'})});
    if(res.status!==200){try{await res.body?.cancel();}catch{}throw Error('Play test credential refused');}
    const v=JSON.parse(await boundedText(res.body,8192)),expiry=Date.parse(v.expireTime);
    check(tokenValid(v.accessToken)&&Number.isFinite(expiry)&&expiry-now()>10000&&expiry-now()<=130000&&active());
    return v.accessToken;
  }
  return Object.freeze({storageToken,readToken:()=>publisher('read'),ackToken:()=>publisher('ack')});
}
// Canonical private configuration generated for a single finite test. Its hash
// binds the isolated seed; the only client-side export is public config.
export function readPaidHostConfig(raw,now=Date.now()){
  check(typeof raw==='string'&&Buffer.byteLength(raw)<=65536);
  const v=JSON.parse(raw);
  check(raw===JSON.stringify(v)+'\n'&&exact(v,['schema','databaseId','tester','expiresAtMs','sourceKeyHex','receiptPrivatePkcs8Hex',
    'archiveCapabilities'])&&v.schema===1&&v.tester===PAID_TESTER&&
    typeof v.databaseId==='string'&&/^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/.test(v.databaseId)&&v.databaseId!==p.databaseId&&
    Number.isSafeInteger(v.expiresAtMs)&&v.expiresAtMs>now&&v.expiresAtMs-now<=86400000&&hex(v.sourceKeyHex,64)&&
    typeof v.receiptPrivatePkcs8Hex==='string'&&/^(?:[0-9a-f]{2}){64,512}$/.test(v.receiptPrivatePkcs8Hex)&&
    typeof v.archiveCapabilities==='string');
  const receiptPrivate=createPrivateKey({format:'der',type:'pkcs8',key:Buffer.from(v.receiptPrivatePkcs8Hex,'hex')});
  check(receiptPrivate.asymmetricKeyType==='ec'&&receiptPrivate.asymmetricKeyDetails?.namedCurve==='prime256v1');
  const spki=createPublicKey(receiptPrivate).export({format:'der',type:'spki'}),pin=sha(spki);
  check(pin!==p.authoritySha256&&pin!=='65a269838b6e7f301fe95284387d9386a564678911382325369746bf51338dbc'&&'sha256:'+pin!==v.tester);
  const publicConfig=['schema=1','versionCode=7','host='+new URL(PAID_ORIGIN).host,'tester='+PAID_TESTER,
    'receiptSpkiHex='+spki.toString('hex'),'receiptPin=sha256:'+pin,'expiresAtMs='+v.expiresAtMs,''].join('\n');
  return Object.freeze({databaseId:v.databaseId,expiresAtMs:v.expiresAtMs,sourceKey:Buffer.from(v.sourceKeyHex,'hex'),
    receiptPrivate,archiveCapabilities:v.archiveCapabilities,runPin:sha(raw),receiptPin:pin,publicConfig,
    publicConfigSha256:sha(publicConfig)});
}
export async function prepareInternalPaidTestHost({environment=process.env,envelopeBytes,rawConfig,fetchImpl=globalThis.fetch,now=Date.now,progress=()=>{}}={}){
  progress('CONFIG');
  check(environment.K_SERVICE===PAID_SERVICE&&environment.PORT==='8080'&&
    environment.PAID_TEST_APPROVED==='1'&&typeof environment.PAID_TEST_CONFIG_SHA256==='string');
  const config=readPaidHostConfig(rawConfig,now());
  check(config.runPin===environment.PAID_TEST_CONFIG_SHA256);
  progress('CATALOG');
  const {review}=readFirstEnvelope(envelopeBytes,publication.payloadSha,publication.envelopeSha);
  const active=()=>now()<config.expiresAtMs;
  progress('ARCHIVE_READBACK');
  const delivery=await prepareInternalTestArchiveDelivery({approved:true,review,currentReview:()=>review,
    rawCapabilities:config.archiveCapabilities,expiresAtMs:config.expiresAtMs,fetchImpl,now});
  const credentials=createPaidHostCredentials({fetchImpl,active,now});
  // Verify the runtime identity and both token paths before allowing checkout.
  // None of these startup checks calls Play or acknowledges a purchase.
  progress('RUNTIME_IDENTITY');await credentials.storageToken();
  progress('PLAY_READ_CREDENTIAL');await credentials.readToken();
  progress('PLAY_ACK_CREDENTIAL');await credentials.ackToken();
  progress('LEDGER_BOOTSTRAP');
  const backend=createInternalTestGcsBackend({getAccessToken:credentials.storageToken,fetchImpl});
  const db=createInternalTestSnapshotDb({databaseId:config.databaseId,runPin:config.runPin,...backend});
  const admitted=async id=>active()&&id.kind==='INTERNAL_TEST_ONLY'&&id.storeAppId==='org.syriacplatform'&&
    id.installationKeyFingerprint===PAID_TESTER;
  let busy=false,minute=-1,count=0;
  const authority=await createInternalTestPurchaseAuthority({approved:true,databaseId:config.databaseId,db,
    installationKeyFingerprint:PAID_TESTER,expiresAtMs:config.expiresAtMs,sourceKey:config.sourceKey,
    receiptAuthority:{keyId:INTERNAL_TEST_RECEIPT_KEY_ID,privateKey:config.receiptPrivate},
    installationAdmitted:admitted,windowOpen:admitted,getPublisherAccessToken:credentials.readToken,fetchPublisher:fetchImpl,
    acknowledgementApproved:true,getAcknowledgementAccessToken:credentials.ackToken,fetchAcknowledgement:fetchImpl,
    delivery,checkoutApproved:true,checkoutWindowOpen:admitted,now});
  progress('HTTP_BOUNDARY');
  const boundary=createInternalTestPurchaseHttpBoundary({authorityHost:new URL(PAID_ORIGIN).host,authority,
    admit:async()=>{const m=Math.floor(now()/60000);if(m!==minute){minute=m;count=0;}
      if(!active()||busy||count>=30)return null;busy=true;count++;return ()=>{busy=false;};}});
  return Object.freeze({boundary,readiness:()=>({status:active()&&delivery.isCurrent()?'INTERNAL_PAID_TEST_READY':'INTERNAL_PAID_TEST_CLOSED',
    versionCode:7,expiresAtMs:config.expiresAtMs,receiptPin:'sha256:'+config.receiptPin,publicConfigSha256:config.publicConfigSha256})});
}
const neutral=JSON.stringify({status:'REQUEST_REFUSED'});
export function createInternalPaidTestServer(host){
  let busy=false;
  const server=createServer({maxHeaderSize:8192,headersTimeout:5000,requestTimeout:10000,connectionsCheckingInterval:1000,
    keepAliveTimeout:1000},async(req,res)=>{
    const send=(status,out=neutral)=>{
      if(res.destroyed||res.headersSent)return;
      res.writeHead(status,{'Content-Type':'application/json; charset=utf-8','Cache-Control':'no-store, private',
        'X-Content-Type-Options':'nosniff','Connection':'close','Content-Length':String(Buffer.byteLength(out))});res.end(out);
    };
    if(req.url==='/internal-ready'&&req.method==='GET'&&!req.headers['transfer-encoding']&&Number(req.headers['content-length']??0)===0){
      const ready=host.readiness();return send(ready.status==='INTERNAL_PAID_TEST_READY'?200:503,JSON.stringify(ready));
    }
    if(!paths.has(req.url)){req.resume();return send(404);}
    if(req.method!=='POST'){req.resume();return send(405);}
    if(req.headers['content-encoding']||!/^application\/json(?:\s*;\s*charset=utf-8)?$/i.test(req.headers['content-type']??'')){
      req.resume();return send(415);
    }
    if(busy){req.resume();return send(429);}
    const length=req.headers['content-length'],limit=8192;
    if(length!==undefined&&(!/^[0-9]{1,5}$/.test(length)||Number(length)<1||Number(length)>limit)){req.resume();return send(400);}
    busy=true;
    try{
      const chunks=[];let n=0;
      for await(const b of req){n+=b.length;if(n>limit){req.destroy();return;}chunks.push(b);}
      if(n===0||length!==undefined&&n!==Number(length))return send(400);
      const r=await host.boundary(new Request(PAID_ORIGIN+req.url,{method:'POST',headers:{'Content-Type':req.headers['content-type'],
        'Content-Length':String(n)},body:Buffer.concat(chunks,n)}));
      return send(r.status,await boundedText(r.body,16384));
    }catch{return send(503);}finally{busy=false;}
  });
  server.on('checkContinue',(req,res)=>{res.writeHead(400,{'Connection':'close'});res.end();});
  server.on('checkExpectation',(req,res)=>{res.writeHead(417,{'Connection':'close'});res.end();});
  server.maxRequestsPerSocket=1;return server;
}
if(process.argv[1]&&resolve(process.argv[1])===fileURLToPath(import.meta.url)){
  let phase='CONFIG_FILES';
  try{
    console.log('MADDONO PAID STARTUP PHASE='+phase);
    const host=await prepareInternalPaidTestHost({envelopeBytes:readFileSync('/app/catalog-envelope.json'),
      rawConfig:readFileSync(PAID_CONFIG_PATH,'utf8'),progress:p=>{phase=p;console.log('MADDONO PAID STARTUP PHASE='+p);}});
    createInternalPaidTestServer(host).listen(8080,'0.0.0.0',()=>console.log('MADDONO INTERNAL PAID TEST READY'));
  }catch{console.error('MADDONO INTERNAL PAID TEST STARTUP REFUSED AT '+phase);process.exitCode=1;}
}
