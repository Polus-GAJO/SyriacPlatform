// Internal SANDBOX-only restore association exercise. No HTTP route, signed
// entitlement, acknowledgement, download or change to normal purchase rights.
import {createHash,randomBytes,verify} from 'node:crypto';
import {canonicalScope,exact,fields,nonceValid,positiveLong,sameScope,scopeId} from './scope.mjs';
import {keyInfo} from './installation-request.mjs';
import {restoreIntegrityRequestHash} from './play-integrity-admission.mjs';
import {isVerifiedGoogleObservation} from './google-play-read.mjs';
import {RESTORE_SQL as SQL} from './commerce-sql.mjs';

const APP='org.syriacplatform.sandbox.commerce';
const digest=v=>createHash('sha256').update(v).digest('hex');
const tokenValid=v=>typeof v==='string'&&/^[\x21-\x7e]{1,4096}$/.test(v)&&!['.','..'].includes(v)&&!v.startsWith('GPA.');
const integrityTokenValid=v=>typeof v==='string'&&/^[\x21-\x7e]{1,32768}$/.test(v);
const signatureValid=v=>typeof v==='string'&&/^(?:[a-f0-9]{2}){8,80}$/.test(v);
const output=status=>Object.freeze({status,signedDecision:null,grantsEntitlement:false,permitsAcknowledgement:false,permitsOccasionDownload:false});
const refused=()=>output('RESTORE_REFUSED');
const check=(rows,count)=>{if(!Array.isArray(rows)||rows.length!==count||rows.some(r=>r?.success!==true||!Array.isArray(r.results)))throw Error('Invalid restore storage result');return rows;};
const one=r=>{if(r.results.length>1)throw Error('Non-unique restore row');return r.results[0];};
function sandboxScope(value) {
  const s=canonicalScope(value,'SANDBOX');
  if(s.store!=='GOOGLE_PLAY'||s.storeAppId!==APP)throw Error('Wrong restore scope');
  return s;
}
const sameProduct=(a,b)=>fields.filter(k=>k!=='installationKeyFingerprint').every(k=>a[k]===b[k]);

// Independent signing domain. The standard Integrity request hash commits to
// the same full scope, operation, challenge, request nonce and token digest.
// The client never supplies a trusted scope, source id or original key.
export function restoreRequestInput(binding) {
  restoreIntegrityRequestHash(binding); // exact validation of canonical fields
  const scope=sandboxScope(binding.scope);
  return Buffer.from(['SyriacPlatform/Occasions/GooglePlayRestoreRequest/v1',...fields.map(k=>scope[k]),
    'RESTORE',binding.challenge,binding.requestNonce,binding.tokenHash].join('\n'),'ascii');
}

// Trusted host must configure only the isolated, opt-in origin ledger on its
// primary DB; use current authoritative catalog resolver and real adapters.
// Gate consumes a durable challenge before any provider call. Enforce HTTPS,
// request sizes, deadlines and issuance/admission rate limits at future ingress.
// No user-supplied route is introduced here.
export function createPurchaseRestoreGate({channel,db,resolver,reader,ledger,integrity,now=()=>Math.floor(Date.now()/1000)}) {
  if(channel!=='SANDBOX'||typeof db?.prepare!=='function'||typeof db?.batch!=='function'||
    typeof resolver?.resolve!=='function'||typeof reader?.locateRestoreSource!=='function'||
    typeof reader?.read!=='function'||typeof ledger?.record!=='function'||
    typeof integrity?.verify!=='function'||typeof integrity?.consume!=='function'||typeof now!=='function')
    throw Error('Invalid sandbox restore configuration');
  const q=(sql,...params)=>db.prepare(sql).bind(...params);
  const seconds=()=>{const t=now();if(!Number.isSafeInteger(t)||t<0||t>253402300679)throw Error('Invalid clock');return t;};
  function route(occasionId,fingerprint,operation) {
    const selected=resolver.resolve({occasionId:positiveLong(occasionId),installationKeyFingerprint:fingerprint,operation});
    const scope=sandboxScope(selected?.scope);
    if(scope.occasionId!==positiveLong(occasionId)||scope.installationKeyFingerprint!==fingerprint)
      throw Error('Restore mapping changed');
    return scope;
  }
  function resolve(request) {
    if(typeof request.occasionId!=='string'||!nonceValid(request.requestNonce))throw Error('Invalid request');
    const {key,fingerprint}=keyInfo(request.publicKeySpki);
    // CLAIM only selects a currently available reviewed paid mapping. This is
    // NOT an operation that invokes the purchase reader or starts a checkout.
    return {key,scope:route(request.occasionId,fingerprint,'CLAIM')};
  }
  const bound=(scope,challenge,requestNonce,tokenHash)=>Object.freeze({scope,operation:'RESTORE',challenge,requestNonce,tokenHash});
  return Object.freeze({
    async initialize(){
      // Origin table is initialized by the separately enabled purchase ledger.
      check(await db.batch([q(SQL.restoreOriginRead,'0'.repeat(64)),q(SQL.restoreBindingSchema),
        q(SQL.restoreChallengeSchema),q(SQL.restoreChallengeIndex)]),4);
    },
    async issue(request) {
      try {
        if(!exact(request,['occasionId','publicKeySpki','requestNonce','tokenHash'])||!nonceValid(request.tokenHash))return null;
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
        if(!origin||origin.source_id!==sourceId||origin.state!=='ACKNOWLEDGED'||!nonceValid(origin.scope_id))return refused();
        const original=route(scope.occasionId,origin.installation_fingerprint,'RECHECK'),originalId=scopeId(original);
        if(originalId!==origin.scope_id||!sameProduct(scope,original)||originalId===scopeId(scope))return refused();
        const read=await reader.read({occasionId:original.occasionId,
          installationKeyFingerprint:original.installationKeyFingerprint,operation:'RECHECK',token:request.token});
        const e=read?.evidence;
        if(!isVerifiedGoogleObservation(e)||e.sourceId!==sourceId||e.state!==read.state||!sameScope(original,e.scope))return refused();
        // Ensure the exact proved request is still fresh after Google I/O.
        const end=seconds();
        if(end<start||end-start>60||!integrity.consume(admission.proof,b))return refused();
        if(['CANCELLED','REFUNDED'].includes(e.state)){
          await ledger.record(e);return refused(); // terminal; joins see the current source state
        }
        if(e.state!=='PURCHASED_ACKNOWLEDGED'||
            !sameScope(scope,route(scope.occasionId,scope.installationKeyFingerprint,'CLAIM'))||
            !sameScope(original,route(original.occasionId,original.installationKeyFingerprint,'RECHECK')))return refused();
        // Atomic conditional insertion AND read. A concurrent refund prevents
        // a positive result; a later refund invalidates every association via
        // the original source join. No source reassignment or extra ack.
        const id=scopeId(scope),rows=check(await db.batch([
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
