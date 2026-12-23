// Shared canonical server-side scope. No caller chooses the store/app binding.
import {createHash} from 'node:crypto';

export const fields = Object.freeze(['channel','store','storeAppId','productId','kind','packageId',
  'occasionId','entitlementId','installationKeyFingerprint']);
export const channels = Object.freeze(['SANDBOX','PRODUCTION']);
export const exact = (v,keys) => v!==null && typeof v==='object' && !Array.isArray(v) &&
  Object.keys(v).length===keys.length && keys.every(k=>Object.hasOwn(v,k));
export const identifier = v=>typeof v==='string' && /^[A-Za-z0-9][A-Za-z0-9._-]{0,127}$/.test(v) && !v.includes('..');
export const nonceValid = v=>typeof v==='string' && /^[a-f0-9]{64}$/.test(v);
export function positiveLong(value) {
  if(typeof value==='number' && !Number.isSafeInteger(value)) throw Error('Invalid decision integer');
  if(!['number','bigint','string'].includes(typeof value)) throw Error('Invalid decision integer');
  const raw=String(value);
  if(!/^[1-9][0-9]{0,18}$/.test(raw)||BigInt(raw)>9223372036854775807n) throw Error('Invalid decision integer');
  return raw;
}
export function canonicalScope(v,channel) {
  if(!exact(v,fields)||v.channel!==channel||!channels.includes(channel)||
    !['GOOGLE_PLAY','APPLE_APP_STORE'].includes(v.store)||v.kind!=='NON_CONSUMABLE'||
    ![v.storeAppId,v.productId,v.packageId,v.entitlementId].every(identifier)||
    typeof v.installationKeyFingerprint!=='string'||!/^sha256:[a-f0-9]{64}$/.test(v.installationKeyFingerprint))
    throw Error('Invalid entitlement scope');
  return Object.freeze({...v,occasionId:positiveLong(v.occasionId)});
}
export function sameScope(a,b){return fields.every(k=>a[k]===b[k]);}
function framed(domain,scope) {
  const s=canonicalScope(scope,scope?.channel);
  return Buffer.from([domain,...fields.map(k=>s[k])].join('\n'),'ascii');
}
export function scopeId(scope) {
  return createHash('sha256').update(framed('SyriacPlatform/Occasions/Scope/v1',scope)).digest('hex');
}
/** 64 lowercase hex, app-generated checkout correlation, NOT Google account identity.
 * Must match the exact authenticated installation scope before a source is attached. */
export function checkoutCorrelation(scope) {
  return createHash('sha256').update(framed('SyriacPlatform/Occasions/GooglePlayCheckout/v1',scope)).digest('hex');
}
