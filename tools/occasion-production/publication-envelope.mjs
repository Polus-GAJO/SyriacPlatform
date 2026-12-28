// First approved production catalog format, shared by operator staging and
// independent runtime-credential readback. No signing or authorization here.
import {createHash} from 'node:crypto';
import {verifyProductionCatalogReview,isVerifiedProductionCatalogReview} from '../../services/occasion-commerce/production-catalog-review.mjs';
import {exact} from './held-wire.mjs';
export const digest=b=>createHash('sha256').update(b).digest('hex');
export const hashHex=v=>typeof v==='string'&&/^[a-f0-9]{64}$/.test(v);
const check=(ok,msg)=>{if(!ok)throw Error(msg);};
export const firstArchiveKey=e=>'occasion-'+e.revision.occasionId+'-'+e.artifact.archiveSha256.slice(7)+'.zip';
export function validateFirstMapping(c){
  check(c?.schemaVersion===1&&c.channel==='PRODUCTION'&&c.catalogSequence===1&&Array.isArray(c.entries)&&c.entries.length===2,'First catalog identity refused.');
  for(const [i,id] of [370,379].entries()){
    const e=c.entries[i];
    check(e.revision?.occasionId===id&&e.revision.packageId==='org.syriacplatform.occasion'+id&&
      e.entitlementId==='occasion-'+id&&e.displayOrder===i&&e.releaseNumber===1&&e.availability==='AVAILABLE'&&
      e.accessType===(id===370?'FREE':'PAID')&&(id===370?e.androidProductId==null:e.androidProductId==='occasion_379')&&
      e.iosProductId==null&&e.artifact?.downloadSizeBytes<=128*1024*1024,'First catalog mapping refused.');
  }
  return c;
}
export const catalogObjectKey=(payloadSha,envelopeSha)=>{
  check(hashHex(payloadSha)&&hashHex(envelopeSha),'Catalog digest refused.');
  return 'catalog-v1-'+payloadSha+'-'+envelopeSha+'.json';
};
export function readFirstEnvelope(bytes,payloadSha,envelopeSha=digest(bytes)){
  check(Buffer.isBuffer(bytes)&&bytes.length>0&&bytes.length<=4*1024*1024+1024&&hashHex(payloadSha)&&
    hashHex(envelopeSha)&&digest(bytes)===envelopeSha,'Signed envelope bytes refused.');
  const v=JSON.parse(new TextDecoder('utf-8',{fatal:true}).decode(bytes));
  check(exact(v,['keyId','payloadHex','signatureHex'])&&Buffer.from(JSON.stringify(v)+'\n').equals(bytes)&&
    v.keyId==='occasion-production-publisher-v1'&&typeof v.payloadHex==='string'&&/^(?:[a-f0-9]{2})+$/.test(v.payloadHex)&&
    v.payloadHex.length<=4*1024*1024&&typeof v.signatureHex==='string'&&/^(?:[a-f0-9]{2}){8,80}$/.test(v.signatureHex),
    'Signed envelope format refused.');
  const payload=Buffer.from(v.payloadHex,'hex'),signature=Buffer.from(v.signatureHex,'hex');
  check(digest(payload)===payloadSha,'Catalog payload digest differs.');
  const envelope={keyId:v.keyId,payload,signature};
  const review=verifyProductionCatalogReview({initialSequence:1,minimumCurrentSequence:1,envelopes:[envelope]});
  check(isVerifiedProductionCatalogReview(review),'Publisher review refused.');
  validateFirstMapping(review.catalog);
  return {review,envelope,payloadSha,envelopeSha,catalogKey:catalogObjectKey(payloadSha,envelopeSha)};
}
