// Isolated second test SKU. Never use for a production purchase or account.
import {createHash, createPublicKey, timingSafeEqual, verify} from 'node:crypto';
export const PACKAGE='org.syriacplatform.commerce.fixture';
export const PRODUCT='fixture_bound_occasion_370';
export const OPTION='fixture-bound-buy';
export const DOMAIN='SyriacPlatform/Commerce/BoundFixture/v1';
export const NO_RIGHTS=Object.freeze({grantsRealEntitlement:false,permitsOccasionDownload:false});
export const hex64=x=>typeof x==='string'&&/^[a-f0-9]{64}$/.test(x);
export const sha256=x=>createHash('sha256').update(x).digest('hex');
export const validToken=x=>typeof x==='string'&&/^[\x21-\x7e]{1,4096}$/.test(x)&&x!=='.'&&x!=='..'&&!x.startsWith('GPA.');
const PREFIX='3059301306072a8648ce3d020106082a8648ce3d03010703420004';
export function installation(spki) {
  if(typeof spki!=='string'||spki.length!==182||!spki.startsWith(PREFIX)||!/^[a-f0-9]+$/.test(spki)) throw new Error('invalid key');
  const raw=Buffer.from(spki,'hex');
  const key=createPublicKey({key:raw,format:'der',type:'spki'});
  if(key.asymmetricKeyType!=='ec'||key.asymmetricKeyDetails?.namedCurve!=='prime256v1'||
     !key.export({format:'der',type:'spki'}).equals(raw))throw new Error('invalid key');
  // A test-only opaque application identity. Not a Google account.
  const fingerprint=sha256(raw);
  const correlation=sha256(Buffer.concat([Buffer.from(DOMAIN+'\ncheckout\n','ascii'),raw]));
  return {spki,key,fingerprint,correlation};
}
export function signatureBytes({operation,nonce,fingerprint,token}) {
  if(!['CLAIM','RECHECK'].includes(operation)||!hex64(nonce)||!hex64(fingerprint)||!validToken(token))throw new Error('invalid request');
  return Buffer.from([DOMAIN,'SANDBOX',operation,PACKAGE,PRODUCT,OPTION,nonce,fingerprint,sha256(token)].join('\n'),'ascii');
}
export function verifyRequest({spki,operation,nonce,token,signature}) {
  try {
    const p=installation(spki);
    if(typeof signature!=='string'||!/^([0-9a-f]{2}){8,80}$/.test(signature))return null;
    if(!verify('sha256',signatureBytes({operation,nonce,fingerprint:p.fingerprint,token}),
        p.key,Buffer.from(signature,'hex')))return null;
    return p;
  }catch{return null;}
}
export function validPairing(value,hash,expires,now=Date.now()) {
  if(!hex64(value)||!hex64(hash)||!Number.isSafeInteger(expires)||!Number.isSafeInteger(now)||now>=expires)return false;
  return timingSafeEqual(Buffer.from(sha256(value),'hex'),Buffer.from(hash,'hex'));
}
// Test pseudonym only. No raw token or order ID in D1.
export const sourceOf=token=>sha256(DOMAIN+'\nsource\n'+token);
