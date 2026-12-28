// Offline-engineered production authority candidate. No listener, credentials,
// deployment, or startup hook is installed. The acknowledgement HTTP adapter
// is held by default and requires separate explicit runtime approval.
// Independently verified installation admission is constructed here. The
// trusted host supplies primary D1, current policy, additional deny and budget gates.
import {createHash,createPublicKey} from 'node:crypto';
import {createProductionGooglePlayPurchaseReader,validGooglePlayToken} from './google-play-read.mjs';
import {createProductionOccasionLedger} from './occasion-ledger.mjs';
import {createGooglePlayPurchaseReconciler} from './reconcile-purchase.mjs';
import {createInstallationRequestGate,keyInfo} from './installation-request.mjs';
import {createProductionPaidDownloadGate} from './paid-download.mjs';
import {createProductionFreeDownloadGate} from './free-download.mjs';
import {createProductionRestoreIntegrityAdmission,createProductionInstallationIntegrityAdmission} from './play-integrity-admission.mjs';
import {createProductionInstallationAdmission} from './production-installation-admission.mjs';
import {createProductionPurchaseRestoreGate} from './purchase-restore.mjs';
import {createCommerceHttpBoundary} from './http-boundary.mjs';
import {createProductionCheckoutReadiness} from './production-checkout-readiness.mjs';
import {isProductionPaidPolicy,assertProductionReceiptAuthority,PRODUCTION_STORE_APP} from './production-paid-policy.mjs';
import {isProductionArchivePublicationPolicy} from './production-archive-publication.mjs';

const channel='PRODUCTION';
const digest=v=>createHash('sha256').update(v).digest('hex');
const idValid=v=>typeof v==='string'&&/^[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}$/.test(v);
const hostValid=v=>typeof v==='string'&&/^(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z0-9]{2,63}$/.test(v);
const denied=()=>Object.freeze({status:'REQUEST_REFUSED',signedDecision:null});
const unavailable=()=>new Response('{"status":"REQUEST_REFUSED"}',{status:503,headers:{
  'Content-Type':'application/json; charset=utf-8','Cache-Control':'no-store, private','X-Content-Type-Options':'nosniff'
}});
const check=(ok,message='Production authority refused')=>{if(!ok)throw Error(message);};

// A fresh production database only. No silent rekey, reset, adoption of a
// populated unpinned ledger, or catalog update. A future reviewed transition
// must preserve the source HMAC, receipt sequences and retained purchase map.
export const PRODUCTION_AUTHORITY_SQL=Object.freeze({
  schema:`CREATE TABLE IF NOT EXISTS occasion_commerce_v1_production_authority_pin(
    singleton INTEGER PRIMARY KEY CHECK(singleton=1),config_hash TEXT NOT NULL
  ) STRICT`,
  insert:`INSERT OR IGNORE INTO occasion_commerce_v1_production_authority_pin(singleton,config_hash)
    SELECT 1,? WHERE NOT EXISTS(SELECT 1 FROM occasion_commerce_v1_sources)
      AND NOT EXISTS(SELECT 1 FROM occasion_commerce_v1_decisions)`,
  read:`SELECT config_hash FROM occasion_commerce_v1_production_authority_pin WHERE singleton=1`
});

/** This composition is never invoked by today's production launcher. A
 * trusted future host must independently validate the actual database ID,
 * public endpoint, dedicated keys, private archive policy, Google credentials
 * and installation admission; injected adapters are server-owned.
 *
 * The fixed Google acknowledgement POST is opt-in and uses a dedicated
 * server credential supplier and transport. No arbitrary acknowledgement
 * callback. A fresh Play read after every attempt remains mandatory.
 */
export async function createProductionCommerceAuthority({
    authorityApproved,authorityHost,databaseId,db,policy,publicationPolicy,receiptAuthority,sourceKey,r2,
    installationAllowed,admit,getPublisherAccessToken,fetchPublisher,getIntegrityAccessToken,fetchIntegrity,
    certificateSha256Hex,allowedVersionCodes,acknowledgementApproved=false,acknowledgePurchase=null,
    getAcknowledgementAccessToken=null,fetchAcknowledgement=null,acknowledgementWindowOpen=null,
    checkoutReadinessApproved=false,checkoutWindowOpen=null,
    now=()=>Math.floor(Date.now()/1000)
  }={}){
  check(authorityApproved===true&&hostValid(authorityHost)&&idValid(databaseId)&&
    db?.databaseId===databaseId&&typeof db.prepare==='function'&&typeof db.batch==='function'&&
    isProductionPaidPolicy(policy)&&policy.isCurrent()&&
    isProductionArchivePublicationPolicy(publicationPolicy,policy.review,policy.accountId,policy.bucket)&&
    r2?.accountId===policy.accountId&&r2.bucket===policy.bucket&&
    Buffer.isBuffer(sourceKey)&&sourceKey.length===32&&typeof now==='function'&&
    [installationAllowed,admit,getPublisherAccessToken,fetchPublisher,getIntegrityAccessToken,fetchIntegrity].every(x=>typeof x==='function')&&
    typeof acknowledgementApproved==='boolean'&&acknowledgePurchase===null&&
    (acknowledgementApproved?[getAcknowledgementAccessToken,fetchAcknowledgement,acknowledgementWindowOpen].every(x=>typeof x==='function'):
      getAcknowledgementAccessToken===null&&fetchAcknowledgement===null&&acknowledgementWindowOpen===null)&&
    typeof checkoutReadinessApproved==='boolean'&&
    (checkoutReadinessApproved?acknowledgementApproved&&typeof checkoutWindowOpen==='function':checkoutWindowOpen===null));
  const authority=assertProductionReceiptAuthority(receiptAuthority);
  const key=Buffer.from(sourceKey);
  const pin=digest(JSON.stringify(['production-authority-installation-v1',channel,PRODUCTION_STORE_APP,authorityHost,databaseId,policy.accountId,policy.bucket,
    policy.configurationDigest,authority.keyId,createPublicKey(authority.privateKey).export({format:'der',type:'spki'}).toString('hex'),digest(key),
    [...certificateSha256Hex].sort(),[...allowedVersionCodes].sort()]));
  const q=(sql,...args)=>db.prepare(sql).bind(...args);
  const rowsValid=(rows,n)=>Array.isArray(rows)&&rows.length===n&&rows.every(r=>r?.success===true&&Array.isArray(r.results));
  const pinMatches=row=>row?.results?.length===1&&row.results[0].config_hash===pin;
  const reader=createProductionGooglePlayPurchaseReader({policy,sourceKey:key,getAccessToken:getPublisherAccessToken,fetchImpl:fetchPublisher});
  key.fill(0);
  const ledger=createProductionOccasionLedger({db,policy,now});
  const integrity=createProductionRestoreIntegrityAdmission({policy,channel,storeAppId:PRODUCTION_STORE_APP,
    certificateSha256Hex,allowedVersionCodes,getAccessToken:getIntegrityAccessToken,fetchImpl:fetchIntegrity,now:()=>now()*1000});
  async function live(){
    try{
      if(!policy.isCurrent())return false;
      await ledger.checkMode();
      const rows=await db.batch([q(PRODUCTION_AUTHORITY_SQL.read)]);
      return policy.isCurrent()&&rowsValid(rows,1)&&pinMatches(rows[0]);
    }catch{return false;}
  }
  const installationIntegrity=createProductionInstallationIntegrityAdmission({policy,channel,storeAppId:PRODUCTION_STORE_APP,
    certificateSha256Hex,allowedVersionCodes,getAccessToken:getIntegrityAccessToken,fetchImpl:fetchIntegrity,now:()=>now()*1000});
  const installationGate=createProductionInstallationAdmission({policy,db,authorityPin:pin,integrity:installationIntegrity,
    live,installationAllowed,now});
  const admitted=installation=>installationGate.isAdmitted(installation);
  const windowOpen=async()=>acknowledgementApproved&&await acknowledgementWindowOpen()===true;
  const scopeAdmitted=async(scope,operation)=>policy.acceptsScope(scope)&&
    (operation!=='CLAIM'||await windowOpen())&&await admitted(Object.freeze({
      channel,storeAppId:PRODUCTION_STORE_APP,installationKeyFingerprint:scope.installationKeyFingerprint
    }));
  const acknowledge=acknowledgementApproved?async({scope,token,reservation})=>{
    // The reconciler has independently read exact production evidence twice
    // and committed the reservation. Never send a client-provided URL, raw
    // response, developer payload, unrelated product or sandbox app.
    const started=reservation?.at;
    if(!Number.isSafeInteger(started)||started<=0||!validGooglePlayToken(token)||
      !await scopeAdmitted(scope,'RECHECK')||!await windowOpen())return;
    const auth=await getAcknowledgementAccessToken();
    if(!validGooglePlayToken(auth)||!await scopeAdmitted(scope,'RECHECK')||!await windowOpen())return;
    // Do not start a late request after a delayed token/admission lookup.
    // The POST's 15-second transport deadline is shorter than the cooldown.
    const elapsed=now()-started;
    if(!Number.isSafeInteger(elapsed)||elapsed<0||elapsed>30)return;
    const url='https://androidpublisher.googleapis.com/androidpublisher/v3/applications/'+
      encodeURIComponent(PRODUCTION_STORE_APP)+'/purchases/products/'+
      encodeURIComponent(scope.productId)+'/tokens/'+encodeURIComponent(token)+':acknowledge';
    const response=await fetchAcknowledgement(url,{method:'POST',redirect:'error',signal:AbortSignal.timeout(15000),
      headers:{Authorization:'Bearer '+auth,'Content-Type':'application/json'},body:'{}'});
    // The POST response (even HTTP 2xx) never grants a right. No response
    // body or provider error is returned, stored or logged.
    try{await response.body?.cancel();}catch{}
  }:null;
  const reconcile=createGooglePlayPurchaseReconciler({reader,ledger,channel,keyId:authority.keyId,
    privateKey:authority.privateKey,acknowledge,
    acknowledgeAllowed:acknowledgementApproved?async scope=>await scopeAdmitted(scope,'RECHECK')&&await windowOpen():null});
  const purchaseGate=createInstallationRequestGate({channel,db,resolver:policy.resolver,scopeAdmitted,now,
    reconcile:async request=>{
      const route=policy.resolver.resolve({occasionId:request.occasionId,installationKeyFingerprint:request.installationKeyFingerprint,
        operation:request.operation});
      if(!route||!await scopeAdmitted(route.scope,request.operation))return denied();
      const result=await reconcile(request);
      return await scopeAdmitted(route.scope,request.operation)?result:denied();
    }});
  const paidGate=createProductionPaidDownloadGate({policy,db,reader,ledger,r2,installationAdmitted:admitted,now});
  const freeGate=createProductionFreeDownloadGate({channel,storeAppId:PRODUCTION_STORE_APP,productionDeliveryApproved:true,
    db,r2,currentReview:()=>policy.isCurrent()?policy.review:null,publicationApproved:publicationPolicy,installationAdmitted:admitted,now});
  const restore=createProductionPurchaseRestoreGate({policy,db,reader,ledger,integrity,receiptAuthority:authority,now});
  const restoreAdmission=async request=>{
    try{return await admitted(Object.freeze({channel,storeAppId:PRODUCTION_STORE_APP,
      installationKeyFingerprint:keyInfo(request.publicKeySpki).fingerprint}));}catch{return false;}
  };
  const restoreGate=Object.freeze({
    async issue(request){return await restoreAdmission(request)?restore.issue(request):null;},
    async submit(request){
      if(!await restoreAdmission(request))return denied();
      const result=await restore.submit(request);
      return await restoreAdmission(request)?result:denied();
    }
  });
  const checkoutReadiness=checkoutReadinessApproved?createProductionCheckoutReadiness({
    policy,db,ledger,receiptAuthority:authority,live,installationAdmitted:admitted,now,
    windowOpen:async selected=>await windowOpen()&&await checkoutWindowOpen(selected)===true&&await windowOpen()
  }):null;
  const handler=createCommerceHttpBoundary({authorityHost,purchaseGate,downloadGate:paidGate,freeDownloadGate:freeGate,
    restoreGate,installationGate,checkoutReadiness,admit:async(request,kind)=>{
      // Budget admission before parsing body or contacting storage/providers.
      const release=await admit(request,kind);
      if(typeof release!=='function')return null;
      if(await live())return release;
      try{await release();}catch{}
      return null;
    }});
  // No provider I/O before all independent configuration and the immutable
  // DB pin have been accepted. Initializing the ledger never changes its mode.
  await ledger.initialize();
  const rows=await db.batch([q(PRODUCTION_AUTHORITY_SQL.schema),q(PRODUCTION_AUTHORITY_SQL.insert,pin),q(PRODUCTION_AUTHORITY_SQL.read)]);
  check(rowsValid(rows,3)&&pinMatches(rows[2]),'Production authority pin mismatch; no migration');
  await purchaseGate.initialize();
  await paidGate.initialize();
  await freeGate.initialize();
  await restore.initialize();
  await installationGate.initialize();
  if(checkoutReadiness)await checkoutReadiness.initialize();
  check(await live());
  // Also suppress a response if the independently maintained policy changes
  // while a request is in flight. No fixture readiness endpoint is exposed.
  return async request=>{
    const response=await handler(request);
    if(response.status===200&&!await live()){
      try{await response.body?.cancel();}catch{}
      return unavailable();
    }
    return response;
  };
}
