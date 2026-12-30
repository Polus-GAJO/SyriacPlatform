// Source-only transport for explicitly approved internal test operations.
// No listener, port, public service or credential. Require host-supplied
// ingress budget/concurrency before any body parsing, DB or provider access.
import {readBody} from './http-boundary.mjs';
import {exact,nonceValid} from './scope.mjs';
import {INTERNAL_TEST_RECEIPT_KEY_ID,isInternalTestPurchaseAuthority} from './internal-test-purchase-authority.mjs';
const paths=Object.freeze({
  '/internal-test/v1/purchase/challenge':'issue',
  '/internal-test/v1/purchase/reconcile':'submit',
  '/internal-test/v1/checkout-ready/challenge':'issueCheckout',
  '/internal-test/v1/checkout-ready/check':'submitCheckout',
  '/internal-test/v1/download/challenge':'issueDownload',
  '/internal-test/v1/download/grant':'submitDownload'
});
const STATES=new Set(['PENDING','INDETERMINATE','ENVIRONMENT_MISMATCH','CORRELATION_MISMATCH','REGION_MISMATCH',
  'SCOPE_MISMATCH','ACK_REQUIRED','ACK_RECONCILIATION_REQUIRED','ACK_NOT_CONFIRMED','UNBOUND_ACKNOWLEDGED',
  'SOURCE_REVOKED','STALE_OBSERVATION','PRESERVE_PREVIOUS_TEST_DECISION','REVALIDATION_REQUIRED',
  'TEST_WINDOW_CLOSED','TEST_LEASE_CLOSED','REQUEST_REFUSED']);
const response=(status,body)=>new Response(JSON.stringify(body),{status,headers:{
  'Content-Type':'application/json; charset=utf-8','Cache-Control':'no-store, private','Pragma':'no-cache',
  'X-Content-Type-Options':'nosniff'
}});
const refused=status=>response(status,{status:'REQUEST_REFUSED'});
const hex=(v,min,max)=>typeof v==='string'&&v.length>=min*2&&v.length<=max*2&&/^(?:[a-f0-9]{2})+$/.test(v);
export function createInternalTestPurchaseHttpBoundary({authorityHost,authority,admit}={}){
  if(typeof authorityHost!=='string'||!(/^(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z0-9]{2,63}$/).test(authorityHost)||
    !isInternalTestPurchaseAuthority(authority)||typeof admit!=='function')throw Error('Internal test HTTP configuration refused');
  return async request=>{
    let release;
    try{
      const url=new URL(request.url),kind=Object.hasOwn(paths,url.pathname)?paths[url.pathname]:null;
      if(url.protocol!=='https:'||url.host!==authorityHost||url.username||url.password||url.search||url.hash||!kind)
        return refused(404);
      if((kind.endsWith('Checkout')&&!authority.checkoutEnabled)||(kind.endsWith('Download')&&!authority.deliveryEnabled))
        return refused(404);
      if(request.method!=='POST')return refused(405);
      if(!/^application\/json(?:\s*;\s*charset=utf-8)?$/i.test(request.headers.get('content-type')??'')||
        ![null,'identity'].includes(request.headers.get('content-encoding')))return refused(415);
      const admission=await admit(request,kind);
      if(typeof admission!=='function')return refused(429);
      release=admission;
      let body;try{body=await readBody(request);}catch{return refused(400);}
      if(kind.startsWith('issue')){
        const v=await authority[kind](body);
        return exact(v,['challenge','expiresAtMs'])&&nonceValid(v.challenge)&&Number.isSafeInteger(v.expiresAtMs)&&
          v.expiresAtMs>0?response(200,v):refused(403);
      }
      if(kind!=='submit'){
        const r=await authority[kind](body);
        if(!r)return refused(403);
        const proof=kind==='submitCheckout'?r.testReady:r.testGrant?.proof;
        if(!exact(proof,['keyId','payload','signature'])||proof.keyId!==INTERNAL_TEST_RECEIPT_KEY_ID||
          !hex(proof.payload,1,2048)||!hex(proof.signature,8,80))return refused(503);
        if(kind==='submitCheckout'&&exact(r,['status','testReady'])&&r.status==='TEST_CHECKOUT_READY')return response(200,r);
        if(kind==='submitDownload'&&exact(r,['status','testGrant'])&&r.status==='TEST_DOWNLOAD_GRANTED'&&
          exact(r.testGrant,['target','url','expiresAtMs','proof'])&&typeof r.testGrant.url==='string'&&
          r.testGrant.url.startsWith('https://')&&Number.isSafeInteger(r.testGrant.expiresAtMs))return response(200,r);
        return refused(503);
      }
      const r=await authority.submit(body);
      if(!exact(r,['status','testDecision']))return refused(503);
      const d=r.testDecision;
      if(['TEST_OWNED','TEST_DENIED'].includes(r.status)&&exact(d,['keyId','payload','signature'])&&
        d.keyId===INTERNAL_TEST_RECEIPT_KEY_ID&&hex(d.payload,1,2048)&&hex(d.signature,8,80))
        return response(200,{status:r.status,testDecision:d});
      // No provider payload, token, secret, arbitrary error or production
      // signedDecision leaves this explicitly test-only boundary.
      return d===null&&STATES.has(r.status)?response(200,{status:r.status,testDecision:null}):refused(503);
    }catch{return refused(503);}
    finally{try{await release?.();}catch{}}
  };
}
