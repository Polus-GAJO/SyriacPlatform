// Trusted Cloud Run code only. Never send original store purchase token to D1.
import {SCOPE,canonicalProof,validEndpoint,boundAudience,sha256,nonce,textBounded,noRights} from './wire.mjs';
const stateOf=classification=>({
  API_OBSERVED_PURCHASED_ALREADY_ACKNOWLEDGED:'ACKNOWLEDGED_TEST',
  CANCELLED:'CANCELLED_TEST',
})[classification];
const result=status=>({status,observedState:'NONE',evidenceCount:0,...noRights});
export async function sendRuntimeObservation({endpoint,purchaseToken,receipt,metadataIdentity,
    fetchImpl=globalThis.fetch,now=Date.now}) {
  try {
    if(!validEndpoint(endpoint)||typeof purchaseToken!=='string'||purchaseToken.length<1||purchaseToken.length>4096||
      receipt?.authentication!=='SCOPED_TOKEN_OBTAINED'||receipt?.iamHttpStatus!==200||receipt?.playHttpStatus!==200)
      return result('NO_AUTHORITATIVE_READ');
    const state=stateOf(receipt.classification);
    if(!state)return result('NO_ELIGIBLE_TEST_OBSERVATION');
    // Test-only pseudonym; the store token has high entropy. This is NOT
    // a production token vault, account identity or entitlement key.
    const source=await sha256(SCOPE+'\nsource\n'+purchaseToken);
    const canonical=canonicalProof({version:1,scope:SCOPE,source,state,observedAt:now(),nonce:nonce()});
    // Google's signature binds the audience to these exact proof bytes.
    const audience=await boundAudience(endpoint,canonical);
    const token=await metadataIdentity(audience);
    if(typeof token!=='string'||! /^[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+$/.test(token)||token.length>8192)
      return result('RUNTIME_IDENTITY_UNAVAILABLE');
    const response=await fetchImpl(endpoint,{method:'POST',redirect:'error',signal:AbortSignal.timeout(20000),
      headers:{Authorization:'Bearer '+token,'Content-Type':'application/json'},body:canonical});
    if(response.status!==200){try{await response.body?.cancel();}catch{}return result('D1_NOT_CONFIRMED');}
    const body=JSON.parse(await textBounded(response.body,8192));
    if(body?.status!=='RUNTIME_TEST_EVIDENCE_RECORDED'||body.observedState!==state||
      !Number.isSafeInteger(body.evidenceCount)||body.evidenceCount<1||
      Object.keys(noRights).some(k=>body[k]!==false))return result('D1_NOT_CONFIRMED');
    return {status:body.status,observedState:body.observedState,evidenceCount:body.evidenceCount,...noRights};
  }catch{return result('D1_NOT_CONFIRMED');}
}
