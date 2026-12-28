// Held production-only readiness protocol. Not a purchase, reservation,
// receipt, price endorsement or guarantee of Google Play eligibility.
// No provider I/O, token, account, new entitlement or acknowledgement call.
import {createHash,randomBytes,sign,verify} from 'node:crypto';
import {canonicalScope,exact,fields,identifier,nonceValid,scopeId} from './scope.mjs';
import {canonicalTarget,targetParts,selectPaidOccasionTarget} from './paid-download.mjs';
import {keyInfo} from './installation-request.mjs';
import {isProductionPaidPolicy,assertProductionReceiptAuthority,PRODUCTION_STORE_APP} from './production-paid-policy.mjs';
import {isProductionOccasionLedger} from './occasion-ledger.mjs';

const CHANNEL='PRODUCTION', CHALLENGE_TTL=60, PROOF_TTL=30;
const requestDomain='SyriacPlatform/Occasions/ProductionCheckoutReadyRequest/v1';
const responseDomain='SyriacPlatform/Occasions/ProductionCheckoutReadyResponse/v1';
const digest=v=>createHash('sha256').update(v).digest('hex');
export const PRODUCTION_CHECKOUT_READY_SQL=Object.freeze({
  schema:`CREATE TABLE IF NOT EXISTS occasion_commerce_v1_checkout_ready_challenges (
    challenge_hash TEXT PRIMARY KEY,binding_hash TEXT NOT NULL UNIQUE,expires_at INTEGER NOT NULL) STRICT`,
  index:`CREATE INDEX IF NOT EXISTS occasion_commerce_v1_checkout_ready_expiry
    ON occasion_commerce_v1_checkout_ready_challenges(expires_at)`,
  expire:`DELETE FROM occasion_commerce_v1_checkout_ready_challenges WHERE expires_at<=?`,
  issue:`INSERT INTO occasion_commerce_v1_checkout_ready_challenges(challenge_hash,binding_hash,expires_at)
    SELECT ?,?,? WHERE (SELECT count(*) FROM occasion_commerce_v1_checkout_ready_challenges)<4096`,
  consume:`DELETE FROM occasion_commerce_v1_checkout_ready_challenges
    WHERE challenge_hash=? AND binding_hash=? AND expires_at>?`,
  clear:`SELECT (NOT EXISTS(SELECT 1 FROM occasion_commerce_v1_sources WHERE scope_id=?)
    AND NOT EXISTS(SELECT 1 FROM occasion_commerce_v1_decisions WHERE scope_id=?)
    AND NOT EXISTS(SELECT 1 FROM occasion_commerce_restore_v1_entitled_bindings WHERE scope_id=?)) AS clear`
});

export function productionCheckoutReadyRequestInput(scope,target,purchaseOptionId,challenge,nonce){
  const s=canonicalScope(scope,CHANNEL),t=canonicalTarget(target,CHANNEL);
  if(s.store!=='GOOGLE_PLAY'||s.storeAppId!==PRODUCTION_STORE_APP||s.packageId!==t.revision.packageId||
    s.occasionId!==t.revision.occasionId||s.entitlementId!==t.entitlementId||
    !identifier(purchaseOptionId)||![challenge,nonce].every(nonceValid))throw Error('Wrong readiness scope');
  return Buffer.from([requestDomain,...fields.map(k=>s[k]),...targetParts(t),purchaseOptionId,challenge,nonce].join('\n'),'ascii');
}
export function productionCheckoutReadyPayload(requestBytes,issuedAt){
  if(!Buffer.isBuffer(requestBytes)||!Number.isSafeInteger(issuedAt)||issuedAt<1||issuedAt>253402300799-PROOF_TTL)
    throw Error('Invalid readiness proof');
  return Buffer.from([digest(requestBytes),String(issuedAt),String(issuedAt+PROOF_TTL)].join('\n'),'ascii');
}
export function productionCheckoutReadyResponseInput(keyId,payload){
  if(keyId!=='occasion-production-entitlement-v1'||!Buffer.isBuffer(payload))throw Error('Invalid readiness signer');
  return Buffer.concat([Buffer.from(responseDomain+'\n'+keyId+'\n','ascii'),payload]);
}

/** Only the explicitly approved composition enables the routes. Live provider
 * readiness and checkout window are trusted host decisions, independent of the
 * request. A prior direct/restored/revoked/unresolved ledger record blocks a
 * new checkout conservatively; eventual repurchase requires separate policy.
 * Actual fresh Google inventory and re-quote still belong to the launch gate. */
export function createProductionCheckoutReadiness({policy,db,ledger,receiptAuthority,live,installationAdmitted,windowOpen,
    now=()=>Math.floor(Date.now()/1000)}={}){
  if(!isProductionPaidPolicy(policy)||!isProductionOccasionLedger(ledger,policy,db)||
    ![live,installationAdmitted,windowOpen,now].every(f=>typeof f==='function'))throw Error('Checkout readiness disabled');
  const authority=assertProductionReceiptAuthority(receiptAuthority),sql=PRODUCTION_CHECKOUT_READY_SQL;
  const q=(s,...a)=>db.prepare(s).bind(...a);
  const rows=async (...ops)=>{
    const r=await db.batch(ops);
    if(!Array.isArray(r)||r.length!==ops.length||r.some(x=>x?.success!==true||!Array.isArray(x.results)))
      throw Error('Readiness storage unavailable');
    return r;
  };
  const seconds=()=>{const t=now();if(!Number.isSafeInteger(t)||t<1||t>253402300799-CHALLENGE_TTL)throw Error('Clock');return t;};
  function resolve(request){
    const target=canonicalTarget(request.target,CHANNEL),{key,fingerprint}=keyInfo(request.publicKeySpki);
    if(!identifier(request.purchaseOptionId)||!nonceValid(request.requestNonce))throw Error('Invalid readiness request');
    const selected=selectPaidOccasionTarget(policy.review.catalog,target,policy.resolver,fingerprint);
    if(!policy.acceptsScope(selected.scope)||!policy.permitsArchive(target,selected.artifact)||
      request.purchaseOptionId!==selected.purchaseOptionId)throw Error('Wrong reviewed purchase option');
    return {target,key,scope:selected.scope,purchaseOptionId:selected.purchaseOptionId};
  }
  const identity=scope=>Object.freeze({channel:CHANNEL,storeAppId:PRODUCTION_STORE_APP,
    installationKeyFingerprint:scope.installationKeyFingerprint});
  const allowed=async selected=>{
    const {scope,target,purchaseOptionId}=selected;
    if(!policy.isCurrent()||await live()!==true||await installationAdmitted(identity(scope))!==true||
      await windowOpen(Object.freeze({scope,target,purchaseOptionId}))!==true)return false;
    const id=scopeId(scope),[r]=await rows(q(sql.clear,id,id,id));
    return r.results.length===1&&r.results[0].clear===1&&policy.isCurrent()&&
      await windowOpen(Object.freeze({scope,target,purchaseOptionId}))===true&&
      await installationAdmitted(identity(scope))===true&&await live()===true;
  };
  const keys=['target','publicKeySpki','purchaseOptionId','requestNonce'];
  const message=(x,c,n)=>productionCheckoutReadyRequestInput(x.scope,x.target,x.purchaseOptionId,c,n);
  return Object.freeze({
    async initialize(){
      if(await live()!==true)throw Error('Readiness host pin refused');
      await rows(q(sql.schema),q(sql.index));
    },
    async issue(request){
      try{
        if(!exact(request,keys))return null;
        const selected=resolve(request);
        if(!await allowed(selected))return null;
        const t=seconds(),challenge=randomBytes(32).toString('hex');
        const result=await rows(q(sql.expire,t),q(sql.issue,digest(challenge),digest(message(selected,challenge,request.requestNonce)),t+CHALLENGE_TTL));
        return result[1].meta?.changes===1&&await allowed(selected)?Object.freeze({challenge,expiresAt:t+CHALLENGE_TTL}):null;
      }catch{return null;}
    },
    async submit(request){
      try{
        if(!exact(request,[...keys,'challenge','signature'])||!nonceValid(request.challenge)||
          typeof request.signature!=='string'||!/^(?:[a-f0-9]{2}){8,80}$/.test(request.signature))return null;
        const selected=resolve(request),input=message(selected,request.challenge,request.requestNonce);
        if(!verify('sha256',input,selected.key,Buffer.from(request.signature,'hex')))return null;
        // Consume before any readiness decision, even when the window has closed.
        const t=seconds(),[consumed]=await rows(q(sql.consume,digest(request.challenge),digest(input),t));
        if(consumed.meta?.changes!==1||!await allowed(selected))return null;
        const issued=seconds();if(issued<t||issued-t>15)return null;
        const payload=productionCheckoutReadyPayload(input,issued);
        return Object.freeze({keyId:authority.keyId,payload:payload.toString('hex'),
          signature:sign('sha256',productionCheckoutReadyResponseInput(authority.keyId,payload),authority.privateKey).toString('hex')});
      }catch{return null;}
    }
  });
}
