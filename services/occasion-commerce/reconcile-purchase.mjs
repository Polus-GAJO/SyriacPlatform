// Trusted internal orchestration. No public endpoint or credential config.
// Caller must authenticate a protected installation signature, consume a
// single-use challenge bound to the request and supply a fresh requestNonce.
// Optional Play write adapter is intentionally absent/disabled by default.
import {exact,nonceValid,scopeId} from './scope.mjs';
import {isVerifiedGoogleObservation} from './google-play-read.mjs';
import {createOccasionDecisionIssuer} from './entitlement-decision.mjs';

const output=(status,signedDecision=null)=>Object.freeze({status,signedDecision});
export function createGooglePlayPurchaseReconciler({reader,ledger,channel,keyId,privateKey,acknowledge=null,acknowledgeAllowed=null}) {
  if(typeof reader?.read!=='function'||typeof ledger?.record!=='function'||
    typeof ledger?.reserveAcknowledgement!=='function'||typeof ledger?.readCommittedDecision!=='function'||
    (acknowledge!==null&&typeof acknowledge!=='function')||
    (acknowledgeAllowed!==null&&(typeof acknowledgeAllowed!=='function'||acknowledge===null)))throw Error('Invalid reconciliation configuration');
  return async function reconcile(request) {
    if(!exact(request,['occasionId','installationKeyFingerprint','operation','token','requestNonce'])||
      !nonceValid(request.requestNonce))return output('REJECTED_INPUT');
    const {requestNonce,...claim}=request;
    let expectedId=null,expectedSource=null;
    async function observe() {
      const r=await reader.read(claim);
      if(!isVerifiedGoogleObservation(r?.evidence))return {status:r?.state??'INDETERMINATE',evidence:null};
      const e=r.evidence,id=scopeId(e.scope);
      if(e.scope.channel!==channel||r.state!==e.state||
        (expectedId!==null&&(id!==expectedId||e.sourceId!==expectedSource)))return {status:'OBSERVATION_MISMATCH',evidence:null};
      expectedId=id;expectedSource=e.sourceId;
      const committed=await ledger.record(e);
      return {status:committed.status,evidence:e,decision:committed.decision};
    }
    try {
      let r=await observe();
      if(r.status!=='RECEIPT_COMMITTED')return output(r.status);
      if(r.evidence.state==='PURCHASED_UNACKNOWLEDGED') {
        if(!acknowledge||(acknowledgeAllowed&&await acknowledgeAllowed(r.evidence.scope)!==true))return output('ACK_REQUIRED');
        // Re-read after durable receipt, then reserve one attempt for this request.
        // The ledger alone defines its channel-specific retry policy.
        r=await observe();
        if(r.status!=='RECEIPT_COMMITTED')return output(r.status);
        if(r.evidence.state==='PURCHASED_UNACKNOWLEDGED') {
          if(acknowledgeAllowed&&await acknowledgeAllowed(r.evidence.scope)!==true)return output('ACK_REQUIRED');
          const reservation=await ledger.reserveAcknowledgement(r.evidence);
          if(!reservation)return output('ACK_RECONCILIATION_REQUIRED');
          try{await acknowledge({scope:r.evidence.scope,token:claim.token,
            ...(reservation===true?{}:{reservation})});}catch{} // external status never grants
          r=await observe();
          if(r.status!=='RECEIPT_COMMITTED')return output(r.status);
          if(r.evidence.state==='PURCHASED_UNACKNOWLEDGED')return output('ACK_NOT_CONFIRMED');
        }
      }
      const required=r.evidence.state==='PURCHASED_ACKNOWLEDGED'?'CONFIRMED_OWNED':
        ['CANCELLED','REFUNDED'].includes(r.evidence.state)?'CONFIRMED_DENIED':null;
      // A cancelled source with another still-owned source is not fresh
      // positive evidence for that other source. Preserve prior local right;
      // reverify another source before issuing a new positive decision.
      if(!required||r.decision?.check!==required)return output('PRESERVE_PREVIOUS_DECISION');
      const seq=r.decision.decisionSequence;
      const issue=createOccasionDecisionIssuer({channel,keyId,privateKey,
        readCommittedDecision:async(scope)=>{
          const current=await ledger.readCommittedDecision(scope);
          return current?.check===required&&current.decisionSequence===seq?current:null;
        }});
      const signed=await issue({scope:r.evidence.scope,requestNonce});
      return signed?output(required,signed):output('REVALIDATION_REQUIRED');
    }catch{return output('INDETERMINATE');}
  };
}
