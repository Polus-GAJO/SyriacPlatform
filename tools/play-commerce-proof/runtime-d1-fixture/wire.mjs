// Test-only Cloud Run -> D1 proof wire. No Google credentials, order ID,
// raw purchase token, app entitlement, or download grant in evidence.
export const RUNTIME_EMAIL = 'syriac-commerce-runtime@syriacplatform-commerce-test.iam.gserviceaccount.com';
export const SCOPE = 'syriacplatform/commerce/runtime-d1-fixture/v1';
export const noRights = Object.freeze({
  grantsRealEntitlement: false, permitsAcknowledgement: false, permitsOccasionDownload: false,
});
export const validSubject = s => typeof s === 'string' && /^[0-9]{15,30}$/.test(s);
export const validEndpoint = s => typeof s === 'string' &&
  /^https:\/\/syriac-commerce-runtime-proof\.[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.workers\.dev\/observe$/.test(s);
const hex64 = s => typeof s === 'string' && /^[0-9a-f]{64}$/.test(s);
const asBytes = value => new TextEncoder().encode(value);
export async function sha256(value) {
  const buf = await crypto.subtle.digest('SHA-256', typeof value === 'string' ? asBytes(value) : value);
  return Array.from(new Uint8Array(buf), b => b.toString(16).padStart(2,'0')).join('');
}
export const nonce = () => Array.from(crypto.getRandomValues(new Uint8Array(32)), b => b.toString(16).padStart(2,'0')).join('');
export function canonicalProof(value) {
  if (!value || Array.isArray(value) || Object.keys(value).length !== 6 ||
      value.version !== 1 || value.scope !== SCOPE ||
      !hex64(value.source) || !hex64(value.nonce) ||
      !['ACKNOWLEDGED_TEST','CANCELLED_TEST'].includes(value.state) ||
      !Number.isSafeInteger(value.observedAt) || value.observedAt < 0) throw new Error('invalid proof');
  return JSON.stringify({version:1,scope:SCOPE,source:value.source,state:value.state,observedAt:value.observedAt,nonce:value.nonce});
}
export async function boundAudience(endpoint, canonicalText) {
  if (!validEndpoint(endpoint)) throw new Error('invalid proof endpoint');
  return endpoint + '?sha256=' + await sha256(canonicalText);
}
export function freshProof(value, stamp) {
  return Number.isSafeInteger(stamp) && value.observedAt >= stamp-300000 && value.observedAt <= stamp+30000;
}
export async function textBounded(stream, limit = 8192) {
  if (!stream) throw new Error('missing stream');
  const reader=stream.getReader(), chunks=[];
  let size=0;
  try {
    while(true) {
      const {done,value}=await reader.read(); if(done) break;
      size+=value.byteLength; if(size>limit) throw new Error('body limit');
      chunks.push(value);
    }
    const bytes=new Uint8Array(size); let offset=0;
    for(const chunk of chunks){bytes.set(chunk,offset);offset+=chunk.byteLength;}
    return new TextDecoder('utf-8',{fatal:true}).decode(bytes);
  } finally {
    try { await reader.cancel(); } catch {}
    reader.releaseLock();
  }
}
