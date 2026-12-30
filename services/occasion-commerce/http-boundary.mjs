// Transport-only candidate, no listener/deployment/credentials. The host must
// terminate TLS at the configured authority and enforce trusted rate admission
// (including global concurrency + provider budget) before parsing any body.
// Never trust a client IP header here. Only the existing gates may make decisions.
import {exact,nonceValid} from './scope.mjs';

const MAX_BODY=8192,MAX_RESTORE_BODY=81920;
const paths=Object.freeze({
  '/v1/purchase/challenge':'purchaseIssue',
  '/v1/purchase/reconcile':'purchaseSubmit',
  '/v1/download/challenge':'downloadIssue',
  '/v1/download/grant':'downloadSubmit',
  '/v1/free-download/challenge':'freeIssue',
  '/v1/free-download/grant':'freeSubmit',
  '/v1/fixture/readiness':'fixtureReadiness',
  '/v1/restore/challenge':'restoreIssue',
  '/v1/restore/submit':'restoreSubmit',
  '/v1/installation/challenge':'installationIssue',
  '/v1/installation/admit':'installationSubmit',
  '/v1/checkout-ready/challenge':'checkoutReadyIssue',
  '/v1/checkout-ready/check':'checkoutReadySubmit'
});
const response=(status,body)=>new Response(JSON.stringify(body),{status,headers:{
  'Content-Type':'application/json; charset=utf-8','Cache-Control':'no-store, private',
  'Pragma':'no-cache','X-Content-Type-Options':'nosniff'
}});
const refused=status=>response(status,{status:'REQUEST_REFUSED'});
const hex=(v,min,max)=>typeof v==='string'&&v.length>=min*2&&v.length<=max*2&&/^(?:[a-f0-9]{2})+$/.test(v);

export async function readBody(request,limit=MAX_BODY) {
  const length=request.headers.get('content-length');
  if(length!==null&&(!/^[0-9]{1,5}$/.test(length)||Number(length)<1||Number(length)>limit))throw Error('Length');
  const reader=request.body?.getReader();
  if(!reader)throw Error('Body');
  const bytes=new Uint8Array(limit);let size=0;
  try{
    for(;;){
      const {done,value}=await reader.read();if(done)break;
      if(size+value.length>limit)throw Error('Body limit');
      bytes.set(value,size);size+=value.length;
    }
  }finally{void reader.cancel().catch(()=>{});reader.releaseLock();}
  if(size<1||(length!==null&&size!==Number(length)))throw Error('Length');
  const text=new TextDecoder('utf-8',{fatal:true,ignoreBOM:true}).decode(bytes.subarray(0,size));
  // This deliberately small request vocabulary has globally unique member
  // names, including target/revision. Reject escaped duplicates before parse.
  const names=new Set();
  for(const m of text.matchAll(/"(?:[^"\\]|\\[\s\S])*"/g)){
    if(!text.slice(m.index+m[0].length).trimStart().startsWith(':'))continue;
    const name=JSON.parse(m[0]);
    if(names.has(name)||names.size>=32)throw Error('Member limit');
    names.add(name);
  }
  const obj=JSON.parse(text);
  if(!obj||typeof obj!=='object'||Array.isArray(obj))throw Error('Object required');
  return obj;
}
function challenge(v){
  return exact(v,['challenge','expiresAt'])&&nonceValid(v.challenge)&&Number.isSafeInteger(v.expiresAt)&&v.expiresAt>0;
}
function decision(v){
  return exact(v,['keyId','payload','signature'])&&typeof v.keyId==='string'&&/^[A-Za-z0-9_-]{1,64}$/.test(v.keyId)&&
    hex(v.payload,1,2048)&&hex(v.signature,8,80);
}

/** No default admissions or public configuration. admit is a trusted host
 * function, not a request field; false/error -> no gate call. The returned
 * release function accounts for in-flight work until the handler completes.
 * This is NOT the rate limiter implementation or deployed ingress. */
export function createCommerceHttpBoundary({authorityHost,purchaseGate,downloadGate,admit,fixtureReadiness=null,freeDownloadGate=null,restoreGate=null,installationGate=null,checkoutReadiness=null,freeLibraryOnly=false}){
  if(typeof authorityHost!=='string'||!(/^(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z0-9]{2,63}$/).test(authorityHost)||
    typeof freeLibraryOnly!=='boolean'||typeof admit!=='function'||
    (freeLibraryOnly?(purchaseGate!==null||downloadGate!==null||fixtureReadiness!==null||restoreGate!==null||
      checkoutReadiness!==null||freeDownloadGate===null||installationGate===null):
      (typeof purchaseGate?.issue!=='function'||typeof purchaseGate?.submit!=='function'||
       typeof downloadGate?.issue!=='function'||typeof downloadGate?.submit!=='function'))||
    (fixtureReadiness!==null&&typeof fixtureReadiness!=='function')||
    (freeDownloadGate!==null&&(typeof freeDownloadGate?.issue!=='function'||typeof freeDownloadGate?.submit!=='function'))||
    (restoreGate!==null&&(typeof restoreGate?.issue!=='function'||typeof restoreGate?.submit!=='function'))||
    (installationGate!==null&&(typeof installationGate?.issue!=='function'||typeof installationGate?.submit!=='function'))||
    (checkoutReadiness!==null&&(typeof checkoutReadiness?.issue!=='function'||typeof checkoutReadiness?.submit!=='function')))
    throw Error('Commerce HTTP configuration invalid');
  return async request=>{
    let release;
    try{
      const url=new URL(request.url);
      const kind=Object.hasOwn(paths,url.pathname)?paths[url.pathname]:null;
      // Independent route fence, evaluated before body, budgets or DB/provider.
      // Only the existing installation and free grant protocols are reachable.
      if(freeLibraryOnly&&!['installationIssue','installationSubmit','freeIssue','freeSubmit'].includes(kind))
        return refused(404);
      if(url.protocol!=='https:'||url.host!==authorityHost||url.username||url.password||url.search||url.hash||!kind||(kind==='fixtureReadiness'&&!fixtureReadiness)||
        ((kind==='freeIssue'||kind==='freeSubmit')&&!freeDownloadGate)||
        ((kind==='restoreIssue'||kind==='restoreSubmit')&&!restoreGate)||
        ((kind==='installationIssue'||kind==='installationSubmit')&&!installationGate)||
        ((kind==='checkoutReadyIssue'||kind==='checkoutReadySubmit')&&!checkoutReadiness))
        return refused(404);
      if(request.method!=='POST')return refused(405);
      if(!/^application\/json(?:\s*;\s*charset=utf-8)?$/i.test(request.headers.get('content-type')??'')||
        ![null,'identity'].includes(request.headers.get('content-encoding')))return refused(415);
      const admission=await admit(request,kind);
      if(typeof admission!=='function')return refused(429);
      release=admission;
      let body;try{body=await readBody(request,(kind==='restoreSubmit'||kind==='installationSubmit')?MAX_RESTORE_BODY:MAX_BODY);}catch{return refused(400);}
      if(kind==='fixtureReadiness'){
        const v=await fixtureReadiness(body);
        return decision(v)?response(200,{status:'FIXTURE_READY',proof:v}):refused(403);
      }
      if(kind==='checkoutReadySubmit'){
        const proof=await checkoutReadiness.submit(body);
        return decision(proof)?response(200,{status:'CHECKOUT_READY',proof}):refused(403);
      }
      if(kind==='checkoutReadyIssue'){
        const v=await checkoutReadiness.issue(body);
        return challenge(v)?response(200,v):refused(403);
      }
      if(kind==='installationSubmit'){
        const v=await installationGate.submit(body);
        return exact(v,['status','expiresAt'])&&v.status==='INSTALLATION_ADMITTED'&&
          Number.isSafeInteger(v.expiresAt)&&v.expiresAt>0?response(200,v):refused(403);
      }
      if(kind==='purchaseIssue'||kind==='downloadIssue'||kind==='freeIssue'||kind==='restoreIssue'||kind==='installationIssue'){
        const gate=kind==='purchaseIssue'?purchaseGate:kind==='freeIssue'?freeDownloadGate:kind==='restoreIssue'?restoreGate:kind==='installationIssue'?installationGate:downloadGate;
        const v=await gate.issue(body);
        return challenge(v)?response(200,v):refused(403);
      }
      if(kind==='purchaseSubmit'||kind==='restoreSubmit'){
        const result=await (kind==='restoreSubmit'?restoreGate:purchaseGate).submit(body);
        const v=result?.signedDecision;
        // Status from internal gates is deliberately NOT forwarded: only
        // exact signed statements or an explicit neutral no-decision.
        return decision(v)?response(200,{status:'SIGNED_DECISION',signedDecision:v}):
          response(200,{status:'NO_DECISION',signedDecision:null});
      }
      const free=kind==='freeSubmit',expected=free?'FREE_DOWNLOAD_GRANTED':'DOWNLOAD_GRANTED';
      const result=await (free?freeDownloadGate:downloadGate).submit(body);
      if(result?.status!==expected||!result.grant)return refused(403);
      // Do not serialize arbitrary collaborator fields.
      if(!exact(result.grant,['schemaVersion','target','installationKeyFingerprint','requestNonce','url','expiresAt','expiresInSeconds']))
        return refused(503);
      return response(200,{status:expected,grant:result.grant});
    }catch{return refused(503);}
    finally{try{await release?.();}catch{}}
  };
}
