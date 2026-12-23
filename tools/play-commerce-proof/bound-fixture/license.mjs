// Test-only signed device receipt. Separate domain and separate authority key.
import {createPrivateKey,createPublicKey,sign,verify} from 'node:crypto';
import {PACKAGE,PRODUCT,OPTION,hex64,sha256,installation} from './protocol.mjs';
import {CONTENT,OBJECT} from './artifact.mjs';
export const ARTIFACT_SHA=sha256(CONTENT);
export const LICENSE_DOMAIN='SyriacPlatform/Commerce/BoundFixtureLicense/v1';
export const DOWNLOAD_DOMAIN='SyriacPlatform/Commerce/BoundFixtureDownload/v1';
export function licenseBytes({fingerprint,nonce,grant,sequence,state}){
 if(!hex64(fingerprint)||!hex64(nonce)||!hex64(grant)||
   ![1,2].includes(sequence)||!['OWNED_TEST','DENIED_TEST'].includes(state)||
   (state==='OWNED_TEST'&&(sequence!==1||grant==='0'.repeat(64)))||
   (state==='DENIED_TEST'&&grant!=='0'.repeat(64)))throw Error('invalid license');
 return Buffer.from([LICENSE_DOMAIN,'SANDBOX',PACKAGE,PRODUCT,OPTION,OBJECT,ARTIFACT_SHA,
   fingerprint,String(sequence),state,nonce,grant].join('\n'),'ascii');
}
export function createTestAuthority(pem,expectedSpki){
 const key=createPrivateKey(pem);
 if(key.asymmetricKeyType!=='ec'||key.asymmetricKeyDetails?.namedCurve!=='prime256v1')throw Error('authority key');
 const actual=createPublicKey(key).export({type:'spki',format:'der'}).toString('hex');
 if(actual!==expectedSpki)throw Error('authority pin mismatch');
 // Validate canonical P-256 encoding and curve.
 installation(actual);
 return v=>{const body=licenseBytes(v);return {license:body.toString('ascii'),signature:sign('sha256',body,key).toString('hex')};};
}
export function downloadBytes({fingerprint,grant}){
 if(!hex64(fingerprint)||!hex64(grant))throw Error('invalid download');
 return Buffer.from([DOWNLOAD_DOMAIN,'SANDBOX',PACKAGE,PRODUCT,OPTION,OBJECT,ARTIFACT_SHA,fingerprint,grant].join('\n'),'ascii');
}
export function verifyDownload({spki,grant,signature}){
 try{
   const p=installation(spki);
   if(typeof signature!=='string'||!/^([a-f0-9]{2}){8,80}$/.test(signature))return null;
   return verify('sha256',downloadBytes({fingerprint:p.fingerprint,grant}),p.key,Buffer.from(signature,'hex'))?p:null;
 }catch{return null;}
}
