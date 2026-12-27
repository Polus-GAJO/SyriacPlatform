// Candidate seed-phase authority. The existing v3 service must be quiesced
// by the operator first; this host exposes neither old nor new purchase,
// download, entitlement or restore routes. A certificate-only diagnostic is separate.
import {createPrivateKey,createPublicKey} from 'node:crypto';
import {createGooglePlayOccasionResolver} from '../../../services/occasion-commerce/catalog-binding.mjs';
import {createGooglePlayPurchaseReader} from '../../../services/occasion-commerce/google-play-read.mjs';
import {openSandboxCatalog,sandboxApp,sandboxBinding,sandboxAuthorityPin} from '../../../services/occasion-commerce/sandbox-authority.mjs';
import {keyInfo} from '../../../services/occasion-commerce/installation-request.mjs';
import {textBounded} from '../runtime-d1-fixture/wire.mjs';
import {readPublicConfig,createFixtureAdmission,createScopedTokenSupplier,restrictPlayFetch} from './server.mjs';
import {createRestoreSeedClients,initializeRestoreSeedTarget} from './restore-seed-client.mjs';
import {createV3RestoreMigration} from './v3-restore-migration.mjs';
import {createRestoreMigrationGate} from './restore-migration-gate.mjs';
import {runtimeAccessToken} from '../cloud-run-fixture/server.mjs';
import {createRestoreIntegrityDiagnostic} from './restore-integrity-diagnostic.mjs';
import {validTarget} from './restore-seed-wire.mjs';
import {HOST,CORRECTED_CATALOG} from './d1-wire.mjs';
const check=v=>{if(!v)throw Error('Migration host refused');};
const exact=(v,ks)=>v!==null&&typeof v==='object'&&!Array.isArray(v)&&Object.keys(v).length===ks.length&&ks.every(k=>Object.hasOwn(v,k));
const paths=new Set(['/v1/migration/challenge','/v1/migration/submit','/v1/diagnostic/integrity']);
const response=(status,body)=>Response.json(body,{status,headers:{'Cache-Control':'no-store, private','X-Content-Type-Options':'nosniff'}});
export function createMigrationHttpBoundary({gate,admit,diagnostic=null}){
  check(typeof gate?.issue==='function'&&typeof gate?.submit==='function'&&typeof admit==='function');
  return async request=>{
    let release;
    try{
      const url=new URL(request.url);
      if(url.protocol!=='https:'||url.host!==HOST||url.username||url.password||url.search||url.hash||!paths.has(url.pathname))
        return response(404,{status:'REQUEST_REFUSED'});
      if(request.method!=='POST'||request.headers.has('origin')||request.headers.has('content-encoding')||
        !/^application\/json(?:\s*;\s*charset=utf-8)?$/i.test(request.headers.get('content-type')??''))
        return response(400,{status:'REQUEST_REFUSED'});
      release=await admit(request);if(typeof release!=='function')return response(429,{status:'REQUEST_REFUSED'});
      const isDiagnostic=url.pathname==='/v1/diagnostic/integrity';
      if(isDiagnostic&&typeof diagnostic!=='function')return response(404,{status:'REQUEST_REFUSED'});
      const limit=isDiagnostic?81920:8192;
      const len=request.headers.get('content-length');
      if(len!==null&&(!/^[0-9]{1,5}$/.test(len)||Number(len)<1||Number(len)>limit))return response(400,{status:'REQUEST_REFUSED'});
      let body;
      try{
        const raw=await textBounded(request.body,limit);
        if(len!==null&&Buffer.byteLength(raw)!==Number(len))throw Error('Length');
        body=JSON.parse(raw);
        // Exact compact JSON (no duplicate or escaped-member aliases).
        if(!body||Array.isArray(body)||typeof body!=='object'||JSON.stringify(body)!==raw)throw Error('Body');
      }catch{return response(400,{status:'REQUEST_REFUSED'});}
      if(isDiagnostic){
        const v=await diagnostic(body);
        return v?response(200,v):response(403,{status:'REQUEST_REFUSED'});
      }
      if(url.pathname==='/v1/migration/challenge'){
        const v=await gate.issue(body);
        return v?response(200,v):response(403,{status:'REQUEST_REFUSED'});
      }
      const v=await gate.submit(body);
      return response(200,{status:v?.status==='V3_TEST_SOURCE_MIGRATED'?'V3_TEST_SOURCE_MIGRATED':'V3_MIGRATION_REFUSED',
        grantsEntitlement:false,permitsAcknowledgement:false,permitsOccasionDownload:false});
    }catch{return response(503,{status:'REQUEST_REFUSED'});}
    finally{try{if(typeof release==='function')await release();}catch{}}
  };
}
/** The caller must independently confirm the old primary and quiesce it.
 * No default enable switch, fallback, automatic permission change or key generation.
 * Expected pin is recomputed from retained inputs, NOT copied from D1. */
export async function initializeRestoreMigration({assets,secret,targetDb,originalInstallationSpki,legacyQuiesced=false,
  fetchImpl=globalThis.fetch,now=Date.now}){
  check(legacyQuiesced===true&&validTarget(targetDb));
  const cfg=readPublicConfig(assets),installation=keyInfo(originalInstallationSpki);
  check(cfg.catalogSha256===CORRECTED_CATALOG&&exact(secret,['decisionPem','sourceKey','r2AccessKeyId','r2SecretAccessKey'])&&
    /^[a-f0-9]{64}$/.test(secret.sourceKey)&&cfg.decisionSpki!==cfg.publisherSpki&&
    originalInstallationSpki!==cfg.decisionSpki&&originalInstallationSpki!==cfg.publisherSpki);
  const decisionKey=createPrivateKey(secret.decisionPem);
  check(createPublicKey(decisionKey).export({type:'spki',format:'der'}).toString('hex')===cfg.decisionSpki);
  const catalog={payload:assets.catalog,payloadSha256:cfg.catalogSha256,publisherSpki:cfg.publisherSpki,
    publisherKeyId:cfg.publisherKeyId,signature:Buffer.from(assets.signature,'hex')};
  const accepted=openSandboxCatalog(catalog),sourceKey=Buffer.from(secret.sourceKey,'hex');
  const expectedLegacyPin=sandboxAuthorityPin({authorityHost:HOST,catalog,installationSpki:originalInstallationSpki,
    keyId:cfg.decisionKeyId,decisionSpki:cfg.decisionSpki,sourceKey,
    r2:{accountId:cfg.r2Host.split('.')[0],bucket:cfg.bucket}});
  const base=createGooglePlayOccasionResolver({channel:'SANDBOX',storeAppId:sandboxApp,acceptedCatalog:accepted,retainedBindings:[sandboxBinding]});
  const resolver={resolve:r=>r?.installationKeyFingerprint===installation.fingerprint&&r.operation==='RECHECK'?base.resolve(r):null};
  const reader=createGooglePlayPurchaseReader({resolver,sourceKey,getAccessToken:createScopedTokenSupplier({fetchImpl}),
    fetchImpl:restrictPlayFetch({fetchImpl,ackUntil:0,now})});
  const {legacyDb,targetDb:target}=createRestoreSeedClients({targetDb,fetchImpl,now});
  await initializeRestoreSeedTarget(target);
  const migration=createV3RestoreMigration({legacyDb,targetDb:target,targetDbId:targetDb,originalInstallationSpki,
    expectedLegacyPin,reader,legacyQuiesced,now});
  const gate=createRestoreMigrationGate({targetDb:target,originalInstallationSpki,migration,now:()=>Math.floor(now()/1000)});
  await gate.initialize();
  const diagnostic=createRestoreIntegrityDiagnostic({originalInstallationSpki,fetchImpl,getRuntimeToken:()=>runtimeAccessToken(fetchImpl),now});
  return createMigrationHttpBoundary({gate,diagnostic,admit:createFixtureAdmission({now,minuteLimit:12,totalLimit:48,concurrency:1})});
}
