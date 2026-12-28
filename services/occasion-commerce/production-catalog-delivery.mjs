// Read-only metadata transport candidate. No listener, storage credentials,
// archive delivery, authority, Play access or production deployment.
import {verifyProductionCatalogReview} from './production-catalog-review.mjs';
import {exact} from './scope.mjs';

export const CATALOG_HISTORY_PATH='/v1/catalog/history';
export const CATALOG_HISTORY_TYPE='application/vnd.syriacplatform.occasion-catalog-history.v1';
const MAX_HISTORY_BYTES=32*1024*1024;
const check=(ok,message)=>{if(!ok)throw Error(message);};

// Same binary format as Android encodeOccasionHistory (SOC1, big-endian).
// Framing alone is NOT authentication. Only the pinned review below may
// construct the production response.
export function encodeCatalogHistory(envelopes){
  check(Array.isArray(envelopes)&&envelopes.length>=1&&envelopes.length<=64,'Invalid catalog count.');
  let size=8;
  const chunks=[];
  const word=n=>{const b=Buffer.alloc(4);b.writeUInt32BE(n);return b;};
  chunks.push(word(0x534f4331),word(envelopes.length));
  for(const e of envelopes){
    check(exact(e,['keyId','payload','signature'])&&typeof e.keyId==='string'&&
      /^[A-Za-z0-9_-]{1,64}$/.test(e.keyId)&&Buffer.isBuffer(e.payload)&&
      e.payload.length>=1&&e.payload.length<=2*1024*1024&&Buffer.isBuffer(e.signature)&&
      e.signature.length>=8&&e.signature.length<=80,'Invalid catalog envelope.');
    for(const field of [Buffer.from(e.keyId,'ascii'),e.payload,e.signature]){
      size+=4+field.length;
      check(size<=MAX_HISTORY_BYTES,'Catalog history too large.');
      chunks.push(word(field.length),Buffer.from(field));
    }
  }
  return Buffer.concat(chunks,size);
}

function response(status,body=Buffer.alloc(0)){
  return {status,headers:{'Cache-Control':'no-store','Content-Type':CATALOG_HISTORY_TYPE,
    'X-Content-Type-Options':'nosniff','Content-Length':String(body.length)},body};
}

/** Trusted service composition only. Neither approval nor the minimum
 * sequence can originate from HTTP or any untrusted client. Configuration
 * must provide the complete, immutable published history, not a new key.
 * No approved production history is currently configured in this repository.
 */
export function createProductionCatalogDelivery({publicationApproved,minimumCurrentSequence,envelopes}){
  check(publicationApproved===true,'Production publication not approved.');
  // Check exact envelope shape and copy the bytes before verifying so later
  // mutations cannot change the delivered metadata.
  encodeCatalogHistory(envelopes);
  const snapshot=envelopes.map(e=>({keyId:e.keyId,payload:Buffer.from(e.payload),signature:Buffer.from(e.signature)}));
  verifyProductionCatalogReview({initialSequence:1,minimumCurrentSequence,envelopes:snapshot});
  const wire=encodeCatalogHistory(snapshot);
  return (method,path)=>{
    if(path!==CATALOG_HISTORY_PATH)return response(404);
    if(method!=='GET'){const refused=response(405);refused.headers.Allow='GET';return refused;}
    return response(200,Buffer.from(wire));
  };
}
