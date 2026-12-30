// Source-only authority for the real M'ad'dono app's one-tester license test.
// NOT a production or fixture entitlement authority. Requires a separate,
// primary, persistent test DB, explicit short lease and operator-approved
// installation admission. No credentials, deployment or ordinary production grants here.
import {createHash,createPrivateKey,createPublicKey,randomBytes,sign,verify} from 'node:crypto';
import {exact,nonceValid} from './scope.mjs';
import {keyInfo} from './installation-request.mjs';
import {INTERNAL_TEST_BINDING as B,createInternalTestGooglePlayPurchaseReader,
  isInternalTestGoogleObservation,validGooglePlayToken} from './google-play-read.mjs';
import {readProductionPublisherPinCandidate} from './production-catalog-review.mjs';
import {canonicalTarget,targetParts} from './paid-download.mjs';
import {isInternalTestArchiveDelivery} from './internal-test-archive-delivery.mjs';

export const INTERNAL_TEST_RECEIPT_KEY_ID='occasion-internal-test-entitlement-v1';
const authorities=new WeakSet();
export const isInternalTestPurchaseAuthority=v=>authorities.has(v);
const KIND='INTERNAL_TEST_ONLY',BASE='SyriacPlatform/Occasions/',
  ISSUE_DOMAIN=BASE+'InternalTestPurchaseIssue/v1',REQUEST_DOMAIN=BASE+'InternalTestPurchaseRequest/v1',
  RECEIPT_DOMAIN=BASE+'InternalTestEntitlementDecision/v1';
const sha=v=>createHash('sha256').update(v).digest('hex');
const fingerprintValid=v=>typeof v==='string'&&/^sha256:[a-f0-9]{64}$/.test(v);
const signatureValid=v=>typeof v==='string'&&/^(?:[a-f0-9]{2}){8,80}$/.test(v);
const operationValid=v=>v==='CLAIM'||v==='RECHECK';
const safeTime=v=>Number.isSafeInteger(v)&&v>0&&v<=253402300799000;
const idValid=v=>typeof v==='string'&&/^[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}$/.test(v);
const bindingParts=fp=>[KIND,B.storeAppId,B.productId,B.purchaseOptionId,B.packageId,B.occasionId,
  B.entitlementId,B.regionCode,fp];
const assert=(v,message='Internal test authority refused')=>{if(!v)throw Error(message);};
const result=(status,testDecision=null)=>Object.freeze({status,testDecision});
const stateOf=v=>({PURCHASED_UNACKNOWLEDGED:'UNACKNOWLEDGED',PURCHASED_ACKNOWLEDGED:'ACKNOWLEDGED',
  CANCELLED:'REVOKED',REFUNDED:'REVOKED'})[v];
const DELIVERY_ISSUE=BASE+'InternalTestDeliveryIssue/v1',DELIVERY_REQUEST=BASE+'InternalTestDeliveryRequest/v1',
  READY_DOMAIN=BASE+'InternalTestCheckoutReady/v1',GRANT_DOMAIN=BASE+'InternalTestDownloadGrant/v1',
  ZERO='0'.repeat(64),PRODUCTION_DB='18dd4f4c-20a6-414a-ac5e-e46c6085c18d',
  PRODUCTION_RECEIPT_SHA='f70adb3d0e7def5e0be86f980ba9fe4b03c525da96b9b4c495aef528777dd3cd';
const CHALLENGE_TTL_MS=120000,MAX_REQUESTS=512,ACK_COOLDOWN_MS=30000,ACK_RESERVATION_MS=10000;
export function internalTestPurchaseIssueInput(fp,operation,nonce,tokenHash){
  assert(fingerprintValid(fp)&&operationValid(operation)&&nonceValid(nonce)&&nonceValid(tokenHash));
  return Buffer.from([ISSUE_DOMAIN,...bindingParts(fp),operation,nonce,tokenHash].join('\n'),'ascii');
}
export function internalTestPurchaseRequestInput(fp,operation,nonce,tokenHash,challenge){
  assert(nonceValid(challenge));
  // Same ordered identity as issue; distinct signature domain + challenge.
  const issue=internalTestPurchaseIssueInput(fp,operation,nonce,tokenHash).toString('ascii');
  return Buffer.from([REQUEST_DOMAIN,issue.slice(ISSUE_DOMAIN.length+1),challenge].join('\n'),'ascii');
}
export function internalTestReceiptPayload(fp,sourceId,sequence,verdict,nonce,issuedAtMs,expiresAtMs){
  assert(fingerprintValid(fp)&&nonceValid(sourceId)&&Number.isSafeInteger(sequence)&&sequence>=1&&
    ['TEST_OWNED','TEST_DENIED'].includes(verdict)&&nonceValid(nonce)&&safeTime(issuedAtMs)&&
    safeTime(expiresAtMs)&&issuedAtMs<expiresAtMs);
  return Buffer.from(['1',...bindingParts(fp),sourceId,String(sequence),verdict,nonce,String(issuedAtMs),
    String(expiresAtMs)].join('\n'),'ascii');
}
export function internalTestReceiptSignatureInput(payload){
  assert(Buffer.isBuffer(payload)&&payload.length>0&&payload.length<=2048);
  return Buffer.concat([Buffer.from(RECEIPT_DOMAIN+'\n'+INTERNAL_TEST_RECEIPT_KEY_ID+'\n','ascii'),payload]);
}

export function internalTestDeliveryIssueInput(fp,operation,target,nonce,tokenHash){
  assert(fingerprintValid(fp)&&['CHECKOUT_READY','DOWNLOAD'].includes(operation)&&nonceValid(nonce)&&
    nonceValid(tokenHash)&&(operation==='CHECKOUT_READY'?tokenHash===ZERO:tokenHash!==ZERO));
  const t=canonicalTarget(target,'PRODUCTION');
  assert(t.revision.occasionId===B.occasionId&&t.revision.packageId===B.packageId&&t.entitlementId===B.entitlementId);
  return Buffer.from([DELIVERY_ISSUE,...bindingParts(fp),operation,...targetParts(t),nonce,tokenHash].join('\n'),'ascii');
}
export function internalTestDeliveryRequestInput(fp,operation,target,nonce,tokenHash,challenge){
  assert(nonceValid(challenge));
  const issue=internalTestDeliveryIssueInput(fp,operation,target,nonce,tokenHash).toString('ascii');
  return Buffer.from([DELIVERY_REQUEST,issue.slice(DELIVERY_ISSUE.length+1),challenge].join('\n'),'ascii');
}
function isolatedSignatureInput(domain,payload){
  assert(Buffer.isBuffer(payload)&&payload.length>0&&payload.length<=2048);
  return Buffer.concat([Buffer.from(domain+'\n'+INTERNAL_TEST_RECEIPT_KEY_ID+'\n','ascii'),payload]);
}
export const internalTestCheckoutReadySignatureInput=p=>isolatedSignatureInput(READY_DOMAIN,p);
export const internalTestDownloadGrantSignatureInput=p=>isolatedSignatureInput(GRANT_DOMAIN,p);

// Deliberately new names and SQL vocabulary. Never pass these to the existing
// production bridge, use production tables, or form statements from requests.
// Every write is conditional on a configuration pin and a fixed prepared
// operation. A separate restricted adapter must be reviewed before deployment.
export const INTERNAL_TEST_SQL=Object.freeze({
  pinSchema:`CREATE TABLE IF NOT EXISTS maddono_internal_test_v1_pin(
    singleton INTEGER PRIMARY KEY CHECK(singleton=1),config_hash TEXT NOT NULL
  ) STRICT`,
  challengesSchema:`CREATE TABLE IF NOT EXISTS maddono_internal_test_v1_challenges(
    nonce TEXT PRIMARY KEY,challenge_hash TEXT NOT NULL UNIQUE,binding_hash TEXT NOT NULL,
    expires_at_ms INTEGER NOT NULL,consumed INTEGER NOT NULL DEFAULT 0 CHECK(consumed IN (0,1))
  ) STRICT`,
  sourcesSchema:`CREATE TABLE IF NOT EXISTS maddono_internal_test_v1_sources(
    source_id TEXT PRIMARY KEY,state TEXT NOT NULL CHECK(state IN ('UNACKNOWLEDGED','ACKNOWLEDGED','REVOKED')),
    ack_attempts INTEGER NOT NULL DEFAULT 0 CHECK(ack_attempts BETWEEN 0 AND 8),
    ack_last_ms INTEGER NOT NULL DEFAULT 0 CHECK(ack_last_ms>=0)
  ) STRICT`,
  decisionSchema:`CREATE TABLE IF NOT EXISTS maddono_internal_test_v1_decision(
    singleton INTEGER PRIMARY KEY CHECK(singleton=1),verdict TEXT NOT NULL CHECK(verdict IN ('TEST_OWNED','TEST_DENIED')),
    sequence INTEGER NOT NULL CHECK(sequence BETWEEN 1 AND 9007199254740991)
  ) STRICT`,
  pinInsert:`INSERT OR IGNORE INTO maddono_internal_test_v1_pin(singleton,config_hash)
    SELECT 1,? WHERE NOT EXISTS(SELECT 1 FROM maddono_internal_test_v1_challenges)
      AND NOT EXISTS(SELECT 1 FROM maddono_internal_test_v1_sources)
      AND NOT EXISTS(SELECT 1 FROM maddono_internal_test_v1_decision)`,
  pinRead:`SELECT config_hash FROM maddono_internal_test_v1_pin WHERE singleton=1`,
  issue:`INSERT OR IGNORE INTO maddono_internal_test_v1_challenges(nonce,challenge_hash,binding_hash,expires_at_ms)
    SELECT ?,?,?,? WHERE (SELECT count(*) FROM maddono_internal_test_v1_challenges)<${MAX_REQUESTS}
      AND EXISTS(SELECT 1 FROM maddono_internal_test_v1_pin WHERE singleton=1 AND config_hash=?)`,
  consume:`UPDATE maddono_internal_test_v1_challenges SET consumed=1
    WHERE nonce=? AND challenge_hash=? AND binding_hash=? AND expires_at_ms>? AND consumed=0
      AND EXISTS(SELECT 1 FROM maddono_internal_test_v1_pin WHERE singleton=1 AND config_hash=?)`,
  sourceRead:`SELECT source_id,state,ack_attempts,ack_last_ms FROM maddono_internal_test_v1_sources WHERE source_id=?`,
  // ACK may only advance a previously committed unacknowledged receipt.
  // Revocation is terminal even if a stale read arrives out of order.
  sourceWrite:`INSERT INTO maddono_internal_test_v1_sources(source_id,state)
    SELECT ?,? WHERE (?<>'ACKNOWLEDGED' OR EXISTS(
      SELECT 1 FROM maddono_internal_test_v1_sources WHERE source_id=? AND state='UNACKNOWLEDGED'))
      AND EXISTS(SELECT 1 FROM maddono_internal_test_v1_pin WHERE singleton=1 AND config_hash=?)
    ON CONFLICT(source_id) DO UPDATE SET state=excluded.state
      WHERE excluded.state='REVOKED' OR
        (maddono_internal_test_v1_sources.state='UNACKNOWLEDGED' AND excluded.state='ACKNOWLEDGED')`,
  decisionRead:`SELECT verdict,sequence FROM maddono_internal_test_v1_decision WHERE singleton=1`,
  decisionWrite:`INSERT INTO maddono_internal_test_v1_decision(singleton,verdict,sequence)
    SELECT 1,CASE WHEN EXISTS(SELECT 1 FROM maddono_internal_test_v1_sources WHERE state='ACKNOWLEDGED')
      THEN 'TEST_OWNED' ELSE 'TEST_DENIED' END,1
    WHERE EXISTS(SELECT 1 FROM maddono_internal_test_v1_sources WHERE source_id=? AND state=?)
      AND EXISTS(SELECT 1 FROM maddono_internal_test_v1_sources WHERE state IN ('ACKNOWLEDGED','REVOKED'))
      AND EXISTS(SELECT 1 FROM maddono_internal_test_v1_pin WHERE singleton=1 AND config_hash=?)
    ON CONFLICT(singleton) DO UPDATE SET verdict=excluded.verdict,sequence=maddono_internal_test_v1_decision.sequence+1
      WHERE maddono_internal_test_v1_decision.verdict<>excluded.verdict`,
  checkoutClear:`SELECT NOT EXISTS(SELECT 1 FROM maddono_internal_test_v1_sources
    WHERE state IN ('UNACKNOWLEDGED','ACKNOWLEDGED')) AS clear`,
  reserve:`UPDATE maddono_internal_test_v1_sources SET ack_attempts=ack_attempts+1,ack_last_ms=?
    WHERE source_id=? AND state='UNACKNOWLEDGED' AND ack_attempts<8
      AND (ack_attempts=0 OR ack_last_ms<=?)
      AND EXISTS(SELECT 1 FROM maddono_internal_test_v1_pin WHERE singleton=1 AND config_hash=?)`
});

export async function createInternalTestPurchaseAuthority({
  approved,databaseId,db,installationKeyFingerprint,expiresAtMs,sourceKey,receiptAuthority,
  installationAdmitted,windowOpen,getPublisherAccessToken,fetchPublisher,
  acknowledgementApproved=false,getAcknowledgementAccessToken=null,fetchAcknowledgement=null,delivery=null,checkoutApproved=false,checkoutWindowOpen=null,now=Date.now
}={}){
  assert(approved===true&&idValid(databaseId)&&databaseId!==PRODUCTION_DB&&db?.databaseId===databaseId&&
    typeof db?.prepare==='function'&&typeof db?.batch==='function'&&fingerprintValid(installationKeyFingerprint)&&
    Buffer.isBuffer(sourceKey)&&sourceKey.length===32&&
    exact(receiptAuthority,['keyId','privateKey'])&&receiptAuthority.keyId===INTERNAL_TEST_RECEIPT_KEY_ID&&
    [installationAdmitted,windowOpen,getPublisherAccessToken,fetchPublisher,now].every(f=>typeof f==='function')&&
    typeof acknowledgementApproved==='boolean'&&(acknowledgementApproved?
      [getAcknowledgementAccessToken,fetchAcknowledgement].every(f=>typeof f==='function'):
      getAcknowledgementAccessToken===null&&fetchAcknowledgement===null)&&
    (delivery===null||isInternalTestArchiveDelivery(delivery))&&typeof checkoutApproved==='boolean'&&
    (checkoutApproved?acknowledgementApproved&&delivery!==null&&typeof checkoutWindowOpen==='function':checkoutWindowOpen===null));
  const key=receiptAuthority.privateKey?.type==='private'?receiptAuthority.privateKey:createPrivateKey(receiptAuthority.privateKey);
  assert(key.type==='private'&&key.asymmetricKeyType==='ec'&&key.asymmetricKeyDetails?.namedCurve==='prime256v1');
  const publicSpki=createPublicKey(key).export({type:'spki',format:'der'}).toString('hex');
  assert(publicSpki!==readProductionPublisherPinCandidate().publicKeySpkiHex&&sha(Buffer.from(publicSpki,'hex'))!==PRODUCTION_RECEIPT_SHA);
  assert(delivery===null||delivery.expiresAtMs<=expiresAtMs&&delivery.isCurrent());
  const start=now();assert(safeTime(start)&&safeTime(expiresAtMs)&&expiresAtMs>start&&expiresAtMs-start<=86400000);
  const fp=installationKeyFingerprint;
  const pin=sha(JSON.stringify(['maddono-internal-test-authority-v1',databaseId,...bindingParts(fp),
    expiresAtMs,sha(sourceKey),INTERNAL_TEST_RECEIPT_KEY_ID,publicSpki,acknowledgementApproved,delivery?.configurationDigest??null,checkoutApproved]));
  const identity=Object.freeze({kind:KIND,storeAppId:B.storeAppId,installationKeyFingerprint:fp});
  const clock=()=>{const t=now();assert(safeTime(t)&&t>=start);return t;};
  const active=()=>clock()<expiresAtMs;
  const sql=INTERNAL_TEST_SQL,q=(s,...p)=>db.prepare(s).bind(...p);
  async function batch(...ops){
    const r=await db.batch(ops);
    assert(Array.isArray(r)&&r.length===ops.length&&r.every(x=>x?.success===true&&Array.isArray(x.results)));
    return r;
  }
  function one(r){assert(r.results.length<=1);return r.results[0]??null;}
  async function live(){
    return active()&&one((await batch(q(sql.pinRead)))[0])?.config_hash===pin&&
      await installationAdmitted(identity)===true&&await windowOpen(identity)===true&&active();
  }
  // Credential supplier rechecks the host window after any slow mint. The
  // reader independently checks the finite lease before/after provider I/O.
  const reader=createInternalTestGooglePlayPurchaseReader({approved:true,installationKeyFingerprint:fp,
    expiresAtMs,sourceKey,now,fetchImpl:fetchPublisher,getAccessToken:async()=>{
      if(!await live())return null;
      const token=await getPublisherAccessToken();
      return await live()?token:null;
    }});
  const initialized=await batch(q(sql.pinSchema),q(sql.challengesSchema),q(sql.sourcesSchema),
    q(sql.decisionSchema),q(sql.pinInsert,pin),q(sql.pinRead));
  assert(one(initialized.at(-1))?.config_hash===pin,'Internal test DB pin mismatch');
  // Trusted deployment must check the actual separate database ID before
  // constructing db. This constructor cannot discover cloud identities.

  function checkedKey(spki){
    const k=keyInfo(spki);assert(k.fingerprint===fp);return k.key;
  }
  function accepted(read){
    const e=read?.evidence;
    return isInternalTestGoogleObservation(e,reader)&&e.state===read.state&&nonceValid(e.sourceId)&&
      e.binding.installationKeyFingerprint===fp&&e.kind===KIND?e:null;
  }
  async function record(e){
    assert(isInternalTestGoogleObservation(e,reader));
    const state=stateOf(e.state);assert(state&&await live());
    const id=e.sourceId;
    const rows=await batch(q(sql.sourceWrite,id,state,state,id,pin),q(sql.decisionWrite,id,state,pin),
      q(sql.sourceRead,id),q(sql.decisionRead));
    const source=one(rows[2]),decision=one(rows[3]);
    if(!source)return {status:'UNBOUND_ACKNOWLEDGED'};
    assert(source.source_id===id);
    if(source.state!==state)return {status:source.state==='REVOKED'?'SOURCE_REVOKED':'STALE_OBSERVATION'};
    return {status:'COMMITTED',source,decision};
  }
  async function observe(request,expectedId=null){
    if(!await live())return {status:'TEST_WINDOW_CLOSED'};
    const r=await reader.read({occasionId:B.occasionId,installationKeyFingerprint:fp,
      operation:request.operation,token:request.token});
    const e=accepted(r);
    if(!e)return {status:r.state};
    if(expectedId!==null&&e.sourceId!==expectedId)return {status:'OBSERVATION_MISMATCH'};
    if(!await live())return {status:'TEST_WINDOW_CLOSED'};
    return {...await record(e),e};
  }
  async function acknowledge(request,r){
    // A provider acknowledgement write may be attempted only after a
    // fresh test observation and an atomic durable unacknowledged receipt.
    if(!acknowledgementApproved||!await live())return false;
    const at=clock(),id=r.e.sourceId;
    const [reservation]=await batch(q(sql.reserve,at,id,at-ACK_COOLDOWN_MS,pin));
    if(reservation.meta?.changes!==1)return false;
    try{
      if(!await live())return false;
      const token=await getAcknowledgementAccessToken();
      if(!validGooglePlayToken(token)||!await live()||clock()<at||clock()-at>ACK_RESERVATION_MS)return false;
      const current=one((await batch(q(sql.sourceRead,id)))[0]);
      if(current?.state!=='UNACKNOWLEDGED'||current.ack_last_ms!==at||!await live()||
        clock()<at||clock()-at>ACK_RESERVATION_MS)return false;
      const url='https://androidpublisher.googleapis.com/androidpublisher/v3/applications/'+
        encodeURIComponent(B.storeAppId)+'/purchases/products/'+encodeURIComponent(B.productId)+
        '/tokens/'+encodeURIComponent(request.token)+':acknowledge';
      const response=await fetchAcknowledgement(url,{method:'POST',redirect:'error',signal:AbortSignal.timeout(15000),
        headers:{Authorization:'Bearer '+token,'Content-Type':'application/json'},body:'{}'});
      try{await response.body?.cancel();}catch{}
    }catch{} // outcome uncertain; only a fresh authoritative read can confirm
    return true;
  }
  async function signedResult(request,r){
    const verdict=r.e.state==='PURCHASED_ACKNOWLEDGED'?'TEST_OWNED':
      ['CANCELLED','REFUNDED'].includes(r.e.state)?'TEST_DENIED':null;
    if(!verdict||r.decision?.verdict!==verdict)return result('PRESERVE_PREVIOUS_TEST_DECISION');
    if(!await live())return result('TEST_WINDOW_CLOSED');
    const [s,d]=await batch(q(sql.sourceRead,r.e.sourceId),q(sql.decisionRead)),source=one(s),decision=one(d);
    if(source?.state!==stateOf(r.e.state)||decision?.verdict!==verdict||decision?.sequence!==r.decision.sequence)
      return result('REVALIDATION_REQUIRED');
    if(!await live())return result('TEST_WINDOW_CLOSED');
    // The signature is an observation at a ledger sequence, not future
    // proof; download must independently check fresh provider state and
    // ledger. The client must reject sequence rollback.
    const t=clock();if(t>=expiresAtMs||!isInternalTestGoogleObservation(r.e,reader))return result('TEST_WINDOW_CLOSED');
    const payload=internalTestReceiptPayload(fp,r.e.sourceId,decision.sequence,verdict,request.requestNonce,t,expiresAtMs);
    const testDecision=Object.freeze({keyId:INTERNAL_TEST_RECEIPT_KEY_ID,payload:payload.toString('hex'),
      signature:sign('sha256',internalTestReceiptSignatureInput(payload),key).toString('hex')});
    return result(verdict,testDecision);
  }
  async function reconcile(request){
    let r=await observe(request);
    if(r.status!=='COMMITTED')return result(r.status);
    if(r.e.state==='PURCHASED_UNACKNOWLEDGED'){
      if(!acknowledgementApproved)return result('ACK_REQUIRED');
      r=await observe(request,r.e.sourceId);
      if(r.status!=='COMMITTED')return result(r.status);
      if(r.e.state==='PURCHASED_UNACKNOWLEDGED'){
        if(!await acknowledge(request,r))return result('ACK_RECONCILIATION_REQUIRED');
        r=await observe(request,r.e.sourceId);
        if(r.status!=='COMMITTED')return result(r.status);
        if(r.e.state==='PURCHASED_UNACKNOWLEDGED')return result('ACK_NOT_CONFIRMED');
      }
    }
    return signedResult(request,r);
  }
  // Readiness is a short signed observation, not a purchase authorization:
  // the client must also check its inventory (including pending purchases),
  // ensure the test payment instrument and avoid concurrent billing flows.
  async function deliveryLive(operation,target){
    if(!delivery||!delivery.matches(target)||!await live())return false;
    if(operation==='CHECKOUT_READY'){
      if(!checkoutApproved||await checkoutWindowOpen(identity,target)!==true)return false;
      if(one((await batch(q(sql.checkoutClear)))[0])?.clear!==1)return false;
    }
    return delivery.matches(target)&&active();
  }
  const signedProof=(payload,input)=>Object.freeze({keyId:INTERNAL_TEST_RECEIPT_KEY_ID,payload:payload.toString('hex'),
    signature:sign('sha256',input(payload),key).toString('hex')});
  async function issueDelivery(operation,request){
    try{
      const download=operation==='DOWNLOAD';
      if(!exact(request,['publicKeySpki','target','requestNonce','signature',...(download?['tokenHash']:[])])||
        !signatureValid(request.signature))return null;
      const target=canonicalTarget(request.target,'PRODUCTION'),publicKey=checkedKey(request.publicKeySpki),
        tokenHash=download?request.tokenHash:ZERO;
      const issue=internalTestDeliveryIssueInput(fp,operation,target,request.requestNonce,tokenHash);
      if(!verify('sha256',issue,publicKey,Buffer.from(request.signature,'hex'))||!await deliveryLive(operation,target))return null;
      const challenge=randomBytes(32).toString('hex'),t=clock(),expiry=Math.min(t+CHALLENGE_TTL_MS,expiresAtMs,delivery.expiresAtMs);
      if(expiry<=t)return null;
      const message=internalTestDeliveryRequestInput(fp,operation,target,request.requestNonce,tokenHash,challenge);
      const [row]=await batch(q(sql.issue,request.requestNonce,sha(challenge),sha(message),expiry,pin));
      return row.meta?.changes===1&&await deliveryLive(operation,target)?Object.freeze({challenge,expiresAtMs:expiry}):null;
    }catch{return null;}
  }
  async function submitDelivery(operation,request){
    try{
      const download=operation==='DOWNLOAD';
      if(!exact(request,['publicKeySpki','target','requestNonce','challenge','signature',...(download?['token']:[])])||
        !signatureValid(request.signature)||download&&!validGooglePlayToken(request.token))return null;
      const target=canonicalTarget(request.target,'PRODUCTION'),publicKey=checkedKey(request.publicKeySpki),
        message=internalTestDeliveryRequestInput(fp,operation,target,request.requestNonce,download?sha(request.token):ZERO,request.challenge);
      if(!verify('sha256',message,publicKey,Buffer.from(request.signature,'hex'))||!await deliveryLive(operation,target))return null;
      const [row]=await batch(q(sql.consume,request.requestNonce,sha(request.challenge),sha(message),clock(),pin));
      if(row.meta?.changes!==1||!await deliveryLive(operation,target))return null;
      if(!download){
        const t=clock(),expiry=Math.min(t+30000,expiresAtMs,delivery.expiresAtMs);
        if(t>=expiry)return null;
        const payload=Buffer.from(['1',...bindingParts(fp),...targetParts(target),request.requestNonce,
          String(t),String(expiry)].join('\n'),'ascii');
        return Object.freeze({status:'TEST_CHECKOUT_READY',testReady:signedProof(payload,internalTestCheckoutReadySignatureInput)});
      }
      // A download never creates or acknowledges an entitlement. A fresh
      // test-only provider read must match an earlier durable ACK source.
      const r=await reader.read({occasionId:B.occasionId,installationKeyFingerprint:fp,operation:'RECHECK',token:request.token});
      const e=accepted(r);
      if(!e||!await deliveryLive(operation,target))return null;
      if(['CANCELLED','REFUNDED'].includes(e.state)){await record(e);return null;}
      if(e.state!=='PURCHASED_ACKNOWLEDGED')return null;
      const [s,d]=await batch(q(sql.sourceRead,e.sourceId),q(sql.decisionRead)),
        source=one(s),decision=one(d);
      if(source?.state!=='ACKNOWLEDGED'||decision?.verdict!=='TEST_OWNED'||!Number.isSafeInteger(decision.sequence))return null;
      if(!await deliveryLive(operation,target)||!isInternalTestGoogleObservation(e,reader))return null;
      const [s2,d2]=await batch(q(sql.sourceRead,e.sourceId),q(sql.decisionRead));
      if(one(s2)?.state!=='ACKNOWLEDGED'||one(d2)?.verdict!=='TEST_OWNED'||one(d2)?.sequence!==decision.sequence||
        !await deliveryLive(operation,target)||!isInternalTestGoogleObservation(e,reader))return null;
      const capability=delivery.getExactCapability(target),t=clock();
      if(capability.expiresAtMs<=t||capability.expiresAtMs>expiresAtMs)return null;
      const payload=Buffer.from(['1',...bindingParts(fp),...targetParts(target),e.sourceId,String(decision.sequence),
        request.requestNonce,sha(capability.url),String(t),String(capability.expiresAtMs)].join('\n'),'ascii');
      return Object.freeze({status:'TEST_DOWNLOAD_GRANTED',testGrant:Object.freeze({target,...capability,
        proof:signedProof(payload,internalTestDownloadGrantSignatureInput)})});
    }catch{return null;}
  }
  const authority=Object.freeze({
    deliveryEnabled:delivery!==null,checkoutEnabled:checkoutApproved,
    issueCheckout:request=>issueDelivery('CHECKOUT_READY',request),
    submitCheckout:request=>submitDelivery('CHECKOUT_READY',request),
    issueDownload:request=>issueDelivery('DOWNLOAD',request),
    submitDownload:request=>submitDelivery('DOWNLOAD',request),
    async issue(request){
      try{
        if(!exact(request,['publicKeySpki','operation','requestNonce','tokenHash','signature'])||
          !signatureValid(request.signature))return null;
        const publicKey=checkedKey(request.publicKeySpki);
        const issue=internalTestPurchaseIssueInput(fp,request.operation,request.requestNonce,request.tokenHash);
        if(!verify('sha256',issue,publicKey,Buffer.from(request.signature,'hex'))||!await live())return null;
        const challenge=randomBytes(32).toString('hex'),t=clock(),expiry=Math.min(t+CHALLENGE_TTL_MS,expiresAtMs);
        if(expiry<=t)return null;
        const message=internalTestPurchaseRequestInput(fp,request.operation,request.requestNonce,request.tokenHash,challenge);
        const [row]=await batch(q(sql.issue,request.requestNonce,sha(challenge),sha(message),expiry,pin));
        return row.meta?.changes===1&&await live()?Object.freeze({challenge,expiresAtMs:expiry}):null;
      }catch{return null;}
    },
    async submit(request){
      try{
        if(!exact(request,['publicKeySpki','operation','requestNonce','token','challenge','signature'])||
          !validGooglePlayToken(request.token)||!signatureValid(request.signature))return result('REQUEST_REFUSED');
        const publicKey=checkedKey(request.publicKeySpki);
        const message=internalTestPurchaseRequestInput(fp,request.operation,request.requestNonce,sha(request.token),request.challenge);
        if(!verify('sha256',message,publicKey,Buffer.from(request.signature,'hex'))||!await live())return result('REQUEST_REFUSED');
        const [row]=await batch(q(sql.consume,request.requestNonce,sha(request.challenge),sha(message),clock(),pin));
        if(row.meta?.changes!==1||!await live())return result('REQUEST_REFUSED');
        return await reconcile(request);
      }catch{return result('REQUEST_REFUSED');}
    }
  });
  authorities.add(authority);
  return authority;
}
