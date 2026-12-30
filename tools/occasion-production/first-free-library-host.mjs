// Real V4 authority. The only secret is a finite pool of 370 GET signatures,
// never the original R2 credentials, source HMAC or receipt signing key.
import {createServer} from 'node:http';
import {readFileSync} from 'node:fs';
import {fileURLToPath} from 'node:url';
import {resolve} from 'node:path';
import {production as p,firstFreeRuntime} from './deployment-identity.mjs';
import {publication} from './staged-wire.mjs';
import {readFirstEnvelope} from './publication-envelope.mjs';
import {createFirstFreeLibraryRpcClient} from './rpc-client.mjs';
import {firstFreeBridgeStatus} from './first-free-bridge-client.mjs';
import {restrictFreeLibraryDatabase} from './first-free-library-db.mjs';
import {meta} from './held-client.mjs';
import {exact,boundedText} from './held-wire.mjs';
import {prepareProductionFreeArchivePublication} from '../../services/occasion-commerce/production-archive-publication.mjs';
import {createProductionFreeLibraryPolicy} from '../../services/occasion-commerce/production-free-library-policy.mjs';
import {createProductionFreeLibraryAuthority} from '../../services/occasion-commerce/production-free-library-authority.mjs';
import {FREE_ARCHIVE_SHA,FREE_ARCHIVE_BYTES,readFirstFreeCapabilities} from '../../services/occasion-commerce/first-free-capabilities.mjs';

export const capabilitySecret='syriac-occasion-first-free-get-v1';
export const capabilityPath='/run/secrets/first-free/capabilities';
export const revision=firstFreeRuntime.service+'-free-v1';
export const readyPath='/internal-ready';
const paths=new Set(['/v1/installation/challenge','/v1/installation/admit','/v1/free-download/challenge','/v1/free-download/grant']);
const scope='https://www.googleapis.com/auth/playintegrity';
const check=(v)=>{if(!v)throw Error('First free host refused');};
const fingerprint=v=>typeof v==='string'&&/^sha256:[a-f0-9]{64}$/.test(v);
const seconds=()=>Math.floor(Date.now()/1000);
export function exactFreeTarget(review){
  const e=review.catalog.entries.find(e=>e.revision.occasionId===370);
  check(e?.availability==='AVAILABLE'&&e.accessType==='FREE'&&e.artifact.archiveSha256==='sha256:'+FREE_ARCHIVE_SHA&&e.artifact.downloadSizeBytes===FREE_ARCHIVE_BYTES);
  return {channel:'PRODUCTION',catalogSequence:'1',revision:{packageId:e.revision.packageId,occasionId:'370',contentVersion:e.revision.contentVersion},
    entitlementId:e.entitlementId,releaseNumber:String(e.releaseNumber),archiveSha256:e.artifact.archiveSha256};
}
export async function freePlayToken(fetchImpl=globalThis.fetch){
  check((await meta(fetchImpl,'email')).trim()===firstFreeRuntime.email);
  const val=JSON.parse(await meta(fetchImpl,'token?scopes='+encodeURIComponent(scope)));
  check(typeof val.access_token==='string'&&/^[!-~]{20,4096}$/.test(val.access_token)&&val.token_type==='Bearer'&&
    Number.isInteger(val.expires_in)&&val.expires_in>=30&&val.expires_in<=3600);
  return val.access_token;
}
export async function prepareFirstFreeHost({envelopeBytes,capabilities,tester,expiresAtMs,fetchImpl=globalThis.fetch,now=Date.now}={}){
  check(fingerprint(tester)&&Number.isSafeInteger(expiresAtMs)&&expiresAtMs>now()&&expiresAtMs-now()<=86400000);
  const sec=()=>Math.floor(now()/1000),{review}=readFirstEnvelope(envelopeBytes,publication.payloadSha,publication.envelopeSha);
  const pool=readFirstFreeCapabilities(capabilities,exactFreeTarget(review));
  check(pool.expiresAtMs===expiresAtMs);
  const active=()=>now()<expiresAtMs&&pool.available(sec());
  const state=async()=>active()?firstFreeBridgeStatus(tester,{fetchImpl,now}):'EXPIRED';
  check(active()&&['FREE_BRIDGE_CLOSED','FREE_BRIDGE_OPEN'].includes(await state()));
  const publicationPolicy=await prepareProductionFreeArchivePublication({review,authorPublicationApproved:true,accountId:p.accountId,bucket:p.bucket,
    openPrivateObject:req=>pool.openPrivateObject(req,{fetchImpl,now:sec})});
  const policy=createProductionFreeLibraryPolicy({freeLibraryApproved:true,review,publicationPolicy,accountId:p.accountId,bucket:p.bucket,currentReview:()=>review});
  // Confirm exact scope token acquisition at startup. No Play decode until a
  // signed, admitted device request. The token is never stored or logged.
  await freePlayToken(fetchImpl);
  const db=restrictFreeLibraryDatabase(createFirstFreeLibraryRpcClient({fetchImpl,now}));
  let windowStart=0,requests=0,playCalls=0,lastStatus=null,lastAt=0,pending=null;
  async function bridge(){
    if(!active())return 'EXPIRED';
    // Collapse concurrent checks and bound read-only metadata churn; every
    // mutating RPC still checks the gate atomically.
    if(lastStatus!==null&&now()-lastAt>=0&&now()-lastAt<750)return lastStatus;
    if(!pending)pending=state().then(s=>{lastStatus=s;lastAt=now();return s;}).finally(()=>{pending=null;});
    try{return await pending;}catch{return 'UNAVAILABLE';}
  }
  const live=async()=>await bridge()==='FREE_BRIDGE_OPEN'&&active();
  const budget=(play=false)=>{
    const t=now();if(t-windowStart>=60000||t<windowStart){windowStart=t;requests=0;playCalls=0;}
    if(play){if(playCalls>=6)return false;playCalls++;return true;}
    if(requests>=60)return false;requests++;return true;
  };
  const authority=createProductionFreeLibraryAuthority({freeLibraryApproved:true,authorityHost:new URL(firstFreeRuntime.origin).host,
    databaseId:p.databaseId,db,policy,publicationPolicy,r2:{accountId:p.accountId,bucket:p.bucket,capabilities:pool},
    live,installationAllowed:id=>active()&&id.installationKeyFingerprint===tester,
    admit:async()=>active()&&budget()?()=>{}:null,getIntegrityAccessToken:()=>{check(active()&&budget(true));return freePlayToken(fetchImpl);},
    fetchIntegrity:fetchImpl,now:sec});
  return Object.freeze({authority,async readiness(){
    const status=await bridge();return {status,expiresAtMs,archiveSha256:FREE_ARCHIVE_SHA,versionCode:4};
  }});
}
const neutral=JSON.stringify({status:'REQUEST_REFUSED'});
export function createFirstFreeServer(host){
  let busy=0;
  const server=createServer({maxHeaderSize:8192,headersTimeout:5000,requestTimeout:10000,connectionsCheckingInterval:1000,keepAliveTimeout:1000},async(req,res)=>{
    const send=(status,body=neutral,headers={})=>{
      if(res.destroyed||res.headersSent)return;
      res.writeHead(status,{'Content-Type':'application/json; charset=utf-8','Cache-Control':'no-store, private','X-Content-Type-Options':'nosniff','Connection':'close',...headers,'Content-Length':String(Buffer.byteLength(body))});res.end(body);
    };
    if(!paths.has(req.url)&&req.url!==readyPath){req.resume();return send(404);}
    if(busy>=4){req.resume();return send(429);}
    busy++;
    try{
      if(req.url===readyPath){
        if(req.method!=='GET'||req.headers['transfer-encoding']||Number(req.headers['content-length']??0)!==0){req.resume();return send(400);}
        const v=await host.readiness();return send(['FREE_BRIDGE_OPEN','FREE_BRIDGE_CLOSED'].includes(v.status)?200:503,JSON.stringify(v));
      }
      if(req.method!=='POST'){req.resume();return send(405);}
      if(req.headers['content-encoding']||!/^application\/json(?:\s*;\s*charset=utf-8)?$/i.test(req.headers['content-type']??'')){req.resume();return send(415);}
      // Body is bounded before exposing the request to the HTTP composition.
      const limit=req.url==='/v1/installation/admit'?81920:8192;
      const length=req.headers['content-length'];
      if(length!==undefined&&(!/^[0-9]{1,5}$/.test(length)||Number(length)<1||Number(length)>limit)){req.resume();return send(400);}
      const parts=[];let n=0;
      for await(const b of req){n+=b.length;if(n>limit){req.destroy();return;}parts.push(b);}
      if(n===0||length!==undefined&&n!==Number(length))return send(400);
      const body=Buffer.concat(parts),r=await host.authority(new Request(firstFreeRuntime.origin+req.url,{method:'POST',
        headers:{'Content-Type':req.headers['content-type'],'Content-Length':String(body.length)},body}));
      const out=await boundedText(r.body,16384);send(r.status,out);
    }catch{send(503);}finally{busy--;}
  });
  server.on('checkContinue',(req,res)=>{res.writeHead(400,{'Connection':'close'});res.end();});
  server.on('checkExpectation',(req,res)=>{res.writeHead(417,{'Connection':'close'});res.end();});
  server.maxRequestsPerSocket=1;return server;
}
if(process.argv[1]&&resolve(process.argv[1])===fileURLToPath(import.meta.url)){
  try{
    check(process.env.PORT==='8080'&&process.env.FREE_EXPIRES_AT_MS&&process.env.FREE_TESTER_FINGERPRINT);
    const host=await prepareFirstFreeHost({envelopeBytes:readFileSync('/app/catalog-envelope.json'),capabilities:readFileSync(capabilityPath,'utf8'),
      tester:process.env.FREE_TESTER_FINGERPRINT,expiresAtMs:Number(process.env.FREE_EXPIRES_AT_MS)});
    createFirstFreeServer(host).listen(8080,'0.0.0.0',()=>console.log('FIRST FREE V4 READY'));
  }catch{console.error('FIRST FREE V4 STARTUP REFUSED');process.exitCode=1;}
}
