// Internal restore association and scoped signed receipt. Production requires
// separately branded, reviewed policy; no new HTTP route or acknowledgement.
import {createHash,randomBytes,verify} from 'node:crypto';
import {exact,fields,nonceValid,positiveLong,sameScope,scopeId} from './scope.mjs';
import {keyInfo} from './installation-request.mjs';
import {restoreIntegrityRequestHash,isProductionRestoreIntegrityAdmission} from './play-integrity-admission.mjs';
import {isVerifiedGoogleObservation,isProductionPurchaseReader} from './google-play-read.mjs';
import {createOccasionDecisionIssuer} from './entitlement-decision.mjs';
import {RESTORE_SQL as SQL} from './commerce-sql.mjs';

import {restoreScope,isProductionPaidPolicy,assertProductionReceiptAuthority} from './production-paid-policy.mjs';
import {isProductionOccasionLedger} from './occasion-ledger.mjs';
const digest=v=>createHash('sha256').update(v).digest('hex');
const tokenValid=v=>typeof v==='string'&&/^[\x21-\x7e]{1,4096}$/.test(v)&&!['.','..'].includes(v)&&!v.startsWith('GPA.');
const integrityTokenValid=v=>typeof v==='string'&&/^[\x21-\x7e]{1,32768}$/.test(v);
const signatureValid=v=>typeof v==='string'&&/^(?:[a-f0-9]{2}){8,80}$/.test(v);
const output=status=>Object.freeze({status,signedDecision:null,grantsEntitlement:false,permitsAcknowledgement:false,permitsOccasionDownload:false});
const refused=()=>output('RESTORE_REFUSED');
const check=(rows,count)=>{if(!Array.isArray(rows)||rows.length!==count||rows.some(r=>r?.success!==true||!Array.isArray(r.results)))throw Error('Invalid restore storage result');return rows;};
const one=r=>{if(r.results.length>1)throw Error('Non-unique restore row');return r.results[0];};

const sameProduct=(a,b)=>fields.filter(k=>k!=='installationKeyFingerprint').every(k=>a[k]===b[k]);

// Independent signing domain. The standard Integrity request hash commits to
// the same full scope, operation, challenge, request nonce and token digest.
// The client never supplies a trusted scope, source id or original key.
export function restoreRequestInput(binding) {
  restoreIntegrityRequestHash(binding); // exact validation of canonical fields
  const scope=restoreScope(binding.scope);
  return Buffer.from(['SyriacPlatform/Occasions/GooglePlayRestoreRequest/v1',...fields.map(k=>scope[k]),
    'RESTORE',binding.challenge,binding.requestNonce,binding.tokenHash].join('\n'),'ascii');
}

// Trusted host must configure only the isolated, opt-in origin ledger on its
// primary DB; use current authoritative catalog resolver and real adapters.
// Gate consumes a durable challenge before any provider call. Enforce HTTPS,
// request sizes, deadlines and issuance/admission rate limits at future ingress.
// No user-supplied route is introduced here.
export function createPurchaseRestoreGate(config){
  if(config?.channel!=='SANDBOX')throw Error('Invalid sandbox restore configuration');
  return createRestoreGate(config,null);
}
export function createProductionPurchaseRestoreGate({policy,db,reader,ledger,integrity,receiptAuthority,now}={}){
  if(!isProductionPaidPolicy(policy)||!isProductionOccasionLedger(ledger,policy,db)||
    !isProductionPurchaseReader(reader,policy)||!isProductionRestoreIntegrityAdmission(integrity,policy))
    throw Error('Production restore disabled');
  receiptAuthority=assertProductionReceiptAuthority(receiptAuthority);
  return createRestoreGate({channel:'PRODUCTION',db,resolver:policy.resolver,reader,ledger,integrity,receiptAuthority,now},policy);
}
function createRestoreGate({channel,db,resolver,reader,ledger,integrity,receiptAuthority=null,now=()=>Math.floor(Date.now()/1000)},policy) {
  if(typeof db?.prepare!=='function'||typeof db?.batch!=='function'||
    typeof resolver?.resolve!=='function'||typeof reader?.locateRestoreSource!=='function'||
    typeof reader?.read!=='function'||typeof ledger?.record!=='function'||typeof ledger?.checkMode!=='function'||
    typeof integrity?.verify!=='function'||typeof integrity?.consume!=='function'||typeof now!=='function')
    throw Error('Invalid sandbox restore configuration');
  const signing=receiptAuthority!==null;
  if(signing!==(ledger.restoreEntitlementsEnabled===true)||
    (signing&&(!exact(receiptAuthority,['keyId','privateKey'])||typeof ledger.readRestoredDecision!=='function')))
    throw Error('Restore receipt configuration mismatch');
  if(signing)createOccasionDecisionIssuer({channel,keyId:receiptAuthority.keyId,privateKey:receiptAuthority.privateKey,
    readCommittedDecision:async()=>null}); // validate dedicated authority key at startup
  const q=(sql,...params)=>db.prepare(sql).bind(...params);
  const seconds=()=>{const t=now();if(!Number.isSafeInteger(t)||t<0||t>253402300679)throw Error('Invalid clock');return t;};
  function route(occasionId,fingerprint,operation) {
    const selected=resolver.resolve({occasionId:positiveLong(occasionId),installationKeyFingerprint:fingerprint,operation});
    const scope=restoreScope(selected?.scope);
    if(scope.channel!==channel||(policy&&!policy.acceptsScope(scope)))throw Error('Wrong restore scope');
    if(scope.occasionId!==positiveLong(occasionId)||scope.installationKeyFingerprint!==fingerprint)
      throw Error('Restore mapping changed');
    return scope;
  }
  function resolve(request) {
    if(typeof request.occasionId!=='string'||!nonceValid(request.requestNonce))throw Error('Invalid request');
    const {key,fingerprint}=keyInfo(request.publicKeySpki);
    // CLAIM only selects a currently available reviewed paid mapping. This is
    // NOT an operation that invokes the purchase reader or starts a checkout.
    return {key,scope:route(request.occasionId,fingerprint,signing?'RECHECK':'CLAIM')};
  }
  const bound=(scope,challenge,requestNonce,tokenHash)=>Object.freeze({scope,operation:'RESTORE',challenge,requestNonce,tokenHash});
  async function signedResult(scope,evidence,requestNonce,expected) {
    const issuer=createOccasionDecisionIssuer({channel,keyId:receiptAuthority.keyId,privateKey:receiptAuthority.privateKey,
      readCommittedDecision:async target=>{
        const decision=await ledger.readRestoredDecision(evidence,target);
        return decision?.check===expected?decision:null;
      }});
    const signedDecision=await issuer({scope,requestNonce});
    return signedDecision?Object.freeze({status:expected,signedDecision,testOnly:channel==='SANDBOX',
      grantsEntitlement:expected==='CONFIRMED_OWNED',permitsAcknowledgement:false,permitsOccasionDownload:false}):refused();
  }
  return Object.freeze({
    async initialize(){
      await ledger.checkMode();
      // Origin table is initialized by the separately enabled purchase ledger.
      check(await db.batch([q(SQL.restoreOriginRead,'0'.repeat(64)),q(SQL.restoreBindingSchema),
        q(SQL.restoreChallengeSchema),q(SQL.restoreChallengeIndex)]),4);
    },
    async issue(request) {
      try {
        if(!exact(request,['occasionId','publicKeySpki','requestNonce','tokenHash'])||!nonceValid(request.tokenHash))return null;
        await ledger.checkMode();
        const {scope}=resolve(request),t=seconds(),challenge=randomBytes(32).toString('hex');
        const message=restoreRequestInput(bound(scope,challenge,request.requestNonce,request.tokenHash));
        const rows=check(await db.batch([q(SQL.restoreExpire,t),q(SQL.restoreIssue,digest(challenge),digest(message),t+120)]),2);
        return rows[1].meta?.changes===1?Object.freeze({challenge,expiresAt:t+120}):null;
      }catch{return null;}
    },
    async submit(request) {
      try {
        if(!exact(request,['occasionId','publicKeySpki','requestNonce','challenge','token','signature','integrityToken'])||
            !nonceValid(request.challenge)||!tokenValid(request.token)||!signatureValid(request.signature)||
            !integrityTokenValid(request.integrityToken))return refused();
        const {scope,key}=resolve(request),b=bound(scope,request.challenge,request.requestNonce,digest(request.token));
        const message=restoreRequestInput(b);
        if(!verify('sha256',message,key,Buffer.from(request.signature,'hex')))return refused();
        await ledger.checkMode();
        const start=seconds(),consumed=check(await db.batch([q(SQL.restoreConsume,digest(request.challenge),digest(message),start)]),1);
        if(consumed[0].meta?.changes!==1)return refused();
        const admission=await integrity.verify(b,request.integrityToken);
        if(admission?.status!=='RESTORE_APP_INTEGRITY_VERIFIED'||!admission.proof)return refused();
        const candidate=reader.locateRestoreSource({occasionId:scope.occasionId,
          installationKeyFingerprint:scope.installationKeyFingerprint,operation:'RECHECK',token:request.token});
        if(!nonceValid(candidate?.sourceId)||!sameScope(scope,candidate.scope))return refused();
        const sourceId=candidate.sourceId;
        const origin=one(check(await db.batch([q(SQL.restoreOriginRead,sourceId)]),1)[0]);
        // Existing unacknowledged, missing historical origin or terminal
        // revoked source must never create an association.
        if(!origin||origin.source_id!==sourceId||!nonceValid(origin.scope_id)||!['ACKNOWLEDGED','REVOKED'].includes(origin.state))return refused();
        if(origin.state==='REVOKED'&&!signing)return refused();
        const original=route(scope.occasionId,origin.installation_fingerprint,'RECHECK'),originalId=scopeId(original);
        if(originalId!==origin.scope_id||!sameProduct(scope,original)||originalId===scopeId(scope))return refused();
        const id=scopeId(scope);
        if(origin.state==='REVOKED'){
          // Already revoked sources may recheck only an EXISTING entitled
          // association; a new target cannot acquire a right or denial.
          const previous=one(check(await db.batch([q(SQL.entitledBindingRead,sourceId,id)]),1)[0]);
          if(previous?.original_scope_id!==originalId||previous.state!=='REVOKED')return refused();
        }
        const read=await reader.read({occasionId:original.occasionId,
          installationKeyFingerprint:original.installationKeyFingerprint,operation:'RECHECK',token:request.token});
        const e=read?.evidence;
        if(!isVerifiedGoogleObservation(e)||e.sourceId!==sourceId||e.state!==read.state||!sameScope(original,e.scope))return refused();
        // Ensure the exact proved request is still fresh after Google I/O.
        const end=seconds();
        if(end<start||end-start>60||!integrity.consume(admission.proof,b))return refused();
        if(['CANCELLED','REFUNDED'].includes(e.state)){
          const recorded=await ledger.record(e);
          if(signing&&recorded.status==='RECEIPT_COMMITTED')
            return await signedResult(scope,e,request.requestNonce,'CONFIRMED_DENIED');
          return refused(); // no denial for a diagnostic or unassociated target
        }
        if(e.state!=='PURCHASED_ACKNOWLEDGED'||
            !sameScope(scope,route(scope.occasionId,scope.installationKeyFingerprint,'CLAIM'))||
            !sameScope(original,route(original.occasionId,original.installationKeyFingerprint,'RECHECK')))return refused();
        // Atomic conditional insertion AND read. A concurrent refund prevents
        // a positive result; a later refund invalidates every association via
        // the original source join. No source reassignment or extra ack.
        if(signing){
          await ledger.checkMode();
          const rows=check(await db.batch([q(SQL.entitledBindingWrite,id,sourceId,originalId,original.installationKeyFingerprint),
            q(SQL.unifiedDecisionWrite,sourceId,originalId,'ACKNOWLEDGED'),q(SQL.entitledBindingRead,sourceId,id)]),3);
          const link=one(rows[2]);
          if(link?.source_id!==sourceId||link.scope_id!==id||link.original_scope_id!==originalId||link.state!=='ACKNOWLEDGED')
            return refused();
          return await signedResult(scope,e,request.requestNonce,'CONFIRMED_OWNED');
        }
        const rows=check(await db.batch([
          q(SQL.restoreBindingWrite,id,sourceId,originalId,original.installationKeyFingerprint),
          q(SQL.restoreBindingRead,sourceId,id)]),2);
        const link=one(rows[1]);
        if(link?.source_id!==sourceId||link.scope_id!==id||link.original_scope_id!==originalId||link.state!=='ACKNOWLEDGED')
          return refused();
        return output('RESTORE_TEST_ASSOCIATED');
      }catch{return refused();} // no source ID, provider body, tokens, or credentials in response
    }
  });
}
