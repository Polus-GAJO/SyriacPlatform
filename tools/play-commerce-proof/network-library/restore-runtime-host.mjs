// Post-migration, isolated test-only host candidate. No purchase/acknowledge
// route, no legacy DB, no new source, no production catalogue. NOT deployed.
import {createPrivateKey,createPublicKey} from 'node:crypto';
import {createServer} from 'node:http';
import {Readable} from 'node:stream';
import {createGooglePlayOccasionResolver} from '../../../services/occasion-commerce/catalog-binding.mjs';
import {createGooglePlayPurchaseReader} from '../../../services/occasion-commerce/google-play-read.mjs';
import {createOccasionLedger} from '../../../services/occasion-commerce/occasion-ledger.mjs';
import {createPurchaseRestoreGate} from '../../../services/occasion-commerce/purchase-restore.mjs';
import {createPaidDownloadGate} from '../../../services/occasion-commerce/paid-download.mjs';
import {createCommerceHttpBoundary} from '../../../services/occasion-commerce/http-boundary.mjs';
import {openSandboxCatalog,sandboxApp,sandboxBinding} from '../../../services/occasion-commerce/sandbox-authority.mjs';
import {keyInfo} from '../../../services/occasion-commerce/installation-request.mjs';
import {runtimeAccessToken} from '../cloud-run-fixture/server.mjs';
import {textBounded} from '../runtime-d1-fixture/wire.mjs';
import {createFixtureAdmission,createScopedTokenSupplier,restrictPlayFetch,readPublicConfig,inspectRetainedNetworkR2} from './server.mjs';
import {createSandboxRestoreIntegrityAdmission} from './restore-integrity-google.mjs';
import {createRestoreRuntimeClient} from './restore-runtime-client.mjs';
import {validTarget} from './restore-runtime-wire.mjs';
import {HOST,CORRECTED_CATALOG} from './d1-wire.mjs';
import {RESTORE_SQL} from '../../../services/occasion-commerce/commerce-sql.mjs';

const check=v=>{if(!v)throw Error('Restore runtime configuration refused');};
const exact=(v,ks)=>v!==null&&typeof v==='object'&&!Array.isArray(v)&&Object.keys(v).length===ks.length&&ks.every(k=>Object.hasOwn(v,k));
const candidates=new Set([
  '8c69246d1cfe1bc8e1cc8178acacd5488e748db29be8bf7d4fad3d04b33a070f',
  'a6a9fbcbe800595252634044fc892b6de12116862abdf0491abe0b5af7e96e74',
  '61d8fe25144ed9125982c2834295291dfe54d1b05062e2992f5a934a0190a51d'
]);
// Only independently reviewed exact certificate set from the v4 verdict.
// Never accept caller-selected hashes, all possible subsets, or a union.
export function validateReviewedCertificateSet(certs){
  check(Array.isArray(certs)&&certs.length>=1&&certs.length<=candidates.size&&
    Array.from(certs).every(c=>candidates.has(c))&&new Set(certs).size===certs.length);
  return Object.freeze([...certs]);
}
const allowed=new Set(['/v1/restore/challenge','/v1/restore/submit','/v1/download/challenge','/v1/download/grant']);
const noPurchase=Object.freeze({issue:async()=>null,submit:async()=>({signedDecision:null})});
/** Internal composition, not a production entrypoint. The public initializer
 * below alone checks the immutable corrected bytes, public keys and R2 digest;
 * its actual certificate set still requires a genuine diagnostic verdict. */
export async function composeRestoredSandbox({db,catalog,keyId,privateKey,sourceKey,r2,
  getAccessToken,playFetch,integrity,admit,now=Date.now}){
  const accepted=openSandboxCatalog(catalog);
  const resolver=createGooglePlayOccasionResolver({channel:'SANDBOX',storeAppId:sandboxApp,
    acceptedCatalog:accepted,retainedBindings:[sandboxBinding]});
  const reader=createGooglePlayPurchaseReader({resolver,sourceKey,getAccessToken,fetchImpl:playFetch});
  const ledger=createOccasionLedger({db,channel:'SANDBOX',enableRestoreOrigins:true,enableRestoreEntitlements:true});
  // Do not initialize the ledger here: runtime Worker must prove prior,
  // successful seed on its target primary. No auto-seed or fallback.
  await ledger.checkMode();
  const schema=await db.batch([db.prepare(RESTORE_SQL.restoreOriginRead).bind('0'.repeat(64))]);
  check(schema.length===1&&schema[0]?.success===true&&Array.isArray(schema[0].results)&&schema[0].results.length===0);
  const restoreGate=createPurchaseRestoreGate({channel:'SANDBOX',db,resolver,reader,ledger,integrity,
    receiptAuthority:{keyId,privateKey},now:()=>Math.floor(now()/1000)});
  const downloadGate=createPaidDownloadGate({channel:'SANDBOX',db,resolver,currentCatalog:()=>accepted,reader,ledger,r2,
    enableRestoredDownloads:true,now:()=>Math.floor(now()/1000)});
  await downloadGate.initialize();
  const boundary=createCommerceHttpBoundary({authorityHost:HOST,purchaseGate:noPurchase,downloadGate,restoreGate,admit});
  return request=>{
    // No soft fallback to old checkout or readiness routes.
    if(!allowed.has(new URL(request.url).pathname))return Response.json({status:'REQUEST_REFUSED'},{status:404,headers:{'Cache-Control':'no-store'}});
    return boundary(request);
  };
}
export async function initializeRestoreRuntime({assets,secret,targetDb,reviewedCertificateSet,fetchImpl=globalThis.fetch,now=Date.now}){
  check(validTarget(targetDb));
  const certs=validateReviewedCertificateSet(reviewedCertificateSet);
  const cfg=readPublicConfig(assets);
  check(cfg.catalogSha256===CORRECTED_CATALOG&&exact(secret,['decisionPem','sourceKey','r2AccessKeyId','r2SecretAccessKey'])&&
    /^[a-f0-9]{64}$/.test(secret.sourceKey));
  const privateKey=createPrivateKey(secret.decisionPem);
  check(createPublicKey(privateKey).export({format:'der',type:'spki'}).toString('hex')===cfg.decisionSpki&&cfg.decisionSpki!==cfg.publisherSpki);
  keyInfo(cfg.decisionSpki);keyInfo(cfg.publisherSpki);
  const catalog={payload:assets.catalog,payloadSha256:cfg.catalogSha256,publisherSpki:cfg.publisherSpki,
    publisherKeyId:cfg.publisherKeyId,signature:Buffer.from(assets.signature,'hex')};
  openSandboxCatalog(catalog);
  check(await inspectRetainedNetworkR2({assets,secret,fetchImpl,now})==='R2_HTTP_200_DIGEST_VERIFIED');
  return composeRestoredSandbox({db:createRestoreRuntimeClient({targetDb,fetchImpl,now}),catalog,keyId:cfg.decisionKeyId,
    privateKey,sourceKey:Buffer.from(secret.sourceKey,'hex'),r2:{accountId:cfg.r2Host.split('.')[0],bucket:cfg.bucket,
      accessKeyId:secret.r2AccessKeyId,secretAccessKey:secret.r2SecretAccessKey},
    getAccessToken:createScopedTokenSupplier({fetchImpl}),playFetch:restrictPlayFetch({fetchImpl,ackUntil:0,now}),
    integrity:createSandboxRestoreIntegrityAdmission({certificateSha256Hex:certs,fetchImpl,getRuntimeToken:()=>runtimeAccessToken(fetchImpl),now}),
    admit:createFixtureAdmission({now}),now});
}
export function createRestoreRuntimeHttpServer(handler){
  return createRestorePhaseHttpServer(handler,'RUNTIME');
}
export function createRestorePhaseHttpServer(handler,phase){
  check(typeof handler==='function'&&['QUIESCE','MIGRATION','RUNTIME'].includes(phase));
  const migration=phase==='MIGRATION';
  const permitted=phase==='QUIESCE'?new Set():migration?new Set(['/v1/migration/challenge','/v1/migration/submit','/v1/diagnostic/integrity']):allowed;
  const respond=(res,status,value)=>{
    if(!res.destroyed&&!res.headersSent){res.writeHead(status,{'Content-Type':'application/json; charset=utf-8',
      'Cache-Control':'no-store, private','X-Content-Type-Options':'nosniff'});res.end(JSON.stringify(value));}
  };
  return createServer({maxHeaderSize:8192,headersTimeout:10000,requestTimeout:15000,keepAliveTimeout:5000},async(req,res)=>{
    try{
      if(req.headers.host!==HOST||req.headers.origin||req.headers['content-encoding']||req.headers['transfer-encoding']){
        req.resume();return respond(res,400,{status:'REQUEST_REFUSED'});
      }
      if(req.method==='GET'&&req.url==='/health'){req.resume();return respond(res,200,{status:phase==='QUIESCE'?'RESTORE_TEST_QUIESCENT':migration?'RESTORE_TEST_MIGRATION_READY':'RESTORE_TEST_RUNTIME_READY',testOnly:true,noCheckout:true});}
      const limit=(!migration&&req.url==='/v1/restore/submit'||migration&&req.url==='/v1/diagnostic/integrity')?81920:8192;
      if(req.method!=='POST'||!permitted.has(req.url)||!/^application\/json(?:\s*;\s*charset=utf-8)?$/i.test(req.headers['content-type']??'')||
        !/^[0-9]{1,5}$/.test(req.headers['content-length']??'')||Number(req.headers['content-length'])<1||Number(req.headers['content-length'])>limit){
        req.resume();return respond(res,400,{status:'REQUEST_REFUSED'});
      }
      const raw=req.rawHeaders.filter((_,i)=>i%2===0).map(v=>v.toLowerCase());
      if(['host','content-type','content-length'].some(k=>raw.filter(v=>v===k).length!==1)){
        req.resume();return respond(res,400,{status:'REQUEST_REFUSED'});
      }
      const request=new Request('https://'+HOST+req.url,{method:'POST',duplex:'half',body:Readable.toWeb(req),
        headers:{'Content-Type':req.headers['content-type'],'Content-Length':req.headers['content-length']}});
      const reply=await handler(request),body=await textBounded(reply.body,8192);
      if(!res.destroyed&&!res.headersSent){res.writeHead(reply.status,{'Content-Type':'application/json; charset=utf-8',
        'Cache-Control':'no-store, private','X-Content-Type-Options':'nosniff'});res.end(body);}
    }catch{return respond(res,503,{status:'INDETERMINATE'});}
  });
}

